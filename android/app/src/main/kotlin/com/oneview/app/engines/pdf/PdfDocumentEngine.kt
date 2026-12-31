package com.oneview.app.engines.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.util.LruCache
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.core.storage.UriDocumentAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class ClosedPdfSessionException : IllegalStateException("PDF session closed")

/**
 * Hardened offline PDF engine backed by Android's framework PdfRenderer (API 21+).
 *
 * Key runtime reliability fixes:
 * - Detects non-seekable ParcelFileDescriptors (pipes/sockets from Downloads, WhatsApp,
 *   Gmail, Drive, etc.) and automatically falls back to an isolated temp cache copy.
 * - Retries via temp cache copy if direct PdfRenderer initialization throws IO/seek errors.
 * - Rethrows CancellationException instead of turning coroutine cancellation into false
 *   "Page render failed" errors.
 * - Guards native PdfRenderer access/teardown with ReentrantLock.
 * - Recovers from OutOfMemoryError during bitmap allocation by stepping down resolution.
 * - Emits non-sensitive diagnostic logs (sizes, dimensions, timings; never document contents).
 */
class PdfDocumentEngine(
    private val contentResolver: ContentResolver,
    private val cacheDir: File
) : DocumentEngine {

    companion object {
        private const val TAG = "ONEVIEW_PDF"
    }

    override val engineId: EngineId = EngineId.PDF_RENDERER
    override val displayName: String = "Android PdfRenderer"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions: Set<String> = setOf("pdf")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.PDF_RENDERER

    private fun isSeekable(pfd: ParcelFileDescriptor): Boolean {
        return try {
            val pos = Os.lseek(pfd.fileDescriptor, 0L, OsConstants.SEEK_CUR)
            pos >= 0L
        } catch (_: Throwable) {
            false
        }
    }

    private fun createRenderer(pfd: ParcelFileDescriptor, password: String?): PdfRenderer {
        return if (Build.VERSION.SDK_INT >= 35 && !password.isNullOrEmpty()) {
            val params = android.graphics.pdf.LoadParams.Builder()
                .setPassword(password)
                .build()
            PdfRenderer(pfd, params)
        } else {
            PdfRenderer(pfd)
        }
    }

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        var tempFile: File? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            val directPfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (directPfd != null && isSeekable(directPfd)) {
                try {
                    Log.i(TAG, "Opening seekable PDF fd (size=${metadata.sizeBytes ?: -1L}B, hasPassword=${!password.isNullOrEmpty()})")
                    pfd = directPfd
                    renderer = createRenderer(directPfd, password)
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    // Password/security error is authoritative; do not mask it by retrying
                    if (e is SecurityException) {
                        runCatching { directPfd.close() }
                        throw e
                    }
                    if (!PdfRenderMath.isSeekableFallbackCandidate(e)) {
                        runCatching { directPfd.close() }
                        throw e
                    }
                    Log.w(TAG, "Direct PdfRenderer open failed (${e.javaClass.simpleName}: ${e.message}); falling back to temp copy")
                    runCatching { directPfd.close() }
                    pfd = null
                }
            } else {
                if (directPfd != null) {
                    Log.i(TAG, "Non-seekable PDF fd detected (pipe/stream); copying to temp cache")
                    runCatching { directPfd.close() }
                } else {
                    Log.i(TAG, "openFileDescriptor returned null; copying stream to temp cache")
                }
            }

            if (renderer == null) {
                val copied = UriDocumentAccess.copyToTempFile(contentResolver, cacheDir, uri, ".pdf")
                tempFile = copied
                if (copied.length() == 0L) {
                    copied.delete()
                    tempFile = null
                    Log.w(TAG, "Temp copy is 0 bytes — returning EmptyDocument")
                    return@withContext LoadResult.Failure(
                        error = DocumentError.EmptyDocument(diagnostic = "temp_copy_zero_bytes"),
                        metadata = metadata
                    )
                }
                val filePfd = ParcelFileDescriptor.open(copied, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd = filePfd
                Log.i(TAG, "Opening temp PDF copy (${copied.length()}B)")
                renderer = createRenderer(filePfd, password)
            }

            val count = renderer.pageCount
            if (count <= 0) {
                renderer.close()
                pfd?.close()
                tempFile?.delete()
                Log.w(TAG, "PdfRenderer reported pageCount=$count")
                return@withContext LoadResult.Failure(
                    error = DocumentError.CorruptedDocument(
                        userMessage = "This PDF contains no readable pages.",
                        diagnostic = "PdfRenderer returned pageCount=$count"
                    ),
                    metadata = metadata
                )
            }

            val elapsed = SystemClock.elapsedRealtime() - startMs
            Log.i(TAG, "PDF opened successfully: pages=$count, viaTemp=${tempFile != null}, openMs=$elapsed")
            LoadResult.Success(PdfDocumentSession(metadata, renderer, pfd!!, tempFile))
        } catch (ce: CancellationException) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            Log.w(TAG, "PDF open failed: ${t.javaClass.simpleName}: ${t.message}")
            val err = PdfRenderMath.classifyOpenError(
                error = t,
                sdkInt = Build.VERSION.SDK_INT,
                hasPassword = !password.isNullOrEmpty()
            )
            LoadResult.Failure(err, metadata)
        }
    }
}

class PdfDocumentSession(
    override val metadata: DocumentMetadata,
    private val renderer: PdfRenderer,
    private val pfd: ParcelFileDescriptor,
    private val tempFile: File?
) : DocumentSession {

    companion object {
        private const val TAG = "ONEVIEW_PDF"
    }

    private val mutex = Mutex()
    private val nativeLock = ReentrantLock()
    private val pageCache = object : LruCache<String, Bitmap>(6) {}
    private val thumbCache = object : LruCache<Int, Bitmap>(16) {}
    private val pageSizeCache = HashMap<Int, Pair<Int, Int>>()
    @Volatile private var closed = false

    override val engineId: EngineId = EngineId.PDF_RENDERER
    override val pageCount: Int = renderer.pageCount
    override val supportsSearch: Boolean = false
    override val supportsPassword: Boolean = Build.VERSION.SDK_INT >= 35

    /**
     * Returns original page dimensions in PDF points (width x height) so continuous
     * multi-page scrolling can reserve accurate aspect ratios for mixed portrait/landscape PDFs.
     */
    suspend fun getPageSizePt(pageIndex: Int): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val safeIndex = PdfRenderMath.clampPageIndex(pageIndex, pageCount)
        synchronized(pageSizeCache) {
            pageSizeCache[safeIndex]?.let { return@withContext it }
        }
        mutex.withLock {
            nativeLock.withLock {
                if (closed) return@withContext (612 to 792)
                synchronized(pageSizeCache) {
                    pageSizeCache[safeIndex]?.let { return@withContext it }
                }
                runCatching {
                    renderer.openPage(safeIndex).use { page ->
                        val size = page.width.coerceAtLeast(1) to page.height.coerceAtLeast(1)
                        synchronized(pageSizeCache) { pageSizeCache[safeIndex] = size }
                        size
                    }
                }.getOrDefault(612 to 792)
            }
        }
    }

    /**
     * Renders a lightweight page thumbnail for the PDF thumbnail navigation sheet.
     */
    suspend fun renderThumbnail(pageIndex: Int, targetWidthPx: Int = 220): Result<Bitmap> = withContext(Dispatchers.IO) {
        val safeIndex = PdfRenderMath.clampPageIndex(pageIndex, pageCount)
        thumbCache.get(safeIndex)?.takeIf { !it.isRecycled }?.let { cached ->
            return@withContext Result.success(cached)
        }
        mutex.withLock {
            nativeLock.withLock {
                if (closed) return@withContext Result.failure(ClosedPdfSessionException())
                try {
                    renderer.openPage(safeIndex).use { page ->
                        val dims = PdfRenderMath.calculateRenderDimensions(
                            page.width.coerceAtLeast(1),
                            page.height.coerceAtLeast(1),
                            targetWidthPx.coerceIn(120, 360)
                        )
                        val bmp = Bitmap.createBitmap(dims.widthPx, dims.heightPx, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        synchronized(pageSizeCache) {
                            pageSizeCache[safeIndex] = page.width.coerceAtLeast(1) to page.height.coerceAtLeast(1)
                        }
                        thumbCache.put(safeIndex, bmp)
                        Result.success(bmp)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Result<Bitmap> = withContext(Dispatchers.IO) {
        mutex.withLock {
            nativeLock.withLock {
                if (closed) {
                    Log.w(TAG, "Skipped render for page=${pageIndex + 1}: session already closed")
                    return@withContext Result.failure(ClosedPdfSessionException())
                }
                val startMs = SystemClock.elapsedRealtime()
                try {
                    val safeIndex = PdfRenderMath.clampPageIndex(pageIndex, pageCount)
                    val clampedWidth = targetWidthPx.coerceIn(
                        PdfRenderMath.MIN_TARGET_WIDTH_PX,
                        PdfRenderMath.MAX_TARGET_WIDTH_PX
                    )
                    val cacheKey = "$safeIndex@$clampedWidth"
                    pageCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
                        Log.d(TAG, "Cache hit page=$safeIndex (${cached.width}x${cached.height})")
                        return@withContext Result.success(cached)
                    }

                    renderer.openPage(safeIndex).use { page ->
                        val pageW = page.width
                        val pageH = page.height
                        if (pageW <= 0 || pageH <= 0) {
                            throw IllegalArgumentException("Invalid PDF page dimensions: ${pageW}x${pageH}")
                        }
                        synchronized(pageSizeCache) { pageSizeCache[safeIndex] = pageW to pageH }

                        var tryWidth = clampedWidth
                        var lastOom: OutOfMemoryError? = null
                        while (true) {
                            val dims = PdfRenderMath.calculateRenderDimensions(pageW, pageH, tryWidth)
                            var bmp: Bitmap? = null
                            try {
                                bmp = Bitmap.createBitmap(dims.widthPx, dims.heightPx, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val elapsed = SystemClock.elapsedRealtime() - startMs
                                Log.i(
                                    TAG,
                                    "Rendered page=${safeIndex + 1}/$pageCount pt=${pageW}x${pageH} px=${dims.widthPx}x${dims.heightPx} renderMs=$elapsed"
                                )
                                pageCache.put(cacheKey, bmp)
                                return@withContext Result.success(bmp)
                            } catch (oom: OutOfMemoryError) {
                                runCatching { bmp?.recycle() }
                                lastOom = oom
                                pageCache.evictAll()
                                val next = PdfRenderMath.nextFallbackWidth(tryWidth)
                                if (next == null) break
                                Log.w(TAG, "OOM rendering page=${safeIndex + 1} at ${tryWidth}px; retrying at ${next}px")
                                tryWidth = next
                            }
                        }
                        throw lastOom ?: OutOfMemoryError("Unable to allocate PDF page bitmap")
                    }
                } catch (ce: CancellationException) {
                    Log.d(TAG, "Render cancelled on page=${pageIndex + 1}")
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "Render failed on page=${pageIndex + 1}: ${t.javaClass.simpleName}: ${t.message}")
                    Result.failure(t)
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { pageCache.evictAll() }
        runCatching { thumbCache.evictAll() }
        if (nativeLock.tryLock()) {
            try {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
                runCatching { tempFile?.delete() }
            } finally {
                nativeLock.unlock()
            }
        } else {
            Thread({
                nativeLock.withLock {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    runCatching { tempFile?.delete() }
                }
            }, "oneview-pdf-close").apply {
                isDaemon = true
                start()
            }
        }
    }
}
