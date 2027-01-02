package com.oneview.app.engines.extra

import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * Reads AutoCAD DWG drawings from release 13 to 2018 and later as flat line drawings.
 * The file layout follows ACadSharp, Copyright (c) 2021 Albert Domenech,
 * used under the MIT licence (see THIRD_PARTY_NOTICES.md).
 */

/** Reads DWG values, which start at any bit. */
private class Bits(val b: ByteArray, var at: Long = 0) {
    fun bit(): Int { val i = (at shr 3).toInt(); require(i < b.size && at >= 0) { "Damaged DWG file" }; return ((b[i].toInt() shr (7 - (at and 7).toInt())) and 1).also { at++ } }
    fun two() = (bit() shl 1) or bit()
    fun byte(): Int {
        val i = (at shr 3).toInt(); val s = (at and 7).toInt()
        require(at >= 0 && i < b.size - (if (s == 0) 0 else 1)) { "Damaged DWG file" }
        at += 8
        return if (s == 0) b[i].toInt() and 0xFF else ((b[i].toInt() and 0xFF shl s) or (b[i + 1].toInt() and 0xFF shr (8 - s))) and 0xFF
    }
    fun rawShort() = byte() or (byte() shl 8)
    fun rawInt() = rawShort() or (rawShort() shl 16)
    fun rawLong() = (rawInt().toLong() and 0xFFFFFFFFL) or (rawInt().toLong() shl 32)
    fun rawDouble() = Double.fromBits(rawLong())
    fun short() = when (two()) { 0 -> rawShort().toShort().toInt(); 1 -> byte(); 2 -> 0; else -> 256 }
    fun int() = when (two()) { 0 -> rawInt(); 1 -> byte(); 2 -> 0; else -> throw IllegalArgumentException("Damaged DWG file") }
    fun longLong(): Long { val n = (bit() shl 2) or two(); var v = 0L; for (i in 0 until n) v = v or (byte().toLong() shl (8 * i)); return v }
    fun double() = when (two()) { 0 -> rawDouble(); 1 -> 1.0; 2 -> 0.0; else -> throw IllegalArgumentException("Damaged DWG file") }
    fun double(other: Double): Double {
        val old = other.toRawBits()
        return when (two()) {
            0 -> other
            1 -> Double.fromBits((old and -0x100000000L) or (rawInt().toLong() and 0xFFFFFFFFL))
            2 -> { val high = rawShort().toLong(); Double.fromBits((old and -0x1000000000000L) or (high shl 32) or (rawInt().toLong() and 0xFFFFFFFFL)) }
            else -> rawDouble()
        }
    }
    fun point() = doubleArrayOf(double(), double(), double())
    fun flat() = doubleArrayOf(rawDouble(), rawDouble())
    fun thickness(modern: Boolean) = if (modern && bit() == 1) 0.0 else double()
    /** The direction an entity faces; only its sign matters in a flat view. */
    fun facing(modern: Boolean): Double = if (modern && bit() == 1) 1.0 else point()[2]
    fun modular(): Long { var v = 0L; var s = 0; while (true) { val x = byte(); v = v or ((x and 127).toLong() shl s); s += 7; if (x < 128 || s > 63) return v } }
    fun signedModular(): Long { var v = 0L; var s = 0; while (true) { val x = byte(); if (x >= 128 && s < 56) { v = v or ((x and 127).toLong() shl s); s += 7 } else { v = v or ((x and 63).toLong() shl s); return if (x and 64 != 0) -v else v } } }
    fun modularShort(): Int { var v = 0; var s = 0; while (true) { val x = rawShort(); v = v or ((x and 0x7FFF) shl s); s += 15; if (x and 0x8000 == 0 || s > 30) return v } }
    fun handle(own: Long = 0): Long {
        val form = byte(); var v = 0L
        repeat(form and 15) { v = (v shl 8) or byte().toLong() }
        return when (form shr 4) { 6 -> own + 1; 8 -> own - 1; 0xA -> own + v; 0xC -> own - v; else -> v }
    }
}

class DwgReader private constructor(private val b: ByteArray) {
    private val version = b.ascii(2, 4).toIntOrNull() ?: 0
    private val modern = version >= 1015
    private val unicode = version >= 1021
    private val charset = runCatching { charset(CODE_PAGES[b.u16(0x13)] ?: "windows-1252") }.getOrDefault(Charsets.ISO_8859_1)

    private class Item(val type: Int, val handle: Long, val owner: Long, val mode: Int, val layer: Long, val colour: String?, val draw: (LineDrawing, Map2, String) -> Unit)

    /** Moves points from a block into the drawing. */
    private class Map2(val a: Double, val b: Double, val c: Double, val d: Double, val x: Double, val y: Double) {
        fun at(px: Double, py: Double) = doubleArrayOf(a * px + c * py + x, b * px + d * py + y)
        fun then(i: Map2) = Map2(a * i.a + c * i.b, b * i.a + d * i.b, a * i.c + c * i.d, b * i.c + d * i.d, a * i.x + c * i.y + x, b * i.x + d * i.y + y)
        val scale get() = hypot(a, b)
    }

    private val children = HashMap<Long, ArrayList<Item>>()
    private val model = ArrayList<Item>()
    private val paper = ArrayList<Item>()
    private val hidden = HashSet<Long>()
    private val layerColours = HashMap<Long, String>()
    private val basePoints = HashMap<Long, DoubleArray>()
    private val points = HashMap<Long, ArrayList<DoubleArray>>()
    private var drawn = 0

    private fun read(): String {
        require(version in 1012..1032) { "This DWG version is not supported" }
        val objects: ByteArray; val map: ByteArray
        when {
            version < 1018 -> {
                val records = (0 until b.i32(0x15).coerceIn(0, 20)).associate { b.u8(0x19 + it * 9) to (b.i32(0x1A + it * 9) to b.i32(0x1E + it * 9)) }
                val (at, size) = requireNotNull(records[2]) { "Damaged DWG file" }
                require(at >= 0 && size >= 0 && at.toLong() + size <= b.size) { "Damaged DWG file" }
                objects = b; map = b.copyOfRange(at, at + size)
            }
            version == 1021 -> Release2007(b).let { objects = it.section("AcDb:AcDbObjects"); map = it.section("AcDb:Handles") }
            else -> Release2004(b).let { objects = it.section("AcDb:AcDbObjects"); map = it.section("AcDb:Handles") }
        }
        var at = 0
        var left = 400_000
        while (at + 2 < map.size) {
            val size = map.be16(at)
            if (size <= 2) break
            val r = Bits(map, (at + 2) * 8L)
            val end = (at + size) * 8L
            var handle = 0L; var place = 0L
            while (r.at < end && left-- > 0) {
                handle += r.modular(); place += r.signedModular()
                // A damaged or unknown object must not hide the rest of the drawing.
                if (place in 0 until objects.size) runCatching { item(objects, place) }
            }
            at += size + 2
        }
        val out = LineDrawing()
        val top = model.ifEmpty { paper }
        draw(top, out, Map2(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), 0, null)
        require(drawn > 0) { "Nothing to draw" }
        return out.toSvg()
    }

    private fun draw(list: List<Item>, out: LineDrawing, map: Map2, depth: Int, outer: String?) {
        for (i in list) {
            if (i.layer in hidden || drawn > 300_000) continue
            drawn++
            val own = when (i.colour) { null -> layerColours[i.layer]; "block" -> outer; else -> i.colour }
            i.draw(out, map, own ?: outer ?: PLAIN)
            pending?.let { p -> pending = null; if (depth < 12) draw(children[p.block].orEmpty(), out, p.map, depth + 1, own) }
        }
    }

    private class Pending(val block: Long, val map: Map2)
    private var pending: Pending? = null

    private fun item(o: ByteArray, place: Long) {
        val r = Bits(o, place * 8)
        val size = r.modularShort()
        if (size <= 0) return
        val handles = Bits(o); var text: Bits = r
        if (version >= 1024) { val n = r.modular(); handles.at = r.at + size * 8L - n; text = strings(o, handles.at - 1) }
        val start = r.at
        val type = if (version >= 1024) when (r.two()) { 0 -> r.byte(); 1 -> 0x1F0 + r.byte(); else -> r.rawShort() } else r.short()
        if (type !in KNOWN) return
        if (version in 1015..1023) { val n = r.rawInt(); handles.at = start + n; if (version == 1021) text = strings(o, handles.at - 1) }
        val own = r.handle()
        while (true) { val n = r.short(); if (n == 0) break; r.handle(); r.at += n * 8L }

        fun string(): String {
            val n = text.short()
            if (n !in 1..32_000) return ""
            return if (unicode) String(CharArray(n) { text.rawShort().toChar() }) else String(ByteArray(n) { text.byte().toByte() }, charset)
        }
        fun colour(index: Int): String? = when (index) { 0 -> "block"; 256 -> null; else -> aci(index) }

        if (type == LAYER || type == BLOCK_HEADER) {
            if (version < 1015) handles.at = start + r.rawInt()
            handles.handle(own)
            reactors(r, handles)
            string()
            if (version >= 1021) r.short() else { r.bit(); r.short(); r.bit() }
            if (type == LAYER) {
                val off = if (modern) r.short() and 3 != 0 else { val frozen = r.bit(); val isOff = r.bit(); r.bit(); r.bit(); frozen + isOff > 0 }
                val index = r.short()
                val c = if (version >= 1018) { val rgb = r.int(); if (rgb ushr 24 == 0xC3) aci(rgb and 0xFF) else if (rgb ushr 24 == 0xC2) rgb(rgb) else aci(index) } else { if (index < 0) hidden.add(own); aci(Math.abs(index)) }
                if (off) hidden.add(own)
                layerColours[own] = c
            } else {
                r.bit(); r.bit(); val outside = r.bit() + r.bit()
                if (modern) r.bit()
                if (version >= 1018 && outside == 0) r.int()
                basePoints[own] = r.point()
            }
            return
        }

        if (r.bit() == 1) { val n = if (version >= 1024) r.longLong() else r.rawInt().toLong(); r.at += n * 8 }
        if (version < 1015) handles.at = start + r.rawInt()
        val mode = r.two()
        val owner = if (mode == 0) handles.handle(own) else 0
        reactors(r, handles)
        var layer = 0L
        if (!modern) { layer = handles.handle(); if (r.bit() == 0) handles.handle() }
        if (version < 1018 && r.bit() == 0) { handles.handle(); handles.handle() }
        val raw = r.short()
        var tint = colour(if (version >= 1018) raw and 0xFFF else raw)
        if (version >= 1018) {
            if (raw and 0x4000 != 0) handles.handle() else if (raw and 0x8000 != 0) tint = rgb(r.int())
            if (raw and 0x2000 != 0) r.int()
        }
        r.double()
        if (modern) {
            layer = handles.handle()
            if (r.two() == 3) handles.handle()
            if (unicode) { if (r.two() == 3) handles.handle(); r.byte() }
            if (r.two() == 3) handles.handle()
            if (version >= 1024) repeat(3) { if (r.bit() == 1) handles.handle() }
        }
        val invisible = r.short() and 1 == 1
        if (modern) r.byte()
        if (invisible) return

        fun add(draw: (LineDrawing, Map2, String) -> Unit) { Item(type, own, owner, mode, layer, tint, draw).let { i -> when (mode) { 2 -> model.add(i); 1 -> paper.add(i); else -> children.getOrPut(owner) { ArrayList() }.add(i) } } }
        fun line(path: List<DoubleArray>, closed: Boolean = false, mirror: Boolean = false) = add { out, m, c -> out.line(path.map { m.at(if (mirror) -it[0] else it[0], it[1]) }, closed, c) }
        fun round(x: Double, y: Double, radius: Double, from: Double, to: Double): List<DoubleArray> {
            val end = if (to <= from) to + 2 * Math.PI else to
            return (0..48).map { val t = from + (end - from) * it / 48; doubleArrayOf(x + radius * cos(t), y + radius * sin(t)) }
        }

        when (type) {
            LINE -> if (modern) {
                val level = r.bit(); val x = r.rawDouble(); val x2 = r.double(x); val y = r.rawDouble(); val y2 = r.double(y)
                if (level == 0) { val z = r.rawDouble(); r.double(z) }
                line(listOf(doubleArrayOf(x, y), doubleArrayOf(x2, y2)))
            } else line(listOf(r.point(), r.point()))
            CIRCLE, ARC -> {
                val c = r.point(); val radius = r.double(); r.thickness(modern); val face = r.facing(modern)
                if (type == CIRCLE) line(round(c[0], c[1], radius, 0.0, 2 * Math.PI), true, face < 0)
                else { val from = r.double(); val to = r.double(); line(round(c[0], c[1], radius, from, to), false, face < 0) }
            }
            ELLIPSE -> {
                val c = r.point(); val axis = r.point(); val face = if (r.point()[2] < 0) -1 else 1; val ratio = r.double(); val from = r.double(); var to = r.double()
                if (to <= from) to += 2 * Math.PI
                line((0..48).map { val t = from + (to - from) * it / 48; doubleArrayOf(c[0] + axis[0] * cos(t) - face * axis[1] * ratio * sin(t), c[1] + axis[1] * cos(t) + face * axis[0] * ratio * sin(t)) })
            }
            POINT -> Unit
            LWPOLYLINE -> {
                val f = r.short()
                if (f and 4 != 0) r.double(); if (f and 8 != 0) r.double(); if (f and 2 != 0) r.double()
                val mirror = f and 1 != 0 && r.point()[2] < 0
                val n = r.int(); val bulges = if (f and 16 != 0) r.int() else 0
                if (f and 0x400 != 0) r.int(); if (f and 0x20 != 0) r.int()
                require(n in 1..200_000 && bulges in 0..n) { "Damaged DWG file" }
                val p = ArrayList<DoubleArray>(n); p.add(r.flat())
                for (i in 1 until n) p.add(if (modern) doubleArrayOf(r.double(p[i - 1][0]), r.double(p[i - 1][1])) else r.flat())
                val curve = DoubleArray(n) { if (it < bulges) r.double() else 0.0 }
                line(bulged(p, curve, f and 0x200 != 0), f and 0x200 != 0, mirror)
            }
            SPLINE -> {
                var kind = r.int()
                if (version >= 1027) { val flags = r.int(); val parameter = r.int(); kind = if (parameter == 15 || flags and 1 == 0) 1 else 2 }
                val degree = r.int()
                if (kind == 2) {
                    r.double(); r.point(); r.point()
                    val n = r.int(); require(n in 1..100_000) { "Damaged DWG file" }
                    line(List(n) { r.point() })
                } else {
                    val rational = r.bit() == 1; r.bit(); r.bit(); r.double(); r.double()
                    val knots = r.int(); val n = r.int(); val weighted = r.bit() == 1
                    require(knots in 0..100_000 && n in 1..100_000) { "Damaged DWG file" }
                    val k = DoubleArray(knots) { r.double() }
                    val p = List(n) { r.point().let { q -> doubleArrayOf(q[0], q[1], if (weighted || rational && weighted) r.double() else 1.0) } }
                    line(curve(p, k, degree))
                }
            }
            SOLID, TRACE -> { r.thickness(modern); r.double(); val p = List(4) { r.flat() }; line(listOf(p[0], p[1], p[3], p[2]), true) }
            FACE -> {
                val p = ArrayList<DoubleArray>()
                if (modern) {
                    r.bit(); val level = r.bit() == 1; p.add(doubleArrayOf(r.rawDouble(), r.rawDouble(), if (level) 0.0 else r.rawDouble()))
                    repeat(3) { val q = p.last(); p.add(doubleArrayOf(r.double(q[0]), r.double(q[1]), r.double(q[2]))) }
                } else repeat(4) { p.add(r.point()) }
                line(p, true)
            }
            POLYLINE, POLYLINE_3D -> {
                val closed = if (type == POLYLINE) r.short() and 1 == 1 else { r.byte(); r.byte() and 1 == 1 }
                add { out, m, c -> points[own]?.let { v -> out.line(bulged(v, DoubleArray(v.size) { v[it][2] }, closed).map { m.at(it[0], it[1]) }, closed, c) } }
            }
            VERTEX, VERTEX_3D -> {
                val flags = r.byte(); val p = r.point(); var bulge = 0.0
                // Control points of a smoothed line are not part of its path.
                if (type == VERTEX) { if (flags and 16 != 0) return; if (r.double() >= 0) r.double(); bulge = r.double() }
                points.getOrPut(owner) { ArrayList() }.add(doubleArrayOf(p[0], p[1], bulge))
            }
            TEXT, ATTRIBUTE -> {
                val p: DoubleArray; var turn = 0.0; val height: Double
                if (modern) {
                    val f = r.byte()
                    if (f and 1 == 0) r.rawDouble()
                    p = r.flat()
                    if (f and 2 == 0) { r.double(p[0]); r.double(p[1]) }
                    r.facing(true); r.thickness(true)
                    if (f and 4 == 0) r.rawDouble()
                    if (f and 8 == 0) turn = r.rawDouble()
                    height = r.rawDouble()
                    if (f and 16 == 0) r.rawDouble()
                } else { r.double(); p = r.flat(); r.flat(); r.point(); r.double(); r.double(); turn = r.double(); height = r.double(); r.double() }
                val words = plain(string())
                add { out, m, c -> m.at(p[0], p[1]).let { q -> out.label(q[0], q[1], words, height * m.scale, c, Math.toDegrees(turn + kotlin.math.atan2(m.b, m.a))) } }
            }
            MTEXT -> {
                val p = r.point(); r.point(); val along = r.point(); r.double(); if (unicode) r.double()
                val height = r.double(); val anchor = r.short(); r.short(); r.double(); r.double()
                val lines = plain(string()).lines()
                val turn = kotlin.math.atan2(along[1], along[0])
                val first = when ((anchor - 1) / 3) { 0 -> -1.0; 1 -> (lines.size - 1) * 0.8 - 0.4; else -> (lines.size - 1) * 1.6 }
                lines.forEachIndexed { n, words -> if (words.isNotBlank()) add { out, m, c ->
                    val down = (first - n * 1.6) * height
                    m.at(p[0] - sin(turn) * down, p[1] + cos(turn) * down).let { q -> out.label(q[0], q[1], words, height * m.scale, c, Math.toDegrees(turn + kotlin.math.atan2(m.b, m.a)), (anchor - 1).coerceAtLeast(0) % 3) }
                } }
            }
            INSERT, MINSERT -> {
                val p = r.point()
                var sx = 1.0; var sy = 1.0
                if (modern) when (r.two()) { 0 -> { sx = r.rawDouble(); sy = r.double(sx); r.double(sx) }; 1 -> { sy = r.double(1.0); r.double(1.0) }; 2 -> { sx = r.rawDouble(); sy = sx } }
                else { sx = r.double(); sy = r.double(); r.double() }
                val turn = r.double(); val face = if (r.point()[2] < 0) -1.0 else 1.0
                val block = handles.handle()
                val attributes = own
                add { _, m, _ ->
                    val base = basePoints[block] ?: doubleArrayOf(0.0, 0.0)
                    val inside = Map2(face * cos(turn) * sx, sin(turn) * sx, -face * sin(turn) * sy, cos(turn) * sy, face * p[0], p[1]).then(Map2(1.0, 0.0, 0.0, 1.0, -base[0], -base[1]))
                    pending = Pending(block, m.then(inside))
                }
                // Block labels filled in by the user hang on the insert itself.
                if (r.bit() == 1) add { _, m, _ -> pending = Pending(attributes, m) }
            }
            // A dimension is stored with a ready-made block that shows it.
            in DIMENSION -> { handles.handle(); val block = handles.handle(); add { _, m, _ -> pending = Pending(block, m) } }
        }
    }

    private fun reactors(r: Bits, handles: Bits) {
        val n = r.int()
        require(n in 0..100_000) { "Damaged DWG file" }
        repeat(n) { handles.handle() }
        if (version < 1018 || r.bit() == 0) handles.handle()
        if (version >= 1027) r.bit()
    }

    /** Finds where the text of an object starts; it is stored back to front before [flag]. */
    private fun strings(o: ByteArray, flag: Long): Bits {
        val r = Bits(o, flag)
        if (r.bit() == 0) return Bits(ByteArray(2) { 0x80.toByte() })
        var at = flag - 16
        r.at = at
        var size = r.rawShort()
        if (size and 0x8000 != 0) { at -= 16; r.at = at; size = (size and 0x7FFF) or (r.rawShort() shl 15) }
        return Bits(o, at - size)
    }

    private fun bulged(p: List<DoubleArray>, bulge: DoubleArray, closed: Boolean): List<DoubleArray> {
        if (bulge.all { it == 0.0 }) return p
        val out = ArrayList<DoubleArray>()
        for (i in p.indices) {
            out.add(p[i])
            val k = bulge[i]
            if (k == 0.0 || (i == p.size - 1 && !closed)) continue
            val q = p[(i + 1) % p.size]
            val dx = q[0] - p[i][0]; val dy = q[1] - p[i][1]
            val push = (1 / k - k) / 4
            val cx = (p[i][0] + q[0]) / 2 - dy * push; val cy = (p[i][1] + q[1]) / 2 + dx * push
            val from = kotlin.math.atan2(p[i][1] - cy, p[i][0] - cx); val radius = hypot(p[i][0] - cx, p[i][1] - cy)
            for (s in 1..11) { val t = from + 4 * atan(k) * s / 12; out.add(doubleArrayOf(cx + radius * cos(t), cy + radius * sin(t))) }
        }
        return out
    }

    /** Points along a smooth curve given by control points (De Boor's method). */
    private fun curve(p: List<DoubleArray>, k: DoubleArray, degree: Int): List<DoubleArray> {
        if (degree !in 1..10 || k.size < p.size + degree + 1 || p.size <= degree) return p
        val from = k[degree]; val to = k[p.size]
        if (to <= from) return p
        val steps = (p.size * 8).coerceIn(16, 2_000)
        return (0..steps).map { n ->
            val t = from + (to - from) * n / steps
            var span = degree
            while (span < p.size - 1 && t >= k[span + 1]) span++
            val d = Array(degree + 1) { j -> p[span - degree + j].let { q -> doubleArrayOf(q[0] * q[2], q[1] * q[2], q[2]) } }
            for (r in 1..degree) for (j in degree downTo r) {
                val low = k[span - degree + j]; val gap = k[span + 1 + j - r] - low
                val a = if (gap == 0.0) 0.0 else (t - low) / gap
                for (c in 0..2) d[j][c] = (1 - a) * d[j - 1][c] + a * d[j][c]
            }
            d[degree].let { q -> if (q[2] == 0.0) p[span] else doubleArrayOf(q[0] / q[2], q[1] / q[2]) }
        }
    }

    private fun plain(s: String) = s.replace("\\P", "\n").replace(Regex("\\\\U\\+([0-9A-Fa-f]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace(Regex("\\\\[ACcFfHhQqTtWpS]([^;\\\\]*);")) { if (it.value[1] == 'S') it.groupValues[1].replace('#', '/').replace('^', ' ') else "" }
        .replace(Regex("\\\\[LlOoKk]|(?<!\\\\)[{}]"), "").replace("\\~", " ").replace("\\", "")
        .replace("%%d", "°", true).replace("%%p", "±", true).replace("%%c", "⌀", true).replace(Regex("%%[uo]", RegexOption.IGNORE_CASE), "")

    private fun rgb(v: Int): String = String.format("#%06X", v and 0xFFFFFF).let { if (it == "#FFFFFF" || it == "#000000") PLAIN else it }

    /** AutoCAD's numbered colours; white and grey tones become the app's line colour. */
    private fun aci(i: Int): String = when (i) {
        1 -> "#EF4444"; 2 -> "#CA8A04"; 3 -> "#16A34A"; 4 -> "#0891B2"; 5 -> "#2563EB"; 6 -> "#C026D3"
        in 10..249 -> {
            val light = doubleArrayOf(1.0, 0.8, 0.65, 0.5, 0.35)[(i % 10) / 2]; val hue = (i / 10 - 1) * 15 / 60.0
            fun part(n: Double): Int { val k = (n + hue) % 6; val v = light * (1 - (if (i % 2 == 1) 0.5 else 1.0) * maxOf(0.0, minOf(k, 4 - k, 1.0))); return (v * 255).toInt() }
            String.format("#%02X%02X%02X", part(5.0), part(3.0), part(1.0))
        }
        else -> PLAIN
    }

    companion object {
        private const val TEXT = 1; private const val ATTRIBUTE = 2; private const val INSERT = 7; private const val MINSERT = 8
        private const val VERTEX = 0x0A; private const val VERTEX_3D = 0x0B; private const val POLYLINE = 0x0F; private const val POLYLINE_3D = 0x10
        private const val ARC = 0x11; private const val CIRCLE = 0x12; private const val LINE = 0x13; private val DIMENSION = 0x14..0x1A
        private const val POINT = 0x1B; private const val FACE = 0x1C; private const val SOLID = 0x1F; private const val TRACE = 0x20
        private const val ELLIPSE = 0x23; private const val SPLINE = 0x24; private const val MTEXT = 0x2C
        private const val BLOCK_HEADER = 0x31; private const val LAYER = 0x33; private const val LWPOLYLINE = 0x4D
        private val KNOWN = setOf(TEXT, ATTRIBUTE, INSERT, MINSERT, VERTEX, VERTEX_3D, POLYLINE, POLYLINE_3D, ARC, CIRCLE, LINE, FACE, SOLID, TRACE, ELLIPSE, SPLINE, MTEXT, BLOCK_HEADER, LAYER, LWPOLYLINE) + DIMENSION
        private val CODE_PAGES = mapOf(28 to "windows-874", 29 to "windows-1250", 30 to "windows-1251", 31 to "windows-1252", 32 to "windows-1253", 33 to "windows-1254", 34 to "windows-1255", 35 to "windows-1256", 36 to "windows-1257", 38 to "windows-31j", 39 to "GBK", 40 to "x-windows-949", 41 to "Big5")
        private const val PLAIN = "#3B82F6"

        /** The drawing as SVG. */
        fun drawing(b: ByteArray): String = DwgReader(b).read()

        /** The small picture AutoCAD saves inside the file, as a BMP or PNG. */
        fun preview(b: ByteArray): ByteArray? {
            val at = b.i32(0x0D)
            if (at !in 1..b.size - 32) return null
            for (i in 0 until b.u8(at + 20)) {
                val entry = at + 21 + i * 9
                if (entry + 9 > b.size) return null
                val start = b.i32(entry + 1); val size = b.i32(entry + 5)
                if (start < 0 || size <= 40 || start.toLong() + size > b.size) continue
                if (b.u8(entry) == 6) return b.copyOfRange(start, start + size)
                if (b.u8(entry) != 2) continue
                // The stored bitmap lacks the 14-byte file header.
                val bits = b.u16(start + 14); val used = b.i32(start + 32)
                val offset = 14 + b.i32(start) + if (bits <= 8) 4 * (if (used in 1..256) used else 1 shl bits) else 0
                val out = ByteArray(14 + size)
                out[0] = 'B'.code.toByte(); out[1] = 'M'.code.toByte()
                for (k in 0..3) { out[2 + k] = (out.size shr (8 * k)).toByte(); out[10 + k] = (offset shr (8 * k)).toByte() }
                System.arraycopy(b, start, out, 14, size)
                return out
            }
            return null
        }
    }
}

/** The page container of releases 2004, 2010, 2013 and 2018. */
private class Release2004(private val b: ByteArray) {
    private class Page(val number: Int, val offset: Long)
    private class Section(val size: Long, val pageSize: Int, val packed: Boolean, val pages: List<Page>)

    private val places = HashMap<Int, Int>()
    private val sections = HashMap<String, Section>()

    init {
        require(b.size > 0x100) { "Damaged DWG file" }
        // The header is hidden behind a fixed series of random numbers.
        var seed = 1
        val head = ByteArray(0x6C) { seed = seed * 0x343FD + 0x269EC3; (b[0x80 + it].toInt() xor (seed ushr 16)).toByte() }
        val map = systemPage(head.i32(0x54) + 0x100)
        var i = 0; var at = 0x100
        while (i + 8 <= map.size) {
            val number = map.i32(i); val size = map.i32(i + 4)
            i += 8
            if (number >= 0) places[number] = at else i += 16
            at += size
        }
        val list = systemPage(requireNotNull(places[head.i32(0x5C)]) { "Damaged DWG file" })
        i = 20
        repeat(list.i32(0).coerceIn(0, 100)) {
            if (i + 96 > list.size) return@repeat
            val count = list.i32(i + 8)
            val name = list.ascii(i + 32, 64).substringBefore('\u0000')
            val pages = ArrayList<Page>()
            for (p in 0 until count) { val e = i + 96 + p * 16; if (count < 0 || e + 16 > list.size) break; pages.add(Page(list.i32(e), Bits(list, (e + 8) * 8L).rawLong())) }
            sections[name] = Section(Bits(list, i * 8L).rawLong(), list.i32(i + 12), list.i32(i + 20) == 2, pages)
            i += 96 + maxOf(count, 0) * 16
        }
    }

    private fun systemPage(at: Int): ByteArray {
        require(at in 0..b.size - 20) { "Damaged DWG file" }
        val size = b.i32(at + 4)
        require(size in 0..50_000_000) { "Damaged DWG file" }
        return ByteArray(size).also { unpack(at + 20, it, 0, size) }
    }

    fun section(name: String): ByteArray {
        val s = requireNotNull(sections[name]) { "This DWG file has no drawing data" }
        require(s.size in 0..200_000_000 && s.pageSize > 0) { "DWG file is too large" }
        val out = ByteArray(s.size.toInt())
        for (p in s.pages) {
            val at = places[p.number] ?: continue
            if (at + 32 > b.size || p.offset !in 0 until s.size) continue
            val packed = b.i32(at + 8) xor (0x4164536B xor at)
            val room = minOf(s.pageSize.toLong(), s.size - p.offset).toInt()
            if (s.packed) unpack(at + 32, out, p.offset.toInt(), room)
            else System.arraycopy(b, at + 32, out, p.offset.toInt(), minOf(packed, room, b.size - at - 32).coerceAtLeast(0))
        }
        return out
    }

    private fun unpack(from: Int, out: ByteArray, start: Int, room: Int) {
        var i = from; var o = start; val end = start + room
        fun next(): Int { require(i < b.size) { "Damaged DWG file" }; return b[i++].toInt() and 0xFF }
        fun long(low: Int, full: Int): Int { if (low != 0) return low; var n = 0; while (true) { val x = next(); if (x != 0) return n + full + x; n += 255 } }
        fun copy(n: Int) { repeat(n) { val x = next(); if (o < end) out[o++] = x.toByte() } }
        var op = next()
        if (op > 0x11) { copy(op - 17); op = next() }
        if (op and 0xF0 == 0) { copy(long(op and 15, 15) + 3); op = next() }
        while (op != 0x11 && o < end) {
            var size: Int; var back = 0; var literal: Int
            if (op < 0x10 || op >= 0x40) { size = (op shr 4) - 1; back = (((op shr 2) and 3) or (next() shl 2)) + 1; literal = op and 3 }
            else {
                val far = op < 0x20
                size = (if (far) long(op and 7, 7) else long(op and 31, 31)) + 2
                val first = next(); back = (first shr 2) or (next() shl 6)
                back += if (far) ((op and 8) shl 11) + 0x4000 else 1
                literal = first and 3
            }
            require(back <= o - start) { "Damaged DWG file" }
            while (size-- > 0 && o < end) { out[o] = out[o - back]; o++ }
            if (literal == 0) { op = next(); if (op and 0xF0 == 0) { copy(long(op and 15, 15) + 3); op = next() } }
            else { copy(literal); op = next() }
        }
    }
}

/** The page container used only by release 2007. */
private class Release2007(private val b: ByteArray) {
    private class Page(val number: Int, val offset: Long, val size: Long, val packed: Long)
    private class Section(val size: Long, val encoding: Long, val pages: List<Page>)

    private val places = HashMap<Int, Pair<Int, Int>>()
    private val sections = HashMap<String, Section>()

    init {
        require(b.size > 0x480) { "Damaged DWG file" }
        val head = spread(b.copyOfRange(0x80, 0x480), 3, 239)
        val h = Bits(unpack(head, 32, head.i32(24), 0x110))
        val v = LongArray(34) { h.rawLong() }
        val map = Bits(page(v[7], v[10], v[11], v[3]))
        var at = 0L
        while (map.at + 128 <= map.b.size * 8L) { val size = map.rawLong(); places[Math.abs(map.rawLong()).toInt()] = at.toInt() to size.toInt(); at += size }
        val list = Bits(page(requireNotNull(places[v[24].toInt()]) { "Damaged DWG file" }.first.toLong(), v[22], v[25], v[27]))
        while (list.at + 512 <= list.b.size * 8L) {
            val size = list.rawLong(); list.rawLong(); list.rawLong(); list.rawLong()
            val letters = list.rawLong().toInt(); list.rawLong(); val encoding = list.rawLong(); val count = list.rawLong().toInt()
            require(letters in 0..1000 && count in 0..100_000) { "Damaged DWG file" }
            val name = CharArray(letters / 2) { list.rawShort().toChar() }.concatToString().replace("\u0000", "")
            sections[name] = Section(size, encoding, List(count) { val o = list.rawLong(); list.rawLong(); val n = list.rawLong().toInt(); val full = list.rawLong(); val packed = list.rawLong(); list.rawLong(); list.rawLong(); Page(n, o, full, packed) })
        }
    }

    private fun page(offset: Long, packed: Long, size: Long, repeat: Long): ByteArray {
        require(packed in 0..b.size && size in 0..100_000_000 && repeat in 1..1000) { "Damaged DWG file" }
        val total = ((packed + 7) and -8L) * repeat
        val blocks = ((total + 238) / 239).toInt()
        val at = 0x480 + offset
        require(at >= 0 && at < b.size) { "Damaged DWG file" }
        return unpack(spread(b.copyOfRange(at.toInt(), minOf(b.size.toLong(), at + blocks * 255L).toInt()), blocks, 239), 0, packed.toInt(), size.toInt())
    }

    /** Collects the data bytes, leaving out those that only repair damage. */
    private fun spread(from: ByteArray, blocks: Int, size: Int) = ByteArray(blocks * size).also { out -> for (i in 0 until blocks) for (k in 0 until size) { val p = i + k * blocks; if (p < from.size) out[i * size + k] = from[p] } }

    fun section(name: String): ByteArray {
        val s = requireNotNull(sections[name]) { "This DWG file has no drawing data" }
        val total = s.pages.maxOfOrNull { it.offset + it.size } ?: 0
        require(total in 0..200_000_000) { "DWG file is too large" }
        val out = ByteArray(total.toInt())
        for (p in s.pages) {
            val (at, size) = places[p.number] ?: continue
            val from = 0x480L + at
            if (size < 0 || from + size > b.size || p.offset < 0) continue
            var data = b.copyOfRange(from.toInt(), from.toInt() + size)
            if (s.encoding == 4L) { val blocks = ((((p.packed + 7) and -8L) + 250) / 251).toInt(); data = spread(data, blocks, 251) }
            if (p.packed != p.size) data = unpack(data, 0, p.packed.toInt(), p.size.toInt())
            System.arraycopy(data, 0, out, p.offset.toInt(), minOf(p.size.toInt(), data.size))
        }
        return out
    }

    private fun unpack(s: ByteArray, from: Int, length: Int, size: Int): ByteArray {
        val out = ByteArray(size); var i = from; val end = minOf(s.size, from + length); var o = 0
        fun next(): Int { require(i < s.size) { "Damaged DWG file" }; return s[i++].toInt() and 0xFF }
        var op = next(); var count = 0; var back = 0
        fun instruction() { when (op shr 4) {
            0 -> { count = (op and 15) + 0x13; back = next(); op = next(); count += (op shr 3) and 16; back += ((op and 0x78) shl 5) + 1 }
            1 -> { count = (op and 15) + 3; back = next(); op = next(); back += ((op and 0xF8) shl 5) + 1 }
            2 -> { back = next(); back = back or (next() shl 8); count = op and 7
                if (op and 8 == 0) { op = next(); count += op and 0xF8 } else { back++; count += next() shl 3; op = next(); count += ((op and 0xF8) shl 8) + 0x100 } }
            else -> { count = op shr 4; back = op and 15; op = next(); back += ((op and 0xF8) shl 1) + 1 }
        } }
        if (op and 0xF0 == 0x20) { i += 2; count = next() and 7 }
        while (i < end) {
            if (count == 0) { count = op + 8; if (count == 0x17) { var n = next(); count += n; if (n == 0xFF) do { n = next() or (next() shl 8); count += n } while (n == 0xFFFF) } }
            require(i + count <= s.size && o + count <= size) { "Damaged DWG file" }
            shuffled(s, i, out, o, count); i += count; o += count
            if (i >= end) break
            count = 0; op = next(); instruction()
            while (true) {
                require(back in 1..o) { "Damaged DWG file" }
                repeat(count) { if (o < size) { out[o] = out[o - back]; o++ } }
                count = op and 7
                if (count != 0 || i >= end) break
                op = next()
                if (op shr 4 == 0) break
                if (op shr 4 == 15) op = op and 15
                instruction()
            }
        }
        return out
    }

    /** Plain bytes are stored in groups taken from the far end first. */
    private fun shuffled(s: ByteArray, from: Int, d: ByteArray, to: Int, size: Int) {
        var at = from; var o = to; var left = size
        while (left >= 32) { for (q in intArrayOf(24, 16, 8, 0)) { System.arraycopy(s, at + q, d, o, 8); o += 8 }; at += 32; left -= 32 }
        for (group in GROUPS[left]) { val n = group and 0xFF; val p = at + (group shr 8); if (n in 2..3) for (k in 0 until n) d[o + k] = s[p + n - 1 - k] else System.arraycopy(s, p, d, o, n); o += n }
    }

    private companion object {
        /** For each length: where a group starts (times 256) plus its size. */
        val GROUPS = arrayOf(
            intArrayOf(),
            intArrayOf(1),
            intArrayOf(2),
            intArrayOf(3),
            intArrayOf(4),
            intArrayOf(1025, 4),
            intArrayOf(1281, 260, 1),
            intArrayOf(1282, 260, 1),
            intArrayOf(8),
            intArrayOf(2049, 8),
            intArrayOf(2305, 264, 1),
            intArrayOf(2306, 264, 1),
            intArrayOf(2052, 8),
            intArrayOf(3073, 2052, 8),
            intArrayOf(3329, 2308, 264, 1),
            intArrayOf(3330, 2308, 264, 1),
            intArrayOf(2056, 8),
            intArrayOf(2312, 2049, 8),
            intArrayOf(4353, 2312, 264, 1),
            intArrayOf(4099, 2056, 8),
            intArrayOf(4100, 2056, 8),
            intArrayOf(5121, 4100, 2056, 8),
            intArrayOf(5122, 4100, 2056, 8),
            intArrayOf(5123, 4100, 2056, 8),
            intArrayOf(4104, 2056, 8),
            intArrayOf(4360, 4097, 2056, 8),
            intArrayOf(6401, 4360, 4097, 2056, 8),
            intArrayOf(6402, 4360, 4097, 2056, 8),
            intArrayOf(6148, 4104, 2056, 8),
            intArrayOf(7169, 6148, 4104, 2056, 8),
            intArrayOf(7170, 6148, 4104, 2056, 8),
            intArrayOf(7681, 6660, 4616, 2568, 520, 2)
        )
    }
}
