package com.oneview.app.engines.legacy

import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml

/** Word 97-2003 (.doc): text, headings, bold/italic/underline, lists, tables and inline pictures. */
object LegacyWordParser {

    private const val MAX_CHARS = 2_000_000
    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

    /** Formatting that applies to the byte range [start, end) of the WordDocument stream. */
    private class Props(val start: Int, val end: Int, val style: Int, val sprms: Map<Int, Int>)

    private class ListLevel(val startAt: Int, val format: Int, val template: String)

    fun parse(ole: OleFile): ParsedOfficeDocument.RichHtml {
        val doc = requireNotNull(ole.stream("WordDocument")) { "Missing WordDocument stream" }
        require(doc.u16(0) == 0xA5EC && doc.u16(2) >= 193) { "Word 95 and older files are not supported" }
        val flags = doc.u16(10)
        if (flags and 0x0100 != 0) throw OfficeEncryptedException("This Word document is password-protected.")
        val table = requireNotNull(ole.stream(if (flags and 0x0200 != 0) "1Table" else "0Table")) { "Missing table stream" }
        val pictures = ole.stream("Data") ?: ByteArray(0)

        val length = doc.i32(0x4C).coerceIn(0, MAX_CHARS)
        val text = CharArray(length)
        val position = IntArray(length)
        readPieces(table.slice(doc.i32(0x1A2), doc.i32(0x1A6)), doc, text, position)

        val characters = readFormatting(doc, table, doc.i32(0xFA), doc.i32(0xFE), paragraphs = false)
        val paragraphs = readFormatting(doc, table, doc.i32(0x102), doc.i32(0x106), paragraphs = true)
        val lists = Lists(table, doc.i32(0x2E2), doc.i32(0x2E6), doc.i32(0x2EA))

        val html = StringBuilder()
        val rows = ArrayList<List<String>>()
        var cells = ArrayList<String>()
        val cell = StringBuilder()
        var imageBudget = MAX_IMAGE_BYTES
        val fields = ArrayDeque<Boolean>() // true while inside a field's hidden code part

        fun flushTable() {
            if (cells.isNotEmpty()) rows.add(cells)
            cells = ArrayList()
            cell.clear()
            if (rows.isEmpty()) return
            html.append("<table>")
            rows.forEach { row -> html.append("<tr>").append(row.joinToString("") { "<td>$it</td>" }).append("</tr>") }
            html.append("</table>")
            rows.clear()
        }

        fun renderRuns(from: Int, to: Int): String {
            val out = StringBuilder()
            var open = ""
            for (i in from until to) {
                when (text[i].code) {
                    0x13 -> { fields.addLast(true); continue }
                    0x14 -> { if (fields.isNotEmpty()) { fields.removeLast(); fields.addLast(false) }; continue }
                    0x15 -> { fields.removeLastOrNull(); continue }
                }
                if (fields.any { it }) continue
                val sprms = find(characters, position[i])?.sprms.orEmpty()
                if (on(sprms[0x0800]) || on(sprms[0x083C])) continue // deleted revision or hidden text
                val tags = buildString {
                    if (on(sprms[0x0835])) append("<b>")
                    if (on(sprms[0x0836])) append("<i>")
                    if ((sprms[0x2A3E] ?: 0) != 0) append("<u>")
                    if (on(sprms[0x0837])) append("<s>")
                }
                if (tags != open) {
                    out.append(closing(open)).append(tags)
                    open = tags
                }
                when (val c = text[i]) {
                    '\u0001' -> sprms[0x6A03]?.let { at ->
                        val size = pictures.i32(at)
                        if (size in 1..imageBudget) inlineImage(pictures, at + pictures.u16(at + 4), size - pictures.u16(at + 4))?.let {
                            imageBudget -= size
                            out.append(it)
                        }
                    }
                    '\u000B' -> out.append("<br>")
                    '\u001E' -> out.append('\u2011')
                    '\t' -> out.append("&emsp;")
                    else -> if (c >= ' ') out.append(escapeHtml(c.toString()))
                }
            }
            return out.append(closing(open)).toString()
        }

        var start = 0
        for (i in 0 until length) {
            val mark = text[i].code
            if (mark != 0x0D && mark != 0x07 && mark != 0x0C && i != length - 1) continue
            val props = find(paragraphs, position[i])
            val isMark = mark == 0x0D || mark == 0x07 || mark == 0x0C
            val content = renderRuns(start, if (isMark) i else i + 1)
            start = i + 1
            val inTable = (props?.sprms?.get(0x2416) ?: 0) != 0 || mark == 0x07
            if (inTable) {
                when {
                    (props?.sprms?.get(0x2417) ?: 0) != 0 -> { rows.add(cells); cells = ArrayList(); cell.clear() }
                    mark == 0x07 -> { cells.add(cell.append(content).toString()); cell.clear() }
                    else -> cell.append(content).append("<br>")
                }
                continue
            }
            flushTable()
            if (content.isBlank()) continue
            val style = props?.style ?: 0
            val label = props?.sprms?.let { lists.label(it[0x460B] ?: 0, it[0x260A] ?: 0) }
            when {
                label != null -> {
                    val indent = 1.4 * (1 + (props.sprms[0x260A] ?: 0))
                    html.append("<p style=\"margin:0.25em 0 0.25em ${indent}em\">").append(escapeHtml(label)).append("&ensp;").append(content).append("</p>")
                }
                style in 1..9 -> html.append("<h${minOf(style, 6)}>").append(content).append("</h${minOf(style, 6)}>")
                else -> html.append("<p>").append(content).append("</p>")
            }
        }
        flushTable()

        return ParsedOfficeDocument.RichHtml(
            formatLabel = "DOC",
            fidelityNote = "Word 97-2003 view: text, headings, lists, tables and inline pictures. Page layout, headers, footnotes and floating shapes are not shown.",
            bodyHtml = html.toString().ifBlank { "<p><em>This document contains no text.</em></p>" }
        )
    }

    private fun on(value: Int?) = value != null && value != 0 && value != 0x80
    private fun closing(tags: String) = Regex("<(\\w)>").findAll(tags).toList().asReversed().joinToString("") { "</${it.groupValues[1]}>" }

    /** Text is stored in pieces that are either UTF-16 or single-byte Windows-1252. */
    private fun readPieces(clx: ByteArray, doc: ByteArray, text: CharArray, position: IntArray) {
        var at = 0
        while (at < clx.size && clx.u8(at) == 1) at += 3 + clx.u16(at + 1)
        require(clx.u8(at) == 2) { "Missing piece table" }
        val plc = clx.slice(at + 5, clx.i32(at + 1))
        val count = (plc.size - 4) / 12
        for (piece in 0 until count) {
            val first = plc.i32(piece * 4)
            val last = plc.i32(piece * 4 + 4).coerceAtMost(text.size)
            val fc = plc.i32((count + 1) * 4 + piece * 8 + 2)
            val compressed = fc and 0x40000000 != 0
            val base = if (compressed) (fc and 0x3FFFFFFF) / 2 else fc and 0x3FFFFFFF
            if (first < 0) continue
            val decoded = if (compressed) String(doc.slice(base, last - first), WINDOWS_1252) else ""
            for (cp in first until last) {
                val offset = base + (cp - first) * (if (compressed) 1 else 2)
                position[cp] = offset
                text[cp] = if (compressed) decoded.getOrElse(cp - first) { ' ' } else doc.u16(offset).toChar()
            }
        }
    }

    private fun readFormatting(doc: ByteArray, table: ByteArray, at: Int, size: Int, paragraphs: Boolean): List<Props> {
        val count = (size - 4) / 8
        val out = ArrayList<Props>()
        for (i in 0 until count) {
            val page = doc.slice((table.i32(at + (count + 1) * 4 + i * 4) and 0x3FFFFF) * 512, 512)
            val runs = page.u8(511)
            for (run in 0 until runs) {
                val start = page.i32(run * 4)
                val end = page.i32(run * 4 + 4)
                val slot = (runs + 1) * 4 + run * (if (paragraphs) 13 else 1)
                var offset = page.u8(slot) * 2
                if (offset == 0) {
                    out.add(Props(start, end, 0, emptyMap()))
                    continue
                }
                var bytes = page.u8(offset++)
                if (paragraphs) bytes = if (bytes == 0) page.u8(offset++) * 2 else bytes * 2 - 1
                val style = if (paragraphs) page.u16(offset) else 0
                val skip = if (paragraphs) 2 else 0
                out.add(Props(start, end, style, readSprms(page.slice(offset + skip, bytes - skip))))
            }
        }
        return out.sortedBy { it.start }
    }

    private fun readSprms(bytes: ByteArray): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        var at = 0
        while (at + 2 < bytes.size) {
            val sprm = bytes.u16(at)
            at += 2
            val size = when (sprm ushr 13) {
                0, 1 -> 1
                2, 4, 5 -> 2
                3 -> 4
                7 -> 3
                else -> if (sprm == 0xD608) bytes.u16(at) + 1 else bytes.u8(at) + 1
            }
            out[sprm] = when (size) { 1 -> bytes.u8(at); 2 -> bytes.u16(at); else -> bytes.i32(at) }
            at += size
        }
        return out
    }

    private fun find(props: List<Props>, position: Int): Props? {
        var low = 0
        var high = props.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            when {
                position < props[mid].start -> high = mid - 1
                position >= props[mid].end -> low = mid + 1
                else -> return props[mid]
            }
        }
        return null
    }

    private class Lists(table: ByteArray, lstAt: Int, lstSize: Int, lfoAt: Int) {
        private val levels = HashMap<Int, List<ListLevel>>()
        private val listIds = ArrayList<Int>()
        private val counters = HashMap<Int, IntArray>()

        init {
            if (lstSize > 0) {
                val count = table.u16(lstAt)
                var at = lstAt + 2 + count * 28
                for (i in 0 until count) {
                    val head = lstAt + 2 + i * 28
                    levels[table.i32(head)] = List(if (table.u8(head + 26) and 1 != 0) 1 else 9) {
                        val text = at + 28 + table.u8(at + 24) + table.u8(at + 25)
                        val chars = table.u16(text)
                        ListLevel(table.i32(at), table.u8(at + 4), table.utf16(text + 2, chars.coerceAtMost(255)))
                            .also { at = text + 2 + chars * 2 }
                    }
                }
                for (i in 0 until table.i32(lfoAt).coerceIn(0, 10_000)) listIds.add(table.i32(lfoAt + 4 + i * 16))
            }
        }

        fun label(ilfo: Int, level: Int): String? {
            val id = listIds.getOrNull(ilfo - 1) ?: return null
            val all = levels[id] ?: return null
            val current = all.getOrNull(level) ?: return null
            if (current.format == 23) return "•"
            if (current.format == 255) return ""
            val counts = counters.getOrPut(id) { IntArray(9) { (all.getOrNull(it)?.startAt ?: 1) - 1 } }
            counts[level]++
            for (deeper in level + 1 until 9) counts[deeper] = (all.getOrNull(deeper)?.startAt ?: 1) - 1
            return current.template.map { c ->
                if (c.code < 9) number(counts[c.code].coerceAtLeast(1), all.getOrNull(c.code)?.format ?: 0) else c.toString()
            }.joinToString("")
        }

        private fun number(value: Int, format: Int): String = when (format) {
            1 -> roman(value)
            2 -> roman(value).lowercase()
            3 -> ('A' + (value - 1) % 26).toString().repeat((value - 1) / 26 + 1)
            4 -> ('a' + (value - 1) % 26).toString().repeat((value - 1) / 26 + 1)
            22 -> value.toString().padStart(2, '0')
            else -> value.toString()
        }

        private fun roman(value: Int): String {
            var rest = value.coerceIn(1, 3999)
            return buildString {
                for ((n, s) in listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")) {
                    while (rest >= n) { append(s); rest -= n }
                }
            }
        }
    }
}
