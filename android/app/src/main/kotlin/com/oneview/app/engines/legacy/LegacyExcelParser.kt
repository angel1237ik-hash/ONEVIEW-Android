package com.oneview.app.engines.legacy

import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.office.SpreadsheetNumberFormat
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.SpreadsheetCellMeta
import java.io.InputStream
import java.math.BigDecimal
import java.util.TreeMap

/** Excel 5-2003 (.xls) and Excel binary workbooks (.xlsb): cell values with their number formats. */
object LegacyExcelParser {

    private const val MAX_ROWS = 2_000
    private const val MAX_COLS = 64
    private const val NOTE =
        "Spreadsheet view: cell values with number formats, bold text, alignment and merged cells. Formulas show their last saved result; charts and macros are not shown."

    private class Style(val formatId: Int, val bold: Boolean, val align: String?)

    private class SheetBuilder(private val name: String, private val book: Book) {
        private val rows = TreeMap<Int, TreeMap<Int, String>>()
        private val meta = HashMap<Pair<Int, Int>, SpreadsheetCellMeta>()
        private var truncated = false

        fun number(row: Int, col: Int, style: Int, value: Double) {
            val raw = if (value.isFinite()) BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else "#NUM!"
            val id = book.styles.getOrNull(style)?.formatId ?: 0
            put(row, col, style, SpreadsheetNumberFormat.format(raw, id, book.formats[id], book.uses1904), numeric = true)
        }

        fun text(row: Int, col: Int, style: Int, value: String) = put(row, col, style, value, numeric = false)

        private fun put(row: Int, col: Int, styleIndex: Int, value: String, numeric: Boolean) {
            if (row !in 0 until MAX_ROWS || col !in 0 until MAX_COLS) {
                truncated = true
                return
            }
            if (value.isEmpty()) return
            rows.getOrPut(row) { TreeMap() }[col] = value
            val style = book.styles.getOrNull(styleIndex)
            val align = style?.align ?: if (numeric) "right" else null
            if (style?.bold == true || align != null) {
                meta[row to col] = SpreadsheetCellMeta(isBold = style?.bold == true, horizontalAlign = align)
            }
        }

        fun merge(firstRow: Int, lastRow: Int, firstCol: Int, lastCol: Int) {
            if (firstRow >= MAX_ROWS || firstCol >= MAX_COLS) return
            val old = meta[firstRow to firstCol] ?: SpreadsheetCellMeta()
            meta[firstRow to firstCol] = old.copy(rowSpan = lastRow - firstRow + 1, colSpan = lastCol - firstCol + 1)
        }

        fun build(): ParsedTableData {
            val columns = (rows.values.maxOfOrNull { it.lastKey() } ?: -1) + 1
            val count = if (rows.isEmpty()) 0 else rows.lastKey() + 1
            return ParsedTableData(
                sheetName = name,
                rows = List(count) { r -> List(columns) { c -> rows[r]?.get(c).orEmpty() } },
                maxColumns = columns,
                isTruncated = truncated,
                delimiterLabel = "XLS",
                cellMeta = meta
            )
        }
    }

    private class Book {
        val strings = ArrayList<String>()
        val fontsBold = ArrayList<Boolean>()
        val formats = HashMap<Int, String>()
        val styles = ArrayList<Style>()
        val sheets = ArrayList<Pair<String, Int>>()
        var uses1904 = false
        var unicode = true
    }

    private fun rk(value: Int): Double {
        val number = if (value and 2 != 0) (value shr 2).toDouble() else Double.fromBits((value and 3.inv()).toLong() shl 32)
        return if (value and 1 != 0) BigDecimal.valueOf(number).movePointLeft(2).toDouble() else number
    }

    private fun errorText(code: Int) = when (code) {
        0x00 -> "#NULL!"; 0x07 -> "#DIV/0!"; 0x0F -> "#VALUE!"; 0x17 -> "#REF!"
        0x1D -> "#NAME?"; 0x24 -> "#NUM!"; 0x2A -> "#N/A"; else -> "#ERROR"
    }

    private fun align(bits: Int) = when (bits and 7) { 1 -> "left"; 2, 6 -> "center"; 3 -> "right"; else -> null }

    fun parseXls(ole: OleFile): ParsedOfficeDocument.Workbook {
        val data = requireNotNull(ole.stream("Workbook") ?: ole.stream("Book")) { "Missing Workbook stream" }
        val book = Book()
        readGlobals(data, book)
        return ParsedOfficeDocument.Workbook("XLS", NOTE, book.sheets.map { (name, at) -> readSheet(data, at, name, book) })
    }

    private fun readGlobals(data: ByteArray, book: Book) {
        var at = 0
        while (at + 4 <= data.size) {
            val id = data.u16(at)
            val size = data.u16(at + 2)
            val body = at + 4
            at = body + size
            when (id) {
                0x0809 -> book.unicode = data.u16(body) >= 0x0600
                0x002F -> throw OfficeEncryptedException("This Excel workbook is password-protected.")
                0x0022 -> book.uses1904 = data.u16(body) == 1
                0x0031 -> {
                    book.fontsBold.add(data.u16(body + 6) >= 600)
                    if (book.fontsBold.size == 4) book.fontsBold.add(false) // font index 4 is never used
                }
                0x041E -> book.formats[data.u16(body)] =
                    if (book.unicode) unicodeString(data, body + 4, data.u16(body + 2)) else ansi(data, body + 3, data.u8(body + 2))
                0x00E0 -> book.styles.add(
                    Style(data.u16(body + 2), book.fontsBold.getOrElse(data.u16(body)) { false }, align(data.u8(body + 6)))
                )
                0x0085 -> if (data.u8(body + 5) == 0) {
                    val length = data.u8(body + 6)
                    val name = if (book.unicode) unicodeString(data, body + 7, length) else ansi(data, body + 7, length)
                    book.sheets.add(name to data.i32(body))
                }
                0x00FC -> {
                    val parts = arrayListOf(data.slice(body, size))
                    while (data.u16(at) == 0x003C && at + 4 <= data.size) {
                        parts.add(data.slice(at + 4, data.u16(at + 2)))
                        at += 4 + data.u16(at + 2)
                    }
                    readSharedStrings(parts, book)
                }
                0x000A -> return
            }
        }
    }

    private fun ansi(data: ByteArray, at: Int, length: Int) = String(data.slice(at, length), WINDOWS_1252)

    /** A string body: one flag byte, optional rich-text/phonetic counts, then 1- or 2-byte characters. */
    private fun unicodeString(data: ByteArray, at: Int, chars: Int): String {
        val flags = data.u8(at)
        val start = at + 1 + (if (flags and 8 != 0) 2 else 0) + (if (flags and 4 != 0) 4 else 0)
        return if (flags and 1 != 0) data.utf16(start, chars) else String(data.slice(start, chars), Charsets.ISO_8859_1)
    }

    /** Strings may continue in the next record, which then starts with a fresh 1/2-byte flag. */
    private fun readSharedStrings(parts: List<ByteArray>, book: Book) {
        var part = 0
        var at = 8
        fun skip(bytes: Int) {
            at += bytes
            while (part < parts.size && at >= parts[part].size) { at -= parts[part].size; part++ }
        }
        val total = parts[0].i32(4)
        while (book.strings.size < total) {
            while (part < parts.size && at >= parts[part].size) { at -= parts[part].size; part++ }
            val first = parts.getOrNull(part) ?: return
            var left = first.u16(at)
            var flags = first.u8(at + 2)
            at += 3
            var extra = 0
            if (flags and 8 != 0) { extra += first.u16(at) * 4; at += 2 }
            if (flags and 4 != 0) { extra += first.i32(at); at += 4 }
            val text = StringBuilder()
            while (left > 0) {
                if (at >= (parts.getOrNull(part) ?: return).size) {
                    part++
                    flags = (parts.getOrNull(part) ?: return).u8(0)
                    at = 1
                }
                val now = parts[part]
                val width = if (flags and 1 != 0) 2 else 1
                val take = minOf(left, (now.size - at) / width)
                if (take <= 0) return
                text.append(if (width == 2) now.utf16(at, take) else String(now.slice(at, take), Charsets.ISO_8859_1))
                at += take * width
                left -= take
            }
            book.strings.add(text.toString())
            skip(extra)
        }
    }

    private fun readSheet(data: ByteArray, start: Int, name: String, book: Book): ParsedTableData {
        val sheet = SheetBuilder(name, book)
        var at = start
        var depth = 0
        var formulaCell: Triple<Int, Int, Int>? = null
        while (at >= 0 && at + 4 <= data.size) {
            val id = data.u16(at)
            val size = data.u16(at + 2)
            val b = at + 4
            at = b + size
            if (id == 0x0809) depth++ // embedded charts are nested sub-streams
            if (id == 0x000A && --depth <= 0) break
            if (depth != 1) continue
            val row = data.u16(b)
            val col = data.u16(b + 2)
            val style = data.u16(b + 4)
            when (id) {
                0x0203 -> sheet.number(row, col, style, data.f64(b + 6))
                0x027E -> sheet.number(row, col, style, rk(data.i32(b + 6)))
                0x00BD -> for (i in 0 until (size - 6) / 6) {
                    sheet.number(row, col + i, data.u16(b + 4 + i * 6), rk(data.i32(b + 6 + i * 6)))
                }
                0x00FD -> sheet.text(row, col, style, book.strings.getOrElse(data.i32(b + 6)) { "" })
                0x0204, 0x00D6 -> sheet.text(
                    row, col, style,
                    if (book.unicode) unicodeString(data, b + 8, data.u16(b + 6)) else ansi(data, b + 8, data.u16(b + 6))
                )
                0x0205 -> sheet.text(row, col, style, if (data.u8(b + 7) != 0) errorText(data.u8(b + 6)) else if (data.u8(b + 6) != 0) "TRUE" else "FALSE")
                0x0006 -> if (data.u16(b + 12) != 0xFFFF) {
                    sheet.number(row, col, style, data.f64(b + 6))
                } else when (data.u8(b + 6)) {
                    0 -> formulaCell = Triple(row, col, style)
                    1 -> sheet.text(row, col, style, if (data.u8(b + 8) != 0) "TRUE" else "FALSE")
                    2 -> sheet.text(row, col, style, errorText(data.u8(b + 8)))
                }
                0x0207 -> formulaCell?.let { (r, c, s) ->
                    sheet.text(r, c, s, if (book.unicode) unicodeString(data, b + 2, data.u16(b)) else ansi(data, b + 2, data.u16(b)))
                    formulaCell = null
                }
                0x00E5 -> for (i in 0 until data.u16(b)) {
                    val m = b + 2 + i * 8
                    sheet.merge(data.u16(m), data.u16(m + 2), data.u16(m + 4), data.u16(m + 6))
                }
            }
        }
        return sheet.build()
    }

    fun parseXlsb(input: InputStream): ParsedOfficeDocument.Workbook {
        val parts = SafeZipReader.readZipEntriesFromStream(
            input,
            filter = { it.startsWith("xl/", true) && (it.endsWith(".bin", true) || it.endsWith("workbook.bin.rels", true)) },
            maxEntryBytes = 24L * 1024 * 1024
        ).mapKeys { it.key.lowercase() }
        val workbook = requireNotNull(parts["xl/workbook.bin"]) { "Missing xl/workbook.bin" }
        val rels = parts["xl/_rels/workbook.bin.rels"]?.toString(Charsets.UTF_8).orEmpty()
        val targets = Regex("<Relationship\\b[^>]*>").findAll(rels).associate { m ->
            fun attribute(name: String) = Regex("\\b$name=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1).orEmpty()
            attribute("Id") to attribute("Target")
        }
        val book = Book()
        val sheetPaths = ArrayList<Pair<String, String>>()

        records(workbook) { id, b, _ ->
            when (id) {
                153 -> book.uses1904 = workbook.i32(b) and 1 != 0
                156 -> {
                    val rel = wide(workbook, b + 8)
                    val name = wide(workbook, b + 12 + rel.length * 2)
                    targets[rel]?.let { sheetPaths.add(name to ("xl/" + it.removePrefix("/xl/")).lowercase()) }
                }
            }
        }
        parts["xl/styles.bin"]?.let { styles ->
            var inCellStyles = false
            records(styles) { id, b, _ ->
                when (id) {
                    44 -> book.formats[styles.u16(b)] = wide(styles, b + 2)
                    43 -> book.fontsBold.add(styles.u16(b + 4) >= 600)
                    617 -> inCellStyles = true
                    618 -> inCellStyles = false
                    47 -> if (inCellStyles) book.styles.add(
                        Style(styles.u16(b + 2), book.fontsBold.getOrElse(styles.u16(b + 4)) { false }, align(styles.u8(b + 12)))
                    )
                }
            }
        }
        parts["xl/sharedstrings.bin"]?.let { shared ->
            records(shared) { id, b, _ -> if (id == 19) book.strings.add(wide(shared, b + 1)) }
        }

        return ParsedOfficeDocument.Workbook("XLSB", NOTE, sheetPaths.mapNotNull { (name, path) ->
            val data = parts[path] ?: return@mapNotNull null
            val sheet = SheetBuilder(name, book)
            var row = 0
            records(data) { id, b, _ ->
                val col = data.i32(b)
                val style = data.i32(b + 4) and 0xFFFFFF
                when (id) {
                    0 -> row = data.i32(b)
                    2 -> sheet.number(row, col, style, rk(data.i32(b + 8)))
                    3, 11 -> sheet.text(row, col, style, errorText(data.u8(b + 8)))
                    4, 10 -> sheet.text(row, col, style, if (data.u8(b + 8) != 0) "TRUE" else "FALSE")
                    5, 9 -> sheet.number(row, col, style, data.f64(b + 8))
                    6, 8 -> sheet.text(row, col, style, wide(data, b + 8))
                    7 -> sheet.text(row, col, style, book.strings.getOrElse(data.i32(b + 8)) { "" })
                    176 -> sheet.merge(data.i32(b), data.i32(b + 4), data.i32(b + 8), data.i32(b + 12))
                }
            }
            sheet.build()
        })
    }

    private fun wide(data: ByteArray, at: Int): String {
        val length = data.i32(at)
        return if (length in 1..32_767 * 2) data.utf16(at + 4, length) else ""
    }

    private inline fun records(data: ByteArray, onRecord: (id: Int, body: Int, size: Int) -> Unit) {
        var at = 0
        while (at < data.size) {
            var id = data.u8(at++)
            if (id and 0x80 != 0) id = (id and 0x7F) or ((data.u8(at++) and 0x7F) shl 7)
            var size = 0
            for (shift in 0..21 step 7) {
                val next = data.u8(at++)
                size = size or ((next and 0x7F) shl shift)
                if (next and 0x80 == 0) break
            }
            onRecord(id, at, size)
            at += size
        }
    }
}
