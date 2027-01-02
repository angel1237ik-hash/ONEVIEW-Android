package com.oneview.app.engines.office

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.attrRel
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.SpreadsheetCellMeta
import com.oneview.app.engines.structured.StructuredParsers
import org.w3c.dom.Element
import java.io.InputStream
import java.util.Base64
import java.util.Locale

data class SlideData(
    val index: Int,
    val title: String,
    val bodyHtml: String,
    val speakerNotes: String? = null,
    val aspectRatio: Float = 16f / 9f,
    val bgColorHex: String? = null
)

sealed interface ParsedOfficeDocument {
    val formatLabel: String
    val fidelityNote: String

    data class RichHtml(
        override val formatLabel: String,
        override val fidelityNote: String,
        val bodyHtml: String
    ) : ParsedOfficeDocument

    data class Workbook(
        override val formatLabel: String,
        override val fidelityNote: String,
        val sheets: List<ParsedTableData>
    ) : ParsedOfficeDocument

    data class Deck(
        override val formatLabel: String,
        override val fidelityNote: String,
        val slides: List<SlideData>
    ) : ParsedOfficeDocument
}

class OfficeEncryptedException(message: String) : SecurityException(message)

/**
 * Pure JVM-testable offline parsers for OOXML (DOCX, XLSX, PPTX) and
 * OpenDocument (ODT, ODS, ODP). Produces structured HTML, multi-sheet tables,
 * and paged slide decks without external native/AWT libraries.
 */
object OfficeParsers {

    private const val MAX_INLINE_IMAGE_BYTES = 2 * 1024 * 1024
    private const val MAX_SHEET_ROWS = 2_000
    private const val MAX_SHEET_COLS = 64
    private val ALLOWED_IMAGE_MIMES = setOf("image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp")

    fun parseDocx(input: InputStream): ParsedOfficeDocument.RichHtml {
        val entries = readOfficeZip(input)
        val docBytes = findIgnoreCase(entries, "word/document.xml")
            ?: throw IllegalArgumentException("Invalid DOCX: missing word/document.xml")
        val rels = parseRelationships(findIgnoreCase(entries, "word/_rels/document.xml.rels"), "word/document.xml")
        val doc = SafeXmlParser.parse(docBytes)
        val body = doc.documentElement.firstChildLocal("body")
            ?: throw IllegalArgumentException("Invalid DOCX: missing w:body")

        // Optional subtle header / footer extraction from OOXML parts
        val headerText = entries.entries
            .filter { Regex("""^word/header\d*\.xml$""", RegexOption.IGNORE_CASE).matches(it.key) }
            .sortedBy { it.key }
            .firstNotNullOfOrNull { (_, bytes) -> extractDocxPartPlainText(bytes) }
        val footerText = entries.entries
            .filter { Regex("""^word/footer\d*\.xml$""", RegexOption.IGNORE_CASE).matches(it.key) }
            .sortedBy { it.key }
            .firstNotNullOfOrNull { (_, bytes) -> extractDocxPartPlainText(bytes) }

        val out = StringBuilder()
        if (!headerText.isNullOrBlank()) {
            out.append("""<div class="ov-hf">${StructuredParsers.escapeHtml(headerText)}</div>""" + "\n")
        }
        val numbering = DocxNumbering(findIgnoreCase(entries, "word/numbering.xml"))
        val lists = ArrayDeque<String>() // open "ul"/"ol" tags, one per nesting level
        fun closeLists(downTo: Int = 0) {
            while (lists.size > downTo) out.append("</").append(lists.removeLast()).append(">\n")
        }
        for (child in docxBlocks(body)) {
            val tag = child.localName ?: child.tagName.substringAfter(':')
            when (tag) {
                "p" -> {
                    val pPr = child.firstChildLocal("pPr")
                    val styleVal = pPr?.firstChildLocal("pStyle")?.attrLocal("val").orEmpty()
                    val listItem = numbering.next(pPr?.firstChildLocal("numPr"), styleVal)
                    if (listItem == null) {
                        closeLists()
                    } else {
                        closeLists(downTo = listItem.level + 1)
                        val listTag = if (listItem.cssStyle != null) "ol" else "ul"
                        if (lists.size == listItem.level + 1 && lists.last() != listTag) closeLists(downTo = listItem.level)
                        while (lists.size <= listItem.level) {
                            out.append("<$listTag>\n")
                            lists.addLast(listTag)
                        }
                    }
                    val headingLevel = when {
                        styleVal.equals("Title", ignoreCase = true) -> 1
                        Regex("heading\\s*([1-6])", RegexOption.IGNORE_CASE).containsMatchIn(styleVal) ->
                            Regex("heading\\s*([1-6])", RegexOption.IGNORE_CASE).find(styleVal)!!.groupValues[1].toInt()
                        else -> null
                    }
                    val alignAttr = when (pPr?.firstChildLocal("jc")?.attrLocal("val")?.lowercase()) {
                        "center" -> " style=\"text-align:center\""
                        "right", "end" -> " style=\"text-align:right\""
                        "both", "distribute" -> " style=\"text-align:justify\""
                        else -> ""
                    }
                    val inner = renderDocxParagraphRuns(child, rels, entries)
                    when {
                        listItem != null -> out.append("<li${listItem.attributes(alignAttr)}>").append(inner).append("</li>\n")
                        headingLevel != null -> out.append("<h$headingLevel$alignAttr>").append(inner).append("</h$headingLevel>\n")
                        inner.isBlank() -> out.append("<p>&nbsp;</p>\n")
                        else -> out.append("<p$alignAttr>").append(inner).append("</p>\n")
                    }
                }
                "tbl" -> {
                    closeLists()
                    out.append(renderDocxTable(child, rels, entries))
                }
            }
        }
        closeLists()
        if (!footerText.isNullOrBlank()) {
            out.append("""<div class="ov-hf-footer">${StructuredParsers.escapeHtml(footerText)}</div>""" + "\n")
        }

        return ParsedOfficeDocument.RichHtml(
            formatLabel = "Word Document (DOCX)",
            fidelityNote = "Structured offline preview: preserves headings, font colors & sizes, alignment, bold/italic/underline/strike, lists, tables with shading & column spans, headers/footers, and embedded images. Exact pagination, charts, and macros may differ from desktop Word.",
            bodyHtml = StructuredParsers.sanitizeHtmlForOfflineView(out.toString())
        )
    }

    private fun extractDocxPartPlainText(xmlBytes: ByteArray): String? {
        return runCatching {
            val doc = SafeXmlParser.parse(xmlBytes)
            paragraphTexts(doc.documentElement)
                .joinToString(" ")
                .takeIf { it.isNotEmpty() && it.length <= 240 }
        }.getOrNull()
    }

    /** Text of each paragraph; runs are joined as-is because a single word is often split across runs. */
    private fun paragraphTexts(root: Element): List<String> = root.descendantsByLocalName("p")
        .map { p -> p.descendantsByLocalName("t").joinToString("") { it.textContent.orEmpty() }.trim() }
        .filter { it.isNotEmpty() }

    /** Paragraphs and tables of a container, looking inside content controls and tracked insertions. */
    private fun docxBlocks(container: Element): List<Element> = container.childElements().flatMap { child ->
        when (child.localName ?: child.tagName.substringAfter(':')) {
            "p", "tbl" -> listOf(child)
            "sdt", "sdtContent", "customXml", "ins", "moveTo" -> docxBlocks(child)
            else -> emptyList()
        }
    }

    private data class DocxListItem(val level: Int, val number: Int, val cssStyle: String?) {
        fun attributes(alignAttr: String): String {
            if (cssStyle == null) return alignAttr
            val align = alignAttr.substringAfter("style=\"", "").substringBefore('"')
            val style = listOf(align, if (cssStyle == "decimal") "" else "list-style-type:$cssStyle")
                .filter { it.isNotEmpty() }
                .joinToString(";")
            return " value=\"$number\"" + if (style.isEmpty()) "" else " style=\"$style\""
        }
    }

    /** Resolves list paragraphs to bullets or numbers; counters go on across interrupting text, as in Word. */
    private class DocxNumbering(numberingBytes: ByteArray?) {
        private class Level(val format: String, val start: Int)

        private val levelsByNumId = HashMap<String, Map<Int, Level>>()
        private val counters = HashMap<String, IntArray>()

        init {
            val root = numberingBytes?.let { runCatching { SafeXmlParser.parse(it).documentElement }.getOrNull() }
            if (root != null) {
                val abstractLevels = root.childElements("abstractNum").associate { abs ->
                    abs.attrLocal("abstractNumId") to abs.childElements("lvl").associate { lvl ->
                        (lvl.attrLocal("ilvl")?.toIntOrNull() ?: 0) to Level(
                            format = lvl.firstChildLocal("numFmt")?.attrLocal("val") ?: "bullet",
                            start = lvl.firstChildLocal("start")?.attrLocal("val")?.toIntOrNull() ?: 1
                        )
                    }
                }
                root.childElements("num").forEach { num ->
                    val id = num.attrLocal("numId") ?: return@forEach
                    levelsByNumId[id] = abstractLevels[num.firstChildLocal("abstractNumId")?.attrLocal("val")].orEmpty()
                }
            }
        }

        fun next(numPr: Element?, styleId: String): DocxListItem? {
            val numId = numPr?.firstChildLocal("numId")?.attrLocal("val")
            if (numId == "0") return null // explicitly "no list"
            val level: Int
            val key: String
            val definition: Level?
            if (numPr != null) {
                level = numPr.firstChildLocal("ilvl")?.attrLocal("val")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                key = numId.orEmpty()
                definition = levelsByNumId[numId]?.get(level)
            } else {
                // Word's built-in list styles keep their numbering in styles.xml
                val match = Regex("^List(Bullet|Number)([2-5]?)$", RegexOption.IGNORE_CASE).find(styleId) ?: return null
                level = (match.groupValues[2].toIntOrNull() ?: 1) - 1
                key = "style"
                definition = if (match.groupValues[1].equals("Number", ignoreCase = true)) Level("decimal", 1) else null
            }
            val css = when (definition?.format) {
                null, "bullet", "none" -> null
                "lowerLetter" -> "lower-alpha"
                "upperLetter" -> "upper-alpha"
                "lowerRoman" -> "lower-roman"
                "upperRoman" -> "upper-roman"
                else -> "decimal"
            }
            val counts = counters.getOrPut(key) { IntArray(9) { -1 } }
            val start = definition?.start ?: 1
            counts[level] = if (counts[level] < 0) start else counts[level] + 1
            for (deeper in level + 1..8) counts[deeper] = -1
            return DocxListItem(level, counts[level], css)
        }
    }

    private fun renderDocxParagraphRuns(
        p: Element,
        rels: Map<String, String>,
        entries: Map<String, ByteArray>
    ): String {
        val sb = StringBuilder()
        for (child in p.childElements()) {
            val tag = child.localName ?: child.tagName.substringAfter(':')
            when (tag) {
                "r" -> sb.append(renderDocxRun(child, rels, entries))
                "hyperlink" -> {
                    val rid = child.attrRel("id")
                    val inner = renderDocxParagraphRuns(child, rels, entries)
                    val target = rid?.let { rels[it] }
                    if (target != null && (target.startsWith("https://") || target.startsWith("http://"))) {
                        sb.append("""<a href="${StructuredParsers.escapeHtml(target)}">$inner</a>""")
                    } else {
                        sb.append(inner)
                    }
                }
                // Wrappers around ordinary runs; tracked deletions (w:del, w:moveFrom) stay hidden.
                "ins", "moveTo", "smartTag", "fldSimple", "sdt", "sdtContent", "customXml", "dir", "bdo" ->
                    sb.append(renderDocxParagraphRuns(child, rels, entries))
            }
        }
        return sb.toString()
    }

    private fun renderDocxRun(
        r: Element,
        rels: Map<String, String>,
        entries: Map<String, ByteArray>
    ): String {
        val rPr = r.firstChildLocal("rPr")
        val isBold = rPr?.firstChildLocal("b")?.let { it.attrLocal("val") != "0" && it.attrLocal("val") != "false" } == true
        val isItalic = rPr?.firstChildLocal("i")?.let { it.attrLocal("val") != "0" && it.attrLocal("val") != "false" } == true
        val isUnderline = rPr?.firstChildLocal("u")?.let { it.attrLocal("val") != "none" } == true
        val isStrike = rPr?.firstChildLocal("strike")?.let { it.attrLocal("val") != "0" && it.attrLocal("val") != "false" } == true
        val colorHex = normalizeHexColor(rPr?.firstChildLocal("color")?.attrLocal("val"))
        val sizeHalfPt = rPr?.firstChildLocal("sz")?.attrLocal("val")?.toIntOrNull()?.takeIf { it in 12..144 }
        val shadingHex = normalizeHexColor(rPr?.firstChildLocal("shd")?.attrLocal("fill"))

        val sb = StringBuilder()
        // Newer drawings are wrapped with a fallback copy; use the first variant only.
        val content = r.childElements().flatMap { child ->
            if ((child.localName ?: child.tagName.substringAfter(':')) == "AlternateContent") {
                (child.firstChildLocal("Choice") ?: child.firstChildLocal("Fallback"))?.childElements().orEmpty()
            } else {
                listOf(child)
            }
        }
        for (child in content) {
            val tag = child.localName ?: child.tagName.substringAfter(':')
            when (tag) {
                "noBreakHyphen" -> sb.append('\u2011')
                "cr" -> sb.append("<br/>")
                "t" -> sb.append(StructuredParsers.escapeHtml(child.textContent.orEmpty()))
                "tab" -> sb.append("&emsp;")
                "br" -> {
                    if (child.attrLocal("type") == "page") sb.append("<hr/>")
                    else sb.append("<br/>")
                }
                "drawing", "pict" -> {
                    val embedId = child.descendantsByLocalName("blip").firstOrNull()?.attrRel("embed")
                        ?: child.descendantsByLocalName("imagedata").firstOrNull()?.attrRel("id")
                    val imgPath = embedId?.let { rels[it] }
                    if (imgPath != null) {
                        toInlineImgTag(entries, imgPath)?.let { sb.append(it) }
                    }
                    child.descendantsByLocalName("txbxContent").firstOrNull()?.let { textBox ->
                        val lines = docxBlocks(textBox).filter { it.localName == "p" }
                            .map { renderDocxParagraphRuns(it, rels, entries) }
                            .filter { it.isNotBlank() }
                        if (lines.isNotEmpty()) sb.append(lines.joinToString("<br/>", prefix = "<br/>", postfix = "<br/>"))
                    }
                }
            }
        }
        var html = sb.toString()
        if (html.isEmpty()) return ""
        if (isBold) html = "<strong>$html</strong>"
        if (isItalic) html = "<em>$html</em>"
        if (isUnderline) html = "<u>$html</u>"
        if (isStrike) html = "<del>$html</del>"

        val styles = mutableListOf<String>()
        colorHex?.let { styles.add("color:$it") }
        sizeHalfPt?.let { styles.add("font-size:${it / 2.0}pt") }
        shadingHex?.let { styles.add("background-color:$it;padding:0 2px;border-radius:3px") }
        if (styles.isNotEmpty()) {
            html = """<span style="${styles.joinToString(";")}">$html</span>"""
        }
        return html
    }

    private fun renderDocxTable(
        tbl: Element,
        rels: Map<String, String>,
        entries: Map<String, ByteArray>
    ): String {
        val sb = StringBuilder("<table><tbody>")
        for ((rowIdx, tr) in tbl.childElements("tr").withIndex()) {
            sb.append("<tr>")
            val cellTag = if (rowIdx == 0) "th" else "td"
            for (tc in tr.childElements("tc")) {
                val tcPr = tc.firstChildLocal("tcPr")
                val gridSpan = tcPr?.firstChildLocal("gridSpan")?.attrLocal("val")?.toIntOrNull()?.takeIf { it > 1 }
                val fillHex = normalizeHexColor(tcPr?.firstChildLocal("shd")?.attrLocal("fill"))
                val colspanAttr = if (gridSpan != null) " colspan=\"$gridSpan\"" else ""
                val styleAttr = if (fillHex != null) " style=\"background-color:$fillHex\"" else ""
                val cellHtml = docxBlocks(tc).joinToString("<br/>") { block ->
                    if (block.localName == "tbl") renderDocxTable(block, rels, entries)
                    else renderDocxParagraphRuns(block, rels, entries)
                }
                sb.append("<$cellTag$colspanAttr$styleAttr>$cellHtml</$cellTag>")
            }
            sb.append("</tr>")
        }
        sb.append("</tbody></table>\n")
        return sb.toString()
    }

    private fun normalizeHexColor(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("#").uppercase(Locale.US)
        if (cleaned == "AUTO" || cleaned == "NONE" || cleaned == "00000000") return null
        return when {
            cleaned.length == 6 && cleaned.all { it in "0123456789ABCDEF" } -> "#$cleaned"
            cleaned.length == 8 && cleaned.all { it in "0123456789ABCDEF" } -> "#${cleaned.substring(2)}"
            else -> null
        }
    }

    fun parseXlsx(input: InputStream): ParsedOfficeDocument.Workbook {
        val entries = readOfficeZip(input)
        val wbBytes = findIgnoreCase(entries, "xl/workbook.xml")
            ?: throw IllegalArgumentException("Invalid XLSX: missing xl/workbook.xml")
        val wbRels = parseRelationships(findIgnoreCase(entries, "xl/_rels/workbook.xml.rels"), "xl/workbook.xml")

        // Load shared strings if present
        val sharedStrings = mutableListOf<String>()
        findIgnoreCase(entries, "xl/sharedStrings.xml")?.let { ssBytes ->
            val ssDoc = SafeXmlParser.parse(ssBytes)
            for (si in ssDoc.documentElement.childElements("si")) {
                // Direct text and rich-text runs, but not the phonetic guide (rPh) of East Asian text
                val text = si.childElements().joinToString("") { part ->
                    when (part.localName) {
                        "t" -> part.textContent.orEmpty()
                        "r" -> part.firstChildLocal("t")?.textContent.orEmpty()
                        else -> ""
                    }
                }
                sharedStrings.add(text)
            }
        }

        // Parse optional styles.xml for bold, colors, fills, alignment, and number formats
        val styles = parseXlsxStyles(findIgnoreCase(entries, "xl/styles.xml"))

        val wbDoc = SafeXmlParser.parse(wbBytes)
        val uses1904Dates = wbDoc.documentElement.firstChildLocal("workbookPr")?.attrLocal("date1904") in setOf("1", "true")
        val sheetEls = wbDoc.documentElement.firstChildLocal("sheets")?.childElements("sheet").orEmpty()
        val sheets = mutableListOf<ParsedTableData>()

        sheetEls.forEachIndexed { idx, sheetEl ->
            val name = sheetEl.attrLocal("name") ?: "Sheet ${idx + 1}"
            val rid = sheetEl.attrRel("id")
            val targetPath = (rid?.let { wbRels[it] }) ?: "xl/worksheets/sheet${idx + 1}.xml"
            val wsBytes = findIgnoreCase(entries, targetPath) ?: return@forEachIndexed
            sheets.add(parseXlsxWorksheet(name, wsBytes, sharedStrings, styles, uses1904Dates))
        }

        if (sheets.isEmpty()) {
            val wsEntries = entries.keys.filter { it.lowercase().startsWith("xl/worksheets/sheet") && it.lowercase().endsWith(".xml") }.sorted()
            wsEntries.forEachIndexed { idx, path ->
                sheets.add(parseXlsxWorksheet("Sheet ${idx + 1}", entries[path]!!, sharedStrings, styles, uses1904Dates))
            }
        }

        if (sheets.isEmpty()) {
            throw IllegalArgumentException("Invalid XLSX: no worksheets found")
        }

        return ParsedOfficeDocument.Workbook(
            formatLabel = "Excel Workbook (XLSX)",
            fidelityNote = "Structured spreadsheet view: renders cell formatting (bold, colors, fills, alignment), percentages/currency/dates, cached formula results, formula expressions, and merged-cell indicators. Live formula recalculation and charts are not evaluated.",
            sheets = sheets
        )
    }

    private data class XlsxCellStyle(
        val numFmtId: Int = 0,
        val numFmtCode: String? = null,
        val isBold: Boolean = false,
        val textColorHex: String? = null,
        val bgColorHex: String? = null,
        val align: String? = null
    )

    private fun parseXlsxStyles(stylesBytes: ByteArray?): List<XlsxCellStyle> {
        if (stylesBytes == null) return emptyList()
        return runCatching {
            val doc = SafeXmlParser.parse(stylesBytes)
            val root = doc.documentElement

            val customFmts = HashMap<Int, String>()
            root.firstChildLocal("numFmts")?.childElements("numFmt")?.forEach { nf ->
                val id = nf.attrLocal("numFmtId")?.toIntOrNull() ?: return@forEach
                val code = nf.attrLocal("formatCode") ?: return@forEach
                customFmts[id] = code
            }

            data class FontStyle(val bold: Boolean, val colorHex: String?)
            val fonts = root.firstChildLocal("fonts")?.childElements("font")?.map { f ->
                val bold = f.firstChildLocal("b")?.let { it.attrLocal("val") != "0" && it.attrLocal("val") != "false" } == true
                val rgb = normalizeHexColor(f.firstChildLocal("color")?.attrLocal("rgb"))
                FontStyle(bold, rgb)
            }.orEmpty()

            val fills = root.firstChildLocal("fills")?.childElements("fill")?.map { fill ->
                val pf = fill.firstChildLocal("patternFill")
                val patternType = pf?.attrLocal("patternType").orEmpty()
                if (patternType.equals("solid", ignoreCase = true)) {
                    normalizeHexColor(pf?.firstChildLocal("fgColor")?.attrLocal("rgb"))
                } else null
            }.orEmpty()

            root.firstChildLocal("cellXfs")?.childElements("xf")?.map { xf ->
                val numFmtId = xf.attrLocal("numFmtId")?.toIntOrNull() ?: 0
                val fontIdx = xf.attrLocal("fontId")?.toIntOrNull() ?: -1
                val fillIdx = xf.attrLocal("fillId")?.toIntOrNull() ?: -1
                val align = xf.firstChildLocal("alignment")?.attrLocal("horizontal")?.lowercase()
                val font = fonts.getOrNull(fontIdx)
                val fill = fills.getOrNull(fillIdx)
                XlsxCellStyle(
                    numFmtId = numFmtId,
                    numFmtCode = customFmts[numFmtId],
                    isBold = font?.bold == true,
                    textColorHex = font?.colorHex,
                    bgColorHex = fill,
                    align = when (align) {
                        "center", "centercontinuous" -> "center"
                        "right" -> "right"
                        "left" -> "left"
                        else -> null
                    }
                )
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun parseXlsxWorksheet(
        name: String,
        wsBytes: ByteArray,
        sharedStrings: List<String>,
        styles: List<XlsxCellStyle> = emptyList(),
        uses1904Dates: Boolean = false
    ): ParsedTableData {
        val doc = SafeXmlParser.parse(wsBytes)
        val root = doc.documentElement
        val sheetData = root.firstChildLocal("sheetData")
            ?: return ParsedTableData(name, emptyList(), 0, false, "XLSX")

        // Collect merge cell spans (e.g., "A1:C1")
        val mergeSpans = HashMap<Pair<Int, Int>, Pair<Int, Int>>()
        root.firstChildLocal("mergeCells")?.childElements("mergeCell")?.forEach { mc ->
            val ref = mc.attrLocal("ref") ?: return@forEach
            val parts = ref.split(':')
            if (parts.size == 2) {
                val startCol = parseColumnIndex(parts[0])
                val startRow = (parts[0].filter(Char::isDigit).toIntOrNull() ?: 1) - 1
                val endCol = parseColumnIndex(parts[1])
                val endRow = (parts[1].filter(Char::isDigit).toIntOrNull() ?: 1) - 1
                if (startRow >= 0 && startCol >= 0) {
                    mergeSpans[startRow to startCol] =
                        ((endRow - startRow + 1).coerceAtLeast(1)) to ((endCol - startCol + 1).coerceAtLeast(1))
                }
            }
        }

        val rows = mutableListOf<List<String>>()
        val cellMeta = HashMap<Pair<Int, Int>, SpreadsheetCellMeta>()
        var maxCols = 0
        var truncated = false

        for (rowEl in sheetData.childElements("row")) {
            // Blank rows are left out of the file, so the position comes from the row's own number.
            val rowIdx = maxOf(rows.size, (rowEl.attrLocal("r")?.toIntOrNull() ?: 0) - 1)
            if (rowIdx >= MAX_SHEET_ROWS) {
                truncated = true
                break
            }
            while (rows.size < rowIdx) rows.add(emptyList())
            val rowCells = sortedMapOf<Int, String>()
            var nextCol = 0
            for (c in rowEl.childElements("c")) {
                val ref = c.attrLocal("r")
                val colIdx = if (!ref.isNullOrBlank()) parseColumnIndex(ref) else nextCol
                nextCol = colIdx + 1
                if (colIdx >= MAX_SHEET_COLS) {
                    truncated = true
                    continue
                }
                val type = c.attrLocal("t").orEmpty()
                val styleIdx = c.attrLocal("s")?.toIntOrNull()
                val style = styleIdx?.let { styles.getOrNull(it) }
                val rawVal = c.firstChildLocal("v")?.textContent.orEmpty()
                val formula = c.firstChildLocal("f")?.textContent?.takeIf { it.isNotBlank() }?.let { "=$it" }
                val value = when (type) {
                    "s" -> rawVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    "inlineStr" -> c.firstChildLocal("is")?.descendantsByLocalName("t")
                        ?.joinToString("") { it.textContent.orEmpty() }.orEmpty()
                    "b" -> if (rawVal == "1") "TRUE" else "FALSE"
                    "str" -> rawVal
                    else -> SpreadsheetNumberFormat.format(rawVal, style?.numFmtId ?: 0, style?.numFmtCode, uses1904Dates)
                }
                rowCells[colIdx] = value
                if (colIdx + 1 > maxCols) maxCols = colIdx + 1

                val span = mergeSpans[rowIdx to colIdx]
                if (formula != null || style != null || span != null) {
                    cellMeta[rowIdx to colIdx] = SpreadsheetCellMeta(
                        formula = formula,
                        isBold = style?.isBold == true,
                        textColorHex = style?.textColorHex,
                        bgColorHex = style?.bgColorHex,
                        horizontalAlign = style?.align ?: if (type.isEmpty() && rawVal.toDoubleOrNull() != null) "right" else null,
                        rowSpan = span?.first ?: 1,
                        colSpan = span?.second ?: 1
                    )
                }
            }
            if (rowCells.isEmpty()) {
                rows.add(emptyList())
            } else {
                val lastCol = (rowCells.lastKey() + 1).coerceAtMost(MAX_SHEET_COLS)
                rows.add(List(lastCol) { idx -> rowCells[idx].orEmpty() })
            }
        }

        val normalized = rows.map { r -> if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r }
        return ParsedTableData(
            sheetName = name,
            rows = normalized,
            maxColumns = maxCols,
            isTruncated = truncated,
            delimiterLabel = "XLSX",
            cellMeta = cellMeta
        )
    }

    fun parsePptx(input: InputStream): ParsedOfficeDocument.Deck {
        val entries = readOfficeZip(input)
        val presBytes = findIgnoreCase(entries, "ppt/presentation.xml")
        val presRels = parseRelationships(findIgnoreCase(entries, "ppt/_rels/presentation.xml.rels"), "ppt/presentation.xml")

        val slidePaths = mutableListOf<String>()
        var slideAspectRatio = 16f / 9f
        if (presBytes != null) {
            val presDoc = SafeXmlParser.parse(presBytes)
            presDoc.documentElement.firstChildLocal("sldSz")?.let { sz ->
                val cx = sz.attrLocal("cx")?.toFloatOrNull()
                val cy = sz.attrLocal("cy")?.toFloatOrNull()
                if (cx != null && cy != null && cy > 0f) {
                    slideAspectRatio = (cx / cy).coerceIn(0.6f, 2.5f)
                }
            }
            val sldIds = presDoc.documentElement.firstChildLocal("sldIdLst")?.childElements("sldId").orEmpty()
            for (sld in sldIds) {
                val rid = sld.attrRel("id")
                val target = rid?.let { presRels[it] }
                if (target != null && findIgnoreCase(entries, target) != null) {
                    slidePaths.add(target)
                }
            }
        }

        if (slidePaths.isEmpty()) {
            slidePaths.addAll(
                entries.keys
                    .filter { Regex("""^ppt/slides/slide\d+\.xml$""", RegexOption.IGNORE_CASE).matches(it) }
                    .sortedBy { Regex("""(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE }
            )
        }

        if (slidePaths.isEmpty()) {
            throw IllegalArgumentException("Invalid PPTX: no slides found")
        }

        val slides = slidePaths.mapIndexed { idx, path ->
            val sBytes = findIgnoreCase(entries, path)!!
            val relsPath = path.substringBeforeLast('/') + "/_rels/" + path.substringAfterLast('/') + ".rels"
            val slideRels = parseRelationships(findIgnoreCase(entries, relsPath), path)
            val sDoc = SafeXmlParser.parse(sBytes)
            val html = StringBuilder()
            var slideTitle: String? = null

            val bgColorHex = sDoc.documentElement.descendantsByLocalName("bg")
                .firstOrNull()
                ?.descendantsByLocalName("srgbClr")
                ?.firstOrNull()
                ?.attrLocal("val")
                ?.let { normalizeHexColor(it) }

            val spTree = sDoc.documentElement.descendantsByLocalName("spTree").firstOrNull() ?: sDoc.documentElement
            for (child in flattenShapeGroups(spTree, "grpSp")) {
                val tag = child.localName ?: child.tagName.substringAfter(':')
                when (tag) {
                    "sp" -> {
                        val phType = child.descendantsByLocalName("ph").firstOrNull()?.attrLocal("type").orEmpty()
                        val isTitle = phType.equals("title", true) || phType.equals("ctrTitle", true)
                        val isSubtitle = phType.equals("subTitle", true)
                        val paras = child.firstChildLocal("txBody")?.childElements("p").orEmpty()
                        val textLines = paras.mapNotNull { p ->
                            val line = p.childElements().joinToString("") { r ->
                                if (r.localName == "br") return@joinToString "<br/>"
                                if (r.localName != "r" && r.localName != "fld") return@joinToString ""
                                val txt = StructuredParsers.escapeHtml(r.firstChildLocal("t")?.textContent.orEmpty())
                                val rPr = r.firstChildLocal("rPr")
                                val bold = rPr?.attrLocal("b") == "1"
                                val italic = rPr?.attrLocal("i") == "1"
                                val color = rPr?.firstChildLocal("solidFill")?.firstChildLocal("srgbClr")?.attrLocal("val")
                                    ?.let { normalizeHexColor(it) }
                                var formatted = txt
                                if (bold && formatted.isNotEmpty()) formatted = "<strong>$formatted</strong>"
                                if (italic && formatted.isNotEmpty()) formatted = "<em>$formatted</em>"
                                if (color != null && formatted.isNotEmpty()) formatted = """<span style="color:$color">$formatted</span>"""
                                formatted
                            }.trim()
                            line.takeIf { it.replace("<br/>", "").isNotBlank() }
                        }
                        if (textLines.isNotEmpty()) {
                            when {
                                isTitle && slideTitle == null -> {
                                    slideTitle = textLines.first().replace("<br/>", " ").replace(Regex("<[^>]+>"), "")
                                    html.append("<h2>${textLines.joinToString("<br/>")}</h2>\n")
                                }
                                isSubtitle -> {
                                    html.append("""<p style="font-size:1.1em;opacity:0.86;">${textLines.joinToString("<br/>")}</p>""" + "\n")
                                }
                                textLines.size == 1 -> {
                                    html.append("<p>${textLines.first()}</p>\n")
                                }
                                else -> {
                                    html.append("<ul>")
                                    textLines.forEach { html.append("<li>$it</li>") }
                                    html.append("</ul>\n")
                                }
                            }
                        }
                    }
                    "pic" -> {
                        val embedId = child.descendantsByLocalName("blip").firstOrNull()?.attrRel("embed")
                        val imgPath = embedId?.let { slideRels[it] }
                        if (imgPath != null) toInlineImgTag(entries, imgPath)?.let { html.append(it) }
                    }
                    "graphicFrame" -> {
                        child.descendantsByLocalName("tbl").firstOrNull()?.let { tbl ->
                            html.append("<table><tbody>")
                            tbl.childElements("tr").forEachIndexed { rIdx, tr ->
                                val cellTag = if (rIdx == 0) "th" else "td"
                                html.append("<tr>")
                                tr.childElements("tc").forEach { tc ->
                                    val text = paragraphTexts(tc).joinToString("<br/>") { StructuredParsers.escapeHtml(it) }
                                    html.append("<$cellTag>$text</$cellTag>")
                                }
                                html.append("</tr>")
                            }
                            html.append("</tbody></table>\n")
                        }
                    }
                }
            }

            val notesTarget = slideRels.values.firstOrNull { it.contains("notesSlides/", ignoreCase = true) }
            val notesText = notesTarget?.let { findIgnoreCase(entries, it) }?.let { nBytes ->
                runCatching {
                    val nDoc = SafeXmlParser.parse(nBytes)
                    // The notes page also holds a slide-number box; prefer the actual notes text.
                    val shapes = nDoc.documentElement.descendantsByLocalName("sp")
                    val body = shapes.filter { sp -> sp.descendantsByLocalName("ph").any { it.attrLocal("type") == "body" } }
                    (if (body.isNotEmpty()) body.flatMap { paragraphTexts(it) } else paragraphTexts(nDoc.documentElement))
                        .joinToString(" ")
                        .takeIf { it.isNotEmpty() }
                }.getOrNull()
            }

            SlideData(
                index = idx,
                title = slideTitle ?: "Slide ${idx + 1}",
                bodyHtml = StructuredParsers.sanitizeHtmlForOfflineView(
                    html.toString().ifBlank { "<p><em>(No text or image content extracted on this slide)</em></p>" }
                ),
                speakerNotes = notesText,
                aspectRatio = slideAspectRatio,
                bgColorHex = bgColorHex
            )
        }

        return ParsedOfficeDocument.Deck(
            formatLabel = "PowerPoint Presentation (PPTX)",
            fidelityNote = "Slide deck view: preserves slide aspect ratio, background colors, text colors/styles, tables, images, and speaker notes. Animations, transitions, and complex SmartArt layouts are simplified.",
            slides = slides
        )
    }

    /** Shapes in drawing order with nested groups opened up. */
    private fun flattenShapeGroups(parent: Element, groupTag: String): List<Element> = parent.childElements().flatMap { child ->
        when (child.localName ?: child.tagName.substringAfter(':')) {
            groupTag -> flattenShapeGroups(child, groupTag)
            "AlternateContent" ->
                (child.firstChildLocal("Choice") ?: child.firstChildLocal("Fallback"))
                    ?.let { flattenShapeGroups(it, groupTag) }.orEmpty()
            else -> listOf(child)
        }
    }

    fun parseOdt(input: InputStream): ParsedOfficeDocument.RichHtml {
        val entries = readOfficeZip(input)
        val contentBytes = findIgnoreCase(entries, "content.xml")
            ?: throw IllegalArgumentException("Invalid ODT: missing content.xml")
        val doc = SafeXmlParser.parse(contentBytes)
        val body = doc.documentElement.firstChildLocal("body")?.firstChildLocal("text")
            ?: throw IllegalArgumentException("Invalid ODT: missing office:text")

        val out = StringBuilder()
        renderOdfBlockChildren(body, entries, out)
        return ParsedOfficeDocument.RichHtml(
            formatLabel = "OpenDocument Text (ODT)",
            fidelityNote = "Basic offline view: renders headings, paragraphs, lists, tables, and embedded images from content.xml.",
            bodyHtml = StructuredParsers.sanitizeHtmlForOfflineView(out.toString())
        )
    }

    private fun renderOdfBlockChildren(parent: Element, entries: Map<String, ByteArray>, out: StringBuilder) {
        for (el in parent.childElements()) {
            val tag = el.localName ?: el.tagName.substringAfter(':')
            when (tag) {
                "h" -> {
                    val lvl = el.attrLocal("outline-level")?.toIntOrNull()?.coerceIn(1, 6) ?: 2
                    out.append("<h$lvl>").append(renderOdfInline(el, entries)).append("</h$lvl>\n")
                }
                "p" -> out.append("<p>").append(renderOdfInline(el, entries)).append("</p>\n")
                "list" -> {
                    out.append("<ul>\n")
                    for (li in el.childElements("list-item")) {
                        out.append("<li>")
                        renderOdfBlockChildren(li, entries, out)
                        out.append("</li>\n")
                    }
                    out.append("</ul>\n")
                }
                // Containers that only group ordinary blocks
                "section", "table-of-content", "illustration-index", "table-index", "alphabetical-index",
                "user-index", "bibliography", "index-body", "index-title", "numbered-paragraph" ->
                    renderOdfBlockChildren(el, entries, out)
                "table" -> {
                    out.append("<table><tbody>")
                    odfRows(el).forEachIndexed { rIdx, tr ->
                        val cellTag = if (rIdx == 0) "th" else "td"
                        out.append("<tr>")
                        for (tc in tr.childElements("table-cell")) {
                            val cellBuf = StringBuilder()
                            renderOdfBlockChildren(tc, entries, cellBuf)
                            val spans = listOf("colspan" to "number-columns-spanned", "rowspan" to "number-rows-spanned")
                                .joinToString("") { (html, odf) ->
                                    val span = tc.attrLocal(odf)?.toIntOrNull()?.takeIf { it > 1 }
                                    if (span != null) " $html=\"$span\"" else ""
                                }
                            out.append("<$cellTag$spans>$cellBuf</$cellTag>")
                        }
                        out.append("</tr>")
                    }
                    out.append("</tbody></table>\n")
                }
            }
        }
    }

    /** Table rows in order, including those inside header and group wrappers. */
    private fun odfRows(table: Element): List<Element> = table.childElements().flatMap { child ->
        when (child.localName ?: child.tagName.substringAfter(':')) {
            "table-row" -> listOf(child)
            "table-header-rows", "table-rows", "table-row-group" -> odfRows(child)
            else -> emptyList()
        }
    }

    private fun renderOdfInline(el: Element, entries: Map<String, ByteArray>): String {
        val sb = StringBuilder()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            when (n.nodeType) {
                org.w3c.dom.Node.TEXT_NODE -> sb.append(StructuredParsers.escapeHtml(n.nodeValue.orEmpty()))
                org.w3c.dom.Node.ELEMENT_NODE -> {
                    val child = n as Element
                    val tag = child.localName ?: child.tagName.substringAfter(':')
                    when (tag) {
                        "line-break" -> sb.append("<br/>")
                        "tab" -> sb.append("&emsp;")
                        "s" -> {
                            val c = child.attrLocal("c")?.toIntOrNull()?.coerceIn(1, 20) ?: 1
                            sb.append("&nbsp;".repeat(c))
                        }
                        "frame" -> {
                            child.firstChildLocal("image")?.attrLocal("href")?.let { href ->
                                toInlineImgTag(entries, href)?.let { sb.append(it) }
                            }
                            child.firstChildLocal("text-box")?.childElements("p")?.forEach { p ->
                                sb.append("<br/>").append(renderOdfInline(p, entries))
                            }
                        }
                        "a" -> {
                            val href = child.attrLocal("href").orEmpty()
                            val inner = renderOdfInline(child, entries)
                            if (href.startsWith("https://") || href.startsWith("http://")) {
                                sb.append("""<a href="${StructuredParsers.escapeHtml(href)}">$inner</a>""")
                            } else sb.append(inner)
                        }
                        else -> sb.append(renderOdfInline(child, entries))
                    }
                }
            }
        }
        return sb.toString()
    }

    fun parseOds(input: InputStream): ParsedOfficeDocument.Workbook {
        val entries = readOfficeZip(input)
        val contentBytes = findIgnoreCase(entries, "content.xml")
            ?: throw IllegalArgumentException("Invalid ODS: missing content.xml")
        val doc = SafeXmlParser.parse(contentBytes)
        val spreadsheetEl = doc.documentElement.firstChildLocal("body")?.firstChildLocal("spreadsheet")
            ?: throw IllegalArgumentException("Invalid ODS: missing office:spreadsheet")

        val sheets = mutableListOf<ParsedTableData>()
        for ((idx, tbl) in spreadsheetEl.childElements("table").withIndex()) {
            val name = tbl.attrLocal("name") ?: "Sheet ${idx + 1}"
            val rows = mutableListOf<List<String>>()
            var maxCols = 0
            var truncated = false

            var blankRows = 0 // only added once a later row has content, so trailing blanks cost nothing

            for (rowEl in odfRows(tbl)) {
                val rowVals = mutableListOf<String>()
                val repeatRows = rowEl.attrLocal("number-rows-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val cells = rowEl.childElements().filter { it.localName == "table-cell" || it.localName == "covered-table-cell" }
                for (c in cells) {
                    val repeatCols = c.attrLocal("number-columns-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val cellText = c.childElements("p").joinToString("\n") { it.textContent.orEmpty() }
                        .ifEmpty { c.attrLocal("value").orEmpty() }
                    val fitting = repeatCols.coerceAtMost(MAX_SHEET_COLS - rowVals.size)
                    repeat(fitting) { rowVals.add(cellText) }
                    if (fitting < repeatCols && cellText.isNotEmpty()) truncated = true
                }
                while (rowVals.isNotEmpty() && rowVals.last().isEmpty()) rowVals.removeAt(rowVals.lastIndex)
                if (rowVals.isEmpty()) {
                    blankRows = (blankRows + repeatRows).coerceIn(0, MAX_SHEET_ROWS)
                    continue
                }
                if (rows.size + blankRows >= MAX_SHEET_ROWS) {
                    truncated = true
                    break
                }
                repeat(blankRows) { rows.add(emptyList()) }
                blankRows = 0
                maxCols = maxOf(maxCols, rowVals.size)
                val fittingRows = minOf(repeatRows, MAX_SHEET_ROWS - rows.size)
                if (fittingRows < repeatRows) truncated = true
                repeat(fittingRows) { rows.add(rowVals) }
            }
            val norm = rows.map { r -> if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r }
            sheets.add(ParsedTableData(name, norm, maxCols, truncated, "ODS"))
        }

        if (sheets.isEmpty()) throw IllegalArgumentException("Invalid ODS: no sheets found")
        return ParsedOfficeDocument.Workbook(
            formatLabel = "OpenDocument Spreadsheet (ODS)",
            fidelityNote = "Basic offline view: displays cell text and cached values across all sheets.",
            sheets = sheets
        )
    }

    fun parseOdp(input: InputStream): ParsedOfficeDocument.Deck {
        val entries = readOfficeZip(input)
        val contentBytes = findIgnoreCase(entries, "content.xml")
            ?: throw IllegalArgumentException("Invalid ODP: missing content.xml")
        val doc = SafeXmlParser.parse(contentBytes)
        val presEl = doc.documentElement.firstChildLocal("body")?.firstChildLocal("presentation")
            ?: throw IllegalArgumentException("Invalid ODP: missing office:presentation")

        val pages = presEl.childElements("page")
        if (pages.isEmpty()) throw IllegalArgumentException("Invalid ODP: no slides found")

        val slides = pages.mapIndexed { idx, page ->
            val title = page.attrLocal("name") ?: "Slide ${idx + 1}"
            val html = StringBuilder()
            var notes: String? = null
            for (el in flattenShapeGroups(page, "g")) {
                val tag = el.localName ?: el.tagName.substringAfter(':')
                when (tag) {
                    "frame" -> {
                        el.firstChildLocal("text-box")?.let { tb ->
                            renderOdfBlockChildren(tb, entries, html)
                        }
                        el.firstChildLocal("image")?.attrLocal("href")?.let { href ->
                            toInlineImgTag(entries, href)?.let { html.append(it) }
                        }
                    }
                    "custom-shape", "rect", "ellipse" -> renderOdfBlockChildren(el, entries, html)
                    "notes" -> {
                        notes = el.descendantsByLocalName("p")
                            .map { it.textContent.orEmpty().trim() }
                            .filter { it.isNotEmpty() }
                            .joinToString(" ")
                            .takeIf { it.isNotEmpty() }
                    }
                }
            }
            SlideData(
                index = idx,
                title = title,
                bodyHtml = StructuredParsers.sanitizeHtmlForOfflineView(
                    html.toString().ifBlank { "<p><em>(No text or image content extracted on this slide)</em></p>" }
                ),
                speakerNotes = notes
            )
        }

        return ParsedOfficeDocument.Deck(
            formatLabel = "OpenDocument Presentation (ODP)",
            fidelityNote = "Basic offline view: renders slide text, images, and speaker notes from content.xml.",
            slides = slides
        )
    }

    private fun readOfficeZip(input: InputStream): Map<String, ByteArray> {
        return SafeZipReader.readZipEntriesFromStream(
            input = input,
            filter = { path ->
                val lower = path.lowercase()
                lower.endsWith(".xml") ||
                    lower.endsWith(".rels") ||
                    lower.endsWith(".png") ||
                    lower.endsWith(".jpg") ||
                    lower.endsWith(".jpeg") ||
                    lower.endsWith(".gif") ||
                    lower.endsWith(".webp") ||
                    lower.endsWith(".bmp")
            },
            maxEntryBytes = 12L * 1024L * 1024L,
            maxTotalBytes = 64L * 1024L * 1024L,
            optional = SafeZipReader::isImagePath,
            maxOptionalEntryBytes = MAX_INLINE_IMAGE_BYTES.toLong()
        )
    }

    private fun parseRelationships(relsBytes: ByteArray?, sourceEntryPath: String): Map<String, String> {
        if (relsBytes == null) return emptyMap()
        val doc = runCatching { SafeXmlParser.parse(relsBytes) }.getOrNull() ?: return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (rel in doc.documentElement.childElements("Relationship")) {
            val id = rel.attrLocal("Id") ?: continue
            val target = rel.attrLocal("Target") ?: continue
            val mode = rel.attrLocal("TargetMode").orEmpty()
            if (mode.equals("External", ignoreCase = true)) {
                map[id] = target
            } else {
                runCatching { SafeZipReader.resolveRelativePath(sourceEntryPath, target) }
                    .getOrNull()
                    ?.let { map[id] = it }
            }
        }
        return map
    }

    private fun toInlineImgTag(entries: Map<String, ByteArray>, path: String): String? {
        val bytes = findIgnoreCase(entries, path) ?: return null
        if (bytes.size > MAX_INLINE_IMAGE_BYTES) return null
        val mime = SafeZipReader.guessMimeFromPath(path)
        if (mime !in ALLOWED_IMAGE_MIMES) return null
        val b64 = Base64.getEncoder().encodeToString(bytes)
        return """<img src="data:$mime;base64,$b64" alt="Embedded image"/>"""
    }

    private fun findIgnoreCase(entries: Map<String, ByteArray>, path: String): ByteArray? =
        entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value

    /**
     * Converts Excel column letters (e.g., "A1" -> 0, "Z5" -> 25, "AA1" -> 26) to zero-based index.
     */
    fun parseColumnIndex(cellRef: String): Int {
        var idx = 0
        for (ch in cellRef) {
            if (!ch.isLetter()) break
            idx = idx * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }

    /**
     * Converts zero-based column index (0 -> "A", 25 -> "Z", 26 -> "AA") to Excel column letters.
     */
    fun columnIndexToLabel(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A' + rem))
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }
}
