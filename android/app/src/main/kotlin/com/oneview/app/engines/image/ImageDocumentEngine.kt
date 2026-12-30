package com.oneview.app.engines.image

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

class ImageDocumentEngine(
    private val contentResolver: ContentResolver
) : DocumentEngine {

    override val engineId: EngineId = EngineId.IMAGE_ENGINE
    override val displayName: String = "Local Image Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions: Set<String> = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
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
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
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
    val heightPx: Int
) : DocumentSession {
    override val engineId: EngineId = EngineId.IMAGE_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = false
    override val supportsPassword: Boolean = false
    override fun close() = Unit
}
