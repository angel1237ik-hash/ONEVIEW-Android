package com.oneview.app.engines.archive

import com.oneview.app.core.io.ArchiveEntryInfo
import com.oneview.app.core.io.ArchiveLimitException
import com.oneview.app.core.io.ArchiveListing
import com.oneview.app.core.io.SafeZipReader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.lzma.LZMACompressorInputStream
import org.apache.commons.compress.compressors.z.ZCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException

/** 7-Zip, RAR, BZIP2 and XZ support, plus reading single files out of TAR archives. */
object ExtendedArchives {

    private const val MAX_ENTRIES = 2_000
    private const val MAX_DECODER_KIB = 96 * 1024

    private fun entry(rawName: String, isDirectory: Boolean, packed: Long, size: Long): ArchiveEntryInfo? {
        val safe = runCatching { SafeZipReader.sanitizeEntryPath(rawName) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val trimmed = safe.trimEnd('/')
        return ArchiveEntryInfo(safe, trimmed.substringAfterLast('/'), trimmed.substringBeforeLast('/', ""), isDirectory, packed, size.coerceAtLeast(0))
    }

    private fun listing(entries: List<ArchiveEntryInfo>, truncated: Boolean, label: String) = ArchiveListing(
        entries = entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })),
        totalUncompressedBytes = entries.sumOf { it.uncompressedSize },
        isTruncated = truncated,
        formatLabel = label
    )

    private fun open7z(channel: SeekableByteChannel): SevenZFile =
        SevenZFile.builder().setSeekableByteChannel(channel).setMaxMemoryLimitKiB(MAX_DECODER_KIB).get()

    fun list7z(channel: SeekableByteChannel): ArchiveListing = open7z(channel).use { file ->
        val all = file.entries.toList()
        listing(all.take(MAX_ENTRIES).mapNotNull { entry(it.name.orEmpty(), it.isDirectory, 0, it.size) }, all.size > MAX_ENTRIES, "7-Zip Archive")
    }

    fun read7z(channel: SeekableByteChannel, name: String, maxBytes: Long): ByteArray? = open7z(channel).use { file ->
        val match = file.entries.firstOrNull { !it.isDirectory && runCatching { SafeZipReader.sanitizeEntryPath(it.name.orEmpty()) }.getOrNull() == name }
            ?: return null
        if (match.size > maxBytes) throw ArchiveLimitException("Entry exceeds preview limit")
        file.getInputStream(match).use { SafeZipReader.readBounded(it, maxBytes) }
    }

    /** Undoes GZIP, BZIP2, XZ, LZMA, LZ4, Zstandard or Unix compress based on the first bytes; other data is returned unchanged. */
    fun decompress(input: InputStream): InputStream {
        val stream = BufferedInputStream(input)
        stream.mark(8)
        val head = ByteArray(6)
        var read = 0
        while (read < 6) { val n = stream.read(head, read, 6 - read); if (n <= 0) break; read += n }
        stream.reset()
        return when {
            head[0] == 0x1F.toByte() && head[1] == 0x8B.toByte() -> GZIPInputStream(stream)
            head[0] == 'B'.code.toByte() && head[1] == 'Z'.code.toByte() && head[2] == 'h'.code.toByte() -> BZip2CompressorInputStream(stream, true)
            head[0] == 0x28.toByte() && head[1] == 0xB5.toByte() -> ZstdCompressorInputStream(stream)
            head[0] == 0x1F.toByte() && head[1] == 0x9D.toByte() -> ZCompressorInputStream(stream, MAX_DECODER_KIB)
            head[0] == 0x04.toByte() && head[1] == 0x22.toByte() -> FramedLZ4CompressorInputStream(stream, true)
            head[0] == 0x5D.toByte() && head[1] == 0.toByte() -> LZMACompressorInputStream(stream, MAX_DECODER_KIB)
            head[0] == 0xFD.toByte() && head[1] == '7'.code.toByte() ->
                XZCompressorInputStream.builder().setInputStream(stream).setDecompressConcatenated(true).setMemoryLimitKiB(MAX_DECODER_KIB).get()
            else -> stream
        }
    }

    /** Lists a BZIP2/XZ file: its TAR contents, or the single file it holds. Second value: is TAR. */
    fun listCompressed(input: InputStream, displayName: String): Pair<ArchiveListing, Boolean> {
        val stream = BufferedInputStream(decompress(input), 1024)
        stream.mark(512)
        val head = ByteArray(512)
        var read = 0
        while (read < 512) { val n = stream.read(head, read, 512 - read); if (n <= 0) break; read += n }
        stream.reset()
        if (String(head, 257, 5, Charsets.ISO_8859_1) == "ustar") {
            return SafeZipReader.listTar(stream, gzipCompressed = false).copy(formatLabel = "Compressed TAR Archive") to true
        }
        val name = displayName.substringBeforeLast('.').ifBlank { "content" }
        val bytes = SafeZipReader.readBounded(stream, 64L * 1024 * 1024)
        return listing(listOfNotNull(entry(name, false, 0, bytes.size.toLong())), false, "Compressed File") to false
    }

    fun readTarEntry(input: InputStream, name: String, maxBytes: Long): ByteArray? {
        TarArchiveInputStream(decompress(input)).use { tar ->
            var count = 0
            while (count++ < MAX_ENTRIES * 2) {
                val next = tar.nextEntry ?: return null
                if (next.isFile && runCatching { SafeZipReader.sanitizeEntryPath(next.name) }.getOrNull() == name) {
                    return SafeZipReader.readBounded(tar, maxBytes)
                }
            }
        }
        return null
    }

    /** One RAR entry; [onEntry] returns true to receive its bytes when it is stored uncompressed. */
    private class RarEntry(val info: ArchiveEntryInfo, val stored: Boolean, val encrypted: Boolean)

    fun listRar(input: InputStream): ArchiveListing {
        val entries = ArrayList<ArchiveEntryInfo>()
        var truncated = false
        scanRar(input) { found, _ ->
            if (entries.size >= MAX_ENTRIES) { truncated = true; false } else { entries.add(found.info); true }
        }
        return listing(entries, truncated, "RAR Archive")
    }

    /** RAR compression has no free decoder, but files stored without compression can still be shown. */
    fun readRarEntry(input: InputStream, name: String, maxBytes: Long): ByteArray? {
        var result: ByteArray? = null
        scanRar(input) { found, data ->
            if (found.info.name != name) true else {
                if (found.stored && !found.encrypted) result = SafeZipReader.readBounded(data, maxBytes)
                false
            }
        }
        return result
    }

    private class Limited(private val source: InputStream, var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else source.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        fun drain() {
            val buffer = ByteArray(16 * 1024)
            while (left > 0 && read(buffer, 0, buffer.size) > 0) Unit
        }
    }

    private fun scanRar(input: InputStream, onEntry: (RarEntry, InputStream) -> Boolean) {
        val stream = BufferedInputStream(input)
        fun bytes(count: Int): ByteArray? {
            val out = ByteArray(count)
            var at = 0
            while (at < count) { val n = stream.read(out, at, count - at); if (n <= 0) return null; at += n }
            return out
        }
        val magic = bytes(7) ?: throw ZipException("RAR file is too short")
        if (String(magic, 0, 4, Charsets.ISO_8859_1) != "Rar!") throw ZipException("Not a RAR archive")
        val version5 = magic[6].toInt() == 1
        if (version5) bytes(1)

        while (true) {
            val packed: Long
            val found: RarEntry?
            if (version5) {
                bytes(4) ?: return
                val size = vint { stream.read() } ?: return
                if (size !in 1..2_097_152) throw ZipException("Damaged RAR header")
                val head = ByteArrayInputStream(bytes(size.toInt()) ?: return)
                fun next() = vint { head.read() } ?: 0L
                val type = next()
                val flags = next()
                if (flags and 1L != 0L) next()
                packed = if (flags and 2L != 0L) next() else 0L
                if (type == 4L) throw ZipException("encrypted RAR archive")
                if (type == 5L) return
                found = if (type != 2L) null else {
                    val fileFlags = next()
                    val unpacked = next()
                    next()
                    if (fileFlags and 2L != 0L) repeat(4) { head.read() }
                    if (fileFlags and 4L != 0L) repeat(4) { head.read() }
                    val method = (next() shr 7) and 7
                    next()
                    val name = ByteArray(next().coerceIn(0, 65_535).toInt()).also { head.read(it) }
                    entry(String(name, Charsets.UTF_8), fileFlags and 1L != 0L, packed, unpacked)?.let { RarEntry(it, method == 0L, encrypted = false) }
                }
            } else {
                val base = bytes(7) ?: return
                fun u(b: ByteArray, at: Int, n: Int) = (0 until n).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xFF) shl (8 * i)) }
                val type = base[2].toInt() and 0xFF
                val flags = u(base, 3, 2).toInt()
                val rest = bytes((u(base, 5, 2).toInt() - 7).coerceAtLeast(0)) ?: return
                if (type == 0x73 && flags and 0x80 != 0) throw ZipException("encrypted RAR archive")
                if (type == 0x7B) return
                val isFile = type == 0x74 && rest.size >= 25
                val high = isFile && flags and 0x100 != 0 && rest.size >= 33
                packed = when {
                    flags and 0x8000 == 0 || rest.size < 4 -> 0L
                    high -> u(rest, 0, 4) or (u(rest, 25, 4) shl 32)
                    else -> u(rest, 0, 4)
                }
                found = if (!isFile) null else {
                    val nameAt = if (high) 33 else 25
                    val length = u(rest, 19, 2).toInt().coerceIn(0, rest.size - nameAt)
                    val raw = rest.copyOfRange(nameAt, nameAt + length)
                    val zero = raw.indexOf(0)
                    val name = String(if (zero >= 0) raw.copyOf(zero) else raw, Charsets.UTF_8).replace('\\', '/')
                    val unpacked = u(rest, 4, 4) or (if (high) u(rest, 29, 4) shl 32 else 0L)
                    entry(name, flags and 0xE0 == 0xE0, packed, unpacked)?.let { RarEntry(it, rest[18].toInt() == 0x30, flags and 4 != 0) }
                }
            }
            if (packed < 0) throw ZipException("Damaged RAR header")
            val data = Limited(stream, packed)
            if (found != null && !onEntry(found, data)) return
            data.drain()
        }
    }

    private inline fun vint(next: () -> Int): Long? {
        var value = 0L
        for (shift in 0..56 step 7) {
            val b = next()
            if (b < 0) return null
            value = value or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
        }
        return value
    }
}
