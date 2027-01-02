package com.oneview.app.engines.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.extra.RasterDecoders
import com.oneview.app.engines.legacy.TiffDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

private const val MAX_TIFF_BYTES = 64L * 1024 * 1024

class ImageDocumentEngine(
    private val contentResolver: ContentResolver,
    private val cacheDir: java.io.File
) : DocumentEngine {

    override val engineId: EngineId = EngineId.IMAGE_ENGINE
    override val displayName: String = "Local Image Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions: Set<String> = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif", "ico", "tif", "tiff")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.IMAGE_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                // With inJustDecodeBounds the decoder always returns null; the size is in opts.
                BitmapFactory.decodeStream(stream, null, opts)
                Unit
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                val bytes = contentResolver.openInputStream(uri)?.use { SafeZipReader.readBounded(it, MAX_TIFF_BYTES) }
                if (bytes != null && TiffDecoder.isTiff(bytes)) {
                    val tiff = TiffDecoder.decode(bytes)
                    val bitmap = Bitmap.createBitmap(tiff.argb, tiff.width, tiff.height, Bitmap.Config.ARGB_8888)
                    return@withContext LoadResult.Success(ImageDocumentSession(metadata, uri, tiff.width, tiff.height, bitmap))
                }
                bytes?.let { PlatformPictures.decode(it, cacheDir) }?.let { bitmap ->
                    return@withContext LoadResult.Success(ImageDocumentSession(metadata, uri, bitmap.width, bitmap.height, bitmap))
                }
                bytes?.let { RasterDecoders.decode(it, metadata.extension.lowercase()) }?.let { raster ->
                    val bitmap = Bitmap.createBitmap(raster.argb, raster.width, raster.height, Bitmap.Config.ARGB_8888)
                    return@withContext LoadResult.Success(ImageDocumentSession(metadata, uri, raster.width, raster.height, bitmap))
                }
                return@withContext LoadResult.Failure(DocumentError.CorruptedDocument(), metadata)
            }

            LoadResult.Success(
                ImageDocumentSession(
                    metadata = metadata,
                    uri = uri,
                    widthPx = opts.outWidth,
                    heightPx = opts.outHeight
                )
            )
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (fnf: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (oom: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = t.message), metadata)
        }
    }
}

class ImageDocumentSession(
    override val metadata: DocumentMetadata,
    val uri: Uri,
    val widthPx: Int,
    val heightPx: Int,
    /** Set when Android itself cannot decode the file, such as TIFF or PSD. */
    val decoded: Bitmap? = null
) : DocumentSession {
    override val engineId: EngineId = EngineId.IMAGE_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = false
    override val supportsPassword: Boolean = false
    override fun close() = Unit
}
