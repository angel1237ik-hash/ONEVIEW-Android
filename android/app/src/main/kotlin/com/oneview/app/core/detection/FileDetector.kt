package com.oneview.app.core.detection

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import java.io.InputStream

/**
 * Resolves document type from magic bytes, declared MIME type, and file extension
 * using ContentResolver only (no filesystem path assumptions).
 */
class FileDetector(private val contentResolver: ContentResolver) {

    fun inspect(uri: Uri): DocumentMetadata {
        val declaredMime = runCatching { contentResolver.getType(uri) }
            .getOrNull()
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }

        var rawDisplayName: String? = null
        var sizeBytes: Long? = null

        runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx != -1) {
                        rawDisplayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                        val s = cursor.getLong(sizeIdx)
                        if (s >= 0L) sizeBytes = s
                    }
                }
            }
        }

        val displayName = FilenameHelper.sanitizeDisplayName(rawDisplayName, uri.lastPathSegment)
        val extension = FilenameHelper.extractExtension(displayName)
        val header = readHeaderBytes(uri, maxBytes = 512)
        val sniffed = SignatureSniffer.sniff(header)
        val resolvedFormat = SignatureSniffer.resolveFormat(extension, declaredMime, sniffed)
            ?: FormatRegistry.findById("plain_text").takeIf { SignatureSniffer.looksLikeText(header) }

        // If ContentProvider didn't report a size and header stream returned 0 bytes, check access
        if (sizeBytes == null && header.isEmpty()) {
            val readable = runCatching {
                contentResolver.openInputStream(uri)?.use { it.read() }
            }.getOrNull()
            if (readable == -1) {
                sizeBytes = 0L
            }
        }

        return DocumentMetadata(
            uriString = uri.toString(),
            displayName = displayName,
            extension = extension,
            declaredMimeType = declaredMime,
            detectedMimeType = sniffed?.mimeType
                ?: declaredMime
                ?: resolvedFormat?.mimeTypes?.firstOrNull()
                ?: "application/octet-stream",
            signatureLabel = if (sizeBytes == 0L) "Empty (0 bytes)" else sniffed?.label ?: "No binary signature match",
            sizeBytes = sizeBytes,
            lastModifiedMillis = null,
            isReadOnly = true,
            format = resolvedFormat,
            category = resolvedFormat?.category ?: DocumentCategory.OTHER,
            engineId = resolvedFormat?.engineId ?: EngineId.UNSUPPORTED,
            capabilityLevel = resolvedFormat?.capabilityLevel ?: CapabilityLevel.LEVEL_0
        )
    }

    /** Why a book, recording or unknown file cannot be opened, or null when it is not locked. */
    fun protection(uri: Uri, metadata: DocumentMetadata): String? {
        val mayBeLocked = metadata.engineId in setOf(EngineId.MEDIA_ENGINE, EngineId.UNSUPPORTED, EngineId.EBOOK_ENGINE, EngineId.ARCHIVE_ENGINE) || metadata.extension.lowercase() in setOf("acsm", "kfx", "azw8", "azw3")
        return if (mayBeLocked) ProtectedFiles.reason(readHeaderBytes(uri, maxBytes = 512 * 1024), metadata.extension.lowercase()) else null
    }

    /**
     * Loops until [maxBytes] are read or EOF is reached so slow/cloud ContentProviders
     * that return partial first reads do not break magic-byte sniffing.
     */
    private fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { input: InputStream ->
                val buf = ByteArray(maxBytes)
                var offset = 0
                while (offset < maxBytes) {
                    val read = input.read(buf, offset, maxBytes - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset > 0) buf.copyOf(offset) else ByteArray(0)
            } ?: ByteArray(0)
        }.getOrDefault(ByteArray(0))
    }
}
