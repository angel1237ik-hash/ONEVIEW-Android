package com.oneview.app.engines.extra

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Collects lines and labels in any unit (y pointing up) and scales them into an SVG picture. */
class LineDrawing {
    private class Shape(val points: List<DoubleArray>, val closed: Boolean, val color: String)
    private class Label(val x: Double, val y: Double, val text: String, val size: Double, val color: String, val angle: Double, val anchor: Int)

    private val shapes = ArrayList<Shape>()
    private val labels = ArrayList<Label>()
    private var total = 0

    fun line(points: List<DoubleArray>, closed: Boolean = false, color: String = "#3B82F6") {
        val valid = points.filter { it[0].isFinite() && it[1].isFinite() }
        if (valid.isEmpty() || total > MAX_POINTS) return
        total += valid.size
        shapes.add(Shape(valid, closed, color))
    }

    /** [angle] is in degrees, counter-clockwise; [anchor] is 0 for left, 1 for middle and 2 for right. */
    fun label(x: Double, y: Double, text: String, size: Double = 0.0, color: String = "#64748B", angle: Double = 0.0, anchor: Int = 0) {
        val words = text.filter { it >= ' ' }
        if (labels.size < 5_000 && words.isNotBlank() && x.isFinite() && y.isFinite()) labels.add(Label(x, y, words.take(500), size, color, angle, anchor))
    }

    fun toSvg(geographic: Boolean = false): String {
        // Texts reach past the point they start from, so guess where they end.
        val all = shapes.flatMap { it.points } + labels.flatMap { l ->
            val length = l.text.length * l.size * 0.55; val turn = Math.toRadians(l.angle)
            listOf(-length * l.anchor / 2, length * (2 - l.anchor) / 2).map { doubleArrayOf(l.x + cos(turn) * it, l.y + sin(turn) * it) }
        }
        require(all.isNotEmpty()) { "Nothing to draw" }
        var west = all.minOf { it[0] }; var east = all.maxOf { it[0] }; var south = all.minOf { it[1] }; var north = all.maxOf { it[1] }
        val isMap = geographic && west >= -181 && east <= 181 && south >= -91 && north <= 91
        // Degrees of longitude get narrower away from the equator.
        val stretch = if (isMap) cos(Math.toRadians(((south + north) / 2).coerceIn(-80.0, 80.0))) else 1.0
        if (isMap) {
            // Leave some surroundings visible, and never a view thinner than three to five.
            val side = maxOf((east - west) * stretch, north - south, 0.01) * 1.25
            val wide = maxOf((east - west) * stretch * 1.25, side * 0.6) / stretch; val high = maxOf((north - south) * 1.25, side * 0.6)
            val x = (west + east) / 2; val y = (south + north) / 2
            west = x - wide / 2; east = x + wide / 2; south = y - high / 2; north = y + high / 2
        }
        val span = maxOf((east - west) * stretch, north - south).takeIf { it > 0 } ?: 1.0
        val scale = 1000 / span
        fun n(v: Double) = String.format(Locale.US, "%.2f", v)
        fun x(v: Double) = n((v - west) * stretch * scale)
        fun y(v: Double) = n((north - v) * scale)
        fun path(points: List<DoubleArray>, closed: Boolean) = buildString { points.forEachIndexed { i, p -> append(if (i == 0) "M" else "L").append(x(p[0])).append(' ').append(y(p[1])) }; if (closed) append('Z') }
        val width = (east - west) * stretch * scale
        val height = (north - south) * scale
        val edge = if (isMap) 0.0 else 40.0
        return buildString {
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"${n(-edge)} ${n(-edge)} ${n(width + 2 * edge)} ${n(height + 2 * edge)}\" fill=\"none\" stroke-width=\"5\" stroke-linejoin=\"round\" stroke-linecap=\"round\">")
            if (isMap) append(WorldMap.background(west, east, south, north, width, height, { (it - west) * stretch * scale }, { (north - it) * scale }))
            for (s in shapes) {
                if (s.points.size == 1) { append("<circle cx=\"${x(s.points[0][0])}\" cy=\"${y(s.points[0][1])}\" r=\"10\" fill=\"#EF4444\"/>"); continue }
                append("<path stroke=\"${s.color}\" d=\"${path(s.points, s.closed)}\"/>")
            }
            for (l in labels) {
                val size = if (l.size > 0) (l.size * scale).coerceIn(2.0, 200.0) else if (isMap) 26.0 else 34.0
                val left = n((l.x - west) * stretch * scale + if (l.size > 0) 0.0 else 18.0)
                val turn = if (Math.abs(l.angle) > 0.5) " transform=\"rotate(${n(-l.angle)} $left ${y(l.y)})\"" else ""
                append("<text x=\"$left\" y=\"${y(l.y)}\" font-size=\"${n(size)}\" font-family=\"sans-serif\" text-anchor=\"${listOf("start", "middle", "end")[l.anchor]}\" fill=\"${if (isMap) "#1E293B" else l.color}\"$turn>${escapeHtml(l.text)}</text>")
            }
            append("</svg>")
        }
    }

    private companion object { const val MAX_POINTS = 300_000 }
}

/** CAD drawings, plotter and 3D-printer paths, and map files. */
object Drawings {

    private fun arc(cx: Double, cy: Double, rx: Double, ry: Double, from: Double, to: Double): List<DoubleArray> {
        val end = if (to <= from) to + 360 else to
        return (0..48).map { Math.toRadians(from + (end - from) * it / 48) }.map { doubleArrayOf(cx + rx * cos(it), cy + ry * sin(it)) }
    }

    private class Entity(val type: String) {
        val values = ArrayList<Pair<Int, String>>()
        fun all(code: Int) = values.filter { it.first == code }.mapNotNull { it.second.toDoubleOrNull() }
        fun num(code: Int, other: Double = 0.0) = all(code).firstOrNull() ?: other
        fun text(code: Int) = values.firstOrNull { it.first == code }?.second.orEmpty()
        fun pairs(x: Int, y: Int) = all(x).zip(all(y)) { a, b -> doubleArrayOf(a, b) }
    }

    fun dxf(text: String): String {
        val lines = text.lines()
        require(lines.size > 4 && lines[0].trim().toIntOrNull() != null) { "Not a text DXF file" }
        val blocks = HashMap<String, MutableList<Entity>>()
        val main = ArrayList<Entity>()
        var section = ""
        var block: MutableList<Entity>? = null
        var current: Entity? = null
        for (i in 0 until lines.size - 1 step 2) {
            val code = lines[i].trim().toIntOrNull() ?: continue
            val value = lines[i + 1].trim()
            if (code != 0) {
                if (code == 2 && current?.type == "SECTION") section = value
                if (code == 2 && current?.type == "BLOCK" && current.text(2).isEmpty()) block = ArrayList<Entity>().also { blocks[value] = it }
                current?.values?.add(code to value)
                continue
            }
            current = Entity(value)
            if (section == "ENTITIES") main.add(current) else if (section == "BLOCKS" && value != "BLOCK") block?.add(current)
        }
        val out = LineDrawing()
        fun draw(entities: List<Entity>, depth: Int, map: (DoubleArray) -> DoubleArray, scale: Double) {
            var poly: ArrayList<DoubleArray>? = null
            var closed = false
            for (e in entities) {
                fun line(points: List<DoubleArray>, close: Boolean = false) = out.line(points.map(map), close)
                val x = e.num(10); val y = e.num(20); val r = e.num(40)
                when (e.type) {
                    "LINE" -> line(listOf(doubleArrayOf(x, y), doubleArrayOf(e.num(11), e.num(21))))
                    "POINT" -> line(listOf(doubleArrayOf(x, y)))
                    "CIRCLE" -> line(arc(x, y, r, r, 0.0, 360.0), true)
                    "ARC" -> line(arc(x, y, r, r, e.num(50), e.num(51)))
                    "ELLIPSE" -> {
                        val ax = e.num(11); val ay = e.num(21)
                        line((0..48).map { e.num(41) + (e.num(42, Math.PI * 2) - e.num(41)) * it / 48 }.map { t -> doubleArrayOf(x + ax * cos(t) - ay * r * sin(t), y + ay * cos(t) + ax * r * sin(t)) })
                    }
                    "LWPOLYLINE" -> line(e.pairs(10, 20), e.num(70).toInt() and 1 == 1)
                    "SPLINE" -> line(e.pairs(11, 21).ifEmpty { e.pairs(10, 20) })
                    "SOLID", "3DFACE", "TRACE" -> line(listOf(10, 11, 13, 12).map { doubleArrayOf(e.num(it), e.num(it + 10)) }, true)
                    "POLYLINE" -> { poly = ArrayList(); closed = e.num(70).toInt() and 1 == 1 }
                    "VERTEX" -> poly?.add(doubleArrayOf(x, y))
                    "SEQEND" -> { poly?.let { line(it, closed) }; poly = null }
                    "TEXT", "MTEXT", "ATTRIB" -> map(doubleArrayOf(x, y)).let { p -> out.label(p[0], p[1], e.text(1).replace(Regex("\\\\P|\\\\[A-Za-z][^;]*;|[{}]"), " ").trim(), r * scale) }
                    "INSERT" -> if (depth < 6) blocks[e.text(2)]?.let { inner ->
                        val angle = Math.toRadians(e.num(50)); val sx = e.num(41, 1.0); val sy = e.num(42, 1.0)
                        draw(inner, depth + 1, { p -> map(doubleArrayOf(x + p[0] * sx * cos(angle) - p[1] * sy * sin(angle), y + p[0] * sx * sin(angle) + p[1] * sy * cos(angle))) }, scale * sx)
                    }
                }
            }
        }
        draw(main, 0, { it }, 1.0)
        return out.toSvg()
    }

    /** 3D-printer and CNC paths seen from above: cutting or printing moves only. */
    fun gcode(text: String): String {
        val out = LineDrawing()
        var x = 0.0; var y = 0.0; var absolute = true
        var path = ArrayList<DoubleArray>()
        val word = Regex("([A-Z])\\s*([-+]?[0-9]*\\.?[0-9]+)")
        for (raw in text.lineSequence()) {
            val words = word.findAll(raw.substringBefore(';').replace(Regex("\\([^)]*\\)"), "").uppercase()).map { it.groupValues[1] to it.groupValues[2].toDouble() }.toList()
            val g = words.firstOrNull { it.first == "G" }?.second?.toInt()
            if (g == 90) absolute = true
            if (g == 91) absolute = false
            if (g !in 0..3 && g != null) continue
            val nx = words.firstOrNull { it.first == "X" }?.second?.let { if (absolute) it else x + it } ?: x
            val ny = words.firstOrNull { it.first == "Y" }?.second?.let { if (absolute) it else y + it } ?: y
            if (nx == x && ny == y) continue
            if (g == 0) { if (path.size > 1) out.line(path); path = ArrayList() } else {
                if (path.isEmpty()) path.add(doubleArrayOf(x, y))
                path.add(doubleArrayOf(nx, ny))
            }
            x = nx; y = ny
        }
        if (path.size > 1) out.line(path)
        return out.toSvg()
    }

    fun hpgl(text: String): String {
        val out = LineDrawing()
        var at = doubleArrayOf(0.0, 0.0)
        var down = false
        var relative = false
        for (m in Regex("([A-Z]{2})([^;A-Z]*)").findAll(text.uppercase())) {
            val numbers = Regex("-?[0-9]*\\.?[0-9]+").findAll(m.groupValues[2]).map { it.value.toDouble() }.toList()
            when (m.groupValues[1]) { "PU" -> down = false; "PD" -> down = true; "PA" -> relative = false; "PR" -> relative = true; "CI" -> { numbers.firstOrNull()?.let { out.line(arc(at[0], at[1], it, it, 0.0, 360.0), true) }; continue }; else -> continue }
            val path = arrayListOf(at)
            for (p in numbers.chunked(2).filter { it.size == 2 }) { at = if (relative) doubleArrayOf(at[0] + p[0], at[1] + p[1]) else p.toDoubleArray(); path.add(at) }
            if (down && path.size > 1) out.line(path)
        }
        return out.toSvg()
    }

    /** GPS tracks from GPX and TCX files. */
    fun track(xml: ByteArray): String {
        val root = SafeXmlParser.parse(xml).documentElement
        val out = LineDrawing()
        fun org.w3c.dom.Element.place(): DoubleArray? {
            val position = firstChildLocal("Position")
            val lat = (attrLocal("lat") ?: position?.firstChildLocal("LatitudeDegrees")?.textContent)?.toDoubleOrNull() ?: return null
            val lon = (attrLocal("lon") ?: position?.firstChildLocal("LongitudeDegrees")?.textContent)?.toDoubleOrNull() ?: return null
            return doubleArrayOf(lon, lat)
        }
        for ((group, point) in listOf("trkseg" to "trkpt", "rte" to "rtept", "Track" to "Trackpoint"))
            root.descendantsByLocalName(group).forEach { g -> out.line(g.childElements(point).mapNotNull { it.place() }) }
        for (w in root.childElements("wpt")) w.place()?.let { out.line(listOf(it)); out.label(it[0], it[1], w.firstChildLocal("name")?.textContent.orEmpty()) }
        return out.toSvg(geographic = true)
    }

    fun kml(xml: ByteArray): String {
        val out = LineDrawing()
        for (mark in SafeXmlParser.parse(xml).documentElement.descendantsByLocalName("Placemark")) {
            var first: DoubleArray? = null
            for (c in mark.descendantsByLocalName("coordinates")) {
                val points = c.textContent.trim().split(Regex("\\s+")).mapNotNull { p -> p.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size >= 2 }?.let { doubleArrayOf(it[0], it[1]) } }
                out.line(points, (c.parentNode?.localName ?: "") == "LinearRing")
                first = first ?: points.firstOrNull()
            }
            first?.let { out.label(it[0], it[1], mark.firstChildLocal("name")?.textContent.orEmpty().trim()) }
        }
        return out.toSvg(geographic = true)
    }

    fun geoJson(text: String): String {
        val out = LineDrawing()
        fun pair(e: JsonElement): DoubleArray? = (e as? JsonArray)?.takeIf { it.size >= 2 }?.let { a -> doubleArrayOf(a[0].jsonPrimitive.doubleOrNull ?: return null, a[1].jsonPrimitive.doubleOrNull ?: return null) }
        fun shape(e: JsonElement, closed: Boolean) {
            val list = e as? JsonArray ?: return
            val first = list.firstOrNull() as? JsonArray
            if (first == null) pair(list)?.let { out.line(listOf(it)) }
            else if (first.firstOrNull() !is JsonArray) out.line(list.mapNotNull { pair(it) }, closed)
            else list.forEach { shape(it, closed) }
        }
        fun visit(e: JsonElement?) {
            val o = e as? JsonObject ?: return
            (o["features"] as? JsonArray)?.forEach { visit(it) }
            (o["geometries"] as? JsonArray)?.forEach { visit(it) }
            visit(o["geometry"])
            val type = o["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            o["coordinates"]?.let { c -> if (type == "MultiPoint") (c as? JsonArray)?.forEach { shape(it, false) } else shape(c, type.endsWith("Polygon")) }
        }
        visit(Json.parseToJsonElement(text))
        return out.toSvg(geographic = true)
    }

    fun shapefile(b: ByteArray): String {
        require(b.be32(0) == 9994) { "Not a shapefile" }
        val out = LineDrawing()
        var at = 100
        while (at + 12 <= b.size) {
            val length = b.be32(at + 4) * 2
            val body = at + 8
            when (b.i32(body) % 10) {
                1 -> out.line(listOf(doubleArrayOf(b.f64(body + 4), b.f64(body + 12))))
                8 -> for (i in 0 until b.i32(body + 36).coerceIn(0, b.size / 16)) out.line(listOf(doubleArrayOf(b.f64(body + 40 + i * 16), b.f64(body + 48 + i * 16))))
                3, 5 -> {
                    val parts = b.i32(body + 36)
                    val points = b.i32(body + 40)
                    require(parts in 0..b.size / 4 && points in 0..b.size / 16) { "Damaged shapefile" }
                    for (p in 0 until parts) {
                        val from = b.i32(body + 44 + p * 4)
                        val to = if (p + 1 < parts) b.i32(body + 48 + p * 4) else points
                        out.line((from until to).map { i -> val q = body + 44 + parts * 4 + i * 16; doubleArrayOf(b.f64(q), b.f64(q + 8)) }, b.i32(body) % 10 == 5)
                    }
                }
            }
            if (length <= 0) break
            at = body + length
        }
        return out.toSvg(geographic = true)
    }
}
