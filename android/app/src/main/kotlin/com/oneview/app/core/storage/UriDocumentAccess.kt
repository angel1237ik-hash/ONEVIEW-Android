package com.oneview.app.core.storage

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import java.io.File

/**
 * Safe URI-based storage helpers using Android Storage Access Framework grants.
 * Never requests MANAGE_EXTERNAL_STORAGE or assumes direct filesystem paths.
 */
object UriDocumentAccess {

    fun takePersistableReadPermissionIfGranted(
        contentResolver: ContentResolver,
        uri: Uri,
        intentFlags: Int
    ): Boolean {
        val flag = intentFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (flag == 0) return false
        return runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)
    }

    fun hasReadAccess(contentResolver: ContentResolver, uri: Uri): Boolean {
        return runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    /**
     * Copies an unseekable content URI stream to an isolated temp cache file
     * only when required by an API such as PdfRenderer. Caller owns cleanup.
     */
    fun copyToTempFile(
        contentResolver: ContentResolver,
        cacheDir: File,
        uri: Uri,
        suffix: String,
        maxBytes: Long = 100L * 1024L * 1024L
    ): File {
        val safeDir = File(cacheDir, "viewer_tmp").apply { mkdirs() }
        val target = File.createTempFile("oneview_", suffix, safeDir)
        var copied = 0L
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copied += read
                        if (copied > maxBytes) {
                            throw IllegalStateException("File exceeds safe temporary cache limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw IllegalStateException("Input stream unavailable")
            return target
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
    }

    fun clearTempFiles(cacheDir: File) {
        runCatching { File(cacheDir, "viewer_tmp").deleteRecursively() }
    }
}
