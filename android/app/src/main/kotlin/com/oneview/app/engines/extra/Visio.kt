package com.oneview.app.engines.extra

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.office.SlideData
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import org.w3c.dom.Element
import java.util.Base64
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Draws the pages of a Visio file from the real outline, colours and text of each shape. */
internal class Visio(b: ByteArray) {
    private val parts = Containers.entries(b) { it.startsWith("visio/") && Regex("(?i)\\.(xml|rels|png|jpe?g|gif|bmp)$").containsMatchIn(it) }

    private class Row(val type: String, val cells: Map<String, String>, val removed: Boolean) { fun merged(o: Row) = Row(o.type.ifEmpty { type }, cells + o.cells, o.removed) }
    private class Geometry(val cells: Map<String, String>, val rows: Map<Int, Row>) { fun merged(o: Geometry) = Geometry(cells + o.cells, (rows.keys + o.rows.keys).associateWith { k -> rows[k]?.let { a -> o.rows[k]?.let { a.merged(it) } ?: a } ?: o.rows.getValue(k) }) }
    private class Sheet(val cells: Map<String, String>, val geometry: Map<Int, Geometry>, val letters: Map<String, String>, val text: String) {
        fun merged(o: Sheet) = Sheet(cells + o.cells, (geometry.keys + o.geometry.keys).associateWith { k -> geometry[k]?.let { a -> o.geometry[k]?.let { a.merged(it) } ?: a } ?: o.geometry.getValue(k) }, letters + o.letters, o.text.ifBlank { text })
    }

    /** Places points of a shape on the page. */
    private class Place(val a: Double, val b: Double, val c: Double, val d: Double, val x: Double, val y: Double) {
        fun at(px: Double, py: Double) = doubleArrayOf(a * px + c * py + x, b * px + d * py + y)
        fun then(i: Place) = Place(a * i.a + c * i.b, b * i.a + d * i.b, a * i.c + c * i.d, b * i.c + d * i.d, a * i.x + c * i.y + x, b * i.x + d * i.y + y)
    }

    private fun cells(e: Element) = e.childElements("Cell").mapNotNull { c -> c.attrLocal("V")?.takeIf { it.isNotEmpty() }?.let { c.attrLocal("N").orEmpty() to it } }.toMap()

    private fun sheet(e: Element): Sheet {
        val geometry = HashMap<Int, Geometry>()
        var letters = emptyMap<String, String>()
        for (s in e.childElements("Section")) when (s.attrLocal("N")) {
            "Geometry" -> if (s.attrLocal("Del") != "1") geometry[s.attrLocal("IX")?.toIntOrNull() ?: 0] = Geometry(cells(s), s.childElements("Row").associate { r ->
                // Formulas such as NURBS(...) carry the points of a curve.
                val formulas = r.childElements("Cell").filter { c -> c.attrLocal("N") == "E" || c.attrLocal("N") == "A" }.mapNotNull { c -> (c.attrLocal("F")?.takeIf { it.contains('(') } ?: c.attrLocal("V")?.takeIf { it.contains('(') })?.let { c.attrLocal("N") + "f" to it } }
                (r.attrLocal("IX")?.toIntOrNull() ?: 0) to Row(r.attrLocal("T").orEmpty(), cells(r) + formulas, r.attrLocal("Del") == "1")
            })
            "Paragraph" -> s.childElements("Row").firstOrNull()?.let { letters = letters + cells(it) }
            "Character" -> s.childElements("Row").firstOrNull()?.let { letters = letters + cells(it) }
        }
        return Sheet(cells(e), geometry, letters, e.firstChildLocal("Text")?.textContent.orEmpty())
    }

    private fun links(name: String) = parts[name]?.let { r -> SafeXmlParser.parse(r).documentElement.childElements().associate { it.attrLocal("Id").orEmpty() to it.attrLocal("Target").orEmpty() } }.orEmpty()

    private val styles: Map<String, Element> = parts["visio/document.xml"]?.let { d -> SafeXmlParser.parse(d).documentElement.descendantsByLocalName("StyleSheet").associateBy { it.attrLocal("ID").orEmpty() } }.orEmpty()

    private fun style(id: String?, kind: String, depth: Int = 0): Sheet {
        val e = styles[id] ?: return EMPTY
        return if (depth > 8) EMPTY else style(e.attrLocal(kind), kind, depth + 1).merged(sheet(e))
    }

    /** Every shape of each template, by template and then by shape number. */
    private val masters: Map<String, Pair<Element?, Map<String, Element>>> = run {
        val files = links("visio/masters/_rels/masters.xml.rels")
        parts["visio/masters/masters.xml"]?.let { m ->
            SafeXmlParser.parse(m).documentElement.childElements("Master").associate { master ->
                val root = parts["visio/masters/" + files[master.firstChildLocal("Rel")?.attrLocal("id").orEmpty()]?.substringAfterLast('/')]?.let { SafeXmlParser.parse(it).documentElement }
                val shapes = root?.descendantsByLocalName("Shape").orEmpty()
                master.attrLocal("ID").orEmpty() to (shapes.firstOrNull() to shapes.associateBy { it.attrLocal("ID").orEmpty() })
            }
        }.orEmpty()
    }

    fun document(): ParsedOfficeDocument {
        val info = parts["visio/pages/pages.xml"]?.let { SafeXmlParser.parse(it).documentElement.childElements("Page") }.orEmpty()
        val files = links("visio/pages/_rels/pages.xml.rels")
        val named = info.mapNotNull { p -> files[p.firstChildLocal("Rel")?.attrLocal("id").orEmpty()]?.substringAfterLast('/')?.let { it to p } }
        val order = named.ifEmpty { parts.keys.filter { Regex("visio/pages/page\\d+\\.xml").matches(it) }.sortedBy { it.filter { c -> c.isDigit() }.toInt() }.mapIndexed { i, n -> n.substringAfterLast('/') to info.getOrNull(i) } }
        val slides = order.filter { parts.containsKey("visio/pages/" + it.first) }.mapIndexed { i, (file, page) ->
            val size = page?.firstChildLocal("PageSheet")?.let { cells(it) }.orEmpty()
            val width = (size["PageWidth"]?.toDoubleOrNull() ?: 8.5).coerceIn(0.1, 2000.0); val height = (size["PageHeight"]?.toDoubleOrNull() ?: 11.0).coerceIn(0.1, 2000.0)
            val drawing = Page(height, links("visio/pages/_rels/$file.rels"))
            SafeXmlParser.parse(parts.getValue("visio/pages/$file")).documentElement.firstChildLocal("Shapes")?.childElements("Shape")?.forEach { drawing.shape(it, Place(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), null, 0) }
            val w = width * INCH; val h = height * INCH
            SlideData(i, page?.attrLocal("Name") ?: "Page ${i + 1}",
                "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${n(w)} ${n(h)}\" width=\"100%\" style=\"background:#fff\"><defs><marker id=\"end$i\" viewBox=\"0 0 10 10\" refX=\"9\" refY=\"5\" markerWidth=\"7\" markerHeight=\"7\" orient=\"auto-start-reverse\"><path d=\"M0 0L10 5L0 10Z\" fill=\"context-stroke\"/></marker></defs>${drawing.out.toString().replace("#end", "#end$i")}</svg>",
                aspectRatio = (w / h).toFloat(), bgColorHex = "#FFFFFF")
        }
        require(slides.isNotEmpty()) { "No pages in this drawing" }
        return ParsedOfficeDocument.Deck("Visio", "Shapes, lines, colours and text. Theme effects such as shadows and gradients are not shown.", slides)
    }

    private val plain = parts.none { (name, data) -> (name.startsWith("visio/pages/page") || name.startsWith("visio/masters/master")) && String(data, Charsets.UTF_8).contains("Geometry") }

    private inner class Page(val height: Double, val links: Map<String, String>) {
        val out = StringBuilder()
        private var count = 0

        fun shape(e: Element, outer: Place, master: String?, depth: Int) {
            if (depth > 12 || count++ > 20_000 || e.attrLocal("Del") == "1") return
            val own = e.attrLocal("Master") ?: master
            val template = masters[own]?.let { if (e.attrLocal("MasterShape") != null) it.second[e.attrLocal("MasterShape")] else if (e.attrLocal("Master") != null) it.first else null }
            fun kind(k: String) = e.attrLocal(k) ?: template?.attrLocal(k)
            val fillStyle = style(kind("FillStyle"), "FillStyle").cells; val lineStyle = style(kind("LineStyle"), "LineStyle").cells; val textStyle = style(kind("TextStyle"), "TextStyle")
            val s = (template?.let { sheet(it) } ?: EMPTY).merged(sheet(e))
            fun v(name: String, other: Double = 0.0) = s.cells[name]?.toDoubleOrNull() ?: other
            val w = v("Width"); val h = v("Height")
            val turn = v("Angle"); val fx = if (v("FlipX") == 1.0) -1.0 else 1.0; val fy = if (v("FlipY") == 1.0) -1.0 else 1.0
            val inner = outer.then(Place(cos(turn), sin(turn), -sin(turn), cos(turn), v("PinX"), v("PinY"))).then(Place(fx, 0.0, 0.0, fy, -fx * v("LocPinX", w / 2), -fy * v("LocPinY", h / 2)))
            fun screen(x: Double, y: Double) = inner.at(x, y).let { doubleArrayOf(it[0] * INCH, (height - it[1]) * INCH) }

            val line = if ((s.cells["LinePattern"] ?: lineStyle["LinePattern"]) == "0") "none" else paint(s.cells["LineColor"] ?: lineStyle["LineColor"], "#334155")
            val thick = ((s.cells["LineWeight"] ?: lineStyle["LineWeight"])?.toDoubleOrNull() ?: 0.01).coerceIn(0.003, 1.0) * INCH
            val dash = when ((s.cells["LinePattern"] ?: lineStyle["LinePattern"])?.toIntOrNull() ?: 1) { 0, 1 -> ""; 3 -> " stroke-dasharray=\"${n(thick)} ${n(thick * 2)}\""; else -> " stroke-dasharray=\"${n(thick * 5)} ${n(thick * 3)}\"" }
            val fill = if ((s.cells["FillPattern"] ?: fillStyle["FillPattern"]) == "0") "none" else paint(s.cells["FillForegnd"] ?: fillStyle["FillForegnd"], "#EFF6FF")
            val isLine = s.cells["BeginX"] != null && s.cells["EndX"] != null
            fun arrow(cell: String) = (s.cells[cell] ?: lineStyle[cell] ?: "0") != "0"

            for (g in s.geometry.toSortedMap().values) {
                if (g.cells["NoShow"] == "1") continue
                val path = path(g, w, h) { x, y -> screen(x, y) }
                if (path.isEmpty()) continue
                val area = if (g.cells["NoFill"] == "1" || isLine) "none" else fill
                val edge = if (g.cells["NoLine"] == "1") "none" else line
                if (area == "none" && edge == "none") continue
                val ends = if (!isLine || edge == "none") "" else (if (arrow("BeginArrow")) " marker-start=\"url(#end)\"" else "") + if (arrow("EndArrow")) " marker-end=\"url(#end)\"" else ""
                out.append("<path d=\"$path\" fill=\"$area\" fill-rule=\"evenodd\" stroke=\"$edge\" stroke-width=\"${n(thick)}\"$dash$ends/>")
            }
            if (plain && e.firstChildLocal("Shapes") == null && e.firstChildLocal("ForeignData") == null) {
                // Files made by other programs may leave out the outlines.
                val p = if (isLine) listOf(outer.at(v("BeginX"), v("BeginY")), outer.at(v("EndX"), v("EndY"))).map { doubleArrayOf(it[0] * INCH, (height - it[1]) * INCH) } else listOf(screen(0.0, 0.0), screen(w, 0.0), screen(w, h), screen(0.0, h))
                out.append("<path d=\"M${p.joinToString("L") { n(it[0]) + " " + n(it[1]) }}${if (isLine) "" else "Z"}\" fill=\"${if (isLine) "none" else fill}\" stroke=\"$line\" stroke-width=\"${n(thick)}\"/>")
            }
            e.firstChildLocal("ForeignData")?.firstChildLocal("Rel")?.attrLocal("id")?.let { links[it] }?.let { target -> parts["visio/media/" + target.substringAfterLast('/')] }?.takeIf { it.size < 8_000_000 }?.let { picture ->
                val p = screen(0.0, h)
                val type = if (picture.be16(0) == 0xFFD8) "jpeg" else if (picture.ascii(0, 3) == "GIF") "gif" else if (picture.ascii(0, 2) == "BM") "bmp" else "png"
                out.append("<image x=\"${n(p[0])}\" y=\"${n(p[1])}\" width=\"${n(w * INCH)}\" height=\"${n(h * INCH)}\" preserveAspectRatio=\"none\" href=\"data:image/$type;base64,${Base64.getEncoder().encodeToString(picture)}\"/>")
            }
            e.firstChildLocal("Shapes")?.childElements("Shape")?.forEach { shape(it, inner, own, depth + 1) }

            if (s.text.isBlank() || v("HideText") == 1.0) return
            val size = ((s.letters["Size"] ?: textStyle.letters["Size"])?.toDoubleOrNull() ?: 0.1111).coerceIn(0.02, 5.0) * INCH
            val tw = v("TxtWidth", w); val th = v("TxtHeight", h)
            val middle = screen(v("TxtPinX", w / 2) + tw / 2 - v("TxtLocPinX", tw / 2), v("TxtPinY", h / 2) + th / 2 - v("TxtLocPinY", th / 2))
            val upright = when (s.cells["VerticalAlign"] ?: textStyle.cells["VerticalAlign"]) { "0" -> 1; "2" -> -1; else -> 0 }.takeIf { !isLine } ?: 0
            val side = if (isLine) 0 else when (s.letters["HorzAlign"] ?: textStyle.letters["HorzAlign"]) { "0" -> -1; "2" -> 1; else -> 0 }
            // Connector labels have no useful width of their own.
            val room = if (isLine) 40 else maxOf(4, (maxOf(tw * INCH, size * 2) / (size * 0.52)).toInt())
            val rows = s.text.trim().lines().flatMap { wrap(it.trim(), room) }.take(200)
            val bold = ((s.letters["Style"] ?: textStyle.letters["Style"])?.toIntOrNull() ?: 0) and 1 == 1
            val lean = Math.toDegrees(atan2(inner.b, inner.a) + v("TxtAngle")).let { if (fx < 0) it + 180 else it }.let { if (Math.abs(it % 360) < 0.5 || isLine) "" else " transform=\"rotate(${n(-it)} ${n(middle[0])} ${n(middle[1])})\"" }
            val ink = paint(s.letters["Color"] ?: textStyle.letters["Color"], "#111827").let { if (it == "#FFFFFF" && fill in setOf("none", "#FFFFFF", "#EFF6FF")) "#111827" else it }
            val tall = rows.size * size * 1.2
            val x = middle[0] + side * (tw * INCH / 2 - 4); val y = middle[1] - upright * ((th * INCH - tall) / 2 - 2).coerceAtLeast(0.0)
            rows.forEachIndexed { i, t -> out.append("<text x=\"${n(x)}\" y=\"${n(y + size * (0.35 + (i - (rows.size - 1) / 2.0) * 1.2))}\" text-anchor=\"${listOf("start", "middle", "end")[side + 1]}\" font-family=\"sans-serif\" font-size=\"${n(size)}\"${if (bold) " font-weight=\"bold\"" else ""} fill=\"$ink\"$lean>${escapeHtml(t.filter { it >= ' ' })}</text>") }
        }
    }

    private fun wrap(t: String, room: Int): List<String> {
        val out = ArrayList<String>(); var now = ""
        for (word in t.split(' ')) { if (now.isNotEmpty() && now.length + word.length + 1 > room) { out.add(now); now = word } else now = if (now.isEmpty()) word else "$now $word" }
        return out.apply { add(now) }
    }

    private fun path(g: Geometry, w: Double, h: Double, screen: (Double, Double) -> DoubleArray): String = buildString {
        var x = 0.0; var y = 0.0; var sx = 0.0; var sy = 0.0; var open = false
        fun put(c: Char, px: Double, py: Double) { val p = screen(px, py); append(c).append(n(p[0])).append(' ').append(n(p[1])) }
        fun close() { if (open && hypot(x - sx, y - sy) < 1e-6) append('Z'); open = false }
        for ((_, r) in g.rows.toSortedMap()) {
            if (r.removed) continue
            val rel = r.type.startsWith("Rel"); val kx = if (rel) w else 1.0; val ky = if (rel) h else 1.0
            fun c(name: String) = r.cells[name]?.toDoubleOrNull() ?: 0.0
            val ex = c("X") * kx; val ey = c("Y") * ky
            fun start() { if (!open) { put('M', x, y); sx = x; sy = y; open = true } }
            when (r.type.removePrefix("Rel")) {
                "MoveTo" -> { close(); x = ex; y = ey; continue }
                "LineTo", "SplineStart", "SplineKnot" -> { start(); put('L', ex, ey) }
                "ArcTo" -> { start(); val bow = c("A"); val chord = hypot(ex - x, ey - y)
                    if (Math.abs(bow) < 1e-9 || chord == 0.0) put('L', ex, ey)
                    else arc(x, y, (x + ex) / 2 + (ey - y) / chord * bow, (y + ey) / 2 - (ex - x) / chord * bow, ex, ey, 0.0, 1.0) { px, py -> put('L', px, py) } }
                "EllipticalArcTo" -> { start(); arc(x, y, c("A") * kx, c("B") * ky, ex, ey, c("C"), c("D").takeIf { it > 0 } ?: 1.0) { px, py -> put('L', px, py) } }
                "CubBezTo" -> { start(); val p = listOf(screen(c("A") * kx, c("B") * ky), screen(c("C") * kx, c("D") * ky), screen(ex, ey)); append('C').append(p.joinToString(" ") { n(it[0]) + " " + n(it[1]) }) }
                "QuadBezTo" -> { start(); val p = listOf(screen(c("A") * kx, c("B") * ky), screen(ex, ey)); append('Q').append(p.joinToString(" ") { n(it[0]) + " " + n(it[1]) }) }
                "Ellipse" -> { close(); val ax = c("A") - ex; val ay = c("B") - ey; val bx = c("C") - ex; val by = c("D") - ey
                    for (i in 0..47) { val t = i * Math.PI / 24; put(if (i == 0) 'M' else 'L', ex + ax * cos(t) + bx * sin(t), ey + ay * cos(t) + by * sin(t)) }; append('Z'); continue }
                "InfiniteLine" -> { close(); put('M', ex, ey); put('L', c("A"), c("B")); continue }
                "PolylineTo", "NURBSTo" -> { start()
                    val nurbs = r.type.endsWith("NURBSTo")
                    val v = Regex("[-+0-9.eE]+").findAll((r.cells[if (nurbs) "Ef" else "Af"] ?: "").substringAfter('(')).mapNotNull { it.value.toDoubleOrNull() }.toList()
                    val skip = if (nurbs) 4 else 2; val unit = if (nurbs) 4 else 2
                    if (v.size >= skip) {
                        val ux = if (v[skip - 2] == 0.0) w else 1.0; val uy = if (v[skip - 1] == 0.0) h else 1.0
                        val p = v.drop(skip).chunked(unit).filter { it.size == unit }.map { it[0] * ux to it[1] * uy }
                        // Curves are drawn through the middles between their control points.
                        if (nurbs) for (i in p.indices) { val to = if (i == p.size - 1) ex to ey else (p[i].first + p[i + 1].first) / 2 to (p[i].second + p[i + 1].second) / 2; val a = screen(p[i].first, p[i].second); val b = screen(to.first, to.second); append("Q${n(a[0])} ${n(a[1])} ${n(b[0])} ${n(b[1])}") }
                        else p.forEach { put('L', it.first, it.second) }
                    }
                    put('L', ex, ey) }
                else -> continue
            }
            x = ex; y = ey
        }
        close()
    }

    /** An arc through three points, on an ellipse turned by [angle] whose long side is [ratio] times the short one. */
    private fun arc(x0: Double, y0: Double, x1: Double, y1: Double, x2: Double, y2: Double, angle: Double, ratio: Double, put: (Double, Double) -> Unit) {
        val co = cos(angle); val si = sin(angle)
        fun flat(x: Double, y: Double) = doubleArrayOf((x * co + y * si) / ratio, -x * si + y * co)
        val a = flat(x0, y0); val b = flat(x1, y1); val c = flat(x2, y2)
        val d = 2 * (a[0] * (b[1] - c[1]) + b[0] * (c[1] - a[1]) + c[0] * (a[1] - b[1]))
        if (Math.abs(d) < 1e-12) { put(x2, y2); return }
        fun q(p: DoubleArray) = p[0] * p[0] + p[1] * p[1]
        val cx = (q(a) * (b[1] - c[1]) + q(b) * (c[1] - a[1]) + q(c) * (a[1] - b[1])) / d
        val cy = (q(a) * (c[0] - b[0]) + q(b) * (a[0] - c[0]) + q(c) * (b[0] - a[0])) / d
        val radius = hypot(a[0] - cx, a[1] - cy)
        val from = atan2(a[1] - cy, a[0] - cx)
        fun ahead(p: DoubleArray) = (atan2(p[1] - cy, p[0] - cx) - from).let { if (it < 0) it + 2 * Math.PI else it }
        val sweep = ahead(c).let { if (ahead(b) <= it) it else it - 2 * Math.PI }
        for (i in 1..24) { val t = from + sweep * i / 24; val px = (cx + radius * cos(t)) * ratio; val py = cy + radius * sin(t); if (i == 24) put(x2, y2) else put(px * co - py * si, px * si + py * co) }
    }

    private companion object {
        const val INCH = 96.0
        val EMPTY = Sheet(emptyMap(), emptyMap(), emptyMap(), "")
        val INDEXED = listOf("#000000", "#FFFFFF", "#FF0000", "#00FF00", "#0000FF", "#FFFF00", "#FF00FF", "#00FFFF", "#800000", "#008000", "#000080", "#808000", "#800080", "#008080", "#C0C0C0", "#E6E6E6", "#CDCDCD", "#B3B3B3", "#9A9A9A", "#808080", "#666666", "#4D4D4D", "#333333", "#1A1A1A")
        fun n(v: Double): String = if (v.isFinite()) String.format(Locale.US, "%.2f", v) else "0"
        fun paint(v: String?, other: String) = if (v == null) other else if (Regex("#[0-9A-Fa-f]{6}").matches(v)) v.uppercase() else v.toIntOrNull()?.let { INDEXED.getOrNull(it) } ?: other
    }
}
