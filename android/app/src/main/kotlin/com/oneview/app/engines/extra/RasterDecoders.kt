package com.oneview.app.engines.extra

import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import java.io.ByteArrayInputStream
import java.util.zip.InflaterInputStream
import kotlin.math.pow

/** A decoded picture as 0xAARRGGBB pixels. */
class Raster(val width: Int, val height: Int, val argb: IntArray)

internal fun ByteArray.be16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
internal fun ByteArray.be32(at: Int): Int = (be16(at) shl 16) or be16(at + 2)
internal fun ByteArray.ascii(at: Int, length: Int): String =
    if (at < 0 || at >= size) "" else String(this, at, minOf(length, size - at), Charsets.ISO_8859_1)

/** Picture formats Android has no decoder for. Every decoder works on untrusted data. */
object RasterDecoders {

    private const val MAX_PIXELS = 40_000_000L

    /** Returns null when the content is none of the known formats. */
    fun decode(b: ByteArray, extension: String): Raster? = when {
        b.ascii(0, 4) == "8BPS" -> psd(b)
        b.ascii(0, 4) == "qoif" -> qoi(b)
        b.ascii(0, 4) == "DDS " -> dds(b)
        b.ascii(0, 2).matches(Regex("P[1-7Ff]")) && b.u8(2) <= 32 -> pnm(b)
        b.be16(0) == 474 -> sgi(b)
        b.be32(0) == 0x59A66A95 -> sunRaster(b)
        b.ascii(0, 2) == "#?" -> radiance(b)
        b.i32(0) == 20000630 -> exr(b)
        b.ascii(0, 9) == "SIMPLE  =" -> fits(b)
        b.ascii(128, 4) == "DICM" -> dicom(b)
        b.ascii(0, 300).contains("/* XPM */") -> xpm(String(b, Charsets.ISO_8859_1))
        b.ascii(0, 1000).let { it.contains("#define") && it.contains("_width") } -> xbm(String(b, Charsets.ISO_8859_1))
        b.u8(0) == 10 && b.u8(1) in 0..5 && b.u8(2) <= 1 && b.u8(3) in setOf(1, 2, 4, 8) -> pcx(b)
        extension in setOf("tga", "icb", "vda", "vst", "targa") || b.ascii(b.size - 18, 16) == "TRUEVISION-XFILE" -> tga(b)
        else -> null
    }

    private fun canvas(width: Int, height: Int): IntArray {
        require(width > 0 && height > 0 && width.toLong() * height <= MAX_PIXELS) { "Unsupported picture size ${width}x$height" }
        return IntArray(width * height)
    }

    private fun rgb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun Float.toTone(): Int = (coerceIn(0f, 1f).toDouble().pow(1 / 2.2) * 255 + 0.5).toInt()

    private fun packBits(b: ByteArray, from: Int, packed: Int, out: ByteArray, to: Int, count: Int) {
        var at = from
        var o = to
        val end = minOf(from.toLong() + packed, b.size.toLong()).toInt()
        val stop = to + count
        while (at < end && o < stop) {
            val n = b[at++].toInt()
            if (n >= 0) repeat(n + 1) { if (o < stop) out[o++] = b.u8(at).toByte(); at++ }
            else if (n != -128) { val v = b.u8(at++).toByte(); repeat(1 - n) { if (o < stop) out[o++] = v } }
        }
    }

    /** Photoshop: the flattened picture saved at the end of the file. */
    private fun psd(b: ByteArray): Raster {
        val large = b.be16(4) == 2
        val channels = b.be16(12)
        val height = b.be32(14)
        val width = b.be32(18)
        val depth = b.be16(22)
        val mode = b.be16(24)
        val out = canvas(width, height)
        require(channels in 1..56 && depth in setOf(1, 8, 16)) { "Unsupported Photoshop depth $depth" }
        var at = 26
        val palette = at + 4
        at += 4 + b.be32(at)
        at += 4 + b.be32(at)
        at += if (large) 8 + b.be32(at + 4) else 4 + b.be32(at)
        require(at in 26 until b.size) { "Damaged Photoshop file" }
        val compression = b.be16(at)
        at += 2
        val used = minOf(channels, when (mode) { 3, 9 -> 4; 4 -> 5; else -> 2 })
        val rowBytes = (width * depth + 7) / 8
        val planes = Array(used) { ByteArray(rowBytes * height) }
        if (compression == 1) {
            val width2 = if (large) 4 else 2
            var data = at + channels * height * width2
            for (c in 0 until used) for (y in 0 until height) {
                val cell = at + (c * height + y) * width2
                val packed = if (large) b.be32(cell) else b.be16(cell)
                packBits(b, data, packed, planes[c], y * rowBytes, rowBytes)
                data += packed
            }
        } else {
            require(compression == 0) { "Unsupported Photoshop compression" }
            for (c in 0 until used) for (i in planes[c].indices) planes[c][i] = b.u8(at + c * rowBytes * height + i).toByte()
        }
        fun sample(c: Int, x: Int, y: Int): Int = when (depth) {
            1 -> if (planes[c].u8(y * rowBytes + x / 8) shr (7 - x % 8) and 1 == 1) 0 else 255
            else -> planes[c].u8(y * rowBytes + x * depth / 8)
        }
        for (y in 0 until height) for (x in 0 until width) {
            val v = sample(0, x, y)
            out[y * width + x] = when {
                mode == 2 -> rgb(b.u8(palette + v), b.u8(palette + 256 + v), b.u8(palette + 512 + v))
                mode == 3 && used >= 3 -> rgb(v, sample(1, x, y), sample(2, x, y), if (used > 3) sample(3, x, y) else 255)
                mode == 4 && used >= 4 -> { val k = sample(3, x, y); rgb(v * k / 255, sample(1, x, y) * k / 255, sample(2, x, y) * k / 255) }
                mode == 9 && used >= 3 -> lab(v / 2.55, sample(1, x, y) - 128.0, sample(2, x, y) - 128.0)
                else -> rgb(v, v, v)
            }
        }
        return Raster(width, height, out)
    }

    private fun lab(l: Double, a: Double, bb: Double): Int {
        val fy = (l + 16) / 116
        fun f(t: Double) = if (t > 0.2069) t * t * t else (t - 16.0 / 116) / 7.787
        val x = 0.9505 * f(fy + a / 500)
        val y = f(fy)
        val z = 1.089 * f(fy - bb / 200)
        return rgb(
            (3.2406 * x - 1.5372 * y - 0.4986 * z).toFloat().toTone(),
            (-0.9689 * x + 1.8758 * y + 0.0415 * z).toFloat().toTone(),
            (0.0557 * x - 0.2040 * y + 1.0570 * z).toFloat().toTone()
        )
    }

    private fun tga(b: ByteArray): Raster {
        val type = b.u8(2)
        val width = b.u16(12)
        val height = b.u16(14)
        val bits = b.u8(16)
        val base = type and 7
        require(base in 1..3 && type and 0xF4 == 0 && bits in setOf(8, 15, 16, 24, 32)) { "Not a Targa picture" }
        val out = canvas(width, height)
        val mapBits = b.u8(7)
        val mapAt = 18 + b.u8(0)
        fun color(at: Int, n: Int) = when (n) {
            15, 16 -> b.u16(at).let { rgb((it shr 10 and 31) * 255 / 31, (it shr 5 and 31) * 255 / 31, (it and 31) * 255 / 31) }
            24 -> rgb(b.u8(at + 2), b.u8(at + 1), b.u8(at))
            else -> rgb(b.u8(at + 2), b.u8(at + 1), b.u8(at), b.u8(at + 3))
        }
        fun pixel(at: Int) = when {
            base == 1 -> color(mapAt + (b.u8(at) - b.u16(3)) * ((mapBits + 7) / 8), mapBits)
            bits == 8 -> b.u8(at).let { rgb(it, it, it) }
            else -> color(at, bits)
        }
        val step = (bits + 7) / 8
        var at = mapAt + if (b.u8(1) == 1) b.u16(5) * ((mapBits + 7) / 8) else 0
        val topDown = b.u8(17) and 0x20 != 0
        var i = 0
        fun put(c: Int) { if (i < out.size) { val y = i / width; out[(if (topDown) y else height - 1 - y) * width + i % width] = c; i++ } }
        while (i < out.size && at < b.size) {
            if (type and 8 == 0) { put(pixel(at)); at += step } else {
                val head = b.u8(at++)
                if (head and 128 != 0) { val c = pixel(at); at += step; repeat((head and 127) + 1) { put(c) } }
                else repeat(head + 1) { put(pixel(at)); at += step }
            }
        }
        if (out.all { it ushr 24 == 0 }) for (k in out.indices) out[k] = out[k] or (255 shl 24)
        return Raster(width, height, out)
    }

    private fun pcx(b: ByteArray): Raster {
        val bits = b.u8(3)
        val width = b.u16(8) - b.u16(4) + 1
        val height = b.u16(10) - b.u16(6) + 1
        val planes = b.u8(65)
        val line = b.u16(66)
        val out = canvas(width, height)
        require(planes in 1..4 && line in 1..65535) { "Damaged PCX picture" }
        val row = ByteArray(line * planes)
        val palette = b.size - 768
        var at = 128
        for (y in 0 until height) {
            var n = 0
            while (n < row.size && at < b.size) {
                val v = b.u8(at++)
                if (v >= 192) { val c = b.u8(at++).toByte(); repeat(v and 63) { if (n < row.size) row[n++] = c } } else row[n++] = v.toByte()
            }
            for (x in 0 until width) out[y * width + x] = when {
                bits == 8 && planes >= 3 -> rgb(row.u8(x), row.u8(line + x), row.u8(2 * line + x))
                bits == 8 -> row.u8(x).let { if (b.u8(palette - 1) == 12) rgb(b.u8(palette + it * 3), b.u8(palette + it * 3 + 1), b.u8(palette + it * 3 + 2)) else rgb(it, it, it) }
                else -> {
                    var v = 0
                    for (p in 0 until planes) v = v or ((row.u8(p * line + x * bits / 8) shr (8 - bits - x * bits % 8) and ((1 shl bits) - 1)) shl (p * bits))
                    if (bits == 1 && planes == 1) { if (v == 1) rgb(255, 255, 255) else rgb(0, 0, 0) }
                    else rgb(b.u8(16 + (v and 15) * 3), b.u8(17 + (v and 15) * 3), b.u8(18 + (v and 15) * 3))
                }
            }
        }
        return Raster(width, height, out)
    }

    private fun pnm(b: ByteArray): Raster {
        val kind = b.ascii(1, 1)
        var at = 2
        fun token(): String {
            while (at < b.size && (b.u8(at) <= 32 || b.u8(at) == '#'.code)) { if (b.u8(at) == '#'.code) while (at < b.size && b.u8(at) != 10) at++ else at++ }
            val from = at
            while (at < b.size && b.u8(at) > 32) at++
            return b.ascii(from, at - from)
        }
        var width = 0
        var height = 0
        var depth = if (kind in setOf("3", "6", "F")) 3 else 1
        var max = 1f
        if (kind == "7") {
            while (at < b.size) when (token()) {
                "WIDTH" -> width = token().toInt(); "HEIGHT" -> height = token().toInt(); "DEPTH" -> depth = token().toInt()
                "MAXVAL" -> max = token().toFloat(); "TUPLTYPE" -> token(); "ENDHDR" -> break
            }
        } else {
            width = token().toInt(); height = token().toInt()
            if (kind != "1" && kind != "4") max = token().toFloat()
        }
        at++
        val out = canvas(width, height)
        require(depth in 1..4) { "Unsupported picture depth" }
        val isFloat = kind == "f" || kind == "F"
        val little = max < 0
        if (kind in setOf("1", "2", "3")) at--
        for (y in 0 until height) {
            val target = (if (isFloat) height - 1 - y else y) * width
            for (x in 0 until width) {
                if (kind == "1" || kind == "4") {
                    val bit = if (kind == "4") b.u8(at + y * ((width + 7) / 8) + x / 8) shr (7 - x % 8) and 1 else {
                        while (at < b.size && b.u8(at) !in 48..49) at++
                        b.u8(at++) - 48
                    }
                    out[target + x] = if (bit == 1) rgb(0, 0, 0) else rgb(255, 255, 255)
                    continue
                }
                fun next(): Int = when {
                    isFloat -> Float.fromBits(if (little) b.i32(at) else b.be32(at)).toTone().also { at += 4 }
                    kind == "2" || kind == "3" -> ((token().toFloatOrNull() ?: 0f) * 255 / max).toInt()
                    max > 255 -> (b.be16(at) * 255 / max).toInt().also { at += 2 }
                    else -> (b.u8(at++) * 255 / max).toInt()
                }.coerceIn(0, 255)
                val v = next()
                out[target + x] = when (depth) {
                    1 -> rgb(v, v, v)
                    2 -> rgb(v, v, v, next())
                    3 -> rgb(v, next(), next())
                    else -> rgb(v, next(), next(), next())
                }
            }
        }
        return Raster(width, height, out)
    }

    private fun qoi(b: ByteArray): Raster {
        val width = b.be32(4)
        val height = b.be32(8)
        val out = canvas(width, height)
        val seen = IntArray(64)
        var c = rgb(0, 0, 0)
        var at = 14
        var run = 0
        for (i in out.indices) {
            if (run > 0) run-- else {
                val t = b.u8(at++)
                val r = c shr 16 and 255; val g = c shr 8 and 255; val bl = c and 255; val a = c ushr 24
                when {
                    t == 254 -> { c = rgb(b.u8(at), b.u8(at + 1), b.u8(at + 2), a); at += 3 }
                    t == 255 -> { c = rgb(b.u8(at), b.u8(at + 1), b.u8(at + 2), b.u8(at + 3)); at += 4 }
                    t shr 6 == 0 -> c = seen[t]
                    t shr 6 == 1 -> c = rgb(r + (t shr 4 and 3) - 2 and 255, g + (t shr 2 and 3) - 2 and 255, bl + (t and 3) - 2 and 255, a)
                    t shr 6 == 2 -> { val dg = (t and 63) - 32; val n = b.u8(at++); c = rgb(r + dg + (n shr 4) - 8 and 255, g + dg and 255, bl + dg + (n and 15) - 8 and 255, a) }
                    else -> run = t and 63
                }
                seen[((c shr 16 and 255) * 3 + (c shr 8 and 255) * 5 + (c and 255) * 7 + (c ushr 24) * 11) % 64] = c
            }
            out[i] = c
        }
        return Raster(width, height, out)
    }

    private fun sgi(b: ByteArray): Raster {
        val deep = b.u8(3)
        val width = b.be16(6)
        val height = if (b.be16(4) == 1) 1 else b.be16(8)
        val channels = if (b.be16(4) < 3) 1 else b.be16(10)
        val out = canvas(width, height)
        require(deep in 1..2 && channels in 1..8) { "Unsupported SGI picture" }
        val used = minOf(channels, 4)
        val row = Array(used) { IntArray(width) }
        for (y in 0 until height) {
            for (c in 0 until used) {
                if (b.u8(2) == 0) { for (x in 0 until width) row[c][x] = b.u8(512 + ((c * height + y) * width + x) * deep); continue }
                var at = b.be32(512 + (c * height + y) * 4)
                var x = 0
                while (x < width && at in 512 until b.size) {
                    val n = b.u8(at + deep - 1); at += deep
                    val count = n and 127
                    if (count == 0) break
                    if (n and 128 != 0) repeat(count) { if (x < width) row[c][x++] = b.u8(at); at += deep }
                    else { val v = b.u8(at); at += deep; repeat(count) { if (x < width) row[c][x++] = v } }
                }
            }
            val target = (height - 1 - y) * width
            for (x in 0 until width) out[target + x] = when (used) {
                1 -> rgb(row[0][x], row[0][x], row[0][x])
                2 -> rgb(row[0][x], row[0][x], row[0][x], row[1][x])
                else -> rgb(row[0][x], row[1][x], row[2][x], if (used == 4) row[3][x] else 255)
            }
        }
        return Raster(width, height, out)
    }

    private fun sunRaster(b: ByteArray): Raster {
        val width = b.be32(4)
        val height = b.be32(8)
        val depth = b.be32(12)
        val type = b.be32(20)
        val mapSize = b.be32(28)
        val out = canvas(width, height)
        require(depth in setOf(1, 8, 24, 32) && type in 0..3 && mapSize in 0..65536) { "Unsupported Sun raster" }
        val line = ((width * depth + 15) / 16) * 2
        var data = b
        var start = 32 + mapSize
        if (type == 2) {
            data = ByteArray(line * height)
            var at = start
            var o = 0
            while (o < data.size && at < b.size) {
                val v = b.u8(at++)
                if (v != 128) data[o++] = v.toByte() else {
                    val n = b.u8(at++)
                    if (n == 0) data[o++] = 128.toByte() else { val c = b.u8(at++).toByte(); repeat(n + 1) { if (o < data.size) data[o++] = c } }
                }
            }
            start = 0
        }
        for (y in 0 until height) for (x in 0 until width) {
            val at = start + y * line + x * depth / 8
            out[y * width + x] = when (depth) {
                1 -> if (data.u8(at) shr (7 - x % 8) and 1 == 1) rgb(0, 0, 0) else rgb(255, 255, 255)
                8 -> data.u8(at).let { if (mapSize >= 3) { val n = mapSize / 3; rgb(b.u8(32 + it), b.u8(32 + n + it), b.u8(32 + 2 * n + it)) } else rgb(it, it, it) }
                else -> { val p = at + if (depth == 32) 1 else 0; if (type == 3) rgb(data.u8(p), data.u8(p + 1), data.u8(p + 2)) else rgb(data.u8(p + 2), data.u8(p + 1), data.u8(p)) }
            }
        }
        return Raster(width, height, out)
    }

    /** DirectX textures: DXT1, DXT3, DXT5 and uncompressed. */
    private fun dds(b: ByteArray): Raster {
        val height = b.i32(12)
        val width = b.i32(16)
        val out = canvas(width, height)
        val code = b.ascii(84, 4)
        fun c565(v: Int) = rgb((v shr 11) * 255 / 31, (v shr 5 and 63) * 255 / 63, (v and 31) * 255 / 31)
        fun mix(p: Int, q: Int, m: Int, n: Int): Int = rgb(
            ((p shr 16 and 255) * m + (q shr 16 and 255) * n) / (m + n), ((p shr 8 and 255) * m + (q shr 8 and 255) * n) / (m + n), ((p and 255) * m + (q and 255) * n) / (m + n)
        )
        if (code.startsWith("DXT")) {
            val block = if (code == "DXT1") 8 else 16
            var at = 128
            for (by in 0 until height step 4) for (bx in 0 until width step 4) {
                val color = at + block - 8
                val v0 = b.u16(color); val v1 = b.u16(color + 2)
                val c0 = c565(v0); val c1 = c565(v1)
                val four = block == 16 || v0 > v1
                val table = intArrayOf(c0, c1, if (four) mix(c0, c1, 2, 1) else mix(c0, c1, 1, 1), if (four) mix(c0, c1, 1, 2) else 0)
                val a0 = b.u8(at); val a1 = b.u8(at + 1)
                var alphaBits = 0L
                for (k in 0 until 6) alphaBits = alphaBits or (b.u8(at + 2 + k).toLong() shl (8 * k))
                for (i in 0 until 16) {
                    val x = bx + i % 4; val y = by + i / 4
                    if (x >= width || y >= height) continue
                    var c = table[b.i32(color + 4) ushr (2 * i) and 3]
                    if (block == 16) {
                        val a = if (code == "DXT3") (b.u8(at + i / 2) shr (4 * (i % 2)) and 15) * 17 else {
                            val s = (alphaBits shr (3 * i) and 7).toInt()
                            when { s == 0 -> a0; s == 1 -> a1; a0 > a1 -> ((8 - s) * a0 + (s - 1) * a1) / 7; s == 6 -> 0; s == 7 -> 255; else -> ((6 - s) * a0 + (s - 1) * a1) / 5 }
                        }
                        c = (c and 0xFFFFFF) or (a shl 24)
                    }
                    out[y * width + x] = c
                }
                at += block
            }
        } else {
            val bits = b.i32(88)
            require(b.i32(84) == 0 && bits in setOf(8, 16, 24, 32)) { "Unsupported texture compression $code" }
            val masks = IntArray(4) { b.i32(92 + 4 * it) }
            fun part(v: Int, mask: Int, none: Int) = if (mask == 0) none else ((v and mask).toLong().and(0xFFFFFFFFL) * 255 / mask.toLong().and(0xFFFFFFFFL)).toInt()
            val hasAlpha = b.i32(80) and 1 != 0
            for (i in out.indices) {
                val at = 128 + i * bits / 8
                val v = when (bits) { 8 -> b.u8(at); 16 -> b.u16(at); 24 -> b.u16(at) or (b.u8(at + 2) shl 16); else -> b.i32(at) }
                val r = part(v, masks[0], 0)
                out[i] = if (masks[1] == 0) rgb(r, r, r) else rgb(r, part(v, masks[1], 0), part(v, masks[2], 0), if (hasAlpha) part(v, masks[3], 255) else 255)
            }
        }
        return Raster(width, height, out)
    }

    private fun radiance(b: ByteArray): Raster {
        var at = 0
        fun line(): String { val from = at; while (at < b.size && b.u8(at) != 10) at++; return b.ascii(from, at++ - from) }
        while (at < b.size && line().isNotBlank()) Unit
        val size = Regex("-Y (\\d+) \\+X (\\d+)").find(line()) ?: throw IllegalArgumentException("Unsupported HDR orientation")
        val height = size.groupValues[1].toInt()
        val width = size.groupValues[2].toInt()
        val out = canvas(width, height)
        val row = ByteArray(width * 4)
        for (y in 0 until height) {
            if (b.u8(at) == 2 && b.u8(at + 1) == 2 && b.be16(at + 2) == width) {
                at += 4
                for (c in 0 until 4) {
                    var x = 0
                    while (x < width && at < b.size) {
                        val n = b.u8(at++)
                        if (n > 128) { val v = b.u8(at++).toByte(); repeat(n - 128) { if (x < width) row[x++ * 4 + c] = v } }
                        else repeat(n) { if (x < width) row[x++ * 4 + c] = b.u8(at).toByte(); at++ }
                    }
                }
            } else { for (i in row.indices) row[i] = b.u8(at + i).toByte(); at += row.size }
            for (x in 0 until width) {
                val scale = 2f.pow(row.u8(x * 4 + 3) - 136)
                out[y * width + x] = rgb((row.u8(x * 4) * scale).toTone(), (row.u8(x * 4 + 1) * scale).toTone(), (row.u8(x * 4 + 2) * scale).toTone())
            }
        }
        return Raster(width, height, out)
    }

    private fun half(v: Int): Float {
        val e = v shr 10 and 31
        val m = v and 1023
        val f = when (e) { 0 -> m / 16777216f; 31 -> 65504f; else -> (1 + m / 1024f) * 2f.pow(e - 15) }
        return if (v and 0x8000 != 0) -f else f
    }

    /** OpenEXR scan-line files without compression or with RLE/ZIP compression. */
    private fun exr(b: ByteArray): Raster {
        require(b.i32(4) and 0x1A00 == 0) { "Tiled and multi-part EXR files are not supported" }
        var at = 8
        fun text(): String { val from = at; while (at < b.size && b.u8(at) != 0) at++; return b.ascii(from, at++ - from) }
        val channels = ArrayList<Pair<String, Int>>()
        var compression = 0
        var box = IntArray(4)
        while (at < b.size) {
            val name = text()
            if (name.isEmpty()) break
            text()
            val size = b.i32(at); at += 4
            require(size in 0..b.size) { "Damaged EXR header" }
            val next = at + size
            when (name) {
                "compression" -> compression = b.u8(at)
                "dataWindow" -> box = IntArray(4) { b.i32(at + 4 * it) }
                "channels" -> while (at < next - 1) { val channel = text(); channels += channel to b.i32(at); at += 16 }
            }
            at = next
        }
        val width = box[2] - box[0] + 1
        val height = box[3] - box[1] + 1
        val out = canvas(width, height)
        val lines = when (compression) { 0, 1, 2 -> 1; 3 -> 16; else -> throw IllegalArgumentException("Unsupported EXR compression") }
        val rowSize = channels.sumOf { if (it.second == 1) 2L else 4L } * width
        val values = Array(4) { FloatArray(width) }
        for (block in 0 until (height + lines - 1) / lines) {
            val start = b.i32(at + block * 8)
            val first = b.i32(start) - box[1]
            val rows = minOf(lines, height - first)
            val want = (rowSize * rows).toInt()
            val packed = b.i32(start + 4)
            require(first in 0 until height && packed >= 0 && start + 8L + packed <= b.size) { "Damaged EXR data" }
            var data = b.copyOfRange(start + 8, start + 8 + packed)
            if (compression != 0 && packed < want) {
                val raw = ByteArray(want)
                if (compression == 1) {
                    var i = 0; var o = 0
                    while (i < data.size && o < want) { val n = data[i++].toInt(); if (n < 0) repeat(-n) { if (o < want) raw[o++] = data.u8(i).toByte(); i++ } else { val v = data.u8(i++).toByte(); repeat(n + 1) { if (o < want) raw[o++] = v } } }
                } else InflaterInputStream(ByteArrayInputStream(data)).use { s -> var o = 0; while (o < want) { val n = s.read(raw, o, want - o); if (n <= 0) break; o += n } }
                for (i in 1 until want) raw[i] = (raw[i - 1] + raw[i] - 128).toByte()
                data = ByteArray(want) { i -> if (i % 2 == 0) raw[i / 2] else raw[(want + 1) / 2 + i / 2] }
            }
            var p = 0
            for (r in 0 until rows) {
                values.forEachIndexed { i, v -> v.fill(if (i == 3) 1f else 0f) }
                for ((name, type) in channels) {
                    val target = when (name.substringAfterLast('.')) { "R" -> 0; "G" -> 1; "B" -> 2; "A" -> 3; "Y" -> 4; else -> -1 }
                    for (x in 0 until width) {
                        val v = when (type) { 1 -> half(data.u16(p)); 2 -> Float.fromBits(data.i32(p)); else -> data.i32(p).toFloat() }
                        p += if (type == 1) 2 else 4
                        if (target == 4) for (c in 0..2) values[c][x] = v else if (target >= 0) values[target][x] = v
                    }
                }
                for (x in 0 until width) out[(first + r) * width + x] =
                    rgb(values[0][x].toTone(), values[1][x].toTone(), values[2][x].toTone(), (values[3][x].coerceIn(0f, 1f) * 255).toInt())
            }
        }
        return Raster(width, height, out)
    }

    private fun stretch(values: DoubleArray, width: Int, height: Int, invert: Boolean = false, flip: Boolean = false): Raster {
        val sorted = values.filter { it.isFinite() }.sorted()
        require(sorted.isNotEmpty()) { "No picture data" }
        val low = sorted[(sorted.size * 0.002).toInt()]
        val range = (sorted[((sorted.size - 1) * 0.998).toInt()] - low).takeIf { it > 0 } ?: 1.0
        val out = canvas(width, height)
        for (i in out.indices) {
            val v = ((values[i] - low) / range * 255).let { if (it.isNaN()) 0 else it.toInt().coerceIn(0, 255) }
            val g = if (invert) 255 - v else v
            out[if (flip) (height - 1 - i / width) * width + i % width else i] = rgb(g, g, g)
        }
        return Raster(width, height, out)
    }

    /** Astronomy pictures: the first plane, with contrast stretched to the visible range. */
    private fun fits(b: ByteArray): Raster {
        val cards = HashMap<String, String>()
        var at = 0
        while (at < b.size) { val card = b.ascii(at, 80); at += 80; if (card.startsWith("END")) break; if ("=" in card) cards[card.take(8).trim()] = card.drop(9).substringBefore('/').trim() }
        at = (at + 2879) / 2880 * 2880
        val bits = cards["BITPIX"]?.toInt() ?: 8
        val width = cards["NAXIS1"]?.toInt() ?: 0
        val height = cards["NAXIS2"]?.toInt() ?: 1
        canvas(width, height)
        val zero = cards["BZERO"]?.toDoubleOrNull() ?: 0.0
        val scale = cards["BSCALE"]?.toDoubleOrNull() ?: 1.0
        return stretch(DoubleArray(width * height) { i ->
            val p = at + i * (kotlin.math.abs(bits) / 8)
            zero + scale * when (bits) { 8 -> b.u8(p).toDouble(); 16 -> b.be16(p).toShort().toDouble(); 32 -> b.be32(p).toDouble(); -32 -> Float.fromBits(b.be32(p)).toDouble(); else -> Double.fromBits((b.be32(p).toLong() shl 32) or (b.be32(p + 4).toLong() and 0xFFFFFFFFL)) }
        }, width, height, flip = true)
    }

    /** Medical pictures: the first frame of uncompressed DICOM files. */
    private fun dicom(b: ByteArray): Raster {
        var at = 132
        var syntax = ""
        var rows = 0; var cols = 0; var samples = 1; var bits = 16; var signed = false; var invert = false; var planar = 0
        while (at + 8 <= b.size) {
            val group = b.u16(at)
            val tag = (group shl 16) or b.u16(at + 2)
            val implicit = group != 2 && syntax == "1.2.840.10008.1.2"
            val long = !implicit && b.ascii(at + 4, 2) in setOf("OB", "OW", "OF", "SQ", "UT", "UN", "UC", "UR", "OD", "OL")
            val length = if (implicit) b.i32(at + 4) else if (long) b.i32(at + 8) else b.u16(at + 6)
            val value = at + if (long) 12 else 8
            when (tag) {
                0x00020010 -> syntax = b.ascii(value, length).trim('\u0000', ' ')
                0x00280002 -> samples = b.u16(value)
                0x00280004 -> invert = b.ascii(value, length).trim() == "MONOCHROME1"
                0x00280006 -> planar = b.u16(value)
                0x00280010 -> rows = b.u16(value)
                0x00280011 -> cols = b.u16(value)
                0x00280100 -> bits = b.u16(value)
                0x00280103 -> signed = b.u16(value) == 1
                0x7FE00010 -> {
                    require(length != -1 && syntax != "1.2.840.10008.1.2.2") { "Compressed DICOM pictures are not supported" }
                    val out = canvas(cols, rows)
                    if (samples == 3) {
                        for (i in out.indices) out[i] = if (planar == 1) rgb(b.u8(value + i), b.u8(value + out.size + i), b.u8(value + 2 * out.size + i)) else rgb(b.u8(value + i * 3), b.u8(value + i * 3 + 1), b.u8(value + i * 3 + 2))
                        return Raster(cols, rows, out)
                    }
                    return stretch(DoubleArray(out.size) { i -> if (bits <= 8) b.u8(value + i).toDouble() else b.u16(value + i * 2).let { if (signed) it.toShort().toInt() else it }.toDouble() }, cols, rows, invert)
                }
            }
            // Sequences are entered rather than skipped when their length is undefined.
            at = if (length == -1) value else { require(length >= 0) { "Damaged DICOM file" }; if (group == 0xFFFE && tag != 0xFFFEE000.toInt()) at + 8 else value + length }
        }
        throw IllegalArgumentException("No picture in this DICOM file")
    }

    private fun xbm(text: String): Raster {
        val width = Regex("_width\\s+(\\d+)").find(text)!!.groupValues[1].toInt()
        val height = Regex("_height\\s+(\\d+)").find(text)!!.groupValues[1].toInt()
        val out = canvas(width, height)
        val data = Regex("0[xX]([0-9a-fA-F]+)").findAll(text.substringAfter('{')).map { it.groupValues[1].toInt(16) }.toList()
        val line = (width + 7) / 8
        for (y in 0 until height) for (x in 0 until width) out[y * width + x] =
            if ((data.getOrNull(y * line + x / 8) ?: 0) shr (x % 8) and 1 == 1) rgb(0, 0, 0) else rgb(255, 255, 255)
        return Raster(width, height, out)
    }

    private val NAMED = mapOf(
        "none" to 0, "black" to 0, "white" to 0xFFFFFF, "red" to 0xFF0000, "green" to 0x00FF00, "blue" to 0x0000FF, "yellow" to 0xFFFF00, "cyan" to 0x00FFFF,
        "magenta" to 0xFF00FF, "gray" to 0xBEBEBE, "grey" to 0xBEBEBE, "orange" to 0xFFA500, "brown" to 0xA52A2A, "pink" to 0xFFC0CB, "navy" to 0x80, "gold" to 0xFFD700
    )

    private fun xpm(text: String): Raster {
        val lines = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(text).map { it.groupValues[1] }.toList()
        val (width, height, count, chars) = lines[0].trim().split(Regex("\\s+")).map { it.toInt() }
        val out = canvas(width, height)
        val colors = lines.subList(1, 1 + count).associate { line ->
            val value = Regex("\\bc\\s+(#[0-9a-fA-F]+|\\w+)").find(line.drop(chars))?.groupValues?.get(1)?.lowercase() ?: "none"
            val hex = value.removePrefix("#")
            val color = if (value.startsWith("#")) when (hex.length) { 3 -> hex.map { "$it$it" }.joinToString("").toInt(16); 12 -> (hex.substring(0, 2) + hex.substring(4, 6) + hex.substring(8, 10)).toInt(16); else -> hex.take(6).toInt(16) } else NAMED[value] ?: 0x808080
            line.take(chars) to if (value == "none") 0 else color or (255 shl 24)
        }
        for (y in 0 until height) { val row = lines.getOrNull(1 + count + y) ?: break; for (x in 0 until width) out[y * width + x] = colors[row.drop(x * chars).take(chars)] ?: 0 }
        return Raster(width, height, out)
    }
}
