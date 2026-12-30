package com.oneview.app.engines.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.core.storage.UriDocumentAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Real offline PDF engine backed by Android's framework PdfRenderer (API 21+).
 * Preserves original white page colors even when ONEVIEW runs in Dark mode.
 * Includes a bounded 3-page LRU cache (prev/current/next) for smooth navigation
 * without accumulating bitmap memory.
 *
 * Note on text search: framework PdfRenderer does not expose text extraction or
 * search APIs; ONEVIEW honestly reports supportsSearch = false rather than faking it.
 */
class PdfDocumentEngine(
    private val contentResolver: ContentResolver,
    private val cacheDir: File
) : DocumentEngine {

    override val engineId: EngineId = EngineId.PDF_RENDERER
    override val displayName: String = "Android PdfRenderer"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions: Set<String> = setOf("pdf")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.PDF_RENDERER

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd == null) {
                tempFile = UriDocumentAccess.copyToTempFile(contentResolver, cacheDir, uri, ".pdf")
                pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            renderer = if (Build.VERSION.SDK_INT >= 35 && !password.isNullOrEmpty()) {
                val params = android.graphics.pdf.LoadParams.Builder()
                    .setPassword(password)
                    .build()
                PdfRenderer(pfd, params)
            } else {
                PdfRenderer(pfd)
            }

            val count = renderer.pageCount
            if (count <= 0) {
                renderer.close()
                pfd.close()
                tempFile?.delete()
                return@withContext LoadResult.Failure(
                    error = DocumentError.CorruptedDocument(
                        userMessage = "This PDF contains no readable pages.",
                        diagnostic = "PdfRenderer returned pageCount=$count"
                    ),
                    metadata = metadata
                )
            }

            LoadResult.Success(PdfDocumentSession(metadata, renderer, pfd, tempFile))
        } catch (se: SecurityException) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            val error = when {
                Build.VERSION.SDK_INT < 35 -> DocumentError.PasswordRequired(
                    userMessage = "Opening password-protected PDFs natively requires Android 15 (API 35) or newer. Open this PDF with another installed PDF reader.",
                    diagnostic = se.message
                )
                password.isNullOrEmpty() -> DocumentError.PasswordRequired(diagnostic = se.message)
                else -> DocumentError.IncorrectPassword(diagnostic = se.message)
            }
            LoadResult.Failure(error, metadata)
        } catch (fnf: FileNotFoundException) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (ise: IllegalStateException) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            val isCacheLimit = ise.message?.contains("temporary cache limit", ignoreCase = true) == true
            LoadResult.Failure(
                if (isCacheLimit) {
                    DocumentError.FileTooLarge(
                        userMessage = "This PDF exceeds the 100 MB temporary cache limit for unseekable streams. Open it directly from local storage or with another PDF reader.",
                        diagnostic = ise.message
                    )
                } else {
                    DocumentError.CorruptedDocument(diagnostic = ise.message)
                },
                metadata
            )
        } catch (oom: OutOfMemoryError) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (t: Throwable) {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = t.message), metadata)
        }
    }
}

class PdfDocumentSession(
    override val metadata: DocumentMetadata,
    private val renderer: PdfRenderer,
    private val pfd: ParcelFileDescriptor,
    private val tempFile: File?
) : DocumentSession {

    private val mutex = Mutex()
    private val nativeLock = ReentrantLock()
    private val pageCache = object : LruCache<String, Bitmap>(3) {}
    @Volatile private var closed = false

    override val engineId: EngineId = EngineId.PDF_RENDERER
    override val pageCount: Int = renderer.pageCount
    override val supportsSearch: Boolean = false
    override val supportsPassword: Boolean = Build.VERSION.SDK_INT >= 35

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Result<Bitmap> = withContext(Dispatchers.IO) {
        mutex.withLock {
            nativeLock.withLock {
                runCatching {
                    check(!closed) { "PDF session closed" }
                    val safeIndex = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    val clampedWidth = targetWidthPx.coerceIn(320, 1800)
                    val cacheKey = "$safeIndex@$clampedWidth"
                    pageCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@runCatching it }

                    renderer.openPage(safeIndex).use { page ->
                        val aspect = (page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f))
                            .coerceIn(0.1f, 10f)
                        var width = clampedWidth
                        var height = (width * aspect).toInt().coerceAtLeast(1)
                        if (height > 2800) {
                            height = 2800
                            width = (height / aspect).toInt().coerceAtLeast(1)
                        }
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        // Always keep original document appearance on white background
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pageCache.put(cacheKey, bitmap)
                        bitmap
                    }
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { pageCache.evictAll() }
        // Acquire nativeLock off the calling thread if a page render is in progress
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
