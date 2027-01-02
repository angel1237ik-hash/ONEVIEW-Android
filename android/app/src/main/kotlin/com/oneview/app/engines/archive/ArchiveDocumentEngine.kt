package com.oneview.app.engines.archive

import android.content.ContentResolver
import android.net.Uri
import com.oneview.app.core.detection.FilenameHelper
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.ArchiveEntryInfo
import com.oneview.app.core.io.ArchiveLimitException
import com.oneview.app.core.io.ArchiveListing
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.io.UnsafeArchiveException
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.extra.PackageArchives
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.channels.SeekableByteChannel
import java.util.zip.ZipException

sealed interface ArchivePreviewContent {
    data class TextPreview(val entryName: String, val text: String, val isTruncated: Boolean) : ArchivePreviewContent
    data class ImagePreview(val entryName: String, val bytes: ByteArray, val mimeType: String) : ArchivePreviewContent
    data class UnsupportedPreview(val entryName: String, val reason: String) : ArchivePreviewContent
}

enum class ArchiveContainerKind { ZIP, TAR_OR_TGZ, STANDALONE_GZIP, SEVEN_ZIP, RAR, PACKAGE }

/** 7-Zip needs random access; providers that only stream are read into memory instead. */
private fun <T> ContentResolver.withChannel(uri: Uri, block: (SeekableByteChannel) -> T): T? {
    openFileDescriptor(uri, "r")?.use { descriptor ->
        if (descriptor.statSize > 0) return FileInputStream(descriptor.fileDescriptor).channel.use(block)
    }
    val bytes = openInputStream(uri)?.use { SafeZipReader.readBounded(it, 64L * 1024 * 1024) } ?: return null
    return block(SeekableInMemoryByteChannel(bytes))
}

/**
 * Real offline archive inspector & safe in-memory entry previewer for ZIP, CBZ, JAR, TAR, GZ, and TGZ.
 * Enforces Zip-Slip confinement and streaming byte/entry caps. Never extracts archives to disk.
 */
class ArchiveDocumentEngine(
    private val contentResolver: ContentResolver
) : DocumentEngine {

    override val engineId: EngineId = EngineId.ARCHIVE_ENGINE
    override val displayName: String = "Safe Archive Browser"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_2
    override val supportedExtensions: Set<String> = setOf("zip", "cbz", "jar", "tar", "gz", "tgz", "7z", "rar", "bz2", "xz")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.ARCHIVE_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            val ext = metadata.extension.lowercase()
            val isTarGzHint = FilenameHelper.isTarGzName(metadata.displayName)
            val isGz = ext == "gz" || isTarGzHint || metadata.detectedMimeType in setOf("application/gzip", "application/x-gzip")
            val isTar = ext == "tar" || metadata.detectedMimeType == "application/x-tar"

            val type = metadata.detectedMimeType
            val opened = if (type == "application/x-7z-compressed") {
                contentResolver.withChannel(uri, ExtendedArchives::list7z)?.let { it to ArchiveContainerKind.SEVEN_ZIP }
            } else if (type == "application/x-unix-package" || ext == "iso") {
                contentResolver.withChannel(uri, PackageArchives::list)?.let { it to ArchiveContainerKind.PACKAGE }
            } else contentResolver.openInputStream(uri)?.use { stream ->
                when {
                    type == "application/vnd.rar" -> ExtendedArchives.listRar(stream) to ArchiveContainerKind.RAR
                    type in setOf("application/x-bzip2", "application/x-xz", "application/zstd", "application/x-compress", "application/x-lz4", "application/x-lzma") -> {
                        val (found, isTarFile) = ExtendedArchives.listCompressed(stream, metadata.displayName)
                        found to if (isTarFile) ArchiveContainerKind.TAR_OR_TGZ else ArchiveContainerKind.STANDALONE_GZIP
                    }
                    isGz -> {
                        val auto = SafeZipReader.listGzipAuto(stream.buffered(), metadata.displayName)
                        auto to if (auto.formatLabel == "GZIP File") ArchiveContainerKind.STANDALONE_GZIP else ArchiveContainerKind.TAR_OR_TGZ
                    }
                    isTar -> SafeZipReader.listTar(stream.buffered(), gzipCompressed = false) to ArchiveContainerKind.TAR_OR_TGZ
                    else -> SafeZipReader.listZip(
                        input = stream.buffered(),
                        formatLabel = when (ext) {
                            "cbz" -> "CBZ Comic Archive"
                            "jar" -> "JAR Archive"
                            else -> "ZIP Archive"
                        }
                    ) to ArchiveContainerKind.ZIP
                }
            }
            val (listing, kind) = opened ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            LoadResult.Success(
                ArchiveDocumentSession(
                    metadata = metadata,
                    uri = uri,
                    contentResolver = contentResolver,
                    listing = listing,
                    containerKind = kind
                )
            )
        } catch (se: UnsafeArchiveException) {
            LoadResult.Failure(
                DocumentError.CorruptedDocument(
                    userTitle = "Unsafe archive blocked",
                    userMessage = "This archive contains invalid or unsafe file paths and was blocked for safety.",
                    diagnostic = se.message
                ),
                metadata
            )
        } catch (ze: ZipException) {
            val isEncrypted = ze.message?.contains("encrypt", ignoreCase = true) == true
            LoadResult.Failure(
                if (isEncrypted) {
                    DocumentError.PasswordRequired(
                        userTitle = "Password-protected archive",
                        userMessage = "Encrypted archives aren't supported offline yet. Open this archive with a dedicated archive app.",
                        diagnostic = ze.message
                    )
                } else {
                    DocumentError.CorruptedDocument(
                        userMessage = "This archive appears corrupted, truncated, or isn't a valid archive.",
                        diagnostic = ze.message
                    )
                },
                metadata
            )
        } catch (lim: ArchiveLimitException) {
            LoadResult.Failure(
                DocumentError.FileTooLarge(
                    userMessage = "This archive exceeds the safe offline browsing limit.",
                    diagnostic = lim.message
                ),
                metadata
            )
        } catch (oom: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (fnf: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(
                DocumentError.CorruptedDocument(
                    userMessage = "This archive could not be read. It may be corrupted, encrypted, or use an unsupported compression method.",
                    diagnostic = t.message
                ),
                metadata
            )
        }
    }
}

class ArchiveDocumentSession(
    override val metadata: DocumentMetadata,
    private val uri: Uri,
    private val contentResolver: ContentResolver,
    val listing: ArchiveListing,
    val containerKind: ArchiveContainerKind
) : DocumentSession {

    /** True when pictures inside can be read, which comic mode needs. */
    val isZipFamily: Boolean get() = containerKind in setOf(ArchiveContainerKind.ZIP, ArchiveContainerKind.SEVEN_ZIP, ArchiveContainerKind.TAR_OR_TGZ)
    override val engineId: EngineId = EngineId.ARCHIVE_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = true
    override val supportsPassword: Boolean = false

    suspend fun loadEntryPreview(entry: ArchiveEntryInfo): ArchivePreviewContent = withContext(Dispatchers.IO) {
        if (entry.isDirectory) {
            return@withContext ArchivePreviewContent.UnsupportedPreview(entry.name, "This entry is a folder.")
        }
        val mime = SafeZipReader.guessMimeFromPath(entry.name)
        val isImage = mime.startsWith("image/") && mime != "image/svg+xml"
        val isText = mime.startsWith("text/") || mime in setOf("application/json", "application/xml", "application/xhtml+xml", "image/svg+xml")
        if (containerKind != ArchiveContainerKind.STANDALONE_GZIP && !isImage && !isText) {
            return@withContext ArchivePreviewContent.UnsupportedPreview(
                entry.name,
                "Inline preview isn't available for this entry type ($mime)."
            )
        }
        try {
            val maxBytes = if (isImage) 6L * 1024L * 1024L else 512L * 1024L
            val loaded = if (containerKind == ArchiveContainerKind.SEVEN_ZIP) {
                contentResolver.withChannel(uri) { ExtendedArchives.read7z(it, entry.name, maxBytes) }
            } else if (containerKind == ArchiveContainerKind.PACKAGE) {
                contentResolver.withChannel(uri) { PackageArchives.read(it, entry.name, maxBytes) }
            } else contentResolver.openInputStream(uri)?.use { stream ->
                when (containerKind) {
                    ArchiveContainerKind.STANDALONE_GZIP ->
                        SafeZipReader.readBounded(ExtendedArchives.decompress(stream), maxBytes)
                    ArchiveContainerKind.ZIP ->
                        SafeZipReader.readZipEntryBytes(stream.buffered(), entry.name, maxBytes = maxBytes)
                    ArchiveContainerKind.TAR_OR_TGZ -> ExtendedArchives.readTarEntry(stream, entry.name, maxBytes)
                    ArchiveContainerKind.RAR -> ExtendedArchives.readRarEntry(stream, entry.name, maxBytes)
                    ArchiveContainerKind.SEVEN_ZIP, ArchiveContainerKind.PACKAGE -> null
                }
            }
            val bytes = loaded ?: return@withContext ArchivePreviewContent.UnsupportedPreview(
                entry.name,
                if (containerKind == ArchiveContainerKind.RAR) "RAR-compressed files can be listed but not previewed. Use a RAR app to extract this one."
                else "Entry could not be read."
            )

            if (containerKind == ArchiveContainerKind.STANDALONE_GZIP) {
                val sample = bytes.take(512)
                val looksBinary = sample.any { b -> b.toInt() in 0..8 || b.toInt() in 14..31 }
                if (looksBinary && !isImage) {
                    return@withContext ArchivePreviewContent.UnsupportedPreview(
                        entry.name,
                        "This GZIP file contains binary data (${SafeZipReader.formatBytes(bytes.size.toLong())})."
                    )
                }
            }

            if (isImage) {
                ArchivePreviewContent.ImagePreview(entry.name, bytes, mime)
            } else {
                val text = bytes.toString(Charsets.UTF_8)
                ArchivePreviewContent.TextPreview(entry.name, text, isTruncated = bytes.size.toLong() >= maxBytes)
            }
        } catch (lim: ArchiveLimitException) {
            ArchivePreviewContent.UnsupportedPreview(entry.name, "Entry is too large for safe inline preview.")
        } catch (ze: ZipException) {
            val msg = if (ze.message?.contains("encrypt", ignoreCase = true) == true) {
                "This entry is encrypted and cannot be previewed offline."
            } else {
                "Could not decompress entry: ${ze.message ?: "corrupted data"}"
            }
            ArchivePreviewContent.UnsupportedPreview(entry.name, msg)
        } catch (t: Throwable) {
            ArchivePreviewContent.UnsupportedPreview(entry.name, "Could not read entry: ${t.message ?: "unknown error"}")
        }
    }

    override fun close() = Unit
}
