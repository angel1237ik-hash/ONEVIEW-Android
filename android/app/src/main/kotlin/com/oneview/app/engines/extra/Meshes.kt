package com.oneview.app.engines.extra

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.InflaterInputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Triangles as 9 floats each (x, y, z of three corners) with one 0xRRGGBB colour per triangle. */
class Mesh(val corners: FloatArray, val colors: IntArray) {
    val triangleCount get() = corners.size / 9
}

/** 3D model formats, read into plain triangles. */
object MeshParsers {

    private const val MAX_TRIANGLES = 400_000
    private const val DEFAULT_COLOR = 0x8FB4E8

    private class Builder {
        val points = ArrayList<FloatArray>()
        var corners = FloatArray(9 * 1024)
        var colors = IntArray(1024)
        var count = 0
        fun triangle(a: FloatArray, b: FloatArray, c: FloatArray, color: Int = DEFAULT_COLOR) {
            require(count < MAX_TRIANGLES) { "This 3D model is too detailed to show" }
            if (count == colors.size) { corners = corners.copyOf(corners.size * 2); colors = colors.copyOf(colors.size * 2) }
            for (i in 0..2) { corners[count * 9 + i] = a[i]; corners[count * 9 + 3 + i] = b[i]; corners[count * 9 + 6 + i] = c[i] }
            colors[count++] = color and 0xFFFFFF
        }
        fun face(indices: List<Int>, color: Int = DEFAULT_COLOR) {
            val valid = indices.mapNotNull { points.getOrNull(it) }
            for (i in 1 until valid.size - 1) triangle(valid[0], valid[i], valid[i + 1], color)
        }
        fun build(): Mesh {
            require(count > 0) { "No surfaces in this 3D model" }
            return Mesh(corners.copyOf(count * 9), colors.copyOf(count))
        }
    }

    fun parse(b: ByteArray, extension: String): Mesh {
        val head = b.ascii(0, 200)
        return when {
            head.startsWith("glTF") -> glb(b)
            head.startsWith("Kaydara FBX Binary") -> fbx(b)
            head.startsWith("ply") -> ply(b)
            head.startsWith("#VRML") || extension == "wrl" -> vrml(String(b, Charsets.UTF_8))
            extension == "gltf" -> gltf(Json.parseToJsonElement(String(b, Charsets.UTF_8)) as JsonObject, null)
            extension == "off" || head.startsWith("OFF") -> off(String(b, Charsets.UTF_8))
            extension == "obj" -> obj(String(b, Charsets.UTF_8))
            extension == "dae" -> collada(b)
            extension == "3mf" -> xmlMesh(Containers.entry(b) { it.endsWith(".model", true) } ?: throw IllegalArgumentException("No model in this 3MF file"))
            extension == "amf" -> xmlMesh(if (b.u16(0) == 0x4B50) Containers.entry(b) { it.endsWith(".amf", true) } ?: b else b)
            else -> stl(b)
        }
    }

    private fun f32(b: ByteArray, at: Int) = Float.fromBits(b.i32(at))

    private fun stl(b: ByteArray): Mesh {
        val out = Builder()
        val count = b.i32(80)
        if (count > 0 && 84L + count * 50L <= b.size) {
            fun point(at: Int) = floatArrayOf(f32(b, at), f32(b, at + 4), f32(b, at + 8))
            for (i in 0 until count) { val at = 84 + i * 50; out.triangle(point(at + 12), point(at + 24), point(at + 36)) }
        } else {
            val numbers = Regex("vertex\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)")
            val corner = numbers.findAll(String(b, Charsets.ISO_8859_1)).map { m -> FloatArray(3) { m.groupValues[it + 1].toFloat() } }.iterator()
            while (corner.hasNext()) { val p = corner.next(); if (!corner.hasNext()) break; val q = corner.next(); if (!corner.hasNext()) break; out.triangle(p, q, corner.next()) }
        }
        return out.build()
    }

    private fun obj(text: String): Mesh {
        val out = Builder()
        for (raw in text.lineSequence()) {
            val t = raw.trim().split(Regex("\\s+"))
            when (t[0]) {
                "v" -> out.points.add(FloatArray(3) { t.getOrNull(it + 1)?.toFloatOrNull() ?: 0f })
                "f" -> out.face(t.drop(1).mapNotNull { it.substringBefore('/').toIntOrNull() }.map { if (it < 0) out.points.size + it else it - 1 })
            }
        }
        return out.build()
    }

    private fun off(text: String): Mesh {
        val t = text.lineSequence().map { it.substringBefore('#') }.joinToString(" ").trim().split(Regex("\\s+")).dropWhile { !it[0].isDigit() }
        val out = Builder()
        val points = t[0].toInt()
        val faces = t[1].toInt()
        var at = 3
        repeat(points) { out.points.add(FloatArray(3) { k -> t[at + k].toFloat() }); at += 3 }
        // Faces may carry optional colours, so each one is re-read from its own line.
        val lines = text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList().takeLast(faces)
        for (line in lines) { val n = line.split(Regex("\\s+")).mapNotNull { it.toDoubleOrNull()?.toInt() }; if (n.isNotEmpty()) out.face(n.subList(1, minOf(n.size, n[0] + 1))) }
        return out.build()
    }

    private fun ply(b: ByteArray): Mesh {
        val headerEnd = String(b, 0, minOf(b.size, 64 * 1024), Charsets.ISO_8859_1).let { h -> val i = h.indexOf("end_header"); require(i > 0) { "Damaged PLY file" }; h.indexOf('\n', i) + 1 }
        class Property(val name: String, val type: String, val countType: String?)
        class Element(val name: String, val count: Int, val properties: MutableList<Property> = ArrayList())
        val elements = ArrayList<Element>()
        var format = "ascii"
        for (line in b.ascii(0, headerEnd).lines()) {
            val t = line.trim().split(' ')
            when (t[0]) {
                "format" -> format = t[1]
                "element" -> elements.add(Element(t[1], t[2].toInt()))
                "property" -> elements.last().properties.add(if (t[1] == "list") Property(t[4], t[3], t[2]) else Property(t[2], t[1], null))
            }
        }
        var at = headerEnd
        val little = format == "binary_little_endian"
        val words = if (format == "ascii") String(b, headerEnd, b.size - headerEnd, Charsets.ISO_8859_1).splitToSequence(' ', '\n', '\r', '\t').filter { it.isNotEmpty() }.iterator() else null
        fun read(type: String): Double {
            if (words != null) return if (words.hasNext()) words.next().toDouble() else 0.0
            require(at < b.size) { "Damaged PLY file" }
            return when (type) {
                "char", "int8" -> b[at].toDouble().also { at += 1 }
                "uchar", "uint8" -> b.u8(at).toDouble().also { at += 1 }
                "short", "int16" -> (if (little) b.u16(at) else b.be16(at)).toShort().toDouble().also { at += 2 }
                "ushort", "uint16" -> (if (little) b.u16(at) else b.be16(at)).toDouble().also { at += 2 }
                "float", "float32" -> Float.fromBits(if (little) b.i32(at) else b.be32(at)).toDouble().also { at += 4 }
                "double", "float64" -> (if (little) b.f64(at) else Double.fromBits((b.be32(at).toLong() shl 32) or (b.be32(at + 4).toLong() and 0xFFFFFFFFL))).also { at += 8 }
                else -> (if (little) b.i32(at) else b.be32(at)).toDouble().also { at += 4 }
            }
        }
        val out = Builder()
        val tint = ArrayList<Int>()
        for (element in elements) repeat(element.count) {
            val point = FloatArray(3)
            var r = -1; var g = 0; var bl = 0
            for (p in element.properties) {
                if (p.countType != null) {
                    val list = List(read(p.countType).toInt().coerceIn(0, 10_000)) { read(p.type).toInt() }
                    if (element.name == "face" && p.name.startsWith("vertex_ind")) out.face(list, list.firstOrNull()?.let { tint.getOrNull(it) } ?: DEFAULT_COLOR)
                } else {
                    val v = read(p.type)
                    when (p.name) { "x" -> point[0] = v.toFloat(); "y" -> point[1] = v.toFloat(); "z" -> point[2] = v.toFloat(); "red" -> r = v.toInt(); "green" -> g = v.toInt(); "blue" -> bl = v.toInt() }
                }
            }
            if (element.name == "vertex") { out.points.add(point); tint.add(if (r >= 0) (r shl 16) or (g shl 8) or bl else DEFAULT_COLOR) }
        }
        if (out.count == 0) pointCloud(out, tint)
        return out.build()
    }

    /** Scans without surfaces: every point becomes a tiny triangle. */
    private fun pointCloud(out: Builder, tint: List<Int>) {
        if (out.points.isEmpty()) return
        val size = (0..2).maxOf { a -> out.points.maxOf { it[a] } - out.points.minOf { it[a] } } / 300
        val step = out.points.size / 200_000 + 1
        for (i in out.points.indices step step) { val p = out.points[i]; out.triangle(p, floatArrayOf(p[0] + size, p[1], p[2] + size), floatArrayOf(p[0], p[1] + size, p[2] + size), tint[i]) }
    }

    private fun vrml(text: String): Mesh {
        val out = Builder()
        val number = Regex("[-+]?[0-9]*\\.?[0-9]+(?:[eE][-+]?[0-9]+)?")
        val points = Regex("point\\s*\\[([^\\]]*)]").findAll(text).toList()
        val faces = Regex("coordIndex\\s*\\[([^\\]]*)]").findAll(text).toList()
        for (i in 0 until minOf(points.size, faces.size)) {
            out.points.clear()
            number.findAll(points[i].groupValues[1]).map { it.value.toFloat() }.chunked(3).filter { it.size == 3 }.forEach { out.points.add(it.toFloatArray()) }
            var face = ArrayList<Int>()
            for (m in number.findAll(faces[i].groupValues[1])) { val v = m.value.toInt(); if (v < 0) { out.face(face); face = ArrayList() } else face.add(v) }
            out.face(face)
        }
        return out.build()
    }

    /** 3MF and AMF store points and triangles as XML elements. */
    private fun xmlMesh(xml: ByteArray): Mesh {
        val out = Builder()
        for (mesh in SafeXmlParser.parse(xml).documentElement.descendantsByLocalName("mesh")) {
            out.points.clear()
            for (v in mesh.descendantsByLocalName("vertex")) {
                val source = v.firstChildLocal("coordinates")
                out.points.add(FloatArray(3) { i -> val n = "xyz"[i].toString(); (if (source != null) source.firstChildLocal(n)?.textContent else v.attrLocal(n))?.trim()?.toFloatOrNull() ?: 0f })
            }
            for (t in mesh.descendantsByLocalName("triangle")) out.face((1..3).mapNotNull { (t.attrLocal("v$it") ?: t.firstChildLocal("v$it")?.textContent)?.trim()?.toIntOrNull() })
        }
        return out.build()
    }

    private fun collada(b: ByteArray): Mesh {
        val root = SafeXmlParser.parse(b).documentElement
        val out = Builder()
        fun numbers(text: String) = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (mesh in root.descendantsByLocalName("mesh")) {
            val sources = mesh.descendantsByLocalName("source").associate { it.getAttribute("id") to it.firstChildLocal("float_array")?.textContent.orEmpty() }
            val position = mesh.descendantsByLocalName("vertices").firstOrNull()?.descendantsByLocalName("input")?.firstOrNull { it.getAttribute("semantic") == "POSITION" }?.getAttribute("source")?.drop(1)
            out.points.clear()
            numbers(sources[position].orEmpty()).map { it.toFloat() }.chunked(3).filter { it.size == 3 }.forEach { out.points.add(it.toFloatArray()) }
            for (kind in listOf("triangles", "polylist")) for (faces in mesh.descendantsByLocalName(kind)) {
                val inputs = faces.descendantsByLocalName("input")
                val stride = inputs.maxOfOrNull { it.getAttribute("offset").toIntOrNull() ?: 0 }?.plus(1) ?: 1
                val offset = inputs.firstOrNull { it.getAttribute("semantic") == "VERTEX" }?.getAttribute("offset")?.toIntOrNull() ?: 0
                val index = numbers(faces.firstChildLocal("p")?.textContent.orEmpty()).map { it.toInt() }.chunked(stride).mapNotNull { it.getOrNull(offset) }
                var at = 0
                val sizes = faces.firstChildLocal("vcount")?.let { c -> numbers(c.textContent).map { it.toInt() } } ?: List(index.size / 3) { 3 }
                for (n in sizes) { if (at + n > index.size) break; out.face(index.subList(at, at + n)); at += n }
            }
        }
        return out.build()
    }

    private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
    private fun JsonElement?.item(i: Int?): JsonElement? = if (i == null) null else (this as? JsonArray)?.getOrNull(i)
    private fun JsonElement?.int(): Int? = runCatching { this?.jsonPrimitive?.content?.toDouble()?.toInt() }.getOrNull()
    private fun JsonElement?.floats(): List<Float>? = (this as? JsonArray)?.map { it.jsonPrimitive.content.toFloat() }

    private fun glb(b: ByteArray): Mesh {
        val length = b.i32(12)
        val json = Json.parseToJsonElement(String(b, 20, length, Charsets.UTF_8)) as JsonObject
        val at = 20 + length
        return gltf(json, if (at + 8 <= b.size) b.copyOfRange(at + 8, minOf(b.size, at + 8 + b.i32(at))) else null)
    }

    private fun gltf(json: JsonObject, binary: ByteArray?): Mesh {
        val buffers = (json["buffers"] as? JsonArray)?.map { buffer ->
            val uri = runCatching { buffer["uri"]!!.jsonPrimitive.content }.getOrNull()
            if (uri == null) binary else if (uri.startsWith("data:")) Base64.getDecoder().decode(uri.substringAfter(',')) else throw IllegalArgumentException("This model keeps its shape in a separate file ($uri)")
        } ?: emptyList()
        fun accessor(index: Int?): List<FloatArray> {
            val a = json["accessors"].item(index) ?: return emptyList()
            val view = json["bufferViews"].item(a["bufferView"].int()) ?: return emptyList()
            val data = buffers.getOrNull(view["buffer"].int() ?: 0) ?: return emptyList()
            val parts = when (a["type"]?.jsonPrimitive?.content) { "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; else -> 1 }
            val type = a["componentType"].int() ?: 5126
            val size = when (type) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 }
            val stride = view["byteStride"].int() ?: (size * parts)
            val start = (view["byteOffset"].int() ?: 0) + (a["byteOffset"].int() ?: 0)
            return List((a["count"].int() ?: 0).coerceIn(0, MAX_TRIANGLES * 3)) { i ->
                FloatArray(parts) { p -> val at = start + i * stride + p * size; when (type) { 5126 -> f32(data, at); 5125 -> data.i32(at).toFloat(); 5123 -> data.u16(at).toFloat(); else -> data.u8(at).toFloat() } }
            }
        }
        /** Draco and similar compressed meshes have no readable positions. */
        val out = Builder()
        fun multiply(a: FloatArray, b: FloatArray) = FloatArray(16) { i -> (0..3).sumOf { k -> (a[k * 4 + i % 4] * b[i / 4 * 4 + k]).toDouble() }.toFloat() }
        fun local(node: JsonElement): FloatArray {
            node["matrix"].floats()?.let { if (it.size == 16) return it.toFloatArray() }
            val t = node["translation"].floats() ?: listOf(0f, 0f, 0f)
            val (x, y, z, w) = node["rotation"].floats() ?: listOf(0f, 0f, 0f, 1f)
            val s = node["scale"].floats() ?: listOf(1f, 1f, 1f)
            return floatArrayOf(
                (1 - 2 * (y * y + z * z)) * s[0], 2 * (x * y + z * w) * s[0], 2 * (x * z - y * w) * s[0], 0f,
                2 * (x * y - z * w) * s[1], (1 - 2 * (x * x + z * z)) * s[1], 2 * (y * z + x * w) * s[1], 0f,
                2 * (x * z + y * w) * s[2], 2 * (y * z - x * w) * s[2], (1 - 2 * (x * x + y * y)) * s[2], 0f, t[0], t[1], t[2], 1f
            )
        }
        fun visit(index: Int, parent: FloatArray, depth: Int) {
            val node = json["nodes"].item(index) ?: return
            val m = multiply(parent, local(node))
            for (primitive in (json["meshes"].item(node["mesh"].int())["primitives"] as? JsonArray).orEmpty()) {
                if ((primitive["mode"].int() ?: 4) != 4) continue
                val base = json["materials"].item(primitive["material"].int())["pbrMetallicRoughness"]["baseColorFactor"].floats()
                val color = base?.let { c -> (0..2).fold(0) { acc, i -> (acc shl 8) or (Math.pow(c[i].toDouble().coerceIn(0.0, 1.0), 1 / 2.2) * 255).toInt() } } ?: DEFAULT_COLOR
                val points = accessor(primitive["attributes"]["POSITION"].int()).map { p -> FloatArray(3) { i -> m[i] * p[0] + m[4 + i] * p[1] + m[8 + i] * p[2] + m[12 + i] } }
                val order = primitive["indices"].int()?.let { i -> accessor(i).map { it[0].toInt() } } ?: points.indices.toList()
                for (i in 0 until order.size - 2 step 3) out.triangle(points.getOrNull(order[i]) ?: continue, points.getOrNull(order[i + 1]) ?: continue, points.getOrNull(order[i + 2]) ?: continue, color)
            }
            if (depth < 40) (node["children"] as? JsonArray)?.forEach { visit(it.int() ?: -1, m, depth + 1) }
        }
        val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
        val roots = (json["scenes"].item(json["scene"].int() ?: 0)["nodes"] as? JsonArray)?.mapNotNull { it.int() } ?: (json["nodes"] as? JsonArray).orEmpty().indices.toList()
        roots.forEach { visit(it, identity, 0) }
        return out.build()
    }

    /** Binary FBX: only the shapes, each in its own coordinates. */
    private fun fbx(b: ByteArray): Mesh {
        val out = Builder()
        val wide = b.i32(23) >= 7500
        val header = if (wide) 25 else 13
        var points = DoubleArray(0)
        fun array(at: Int): Pair<DoubleArray, Int> {
            val type = b.u8(at).toChar()
            val count = b.i32(at + 1)
            val packed = b.i32(at + 9)
            val size = if (type == 'd' || type == 'l') 8 else 4
            require(count in 0..MAX_TRIANGLES * 12 && packed >= 0 && at + 13L + packed <= b.size) { "Damaged FBX file" }
            var data = b.copyOfRange(at + 13, at + 13 + packed)
            if (b.i32(at + 5) == 1) { val raw = ByteArray(count * size); InflaterInputStream(ByteArrayInputStream(data)).use { s -> var o = 0; while (o < raw.size) { val n = s.read(raw, o, raw.size - o); if (n <= 0) break; o += n } }; data = raw }
            return DoubleArray(count) { i -> when (type) { 'd' -> data.f64(i * 8); 'f' -> f32(data, i * 4).toDouble(); else -> data.i32(i * size).toDouble() } } to packed
        }
        fun nodes(from: Int, to: Int, depth: Int) {
            var at = from
            while (at + header <= to) {
                val end = b.i32(at)
                if (end <= at || end > b.size) return
                val propertyBytes = b.i32(at + if (wide) 16 else 8)
                val nameLength = b.u8(at + header - 1)
                val name = b.ascii(at + header, nameLength)
                val body = at + header + nameLength
                when (name) {
                    "Vertices" -> points = array(body).first
                    "PolygonVertexIndex" -> {
                        out.points.clear()
                        for (i in 0 until points.size / 3) out.points.add(FloatArray(3) { points[i * 3 + it].toFloat() })
                        var face = ArrayList<Int>()
                        for (v in array(body).first) { val i = v.toInt(); if (i < 0) { face.add(-i - 1); out.face(face); face = ArrayList() } else face.add(i) }
                    }
                    "Objects", "Geometry" -> if (depth < 5) nodes(body + propertyBytes, end, depth + 1)
                }
                at = end
            }
        }
        nodes(27, b.size, 0)
        return out.build()
    }
}

/** Draws a mesh into a pixel array with a depth buffer, so no graphics driver support is needed. */
class MeshRenderer(private val mesh: Mesh) {

    private val center = FloatArray(3)
    private val radius: Float

    init {
        val low = FloatArray(3) { Float.MAX_VALUE }
        val high = FloatArray(3) { -Float.MAX_VALUE }
        for (i in mesh.corners.indices) { val a = i % 3; val v = mesh.corners[i]; if (v.isFinite()) { low[a] = minOf(low[a], v); high[a] = maxOf(high[a], v) } }
        for (a in 0..2) center[a] = (low[a] + high[a]) / 2
        radius = sqrt((0..2).map { high[it] - low[it] }.sumOf { (it * it).toDouble() }).toFloat().div(2).takeIf { it > 0 && it.isFinite() } ?: 1f
    }

    fun render(width: Int, height: Int, yaw: Float, pitch: Float, zoom: Float, background: Int): IntArray {
        val out = IntArray(width * height) { background }
        val depth = FloatArray(width * height) { -Float.MAX_VALUE }
        val scale = minOf(width, height) * 0.46f * zoom / radius
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
        val p = FloatArray(9)
        for (t in 0 until mesh.triangleCount) {
            for (k in 0..2) {
                val x = mesh.corners[t * 9 + k * 3] - center[0]
                val y = mesh.corners[t * 9 + k * 3 + 1] - center[1]
                val z = mesh.corners[t * 9 + k * 3 + 2] - center[2]
                val rx = cy * x + sy * z
                val rz = -sy * x + cy * z
                p[k * 3] = width / 2f + rx * scale
                p[k * 3 + 1] = height / 2f - (cp * y - sp * rz) * scale
                p[k * 3 + 2] = (sp * y + cp * rz) * scale
            }
            val ux = p[3] - p[0]; val uy = p[4] - p[1]; val uz = p[5] - p[2]
            val vx = p[6] - p[0]; val vy = p[7] - p[1]; val vz = p[8] - p[2]
            val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
            val length = sqrt(nx * nx + ny * ny + nz * nz)
            if (!(length > 0f) || nz == 0f) continue
            // Both sides are lit, because many files have mixed-up face directions.
            val side = if (nz < 0) 1f else -1f
            val light = 0.35f + 0.65f * ((-0.35f * nx * side + 0.5f * ny * side * 1f - 0.79f * nz * side) / length).coerceIn(0f, 1f)
            val c = mesh.colors[t]
            val color = (255 shl 24) or (((c shr 16 and 255) * light).toInt() shl 16) or (((c shr 8 and 255) * light).toInt() shl 8) or ((c and 255) * light).toInt()
            val x0 = minOf(p[0], p[3], p[6]).toInt().coerceAtLeast(0); val x1 = (maxOf(p[0], p[3], p[6]) + 1).toInt().coerceAtMost(width - 1)
            val y0 = minOf(p[1], p[4], p[7]).toInt().coerceAtLeast(0); val y1 = (maxOf(p[1], p[4], p[7]) + 1).toInt().coerceAtMost(height - 1)
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x + 0.5f - p[0]; val dy = y + 0.5f - p[1]
                val w1 = (dx * vy - dy * vx) / nz
                val w2 = (ux * dy - uy * dx) / nz
                if (w1 < 0 || w2 < 0 || w1 + w2 > 1) continue
                val z = p[2] + w1 * uz + w2 * vz
                val i = y * width + x
                if (z > depth[i]) { depth[i] = z; out[i] = color }
            }
        }
        return out
    }
}
