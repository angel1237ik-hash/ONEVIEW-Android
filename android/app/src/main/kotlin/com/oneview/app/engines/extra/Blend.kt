package com.oneview.app.engines.extra

import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reads the meshes of a Blender scene at their place in it. Every Blender file describes its own
 * layout (its "DNA"), which makes files from version 2.6 up to 5.x readable with the same code.
 */
internal class Blend(packed: ByteArray) {
    private val b = when {
        packed.be32(0) == 0x28B52FFD -> SafeZipReader.readBounded(com.github.luben.zstd.ZstdInputStream(packed.inputStream()).setContinuous(false), LIMIT)
        packed.u16(0) == 0x8B1F -> Containers.gunzip(packed)
        else -> packed
    }

    private class Block(val code: String, val struct: Int, val count: Int, val at: Int, val size: Int, val owner: Int)
    private class Field(val type: Int, val name: String, val offset: Int, val pointer: Boolean)
    private class Struct(val type: Int, val fields: Map<String, Field>)
    /** One record of a given layout inside the file. */
    private inner class Record(val struct: Struct, val at: Int, val owner: Int) {
        fun place(name: String) = struct.fields[name]?.let { at + it.offset }
        fun int(name: String) = place(name)?.let { b.i32(it) } ?: 0
        fun short(name: String) = place(name)?.let { b.u16(it).toShort().toInt() } ?: 0
        fun byte(name: String) = place(name)?.let { b.u8(it) } ?: 0
        fun floats(name: String, n: Int) = place(name)?.let { p -> FloatArray(n) { real(p + it * 4) } }
        fun link(name: String) = struct.fields[name]?.takeIf { it.pointer }?.let { find(pointer(at + it.offset), owner) }
        fun inner(name: String) = struct.fields[name]?.let { f -> structs[f.type]?.let { Record(it, at + f.offset, owner) } }
    }

    private val wide: Boolean
    private val blocks = ArrayList<Block>()
    private val global = HashMap<Long, Block>()
    /** Newer versions reuse the addresses of data blocks, which then belong to the object before them. */
    private val local = ArrayList<HashMap<Long, Block>>().apply { add(HashMap()) }

    private fun find(address: Long, owner: Int): Block? = if (address == 0L) null else local[owner][address] ?: global[address]
    private val types = ArrayList<String>()
    private val layouts = ArrayList<Struct>()
    private val structs = HashMap<Int, Struct>()

    private fun long(at: Int) = (b.i32(at).toLong() and 0xFFFFFFFFL) or (b.i32(at + 4).toLong() shl 32)
    private fun pointer(at: Int) = if (wide) long(at) else b.i32(at).toLong() and 0xFFFFFFFFL
    private fun real(at: Int) = Float.fromBits(b.i32(at))

    init {
        require(b.ascii(0, 7) == "BLENDER") { "Not a Blender file" }
        val modern = b[7].toInt().toChar().isDigit()
        wide = modern || b[7] == '-'.code.toByte()
        require(modern || b[8] == 'v'.code.toByte()) { "This old Blender file type is not supported" }
        var at = if (modern) b.ascii(7, 2).toInt() else 12
        var dna: Block? = null
        while (at + 24 <= b.size) {
            val code = b.ascii(at, 4).trimEnd('\u0000')
            if (code == "ENDB") break
            val block: Block; val address: Long
            if (code != "DATA") local.add(HashMap())
            val owner = local.size - 1
            if (modern) { val size = long(at + 16); require(size in 0..b.size) { "Damaged Blender file" }; address = long(at + 8); block = Block(code, b.i32(at + 4), long(at + 24).toInt(), at + 32, size.toInt(), owner) }
            else { address = pointer(at + 8); val p = at + if (wide) 16 else 12; block = Block(code, b.i32(p), b.i32(p + 4), p + 8, b.i32(at + 4), owner) }
            require(block.size >= 0 && block.at.toLong() + block.size <= b.size) { "Damaged Blender file" }
            blocks.add(block); local[owner][address] = block; global[address] = block
            if (code == "DNA1") dna = block
            at = block.at + block.size
        }
        readLayout(requireNotNull(dna) { "Damaged Blender file" })
    }

    private fun readLayout(dna: Block) {
        var at = dna.at + 8
        fun words(): List<String> { val n = b.i32(at); at += 4; require(n in 0..100_000) { "Damaged Blender file" }; return List(n) { var end = at; while (b[end].toInt() != 0) end++; b.ascii(at, end - at).also { at = end + 1 } } }
        fun section() { at = dna.at + ((at - dna.at + 3) and -4) + 4 }
        val names = words(); section()
        types.addAll(words()); section()
        val sizes = IntArray(types.size) { b.u16(at + it * 2) }; at += types.size * 2; section()
        val count = b.i32(at); at += 4
        repeat(count) {
            val type = b.u16(at); val n = b.u16(at + 2); at += 4
            var offset = 0
            val fields = HashMap<String, Field>()
            repeat(n) {
                val t = b.u16(at); val name = names[b.u16(at + 2)]; at += 4
                val link = name.startsWith("*") || name.startsWith("(")
                val times = Regex("\\[(\\d+)]").findAll(name).fold(1) { a, m -> a * m.groupValues[1].toInt() }
                fields[name.trim('*', '(', ')').substringBefore('[').substringBefore(')')] = Field(t, name, offset, link)
                offset += times * if (link) (if (wide) 8 else 4) else sizes[t]
            }
            Struct(type, fields).let { layouts.add(it); structs[type] = it }
        }
    }

    private fun record(block: Block, index: Int = 0): Record {
        val s = layouts[block.struct]
        return Record(s, block.at + if (block.count > 0) index * (block.size / block.count) else 0, block.owner)
    }

    private class Surface(val points: FloatArray, val corners: IntArray, val starts: IntArray, val materials: IntArray?)

    private fun surface(m: Record): Surface? {
        val points = m.int("totvert"); val faces = m.int("totpoly"); val corners = m.int("totloop")
        if (points <= 0 || faces <= 0 || corners <= 0 || faces > 2_000_000 || corners > 8_000_000) return null
        fun room(block: Block?, bytes: Long) = block?.takeIf { it.size >= bytes }
        // Since 5.0 in "attributes", since 3.x in named layers, before that in fixed lists.
        fun named(name: String, layers: String): Block? {
            m.inner("attribute_storage")?.let { storage ->
                val list = storage.link("dna_attributes")
                if (list != null) for (i in 0 until minOf(list.count, 1000)) { val a = record(list, i); if (string(a.link("name")) == name) return a.link("data")?.let { record(it).link("data") } }
            }
            val data = m.inner(layers) ?: return null
            val list = data.link("layers") ?: return null
            for (i in 0 until minOf(data.int("totlayer"), list.count)) { val l = record(list, i); if (l.place("name")?.let { b.ascii(it, 64).substringBefore('\u0000') } == name) return l.link("data") }
            return null
        }
        val place = room(named("position", "vdata"), points * 12L)
        val xyz = FloatArray(points * 3)
        if (place != null) for (i in xyz.indices) xyz[i] = real(place.at + i * 4)
        else { val v = m.link("mvert") ?: return null; val step = v.size / points; if (step < 12) return null; for (i in 0 until points) for (k in 0..2) xyz[i * 3 + k] = real(v.at + i * step + k * 4) }
        val starts = room(m.link("poly_offset_indices"), (faces + 1) * 4L)
        val first = IntArray(faces + 1)
        var materials: IntArray? = null
        if (starts != null) for (i in 0..faces) first[i] = b.i32(starts.at + i * 4)
        else {
            val p = m.link("mpoly") ?: return null; val step = p.size / faces; if (step < 10) return null
            for (i in 0 until faces) first[i] = b.i32(p.at + i * step)
            first[faces] = corners
            materials = IntArray(faces) { b.u16(p.at + it * step + 8) }
        }
        room(named("material_index", "pdata"), faces * 4L)?.let { list -> materials = IntArray(faces) { b.i32(list.at + it * 4) } }
        val loops = room(named(".corner_vert", "ldata"), corners * 4L)
        val at = IntArray(corners)
        if (loops != null) for (i in 0 until corners) at[i] = b.i32(loops.at + i * 4)
        else { val l = m.link("mloop") ?: return null; val step = l.size / corners; if (step < 4) return null; for (i in 0 until corners) at[i] = b.i32(l.at + i * step) }
        return Surface(xyz, at, first, materials)
    }

    private fun string(block: Block?) = block?.let { b.ascii(it.at, it.size).substringBefore('\u0000') }

    private fun times(a: FloatArray, c: FloatArray) = FloatArray(16) { i -> var v = 0f; for (k in 0..3) v += a[k * 4 + i % 4] * c[i / 4 * 4 + k]; v }

    private fun matrix(o: Record, depth: Int = 0): FloatArray {
        val loc = o.floats("loc", 3) ?: FloatArray(3); val size = (o.floats("size", 3) ?: o.floats("scale", 3)) ?: floatArrayOf(1f, 1f, 1f); val rot = o.floats("rot", 3) ?: FloatArray(3)
        val mode = o.short("rotmode")
        fun turn(axis: Int, angle: Float): FloatArray { val m = FloatArray(16).also { for (i in 0..3) it[i * 5] = 1f }; val p = (axis + 1) % 3; val q = (axis + 2) % 3; m[p * 5] = cos(angle); m[q * 5] = cos(angle); m[p * 4 + q] = sin(angle); m[q * 4 + p] = -sin(angle); return m }
        fun quaternion(w: Float, x: Float, y: Float, z: Float) = floatArrayOf(1 - 2 * (y * y + z * z), 2 * (x * y + w * z), 2 * (x * z - w * y), 0f, 2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x), 0f, 2 * (x * z + w * y), 2 * (y * z - w * x), 1 - 2 * (x * x + y * y), 0f, 0f, 0f, 0f, 1f)
        val m = when (mode) {
            0 -> (o.floats("quat", 4) ?: floatArrayOf(1f, 0f, 0f, 0f)).let { q -> val l = sqrt(q.sumOf { (it * it).toDouble() }).toFloat().takeIf { it > 0 } ?: 1f; quaternion(q[0] / l, q[1] / l, q[2] / l, q[3] / l) }
            -1 -> { val axis = o.floats("rotAxis", 3) ?: floatArrayOf(0f, 1f, 0f); val angle = o.floats("rotAngle", 1)?.get(0) ?: 0f; val l = sqrt(axis.sumOf { (it * it).toDouble() }).toFloat().takeIf { it > 0 } ?: 1f; val s = sin(angle / 2) / l; quaternion(cos(angle / 2), axis[0] * s, axis[1] * s, axis[2] * s) }
            else -> { val order = listOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0)).getOrElse(mode - 1) { intArrayOf(0, 1, 2) }; order.fold(FloatArray(16).also { for (i in 0..3) it[i * 5] = 1f }) { a, axis -> times(turn(axis, rot[axis]), a) } }
        }
        for (i in 0..2) for (k in 0..2) m[i * 4 + k] *= size[i]
        for (k in 0..2) m[12 + k] = loc[k]
        val parent = if (depth < 50) o.link("parent")?.let { record(it) } else null
        return if (parent == null) m else times(times(matrix(parent, depth + 1), o.floats("parentinv", 16) ?: FloatArray(16).also { for (i in 0..3) it[i * 5] = 1f }), m)
    }

    private fun colour(block: Block?): Int = block?.let { record(it) }?.let { m ->
        val c = FloatArray(3) { i -> m.floats(listOf("r", "g", "b")[i], 1)?.get(0) ?: 0.6f }
        c.fold(0) { a, v -> (a shl 8) or (Math.pow(v.coerceIn(0f, 1f).toDouble(), 1 / 2.2) * 255).toInt() }
    } ?: 0x8FB4E8

    fun content(): ExtraContent {
        val corners = ArrayList<FloatArray>(); val colours = ArrayList<IntArray>(); var total = 0
        for (block in blocks) if (block.code == "OB") runCatching {
            val o = record(block)
            if (o.short("type") != 1) return@runCatching
            val mesh = o.link("data")?.takeIf { it.code == "ME" }?.let { record(it) } ?: return@runCatching
            val s = surface(mesh) ?: return@runCatching
            val slots = mesh.link("mat")?.let { l -> List(mesh.short("totcol").coerceIn(0, l.size / if (wide) 8 else 4)) { colour(find(pointer(l.at + it * if (wide) 8 else 4), l.owner)) } }.orEmpty()
            val m = matrix(o)
            val triangles = (0 until s.starts.size - 1).sumOf { maxOf(0, s.starts[it + 1] - s.starts[it] - 2) }
            require(total + triangles <= 400_000) { "This 3D scene is too detailed to show" }
            val out = FloatArray(triangles * 9); val tint = IntArray(triangles); var t = 0
            fun put(vertex: Int, at: Int) {
                fun axis(k: Int) = m[k] * s.points[vertex * 3] + m[4 + k] * s.points[vertex * 3 + 1] + m[8 + k] * s.points[vertex * 3 + 2] + m[12 + k]
                // In Blender z points up; the viewer expects y to do so.
                out[at] = axis(0); out[at + 1] = axis(2); out[at + 2] = -axis(1)
            }
            for (f in 0 until s.starts.size - 1) for (i in s.starts[f] + 1 until s.starts[f + 1] - 1) {
                put(s.corners[s.starts[f]], t * 9); put(s.corners[i], t * 9 + 3); put(s.corners[i + 1], t * 9 + 6)
                tint[t++] = slots.getOrElse(s.materials?.get(f) ?: 0) { slots.firstOrNull() ?: 0x8FB4E8 }
            }
            corners.add(out); colours.add(tint); total += triangles
        }
        if (total > 0) {
            val all = FloatArray(total * 9); val tint = IntArray(total); var at = 0
            for (i in corners.indices) { corners[i].copyInto(all, at * 9); colours[i].copyInto(tint, at); at += colours[i].size }
            return ExtraContent.Model(Mesh(all, tint))
        }
        // A scene without plain meshes still has the small picture Blender saved.
        val small = blocks.firstOrNull { it.code == "TEST" && it.size > 8 } ?: throw IllegalArgumentException("No meshes in this Blender file")
        val w = b.i32(small.at); val h = b.i32(small.at + 4)
        require(w in 1..1024 && h in 1..1024 && small.size >= 8 + w * h * 4) { "No meshes in this Blender file" }
        return ExtraContent.Image(Raster(w, h, IntArray(w * h) { i -> val p = small.at + 8 + ((h - 1 - i / w) * w + i % w) * 4; (b.u8(p + 3) shl 24) or (b.u8(p) shl 16) or (b.u8(p + 1) shl 8) or b.u8(p + 2) }))
    }

    private companion object { const val LIMIT = 200L * 1024 * 1024 }
}
