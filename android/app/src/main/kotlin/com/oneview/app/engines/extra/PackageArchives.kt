package com.oneview.app.engines.extra

import com.oneview.app.core.io.ArchiveEntryInfo
import com.oneview.app.core.io.ArchiveListing
import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.archive.ExtendedArchives
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.ar.ArArchiveInputStream
import org.apache.commons.compress.archivers.arj.ArjArchiveInputStream
import org.apache.commons.compress.archivers.cpio.CpioArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** Disc images, installers and Unix packages: ISO, CAB, DEB, RPM, CPIO, ARJ, XAR/PKG and AR. */
object PackageArchives {

    private const val MAX_ENTRIES = 2_000
    private const val MAX_BYTES = 64L * 1024 * 1024

    /** Receives name, folder flag, size and a way to read the data; returns false to stop. */
    private fun interface Visitor { fun visit(name: String, isDirectory: Boolean, size: Long, open: () -> InputStream): Boolean }

    fun list(channel: SeekableByteChannel): ArchiveListing {
        val entries = ArrayList<ArchiveEntryInfo>()
        var truncated = false
        val label = walk(channel) { name, isDirectory, size, _ ->
            val safe = runCatching { SafeZipReader.sanitizeEntryPath(name.removePrefix("./")) }.getOrNull()?.trimEnd('/')
            if (entries.size >= MAX_ENTRIES) { truncated = true; false } else {
                if (!safe.isNullOrEmpty()) entries.add(ArchiveEntryInfo(safe, safe.substringAfterLast('/'), safe.substringBeforeLast('/', ""), isDirectory, 0, size.coerceAtLeast(0)))
                true
            }
        }
        return ArchiveListing(entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })), entries.sumOf { it.uncompressedSize }, truncated, label)
    }

    fun read(channel: SeekableByteChannel, target: String, maxBytes: Long): ByteArray? {
        var found: ByteArray? = null
        walk(channel) { name, isDirectory, _, open ->
            if (!isDirectory && runCatching { SafeZipReader.sanitizeEntryPath(name.removePrefix("./")) }.getOrNull() == target) { found = SafeZipReader.readBounded(open(), maxBytes); false } else true
        }
        return found
    }

    private class ChannelStream(private val channel: SeekableByteChannel) : InputStream() {
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else channel.read(ByteBuffer.wrap(b, off, len))
    }

    private fun SeekableByteChannel.bytes(at: Long, count: Int): ByteArray {
        position(at)
        val buffer = ByteBuffer.allocate(count)
        while (buffer.hasRemaining() && read(buffer) > 0) Unit
        return buffer.array().copyOf(buffer.position())
    }

    private fun walk(channel: SeekableByteChannel, visitor: Visitor): String {
        val head = channel.bytes(0, 16)
        val isDisc = channel.size() > 34_816 && channel.bytes(32_769, 5).ascii(0, 5) == "CD001"
        channel.position(0)
        val stream = ChannelStream(channel).buffered()
        return when {
            isDisc -> { iso(channel, visitor); "ISO Disc Image" }
            head.ascii(0, 7) == "!<arch>" -> { nested(ArArchiveInputStream(stream), visitor); if (head.size > 8) "Package (AR/DEB)" else "AR Archive" }
            head.ascii(0, 5) in setOf("07070") || head.u16(0) == 0x71C7 || head.u16(0) == 0xC771 -> { entries(CpioArchiveInputStream(stream), "", visitor); "CPIO Archive" }
            head.u16(0) == 0xEA60 -> { entries(ArjArchiveInputStream(stream), "", visitor); "ARJ Archive" }
            head.be32(0) == 0xEDABEEDB.toInt() -> { rpm(stream, visitor); "RPM Package" }
            head.ascii(0, 4) == "MSCF" -> { cab(SafeZipReader.readBounded(stream, MAX_BYTES), visitor); "Cabinet Archive" }
            head.ascii(0, 4) == "xar!" -> { xar(SafeZipReader.readBounded(stream, MAX_BYTES), visitor); "XAR Package" }
            else -> throw java.util.zip.ZipException("Unknown archive type")
        }
    }

    private fun <E : ArchiveEntry> entries(archive: ArchiveInputStream<E>, prefix: String, visitor: Visitor): Boolean {
        while (true) {
            val e = archive.nextEntry ?: return true
            if (!visitor.visit(prefix + e.name, e.isDirectory, e.size) { archive }) return false
        }
    }

    /** Debian packages hold TAR files, whose contents are what people want to see. */
    private fun nested(archive: ArArchiveInputStream, visitor: Visitor) {
        while (true) {
            val e = archive.nextEntry ?: return
            val tar = Regex("^(control|data)\\.tar").find(e.name)
            val goOn = if (tar != null) entries(TarArchiveInputStream(ExtendedArchives.decompress(archive)), tar.groupValues[1] + "/", Visitor { n, d, s, o -> visitor.visit(n.replace("/./", "/"), d, s, o) })
            else visitor.visit(e.name, false, e.size) { archive }
            if (!goOn) return
        }
    }

    private fun rpm(stream: InputStream, visitor: Visitor) {
        fun take(n: Int): ByteArray { val out = ByteArray(n); var o = 0; while (o < n) { val r = stream.read(out, o, n - o); require(r > 0) { "Damaged RPM" }; o += r }; return out }
        take(96)
        for (signature in listOf(true, false)) {
            val h = take(16)
            require(h.be32(0) == 0x8EADE801.toInt()) { "Damaged RPM" }
            val size = h.be32(8).toLong() * 16 + h.be32(12)
            require(size in 0..MAX_BYTES) { "Damaged RPM" }
            take((if (signature) (size + 7) / 8 * 8 else size).toInt())
        }
        entries(CpioArchiveInputStream(ExtendedArchives.decompress(stream)), "", visitor)
    }

    private fun iso(channel: SeekableByteChannel, visitor: Visitor) {
        var root = channel.bytes(32_768 + 156, 34)
        var joliet = false
        for (sector in 17..32) {
            val d = channel.bytes(sector * 2048L, 190)
            if (d.ascii(1, 5) != "CD001" || d.u8(0) == 255) break
            if (d.u8(0) == 2 && d.ascii(88, 2) == "%/") { root = d.copyOfRange(156, 190); joliet = true }
        }
        val seen = HashSet<Int>()
        fun folder(extent: Int, size: Int, path: String): Boolean {
            if (!seen.add(extent) || size < 0 || size > 16 * 1024 * 1024) return true
            val data = channel.bytes(extent * 2048L, size)
            val folders = ArrayList<Triple<Int, Int, String>>()
            var at = 0
            while (at < data.size) {
                val length = data.u8(at)
                if (length == 0) { at = (at / 2048 + 1) * 2048; continue }
                val n = data.u8(at + 32)
                if (n > 1 || data.u8(at + 33) > 1) {
                    val raw = if (joliet) String(data, at + 33, minOf(n, data.size - at - 33), Charsets.UTF_16BE) else data.ascii(at + 33, n)
                    val name = path + raw.substringBefore(';').trimEnd('.')
                    val from = data.i32(at + 2)
                    val bytes = data.i32(at + 10)
                    val isFolder = data.u8(at + 25) and 2 != 0
                    if (!visitor.visit(name, isFolder, bytes.toLong() and 0xFFFFFFFFL) { channel.position(from * 2048L); object : InputStream() {
                            private val inner = ChannelStream(channel)
                            private var left = bytes.toLong() and 0xFFFFFFFFL
                            override fun read(): Int = if (left <= 0) -1 else inner.read().also { left-- }
                            override fun read(b: ByteArray, off: Int, len: Int): Int { if (left <= 0) return -1; return inner.read(b, off, minOf(len.toLong(), left).toInt()).also { if (it > 0) left -= it } }
                        } }) return false
                    if (isFolder) folders.add(Triple(from, bytes, "$name/"))
                }
                at += length
            }
            return folders.all { folder(it.first, it.second, it.third) }
        }
        folder(root.i32(2), root.i32(10), "")
    }

    private fun cab(b: ByteArray, visitor: Visitor) {
        val flags = b.u16(30)
        var at = 36
        var folderReserve = 0
        var dataReserve = 0
        if (flags and 4 != 0) { folderReserve = b.u8(38); dataReserve = b.u8(39); at = 40 + b.u16(36) }
        fun skipText() { while (at < b.size && b.u8(at) != 0) at++; at++ }
        if (flags and 1 != 0) repeat(2) { skipText() }
        if (flags and 2 != 0) repeat(2) { skipText() }
        val folders = List(b.u16(26)) { i -> at + i * (8 + folderReserve) }
        val unpacked = HashMap<Int, ByteArray>()
        fun folder(i: Int): ByteArray = unpacked.getOrPut(i) {
            val f = folders[i]
            val kind = b.u16(f + 6) and 15
            if (kind > 1) throw java.util.zip.ZipException("This cabinet uses a compression ONEVIEW cannot read")
            val out = ByteArrayOutputStream()
            var p = b.i32(f)
            var previous = ByteArray(0)
            repeat(b.u16(f + 4)) {
                val packed = b.u16(p + 4)
                val from = p + 8 + dataReserve
                require(from + packed <= b.size && out.size() < MAX_BYTES) { "Damaged cabinet" }
                if (kind == 0) out.write(b, from, packed) else {
                    val inflater = Inflater(true)
                    try {
                        if (previous.isNotEmpty()) inflater.setDictionary(previous)
                        inflater.setInput(b, from + 2, packed - 2)
                        val block = ByteArray(b.u16(p + 6))
                        var n = 0
                        while (n < block.size) { val r = inflater.inflate(block, n, block.size - n); if (r <= 0) break; n += r }
                        out.write(block)
                        previous = block
                    } finally { inflater.end() }
                }
                p = from + packed
            }
            out.toByteArray()
        }
        at = b.i32(16)
        repeat(b.u16(28)) {
            val size = b.i32(at); val offset = b.i32(at + 4); val index = b.u16(at + 8); val utf8 = b.u16(at + 14) and 0x80 != 0
            at += 16
            val from = at
            skipText()
            val name = String(b, from, (at - 1 - from).coerceAtLeast(0), if (utf8) Charsets.UTF_8 else Charsets.ISO_8859_1).replace('\\', '/')
            if (!visitor.visit(name, false, size.toLong()) { folder(index).let { d -> ByteArrayInputStream(d, offset.coerceIn(0, d.size), size) } }) return
        }
    }

    private fun xar(b: ByteArray, visitor: Visitor) {
        val header = b.be16(4)
        val packed = b.be32(12)
        val heap = header + packed
        require(packed > 0 && heap in 1..b.size) { "Damaged XAR" }
        val toc = SafeZipReader.readBounded(InflaterInputStream(ByteArrayInputStream(b, header, packed)), MAX_BYTES)
        fun files(parent: org.w3c.dom.Element, path: String): Boolean = parent.childElements("file").all { f ->
            val name = path + f.firstChildLocal("name")?.textContent.orEmpty()
            val data = f.firstChildLocal("data")
            fun number(n: String) = data?.firstChildLocal(n)?.textContent?.trim()?.toLongOrNull() ?: 0L
            val isFolder = f.firstChildLocal("type")?.textContent == "directory"
            visitor.visit(name, isFolder, number("size")) {
                val raw = ByteArrayInputStream(b, (heap + number("offset")).coerceIn(0, b.size.toLong()).toInt(), number("length").coerceIn(0, b.size.toLong()).toInt())
                if (data?.firstChildLocal("encoding")?.getAttribute("style").orEmpty().contains("gzip")) InflaterInputStream(raw) else ExtendedArchives.decompress(raw)
            } && files(f, "$name/")
        }
        SafeXmlParser.parse(toc).documentElement.firstChildLocal("toc")?.let { files(it, "") }
    }
}
