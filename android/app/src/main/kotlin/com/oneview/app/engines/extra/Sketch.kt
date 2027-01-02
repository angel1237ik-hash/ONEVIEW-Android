package com.oneview.app.engines.extra

import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.office.SlideData
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.util.Base64
import java.util.Locale

/** Draws the pages of a Sketch design: shapes, text and pictures. */
internal class Sketch(b: ByteArray) {
    private val parts = Containers.entries(b) { it.startsWith("pages/") || it.startsWith("images/") || it == "meta.json" }
    private val symbols = HashMap<String, JsonObject>()
    private var count = 0

    private fun JsonElement?.obj(name: String) = (this as? JsonObject)?.get(name) as? JsonObject
    private fun JsonElement?.list(name: String) = ((this as? JsonObject)?.get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun JsonElement?.num(name: String, other: Double = 0.0) = ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.doubleOrNull ?: other
    private fun JsonElement?.str(name: String) = ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonElement?.yes(name: String, other: Boolean = false) = str(name).let { if (it.isEmpty()) other else it == "true" || it == "1" }
    private fun n(v: Double) = if (v.isFinite()) String.format(Locale.US, "%.2f", v) else "0"

    fun document(): ParsedOfficeDocument? {
        val order = parts["meta.json"]?.let { (Json.parseToJsonElement(String(it, Charsets.UTF_8)).obj("pagesAndArtboards"))?.keys?.toList() }.orEmpty()
        val pages = parts.filterKeys { it.startsWith("pages/") }.entries.sortedBy { e -> order.indexOf(e.key.removePrefix("pages/").removeSuffix(".json")).let { if (it < 0) 999 else it } }.map { Json.parseToJsonElement(String(it.value, Charsets.UTF_8)) }
        pages.forEach { p -> p.list("layers").filter { it.str("_class") == "symbolMaster" }.forEach { symbols[it.str("symbolID")] = it } }
        val slides = pages.filter { it.list("layers").isNotEmpty() }.mapIndexed { i, p ->
            val frames = p.list("layers").filter { it.yes("isVisible", true) }.mapNotNull { it.obj("frame") }
            if (frames.isEmpty()) return@mapIndexed null
            val left = frames.minOf { it.num("x") }; val top = frames.minOf { it.num("y") }
            val w = (frames.maxOf { it.num("x") + it.num("width") } - left).coerceAtLeast(1.0); val h = (frames.maxOf { it.num("y") + it.num("height") } - top).coerceAtLeast(1.0)
            val edge = maxOf(w, h) * 0.02
            SlideData(i, p.str("name").ifBlank { "Page ${i + 1}" }, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"${n(left - edge)} ${n(top - edge)} ${n(w + 2 * edge)} ${n(h + 2 * edge)}\" width=\"100%\" style=\"background:#F1F5F9\">${p.list("layers").joinToString("") { layer(it, 0, null) }}</svg>", aspectRatio = ((w + 2 * edge) / (h + 2 * edge)).toFloat(), bgColorHex = "#F1F5F9")
        }.filterNotNull()
        return if (slides.isEmpty() || count == 0) null else ParsedOfficeDocument.Deck("Sketch", "Shapes, text and pictures of the design. Shadows, blurs and blend modes are not shown.", slides)
    }

    private fun colour(c: JsonElement?): Pair<String, Double>? = (c as? JsonObject)?.let { String.format(Locale.US, "#%02X%02X%02X", (it.num("red") * 255).toInt().coerceIn(0, 255), (it.num("green") * 255).toInt().coerceIn(0, 255), (it.num("blue") * 255).toInt().coerceIn(0, 255)) to it.num("alpha", 1.0) }

    private fun paint(l: JsonObject, inherited: JsonObject?): String {
        val style = l.obj("style").let { s -> if (s.list("fills").isEmpty() && s.list("borders").isEmpty()) inherited ?: s else s }
        val fill = style.list("fills").lastOrNull { it.yes("isEnabled", true) }
        // A gradient becomes its first colour.
        val area = fill?.let { colour(if (it.num("fillType") == 1.0) it.obj("gradient").list("stops").firstOrNull().obj("color") else it.obj("color")) }
        val border = style.list("borders").lastOrNull { it.yes("isEnabled", true) }
        val edge = border?.let { colour(it.obj("color")) }
        return " fill=\"${area?.first ?: "none"}\"" + (if (area != null && area.second < 1) " fill-opacity=\"${n(area.second)}\"" else "") +
            if (edge == null) "" else " stroke=\"${edge.first}\" stroke-opacity=\"${n(edge.second)}\" stroke-width=\"${n(border.num("thickness", 1.0))}\""
    }

    private fun layer(l: JsonObject, depth: Int, inherited: JsonObject?): String {
        if (depth > 30 || !l.yes("isVisible", true) || count > 30_000) return ""
        val f = l.obj("frame"); val w = f.num("width"); val h = f.num("height")
        val type = l.str("_class")
        val moves = "translate(${n(f.num("x"))} ${n(f.num("y"))})" + (l.num("rotation").takeIf { it != 0.0 }?.let { " rotate(${n(-it)} ${n(w / 2)} ${n(h / 2)})" } ?: "") +
            (if (l.yes("isFlippedHorizontal")) " translate(${n(w)} 0) scale(-1 1)" else "") + if (l.yes("isFlippedVertical")) " translate(0 ${n(h)}) scale(1 -1)" else ""
        val fade = l.obj("style").obj("contextSettings").num("opacity", 1.0)
        val body = when (type) {
            "artboard", "symbolMaster" -> "<rect width=\"${n(w)}\" height=\"${n(h)}\" fill=\"${if (l.yes("hasBackgroundColor")) colour(l.obj("backgroundColor"))?.first ?: "#FFFFFF" else "#FFFFFF"}\"/>" + inside(l, depth, null)
            "group" -> inside(l, depth, null)
            "shapeGroup" -> l.list("layers").filter { it.yes("isVisible", true) }.let { shapes ->
                count++
                // Parts of a combined shape share one path, so that holes stay open.
                "<path fill-rule=\"evenodd\" d=\"${shapes.joinToString("") { s -> outline(s, s.obj("frame").num("x"), s.obj("frame").num("y")) }}\"${paint(l, inherited)}/>"
            }
            "rectangle", "oval", "shapePath", "triangle", "star", "polygon" -> { count++; "<path d=\"${outline(l, 0.0, 0.0)}\"${paint(l, inherited)}/>" }
            "text" -> { count++; text(l, w) }
            "bitmap" -> { count++; parts[l.obj("image").str("_ref").let { if (it.contains('.')) it else "$it.png" }]?.takeIf { it.size < 8_000_000 }?.let { "<image width=\"${n(w)}\" height=\"${n(h)}\" preserveAspectRatio=\"none\" href=\"data:image/${if (it.be16(0) == 0xFFD8) "jpeg" else "png"};base64,${Base64.getEncoder().encodeToString(it)}\"/>" }.orEmpty() }
            "symbolInstance" -> symbols[l.str("symbolID")]?.let { m -> val mf = m.obj("frame"); "<g transform=\"scale(${n(w / mf.num("width", w).coerceAtLeast(0.01))} ${n(h / mf.num("height", h).coerceAtLeast(0.01))})\">${inside(m, depth + 1, null)}</g>" }.orEmpty()
            else -> inside(l, depth, null)
        }
        return if (body.isEmpty()) "" else "<g transform=\"$moves\"${if (fade < 1) " opacity=\"${n(fade)}\"" else ""}>$body</g>"
    }

    private fun inside(l: JsonObject, depth: Int, inherited: JsonObject?) = l.list("layers").joinToString("") { layer(it, depth + 1, inherited) }

    private fun outline(l: JsonObject, left: Double, top: Double): String {
        val f = l.obj("frame"); val w = f.num("width"); val h = f.num("height")
        // Combined shapes can be nested.
        if (l.list("layers").isNotEmpty()) return l.list("layers").joinToString("") { outline(it, left + it.obj("frame").num("x"), top + it.obj("frame").num("y")) }
        fun point(s: String): Pair<Double, Double> = Regex("-?[0-9.]+(?:[eE]-?[0-9]+)?").findAll(s).map { it.value.toDouble() }.toList().let { (left + (it.getOrNull(0) ?: 0.0) * w) to (top + (it.getOrNull(1) ?: 0.0) * h) }
        val p = l.list("points")
        if (p.size < 2) return "M${n(left)} ${n(top)}h${n(w)}v${n(h)}h${n(-w)}Z"
        val closed = l.yes("isClosed", true)
        return buildString {
            fun round(i: Int) = p[i].num("cornerRadius", l.num("fixedRadius")).takeIf { !p[i].yes("hasCurveFrom") && !p[i].yes("hasCurveTo") && (closed || i in 1 until p.size - 1) } ?: 0.0
            fun cut(i: Int, towards: Int): Pair<Double, Double> {
                val a = point(p[i].str("point")); val b = point(p[towards].str("point")); val length = Math.hypot(b.first - a.first, b.second - a.second)
                val k = if (length == 0.0) 0.0 else minOf(round(i) / length, 0.5)
                return a.first + (b.first - a.first) * k to a.second + (b.second - a.second) * k
            }
            fun put(c: Char, q: Pair<Double, Double>) { append(c).append(n(q.first)).append(' ').append(n(q.second)) }
            put('M', cut(0, 1))
            for (i in 1..if (closed) p.size else p.size - 1) {
                val k = i % p.size; val before = p[i - 1]; val now = p[k]
                val to = cut(k, i - 1)
                if (before.yes("hasCurveFrom") || now.yes("hasCurveTo")) { put('C', point(before.str(if (before.yes("hasCurveFrom")) "curveFrom" else "point"))); append(' '); put(' ', point(now.str(if (now.yes("hasCurveTo")) "curveTo" else "point"))); append(' '); put(' ', to) } else put('L', to)
                if (round(k) > 0) { put('Q', point(now.str("point"))); append(' '); put(' ', cut(k, (k + 1) % p.size)) }
            }
            if (closed) append('Z')
        }
    }

    private fun text(l: JsonObject, w: Double): String {
        val s = l.obj("attributedString"); val look = s.list("attributes").firstOrNull().obj("attributes")
        val font = look.obj("MSAttributedStringFontAttribute").obj("attributes"); val size = font.num("size", 14.0)
        val ink = colour(look.obj("MSAttributedStringColorAttribute"))?.first ?: "#111827"
        val side = look.obj("paragraphStyle").num("alignment").toInt()
        val step = look.obj("paragraphStyle").num("minimumLineHeight").takeIf { it > 0 } ?: (size * 1.2)
        val x = when (side) { 1 -> w; 2 -> w / 2; else -> 0.0 }
        return s.str("string").replace('\u2028', '\n').lines().mapIndexed { i, t -> "<text x=\"${n(x)}\" y=\"${n(step * i + step / 2 + size * 0.35)}\" font-size=\"${n(size)}\" font-family=\"sans-serif\"${if (font.str("name").contains("Bold", true)) " font-weight=\"bold\"" else ""} text-anchor=\"${when (side) { 1 -> "end"; 2 -> "middle"; else -> "start" }}\" fill=\"$ink\">${escapeHtml(t.filter { it >= ' ' })}</text>" }.joinToString("")
    }
}
