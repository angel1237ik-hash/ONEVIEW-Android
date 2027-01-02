package com.oneview.app.engines.extra

import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import java.math.BigDecimal
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A file whose maker locked it. ONEVIEW explains this and does not try to get around it. */
class ProtectedFileException(message: String) : Exception(message)

/** Pages, Numbers and Keynote files: their text, tables and saved preview pictures. */
internal object AppleDocuments {

    /** One Protocol Buffers message, split into its numbered fields. */
    private class Message(b: ByteArray) {
        private val numbers = ArrayList<Pair<Int, Long>>()
        private val parts = ArrayList<Pair<Int, ByteArray>>()

        init {
            val at = intArrayOf(0)
            while (at[0] < b.size) {
                val key = varint(b, at).toInt()
                when (key and 7) {
                    0 -> numbers.add((key ushr 3) to varint(b, at))
                    1 -> at[0] += 8
                    2 -> { val n = varint(b, at); require(n in 0..b.size - at[0]) { "Damaged iWork file" }; parts.add((key ushr 3) to b.copyOfRange(at[0], at[0] + n.toInt())); at[0] += n.toInt() }
                    5 -> at[0] += 4
                    else -> throw IllegalArgumentException("Damaged iWork file")
                }
            }
        }

        fun number(field: Int) = numbers.firstOrNull { it.first == field }?.second
        fun all(field: Int) = parts.filter { it.first == field }.map { it.second }
        fun bytes(field: Int) = parts.firstOrNull { it.first == field }?.second
        fun text(field: Int) = bytes(field)?.let { String(it, Charsets.UTF_8) }
        fun message(field: Int) = bytes(field)?.let { Message(it) }
        /** References to other objects are messages that hold only a number. */
        fun links(field: Int) = all(field).mapNotNull { runCatching { Message(it).number(1) }.getOrNull() }
        fun link(field: Int) = links(field).firstOrNull()
    }

    private class Item(val id: Long, val type: Int, val file: String, val data: ByteArray) { val message by lazy { Message(data) } }

    private fun varint(b: ByteArray, at: IntArray): Long {
        var v = 0L; var s = 0
        while (true) { require(at[0] < b.size && s < 64) { "Damaged iWork file" }; val x = b[at[0]++].toInt(); v = v or ((x and 127).toLong() shl s); s += 7; if (x >= 0) return v }
    }

    /** Apple's variant of Snappy compression, without its usual checksums. */
    private fun unpack(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i + 4 <= b.size) {
            val end = i + 4 + (b[i + 1].toInt() and 255 or (b[i + 2].toInt() and 255 shl 8) or (b[i + 3].toInt() and 255 shl 16))
            require(end <= b.size) { "Damaged iWork file" }
            val at = intArrayOf(i + 4)
            val size = varint(b, at)
            require(size in 0..1_000_000) { "Damaged iWork file" }
            val block = ByteArray(size.toInt()); var o = 0; var p = at[0]
            fun next(): Int { require(p < end) { "Damaged iWork file" }; return b[p++].toInt() and 255 }
            while (p < end) {
                val tag = next()
                if (tag and 3 == 0) {
                    var n = tag shr 2
                    if (n >= 60) { val k = n - 59; n = 0; for (j in 0 until k) n = n or (next() shl (8 * j)) }
                    n++
                    require(n > 0 && p + n <= end && o + n <= block.size) { "Damaged iWork file" }
                    System.arraycopy(b, p, block, o, n); p += n; o += n
                } else {
                    val n: Int; val back: Int
                    when (tag and 3) { 1 -> { n = ((tag shr 2) and 7) + 4; back = ((tag shr 5) shl 8) or next() }; 2 -> { n = (tag shr 2) + 1; back = next() or (next() shl 8) }; else -> { n = (tag shr 2) + 1; back = next() or (next() shl 8) or (next() shl 16) or (next() shl 24) } }
                    require(back in 1..o && o + n <= block.size) { "Damaged iWork file" }
                    repeat(n) { block[o] = block[o - back]; o++ }
                }
            }
            out.write(block)
            i = end
        }
        return out.toByteArray()
    }

    private fun items(files: Map<String, ByteArray>): List<Item> = files.entries.sortedBy { it.key }.flatMap { (name, raw) ->
        val found = ArrayList<Item>()
        runCatching {
            val b = unpack(raw)
            val at = intArrayOf(0)
            while (at[0] < b.size) {
                val n = varint(b, at).toInt()
                val head = Message(b.copyOfRange(at[0], at[0] + n))
                at[0] += n
                for (info in head.all(2)) { val m = Message(info); val size = (m.number(3) ?: 0).toInt(); found.add(Item(head.number(1) ?: 0, (m.number(1) ?: 0).toInt(), name, b.copyOfRange(at[0], at[0] + size))); at[0] += size }
            }
        }
        found
    }

    fun parse(b: ByteArray, extension: String): ExtraContent {
        val parts = Containers.entries(b) { n -> n.endsWith(".iwa") || n.endsWith("Index.zip") || n.startsWith("QuickLook/") || n.substringAfterLast('/').let { it.startsWith("preview") || it.startsWith("st") && it.endsWith(".jpg") || it.startsWith(".iwp") } }
        if (parts.keys.any { it.substringAfterLast('/').startsWith(".iwp") }) throw ProtectedFileException("This document is locked with a password. Open it in Apple's app and save a copy without the password.")
        val files = parts.filterKeys { it.endsWith(".iwa") }.ifEmpty { parts.entries.firstOrNull { it.key.endsWith("Index.zip") }?.let { z -> Containers.entries(z.value) { it.endsWith(".iwa") } }.orEmpty() }
        val picture = parts.entries.firstOrNull { it.key.substringAfterLast('/') == "preview.jpg" && it.value.isNotEmpty() }?.value ?: parts["QuickLook/Thumbnail.jpg"]
        if (files.isEmpty()) {
            // Files from 2009 and earlier carry all their pages as a PDF.
            parts["QuickLook/Preview.pdf"]?.let { return ExtraContent.Pdf(it) }
            return ExtraContent.Picture(picture ?: throw IllegalArgumentException("No preview picture inside"))
        }
        val all = items(files)
        val byId = all.associateBy { it.id }
        val isKeynote = files.keys.any { it.substringAfterLast('/').startsWith("Slide") }
        val isPages = all.any { it.type == 10000 }
        val result = runCatching { if (isKeynote) keynote(all, byId, parts) else if (isPages) pages(all, byId, picture) else numbers(all, byId) }.getOrNull()
        return result?.let { ExtraContent.Document(it) } ?: ExtraContent.Picture(picture ?: throw IllegalArgumentException("Nothing readable in this $extension file"))
    }

    private fun words(i: Item?): String = if (i == null || i.type !in TEXT_TYPES) "" else i.message.all(3).joinToString("") { String(it, Charsets.UTF_8) }
        .replace('\u2028', '\n').replace('\u2029', '\n').replace(Regex("[\\uFFFC\\u0004\\u0005\\u000E\\u000F]"), "").trim()

    private fun paragraphs(text: String) = text.lines().filter { it.isNotBlank() }.joinToString("") { "<p>${escapeHtml(it)}</p>" }

    private fun image(b: ByteArray?, style: String) = if (b == null || b.isEmpty()) "" else "<img alt=\"\" style=\"$style\" src=\"data:image/jpeg;base64,${Base64.getEncoder().encodeToString(b)}\">"

    private fun pages(all: List<Item>, byId: Map<Long, Item>, picture: ByteArray?): ParsedOfficeDocument? {
        val body = all.firstOrNull { it.type == 10000 }?.message?.link(4)
        val main = words(byId[body])
        val rest = all.filter { it.id != body && it.file.contains("Document") }.map { words(it) }.filter { it.isNotBlank() }.distinct()
        val tables = all.filter { it.type == 6001 }.mapNotNull { m -> runCatching { table(m.message, byId, m.message.text(8) ?: "Table") }.getOrNull() }
        if (main.isBlank() && rest.isEmpty() && tables.isEmpty()) return null
        val html = image(picture, "display:block;max-width:100%;margin:0 auto 16px;border:1px solid #CBD5E1") + paragraphs(main) +
            rest.joinToString("") { "<blockquote>${paragraphs(it)}</blockquote>" } + tables.joinToString("") { t -> "<h3>${escapeHtml(t.sheetName)}</h3><table>" + t.rows.joinToString("") { r -> "<tr>" + r.joinToString("") { "<td>${escapeHtml(it)}</td>" } + "</tr>" } + "</table>" }
        return ParsedOfficeDocument.RichHtml("Pages", "Picture of the first page, then the document's text and tables in plain style.", html)
    }

    private fun keynote(all: List<Item>, byId: Map<Long, Item>, parts: Map<String, ByteArray>): ParsedOfficeDocument? {
        val order = all.firstOrNull { it.type == 2 }?.message?.message(3)?.links(2).orEmpty().mapNotNull { byId[it] }.filter { it.type == 4 }
        val slides = order.mapNotNull { node -> byId[node.message.link(2)]?.let { it to node.message.link(16) } }.ifEmpty { all.filter { it.type == 5 && it.file.substringAfterLast('/').startsWith("Slide") }.map { it to null } }
        if (slides.isEmpty()) return null
        val body = slides.mapIndexed { i, (slide, thumb) ->
            val picture = parts.entries.firstOrNull { thumb != null && it.key.endsWith("-$thumb.jpg") }?.value
            val text = all.filter { it.file == slide.file }.map { words(it) }.filter { it.isNotBlank() }.distinct()
            "<h2>Slide ${i + 1}</h2>" + image(picture, "display:block;width:100%;max-width:480px;border:1px solid #CBD5E1;margin-bottom:8px") + text.joinToString("") { paragraphs(it) }
        }
        return ParsedOfficeDocument.RichHtml("Keynote", "Small slide pictures, where the file has them, with the text of each slide. Animations are not shown.", body.joinToString(""))
    }

    private fun numbers(all: List<Item>, byId: Map<Long, Item>): ParsedOfficeDocument? {
        val used = HashSet<Long>()
        val sheets = all.filter { it.type == 2 }.flatMap { sheet ->
            val name = sheet.message.text(1).orEmpty()
            sheet.message.links(2).mapNotNull { byId[it] }.filter { it.type == 6000 }.mapNotNull { info ->
                val model = byId[info.message.link(2)]?.takeIf { it.type == 6001 } ?: return@mapNotNull null
                used.add(model.id)
                runCatching { table(model.message, byId, name + " – " + model.message.text(8).orEmpty()) }.getOrNull()
            }
        } + all.filter { it.type == 6001 && it.id !in used }.mapNotNull { runCatching { table(it.message, byId, it.message.text(8) ?: "Table") }.getOrNull() }
        val notes = all.map { words(it) }.filter { it.isNotBlank() }.distinct()
        val extra = if (notes.isEmpty()) emptyList() else listOf(DataParsers.sheet("Text boxes", notes.map { listOf(it) }))
        if (sheets.isEmpty() && extra.isEmpty()) return null
        return ParsedOfficeDocument.Workbook("Numbers", "Saved cell values; charts and styling are not shown.", sheets + extra)
    }

    private fun table(m: Message, byId: Map<Long, Item>, name: String): ParsedTableData {
        val store = requireNotNull(m.message(4))
        fun entries(field: Int) = store.link(field)?.let { byId[it] }?.message?.all(3).orEmpty().map { Message(it) }.associateBy { it.number(1) ?: -1 }
        val strings = entries(4).mapValues { it.value.text(3).orEmpty() }
        val rich = entries(17).mapValues { (_, e) -> words(byId[byId[e.link(9)]?.message?.link(1)]) }
        val rows = (m.number(6) ?: 0).toInt().coerceIn(1, 2_001); val columns = (m.number(7) ?: 0).toInt().coerceIn(1, 65)
        val grid = List(rows) { Array(columns) { "" } }
        val tiles = requireNotNull(store.message(3))
        val high = (tiles.number(2) ?: 256).toInt()
        for (t in tiles.all(1).map { Message(it) }) {
            val first = (t.number(1) ?: 0).toInt() * high
            for (r in byId[t.link(2)]?.message?.all(5).orEmpty().map { Message(it) }) {
                val row = first + (r.number(1) ?: 0).toInt()
                if (row !in 0 until rows) continue
                val modern = r.bytes(6)?.isNotEmpty() == true
                val cells = r.bytes(if (modern) 6 else 3) ?: continue
                val places = r.bytes(if (modern) 7 else 4) ?: continue
                val unit = if (modern && r.number(8) == 1L) 4 else 1
                for (c in 0 until minOf(columns, places.size / 2)) {
                    val at = places.u16(c * 2)
                    if (at != 0xFFFF) grid[row][c] = runCatching { if (modern) cell(cells, at * unit, strings, rich) else oldCell(cells, at, strings) }.getOrDefault("")
                }
            }
        }
        return DataParsers.sheet(name.trim(' ', '–'), grid.map { it.toList() })
    }

    private fun show(type: Int, text: String?, number: String?, seconds: Double?): String = when (type) {
        5 -> seconds?.let { s -> Date(978_307_200_000L + (s * 1000).toLong()).let { d -> SimpleDateFormat(if (s % 86_400 == 0.0) "yyyy-MM-dd" else "yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(d) } }.orEmpty()
        6 -> if ((number ?: "0") == "0") "FALSE" else "TRUE"
        7 -> number?.toDoubleOrNull()?.toLong()?.let { String.format(Locale.US, "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) }.orEmpty()
        8 -> "#ERROR"
        else -> text ?: number.orEmpty()
    }

    private fun plain(v: Double) = if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()

    /** Cells as stored up to 2017. */
    private fun oldCell(b: ByteArray, at: Int, strings: Map<Long, String>): String {
        val flags = b.i32(at + 4)
        var p = at + 12 + 4 * (Integer.bitCount(flags and 0x0D8E) + Integer.bitCount(flags and 0x3000))
        if (flags and 0x200 != 0) p += 4
        var text: String? = null; var number: String? = null; var seconds: Double? = null
        if (flags and 0x10 != 0) { text = strings[b.i32(p).toLong()]; p += 4 }
        if (flags and 0x20 != 0) { number = plain(b.f64(p)); p += 8 }
        if (flags and 0x40 != 0) seconds = b.f64(p)
        return show(b[at + 1].toInt(), text, number, seconds)
    }

    private fun cell(b: ByteArray, at: Int, strings: Map<Long, String>, rich: Map<Long, String>): String {
        val flags = b.i32(at + 8); var p = at + 12
        var text: String? = null; var number: String? = null; var seconds: Double? = null
        if (flags and 1 != 0) {
            val exponent = (((b[p + 15].toInt() and 127) shl 7) or ((b[p + 14].toInt() and 255) shr 1)) - 0x1820
            val digits = ByteArray(15) { i -> if (i == 0) (b[p + 14].toInt() and 1).toByte() else b[p + 14 - i] }
            number = BigDecimal(BigInteger(if (b[p + 15] < 0) -1 else 1, digits)).scaleByPowerOfTen(exponent.coerceIn(-400, 400)).let { if (it.signum() == 0) "0" else it.round(java.math.MathContext(15)).stripTrailingZeros().toPlainString() }
            p += 16
        }
        if (flags and 2 != 0) { number = plain(b.f64(p)); p += 8 }
        if (flags and 4 != 0) { seconds = b.f64(p); p += 8 }
        if (flags and 8 != 0) { text = strings[b.i32(p).toLong()]; p += 4 }
        if (flags and 16 != 0) text = rich[b.i32(p).toLong()]
        return show(b[at + 1].toInt(), text, number, seconds)
    }

    private val TEXT_TYPES = setOf(2001, 2005)
}
