package com.oneview.app.engines.legacy

/** Bounds-checked little-endian reads; anything outside the data reads as zero. */
internal fun ByteArray.u8(at: Int): Int = if (at in indices) this[at].toInt() and 0xFF else 0
internal fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
internal fun ByteArray.i32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)
internal fun ByteArray.f64(at: Int): Double =
    Double.fromBits((i32(at).toLong() and 0xFFFFFFFFL) or (i32(at + 4).toLong() shl 32))

internal fun ByteArray.slice(from: Int, length: Int): ByteArray {
    val start = from.coerceIn(0, size)
    return copyOfRange(start, (start.toLong() + length.coerceAtLeast(0)).coerceAtMost(size.toLong()).toInt())
}

internal fun ByteArray.utf16(at: Int, chars: Int): String = String(slice(at, chars * 2), Charsets.UTF_16LE)

internal val WINDOWS_1252 = runCatching { charset("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)

/**
 * Reader for the OLE2 compound file container used by DOC, XLS, PPT and MSG.
 * Stream names include their parent storages, e.g. "ObjectPool/_123/Workbook".
 */
class OleFile(private val data: ByteArray) {

    private class Entry(val start: Int, val size: Int)

    private val sectorShift: Int
    private val miniShift: Int
    private val fat: IntArray
    private val miniFat: IntArray
    private val miniStream: ByteArray
    private val entries = LinkedHashMap<String, Entry>()

    val streamNames: Set<String> get() = entries.keys

    init {
        require(data.size >= 512 && data.i32(0) == 0xE011CFD0.toInt()) { "Not an OLE2 file" }
        sectorShift = data.u16(30)
        miniShift = data.u16(32)
        require(sectorShift in 7..16 && miniShift in 2..sectorShift) { "Damaged OLE2 header" }

        val fatSectors = ArrayList<Int>()
        for (i in 0 until 109) fatSectors.add(data.i32(76 + i * 4))
        var difat = data.i32(68)
        val perSector = (1 shl sectorShift) / 4
        var guard = 0
        while (difat >= 0 && guard++ < maxSectors()) {
            val at = offsetOf(difat)
            for (i in 0 until perSector - 1) fatSectors.add(data.i32(at + i * 4))
            difat = data.i32(at + (perSector - 1) * 4)
        }
        val usable = fatSectors.filter { it in 0 until maxSectors() }
        fat = IntArray(usable.size * perSector) { data.i32(offsetOf(usable[it / perSector]) + it % perSector * 4) }

        val directory = readChain(data.i32(48), Int.MAX_VALUE)
        val miniFatBytes = readChain(data.i32(60), Int.MAX_VALUE)
        miniFat = IntArray(miniFatBytes.size / 4) { miniFatBytes.i32(it * 4) }
        miniStream = if (directory.size >= 128) readChain(directory.i32(116), directory.i32(120)) else ByteArray(0)
        walk(directory, directory.i32(76), "")
    }

    fun stream(name: String): ByteArray? {
        val key = entries.keys.firstOrNull { it.equals(name, ignoreCase = true) } ?: return null
        val entry = entries.getValue(key)
        if (entry.size >= data.i32(56)) return readChain(entry.start, entry.size)
        val out = ByteArray(entry.size.coerceAtMost(miniStream.size))
        var sector = entry.start
        var written = 0
        while (sector in miniFat.indices && written < out.size) {
            val part = miniStream.slice(sector shl miniShift, minOf(1 shl miniShift, out.size - written))
            part.copyInto(out, written)
            written += 1 shl miniShift
            sector = miniFat[sector]
        }
        return out
    }

    private fun maxSectors() = (data.size shr sectorShift) + 1
    private fun offsetOf(sector: Int) = ((sector + 1).toLong() shl sectorShift).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private fun readChain(start: Int, size: Int): ByteArray {
        val sectors = ArrayList<Int>()
        var sector = start
        while (sector in fat.indices && sectors.size < maxSectors()) {
            sectors.add(sector)
            sector = fat[sector]
        }
        val total = (sectors.size.toLong() shl sectorShift).coerceAtMost(size.toLong().coerceAtLeast(0)).toInt()
        val out = ByteArray(total)
        sectors.forEachIndexed { i, s ->
            val at = i shl sectorShift
            if (at < total) data.slice(offsetOf(s), minOf(1 shl sectorShift, total - at)).copyInto(out, at)
        }
        return out
    }

    private fun walk(directory: ByteArray, root: Int, rootPath: String) {
        val pending = ArrayDeque(listOf(root to rootPath))
        val seen = HashSet<Int>()
        while (pending.isNotEmpty()) {
            val (id, path) = pending.removeLast()
            if (id < 0 || id >= directory.size / 128 || !seen.add(id)) continue
            val at = id * 128
            val name = path + directory.utf16(at, ((directory.u16(at + 64) - 2) / 2).coerceIn(0, 31))
            pending.add(directory.i32(at + 68) to path)
            pending.add(directory.i32(at + 72) to path)
            when (directory.u8(at + 66)) {
                1 -> pending.add(directory.i32(at + 76) to "$name/")
                2 -> entries[name] = Entry(directory.i32(at + 116), directory.i32(at + 120).coerceAtLeast(0))
            }
        }
    }
}

/** Finds the picture inside an Office drawing record and returns it as an inline <img>. */
internal fun inlineImage(bytes: ByteArray, from: Int, length: Int): String? {
    val end = (from.toLong() + length).coerceAtMost(bytes.size.toLong()).toInt()
    for (i in from.coerceAtLeast(0) until end - 8) {
        val mime = when {
            bytes.i32(i) == 0x474E5089 && bytes.i32(i + 4) == 0x0A1A0A0D -> "image/png"
            bytes.u16(i) == 0xD8FF && bytes.u8(i + 2) == 0xFF -> "image/jpeg"
            bytes.i32(i) == 0x38464947 -> "image/gif"
            else -> continue
        }
        if (end - i > 4 * 1024 * 1024) return null
        return imgTag(bytes.copyOfRange(i, end), mime)
    }
    return null
}

internal fun imgTag(bytes: ByteArray, mime: String): String =
    "<img src=\"data:$mime;base64,${java.util.Base64.getEncoder().encodeToString(bytes)}\" alt=\"\">"
