package com.oneview.app.engines.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.features.viewer.viewers.decodeSampledBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/** Music and video through Android's own decoders, or VLC's where Android has none. No network access. */
class MediaDocumentEngine(private val context: Context) : DocumentEngine {
    override val engineId = EngineId.MEDIA_ENGINE
    override val displayName = "Music & Video Player"
    override val capabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "mid", "mp4", "m4v", "mkv", "webm", "3gp", "mov", "ts")
    override val isEditable = false

    override fun canHandle(metadata: DocumentMetadata) = metadata.engineId == EngineId.MEDIA_ENGINE

    override suspend fun open(uri: Uri, metadata: DocumentMetadata, password: String?): LoadResult<DocumentSession> =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.close()
                    ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)
            } catch (e: SecurityException) {
                return@withContext LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = e.message), metadata)
            } catch (e: FileNotFoundException) {
                return@withContext LoadResult.Failure(DocumentError.FileNotFound(diagnostic = e.message), metadata)
            }
            // Tags are optional; whether the file really plays is decided by the player itself.
            val retriever = MediaMetadataRetriever()
            val session = try {
                retriever.setDataSource(context, uri)
                fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
                MediaDocumentSession(
                    metadata = metadata,
                    uri = uri,
                    isVideo = tag(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes",
                    title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    cover = retriever.embeddedPicture?.let { decodeSampledBitmap(it, 800) }
                )
            } catch (e: Exception) {
                MediaDocumentSession(metadata, uri, isVideo = metadata.category == DocumentCategory.VIDEO)
            } finally {
                runCatching { retriever.release() }
            }
            LoadResult.Success(session)
        }
}

class MediaDocumentSession(
    override val metadata: DocumentMetadata,
    val uri: Uri,
    val isVideo: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val cover: Bitmap? = null
) : DocumentSession {
    override val engineId = EngineId.MEDIA_ENGINE
    override val pageCount = 1
    override val supportsSearch = false
    override val supportsPassword = false
    override fun close() = Unit
}
