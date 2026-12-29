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
        val declaredMime = runCatching { contentResolver.getType(uri) }.getOrNull()
        var displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Document"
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
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val extension = displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        val header = readHeaderBytes(uri, maxBytes = 256)
        val sniffed = SignatureSniffer.sniff(header)
        val resolvedFormat = SignatureSniffer.resolveFormat(extension, declaredMime, sniffed)

        return DocumentMetadata(
            uriString = uri.toString(),
            displayName = displayName,
            extension = extension,
            declaredMimeType = declaredMime,
            detectedMimeType = sniffed?.mimeType
                ?: declaredMime
                ?: resolvedFormat?.mimeTypes?.firstOrNull()
                ?: "application/octet-stream",
            signatureLabel = sniffed?.label ?: "No binary signature match",
            sizeBytes = sizeBytes,
            lastModifiedMillis = null,
            isReadOnly = true,
            format = resolvedFormat,
            category = resolvedFormat?.category ?: DocumentCategory.OTHER,
            engineId = resolvedFormat?.engineId ?: EngineId.UNSUPPORTED,
            capabilityLevel = resolvedFormat?.capabilityLevel ?: CapabilityLevel.LEVEL_0
        )
    }

    private fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { input: InputStream ->
                val buf = ByteArray(maxBytes)
                val read = input.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            } ?: ByteArray(0)
        }.getOrDefault(ByteArray(0))
    }
}
