package com.oneview.app.core.io

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

data class ArchiveEntryInfo(
    val name: String,
    val displayName: String,
    val directory: String,
    val isDirectory: Boolean,
    val compressedSize: Long,
    val uncompressedSize: Long
)

data class ArchiveListing(
    val entries: List<ArchiveEntryInfo>,
    val totalUncompressedBytes: Long,
    val isTruncated: Boolean,
    val formatLabel: String
)

class UnsafeArchiveException(message: String) : SecurityException(message)

class ArchiveLimitException(message: String) : IllegalStateException(message)

/**
 * Pure JVM-testable safe archive reader with strict Zip-Slip path confinement
 * and streaming Zip-Bomb byte/entry caps. Never trusts declared entry sizes.
 */
object SafeZipReader {

    const val DEFAULT_MAX_ENTRIES = 2_000
    const val DEFAULT_MAX_ENTRY_BYTES = 16L * 1024L * 1024L
    const val DEFAULT_MAX_TOTAL_BYTES = 64L * 1024L * 1024L

    /**
     * Validates an archive entry path against directory traversal (Zip-Slip),
     * leading slashes, Windows drive prefixes, backslashes, and NUL bytes.
     */
    fun sanitizeEntryPath(rawName: String): String {
        if (rawName.contains('\u0000')) {
            throw UnsafeArchiveException("Archive entry contains NUL byte")
        }
        val normalized = rawName.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return ""
        if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
            throw UnsafeArchiveException("Archive entry uses absolute drive path: $rawName")
        }
        val segments = normalized.split('/')
        for (seg in segments) {
            if (seg == "..") {
                throw UnsafeArchiveException("Archive entry attempts path traversal: $rawName")
            }
        }
        return segments.filter { it.isNotEmpty() && it != "." }.joinToString("/") +
            if (normalized.endsWith('/')) "/" else ""
    }

    /**
     * Safely resolves a relative href (e.g. from OPF/rels XML) against a base entry directory.
     */
    fun resolveRelativePath(baseEntryPath: String, relativeHref: String): String {
        val cleanHref = relativeHref.substringBefore('#').substringBefore('?').replace('\\', '/')
        if (cleanHref.isBlank()) return ""
        val decoded = runCatching {
            // URLDecoder is for form data and would turn a literal '+' into a space.
            java.net.URLDecoder.decode(cleanHref.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrDefault(cleanHref)

        if (decoded.contains('\u0000') || decoded.contains(':')) {
            throw UnsafeArchiveException("Unsafe relative reference: $relativeHref")
        }

        val combined = if (decoded.startsWith('/')) {
            decoded.trimStart('/')
        } else {
            val baseDir = baseEntryPath.substringBeforeLast('/', missingDelimiterValue = "")
            if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
        }

        val stack = ArrayDeque<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> {
                    if (stack.isEmpty()) {
                        throw UnsafeArchiveException("Relative path escapes archive root: $relativeHref")
                    }
                    stack.removeLast()
                }
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    fun readBounded(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw ArchiveLimitException("Entry exceeds safe size limit ($maxBytes bytes)")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    fun listZip(
        input: InputStream,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        formatLabel: String = "ZIP Archive"
    ): ArchiveListing {
        val buffered = if (input.markSupported()) input else input.buffered()
        buffered.mark(4)
        val sig = ByteArray(4)
        val sigRead = readFully(buffered, sig, 4)
        buffered.reset()
        val isZipSig = sigRead >= 4 &&
            sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte() &&
            ((sig[2] == 0x03.toByte() && sig[3] == 0x04.toByte()) ||
                (sig[2] == 0x05.toByte() && sig[3] == 0x06.toByte()) ||
                (sig[2] == 0x07.toByte() && sig[3] == 0x08.toByte()))
        if (!isZipSig) {
            throw java.util.zip.ZipException("Invalid or corrupted ZIP header")
        }

        val entries = mutableListOf<ArchiveEntryInfo>()
        var totalUncompressed = 0L
        var truncated = false

        ZipInputStream(buffered).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safeName = sanitizeEntryPath(entry.name)
                if (safeName.isEmpty()) {
                    zis.closeEntry()
                    continue
                }
                if (entries.size >= maxEntries) {
                    truncated = true
                    break
                }
                val isDir = entry.isDirectory || safeName.endsWith('/')
                val trimmed = safeName.trimEnd('/')
                val displayName = trimmed.substringAfterLast('/')
                val dir = trimmed.substringBeforeLast('/', missingDelimiterValue = "")
                // Streamed ZIPs store sizes after the data, so they are only known once the entry is read.
                zis.closeEntry()
                val size = entry.size.coerceAtLeast(0L)
                totalUncompressed += size
                entries.add(
                    ArchiveEntryInfo(
                        name = safeName,
                        displayName = displayName,
                        directory = dir,
                        isDirectory = isDir,
                        compressedSize = entry.compressedSize.coerceAtLeast(0L),
                        uncompressedSize = size
                    )
                )
            }
        }

        return ArchiveListing(
            entries = entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })),
            totalUncompressedBytes = totalUncompressed,
            isTruncated = truncated,
            formatLabel = formatLabel
        )
    }

    fun readZipEntryBytes(
        input: InputStream,
        targetPath: String,
        maxBytes: Long = DEFAULT_MAX_ENTRY_BYTES
    ): ByteArray? {
        val safeTarget = sanitizeEntryPath(targetPath)
        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safeName = sanitizeEntryPath(entry.name)
                if (safeName == safeTarget) {
                    if (entry.isDirectory) return null
                    return readBounded(zis, maxBytes)
                }
                zis.closeEntry()
            }
        }
        return null
    }

    /**
     * Reads selected ZIP entries into memory in a single streaming pass (no temp file needed).
     */
    fun readZipEntries(
        file: File,
        filter: (String) -> Boolean,
        maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
        maxEntries: Int = DEFAULT_MAX_ENTRIES
    ): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var count = 0
        file.inputStream().buffered().use { raw ->
            ZipInputStream(raw).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    count++
                    if (count > maxEntries) break
                    val safeName = sanitizeEntryPath(entry.name)
                    if (!entry.isDirectory && safeName.isNotEmpty() && filter(safeName)) {
                        val remaining = (maxTotalBytes - totalBytes).coerceAtLeast(0L)
                        val cap = minOf(maxEntryBytes, remaining)
                        if (cap > 0L) {
                            val bytes = readBounded(zis, cap)
                            totalBytes += bytes.size
                            result[safeName] = bytes
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        return result
    }

    /**
     * Reads selected entries from an InputStream in a single pass.
     *
     * Entries matching [optional] (e.g. pictures) are left out when they exceed
     * [maxOptionalEntryBytes] or would use more than three quarters of the total budget,
     * instead of making the whole document fail to open.
     */
    fun readZipEntriesFromStream(
        input: InputStream,
        filter: (String) -> Boolean,
        maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        optional: (String) -> Boolean = { false },
        maxOptionalEntryBytes: Long = maxEntryBytes
    ): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var count = 0
        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > maxEntries) break
                val safeName = sanitizeEntryPath(entry.name)
                if (!entry.isDirectory && safeName.isNotEmpty() && filter(safeName)) {
                    val isOptional = optional(safeName)
                    val budget = if (isOptional) maxTotalBytes / 4 * 3 else maxTotalBytes
                    val remaining = (budget - totalBytes).coerceAtLeast(0L)
                    val cap = minOf(if (isOptional) maxOptionalEntryBytes else maxEntryBytes, remaining)
                    if (cap > 0L) {
                        val bytes = try {
                            readBounded(zis, cap)
                        } catch (limit: ArchiveLimitException) {
                            if (!isOptional) throw limit
                            null
                        }
                        if (bytes != null) {
                            totalBytes += bytes.size
                            result[safeName] = bytes
                        }
                    }
                }
                zis.closeEntry()
            }
        }
        return result
    }

    /**
     * Pure-Kotlin POSIX/USTAR TAR archive listing (supports both .tar and .tar.gz/.tgz).
     */
    fun listTar(
        input: InputStream,
        gzipCompressed: Boolean,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalSkippedBytes: Long = DEFAULT_MAX_TOTAL_BYTES * 4
    ): ArchiveListing {
        val stream = if (gzipCompressed) GZIPInputStream(input) else input
        val entries = mutableListOf<ArchiveEntryInfo>()
        var totalSize = 0L
        var totalSkipped = 0L
        var truncated = false
        val header = ByteArray(512)

        stream.use { s ->
            while (true) {
                val read = readFully(s, header, 512)
                if (read < 512) break
                if (header.all { it == 0.toByte() }) break

                val rawName = extractNullTerminatedAscii(header, 0, 100)
                val prefix = extractNullTerminatedAscii(header, 345, 155)
                val fullName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                val sizeStr = extractNullTerminatedAscii(header, 124, 12).trim()
                val size = sizeStr.toLongOrNull(radix = 8)?.coerceAtLeast(0L) ?: 0L
                val typeFlag = header[156].toInt().toChar()

                val isLongMeta = typeFlag == 'x' || typeFlag == 'g' || typeFlag == 'L' || typeFlag == 'K'
                if (!isLongMeta && fullName.isNotBlank()) {
                    val safeName = runCatching { sanitizeEntryPath(fullName) }.getOrNull()
                    if (!safeName.isNullOrEmpty()) {
                        if (entries.size >= maxEntries) {
                            truncated = true
                            break
                        }
                        val isDir = typeFlag == '5' || safeName.endsWith('/')
                        val trimmed = safeName.trimEnd('/')
                        totalSize += size
                        entries.add(
                            ArchiveEntryInfo(
                                name = safeName,
                                displayName = trimmed.substringAfterLast('/'),
                                directory = trimmed.substringBeforeLast('/', missingDelimiterValue = ""),
                                isDirectory = isDir,
                                compressedSize = 0L,
                                uncompressedSize = size
                            )
                        )
                    }
                }

                // Skip payload padded to 512-byte boundary with cumulative DoS protection
                val paddedSize = ((size + 511L) / 512L) * 512L
                val remainingSkipBudget = (maxTotalSkippedBytes - totalSkipped).coerceAtLeast(0L)
                if (!skipExactBounded(s, paddedSize, remainingSkipBudget)) {
                    truncated = true
                    break
                }
                totalSkipped += paddedSize
            }
        }

        return ArchiveListing(
            entries = entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })),
            totalUncompressedBytes = totalSize,
            isTruncated = truncated,
            formatLabel = if (gzipCompressed) "GZIP TAR Archive" else "TAR Archive"
        )
    }

    /**
     * Inspects a GZIP stream and automatically distinguishes between a compressed
     * TAR archive (.tar.gz / .tgz) and a standalone compressed file (e.g. notes.txt.gz).
     */
    fun listGzipAuto(
        input: InputStream,
        displayName: String,
        maxEntries: Int = DEFAULT_MAX_ENTRIES
    ): ArchiveListing {
        val gzipStream = GZIPInputStream(input).buffered()
        gzipStream.use { gs ->
            gs.mark(512)
            val header = ByteArray(512)
            val read = readFully(gs, header, 512)
            val looksLikeTar = read == 512 && isProbableTarHeader(header)
            gs.reset()
            if (looksLikeTar) {
                return listTar(gs, gzipCompressed = false, maxEntries = maxEntries)
                    .copy(formatLabel = "GZIP TAR Archive")
            }
            val innerName = displayName
                .trim()
                .removeSuffix(".gz")
                .removeSuffix(".GZ")
                .ifBlank { "decompressed.bin" }
            val safeInner = runCatching { sanitizeEntryPath(innerName) }.getOrDefault("decompressed.bin")
            return ArchiveListing(
                entries = listOf(
                    ArchiveEntryInfo(
                        name = safeInner,
                        displayName = safeInner.substringAfterLast('/'),
                        directory = "",
                        isDirectory = false,
                        compressedSize = 0L,
                        uncompressedSize = 0L
                    )
                ),
                totalUncompressedBytes = 0L,
                isTruncated = false,
                formatLabel = "GZIP File"
            )
        }
    }

    fun readGzipPreviewBytes(input: InputStream, maxBytes: Long = 512L * 1024L): ByteArray {
        GZIPInputStream(input).use { gs ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0L
            while (total < maxBytes) {
                val toRead = minOf(buf.size.toLong(), maxBytes - total).toInt()
                val n = gs.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
            return out.toByteArray()
        }
    }

    private fun isProbableTarHeader(header: ByteArray): Boolean {
        if (header.size < 512) return false
        val magic = String(header, 257, 5, Charsets.US_ASCII)
        if (magic == "ustar") return true
        val name = extractNullTerminatedAscii(header, 0, 100)
        val sizeStr = extractNullTerminatedAscii(header, 124, 12).trim()
        val chksumStr = extractNullTerminatedAscii(header, 148, 8).trim()
        val parsedSize = sizeStr.toLongOrNull(8)
        val parsedChk = chksumStr.toLongOrNull(8)
        if (name.isEmpty() || parsedSize == null || parsedChk == null) return false
        var sum = 0L
        for (i in 0 until 512) {
            sum += if (i in 148..155) 32L else (header[i].toInt() and 0xFF).toLong()
        }
        return sum == parsedChk
    }

    private fun readFully(input: InputStream, buf: ByteArray, length: Int): Int {
        var offset = 0
        while (offset < length) {
            val n = input.read(buf, offset, length - offset)
            if (n <= 0) break
            offset += n
        }
        return offset
    }

    private fun skipExactBounded(input: InputStream, bytes: Long, maxSkip: Long): Boolean {
        if (bytes > maxSkip) return false
        var remaining = bytes
        val scratch = ByteArray(4096)
        while (remaining > 0) {
            val toRead = minOf(remaining, scratch.size.toLong()).toInt()
            val n = input.read(scratch, 0, toRead)
            if (n <= 0) break
            remaining -= n
        }
        return remaining == 0L
    }

    private fun extractNullTerminatedAscii(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val max = minOf(offset + len, buf.size)
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun isImagePath(path: String): Boolean = guessMimeFromPath(path).startsWith("image/")

    fun guessMimeFromPath(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            "html", "htm" -> "text/html"
            "xhtml" -> "application/xhtml+xml"
            "css" -> "text/css"
            "xml" -> "application/xml"
            "json" -> "application/json"
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "txt", "log" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
