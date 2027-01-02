package com.oneview.app.engines.legacy

import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream

/** First page of uncompressed, LZW, Deflate or PackBits TIFF pictures (Android has no TIFF decoder). */
object TiffDecoder {

    class Picture(val width: Int, val height: Int, val argb: IntArray)

    private const val MAX_PIXELS = 16_000_000L

    fun isTiff(data: ByteArray): Boolean =
        (data.u16(0) == 0x4949 && data.u16(2) == 42) || (data.u16(0) == 0x4D4D && data.u16(2) == 0x2A00)

    fun decode(data: ByteArray): Picture {
        require(isTiff(data)) { "Not a TIFF picture" }
        val little = data.u16(0) == 0x4949
        fun short(at: Int) = if (little) data.u16(at) else (data.u8(at) shl 8) or data.u8(at + 1)
        fun int(at: Int) = if (little) data.i32(at) else (short(at) shl 16) or short(at + 2)

        val tags = HashMap<Int, IntArray>()
        val ifd = int(4)
        for (i in 0 until short(ifd)) {
            val at = ifd + 2 + i * 12
            val type = short(at + 2)
            val count = int(at + 4).coerceIn(0, 1_000_000)
            val size = when (type) { 1, 2, 6, 7 -> 1; 3, 8 -> 2; 4, 9 -> 4; else -> continue }
            val from = if (count * size <= 4) at + 8 else int(at + 8)
            tags[short(at)] = IntArray(count) { if (size == 1) data.u8(from + it) else if (size == 2) short(from + it * 2) else int(from + it * 4) }
        }
        fun tag(id: Int, default: Int) = tags[id]?.firstOrNull() ?: default

        val width = tag(256, 0)
        val height = tag(257, 0)
        require(width > 0 && height > 0 && width.toLong() * height <= MAX_PIXELS) { "TIFF picture is empty or too large" }
        val compression = tag(259, 1)
        val bits = tag(258, 1)
        val samples = tag(277, 1)
        val photometric = tag(262, 1)
        require(compression in setOf(1, 5, 8, 32773, 32946)) { "TIFF compression $compression is not supported" }
        require(bits in setOf(1, 4, 8, 16) && samples in 1..8 && tag(284, 1) == 1) { "This TIFF layout is not supported" }
        require(photometric in 0..3) { "TIFF colour type $photometric is not supported" }

        val tiled = tags.containsKey(322)
        val blockWidth = if (tiled) tag(322, width) else width
        val blockHeight = if (tiled) tag(323, height) else tag(278, height).coerceIn(1, height)
        val offsets = tags[if (tiled) 324 else 273] ?: IntArray(0)
        val lengths = tags[if (tiled) 325 else 279] ?: IntArray(0)
        val across = (width + blockWidth - 1) / blockWidth
        val rowBytes = (blockWidth * samples * bits + 7) / 8
        val palette = tags[320]
        val argb = IntArray(width * height) { 0xFFFFFFFF.toInt() }

        offsets.forEachIndexed { block, offset ->
            val raw = data.slice(offset, lengths.getOrElse(block) { 0 })
            val limit = rowBytes * blockHeight
            val pixels = when (compression) {
                5 -> lzw(raw, limit)
                8, 32946 -> inflate(raw, limit)
                32773 -> packBits(raw, limit)
                else -> raw
            }
            val x0 = block % across * blockWidth
            val y0 = block / across * blockHeight
            for (y in 0 until minOf(blockHeight, height - y0)) {
                val row = y * rowBytes
                if (tag(317, 1) == 2 && bits == 8) {
                    for (i in row + samples until minOf(row + rowBytes, pixels.size)) pixels[i] = (pixels[i] + pixels[i - samples]).toByte()
                }
                fun sample(x: Int, s: Int): Int {
                    val index = x * samples + s
                    return when (bits) {
                        8 -> pixels.u8(row + index)
                        16 -> pixels.u8(row + index * 2 + if (little) 1 else 0)
                        4 -> (pixels.u8(row + index / 2) shr (if (index % 2 == 0) 4 else 0)) and 15
                        else -> (pixels.u8(row + index / 8) shr (7 - index % 8)) and 1
                    }
                }
                for (x in 0 until minOf(blockWidth, width - x0)) {
                    val first = sample(x, 0)
                    val color = when {
                        photometric == 3 && palette != null -> {
                            val n = palette.size / 3
                            rgb(palette.getOrElse(first) { 0 } shr 8, palette.getOrElse(n + first) { 0 } shr 8, palette.getOrElse(2 * n + first) { 0 } shr 8)
                        }
                        photometric == 2 && samples >= 3 -> rgb(first, sample(x, 1), sample(x, 2))
                        else -> {
                            val max = when (bits) { 1 -> 1; 4 -> 15; else -> 255 }
                            val gray = first * 255 / max
                            (if (photometric == 0) 255 - gray else gray).let { rgb(it, it, it) }
                        }
                    }
                    argb[(y0 + y) * width + x0 + x] = color
                }
            }
        }
        return Picture(width, height, argb)
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or ((r and 255) shl 16) or ((g and 255) shl 8) or (b and 255)

    private fun inflate(raw: ByteArray, limit: Int): ByteArray {
        val out = ByteArray(limit)
        InflaterInputStream(raw.inputStream()).use { input ->
            var at = 0
            while (at < limit) {
                val n = input.read(out, at, limit - at)
                if (n <= 0) break
                at += n
            }
        }
        return out
    }

    private fun packBits(raw: ByteArray, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(limit)
        var at = 0
        while (at < raw.size && out.size() < limit) {
            val n = raw[at++].toInt()
            if (n >= 0) { out.write(raw.slice(at, n + 1)); at += n + 1 } else if (n != -128) { val b = raw.u8(at++); repeat(1 - n) { out.write(b) } }
        }
        return out.toByteArray().copyOf(limit)
    }

    private fun lzw(raw: ByteArray, limit: Int): ByteArray {
        val out = ByteArray(limit)
        var size = 0
        // Each entry is a slice of already written output, so no string table has to be copied.
        val start = IntArray(4097)
        val length = IntArray(4097)
        var next = 258
        var width = 9
        var bit = 0L
        var previous = -1
        var previousAt = 0
        while (size < limit) {
            var code = 0
            if ((bit + width) > raw.size * 8L) break
            repeat(width) { code = (code shl 1) or ((raw.u8((bit shr 3).toInt()) shr (7 - (bit and 7).toInt())) and 1); bit++ }
            if (code == 257) break
            if (code == 256) { next = 258; width = 9; previous = -1; continue }
            val at = size
            val previousLength = if (previous < 0) 0 else if (previous < 256) 1 else length[previous]
            when {
                code < 256 -> out[size++] = code.toByte()
                code < next -> for (i in 0 until length[code]) { if (size < limit) out[size++] = out[start[code] + i] }
                previous >= 0 -> for (i in 0..previousLength) { if (size < limit) out[size++] = out[previousAt + i] }
                else -> break
            }
            if (previous >= 0 && next < 4096) {
                start[next] = previousAt
                length[next] = previousLength + 1
                next++
            }
            width = when { next >= 2047 -> 12; next >= 1023 -> 11; next >= 511 -> 10; else -> 9 }
            previous = code
            previousAt = at
        }
        return out
    }
}
