package com.oneview.app

import com.oneview.app.core.detection.FilenameHelper
import com.oneview.app.core.detection.FormatRegistry
import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.EngineId
import com.oneview.app.engines.epub.EpubParser
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.structured.StructuredTreeParsers
import com.oneview.app.engines.text.TextStreamDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Regression tests for bugs where documents opened "successfully" but the content shown
 * was wrong, misplaced, or silently missing.
 */
class ContentFidelityRegressionTest {

    private fun zip(vararg entries: Pair<String, Any>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(if (data is ByteArray) data else data.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    // region XLSX

    private fun sheet(sheetData: String, formats: List<String> = emptyList(), extra: String = "", workbookPr: String = ""): ParsedTableData {
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val fmts = formats.mapIndexed { i, code ->
            val escaped = code.replace("&", "&amp;").replace("\"", "&quot;")
            """<numFmt numFmtId="${170 + i}" formatCode="$escaped"/>"""
        }.joinToString("")
        val xfs = formats.indices.joinToString("") { """<xf numFmtId="${170 + it}"/>""" }
        val bytes = zip(
            "xl/workbook.xml" to """<workbook xmlns="$main">$workbookPr<sheets><sheet name="S" sheetId="1"/></sheets></workbook>""",
            "xl/styles.xml" to """<styleSheet xmlns="$main"><numFmts>$fmts</numFmts><cellXfs>$xfs</cellXfs></styleSheet>""",
            "xl/worksheets/sheet1.xml" to """<worksheet xmlns="$main"><sheetData>$sheetData</sheetData>$extra</worksheet>"""
        )
        return OfficeParsers.parseXlsx(ByteArrayInputStream(bytes)).sheets.single()
    }

    private fun formatted(code: String, value: String): String =
        sheet("""<row r="1"><c r="A1" s="0"><v>$value</v></c></row>""", listOf(code)).rows[0][0]

    @Test
    fun xlsxKeepsRealRowNumbersWhenBlankRowsAreOmitted() {
        val s = sheet(
            """<row r="1"><c r="A1"><v>1</v></c></row><row r="5"><c r="A5"><v>5</v></c></row>""",
            extra = """<mergeCells count="1"><mergeCell ref="A5:B5"/></mergeCells>"""
        )
        assertEquals(5, s.rows.size)
        assertEquals("5", s.rows[4][0])
        assertEquals("", s.rows[1][0])
        assertEquals(2, s.cellMeta[4 to 0]?.colSpan)
    }

    @Test
    fun xlsxShowsTheWorkbooksOwnCurrency() {
        assertEquals("₹1,234.50", formatted("[\$₹-4009]#,##0.00", "1234.5"))
        assertEquals("1,234.50 €", formatted("#,##0.00\\ [\$€-407]", "1234.5"))
        assertEquals("$1,234.50", formatted("\"$\"#,##0.00", "1234.5"))
        assertEquals("$1,235", formatted("\"$\"#,##0", "1234.6"))
        assertEquals("-$5.00", formatted("\"$\"#,##0.00", "-5"))
        assertEquals("($5.00)", formatted("\"$\"#,##0.00_);(\"$\"#,##0.00)", "-5"))
    }

    @Test
    fun xlsxFormatsNumbersDatesAndTimesFromTheFormatCode() {
        assertEquals("1234.50", formatted("0.00", "1234.5"))
        assertEquals("12.5%", formatted("0.0%", "0.125"))
        assertEquals("1,234.500", formatted("#,##0.000", "1234.5"))
        assertEquals("2025-01-01", formatted("[\$-409]d\\-mmm\\-yy;@", "45658"))
        assertEquals("2025-01-01 18:00", formatted("m/d/yyyy h:mm", "45658.75"))
        assertEquals("06:30", formatted("h:mm", "0.270833333333333"))
        assertEquals("2029-01-02", sheetDate1904())
    }

    private fun sheetDate1904(): String = sheet(
        """<row r="1"><c r="A1" s="0"><v>45658</v></c></row>""",
        listOf("yyyy\\-mm\\-dd"),
        workbookPr = """<workbookPr date1904="1"/>"""
    ).rows[0][0]

    // endregion

    // region DOCX / PPTX / ODF

    private fun docx(body: String, vararg extra: Pair<String, Any>): String {
        val doc = """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""
        return OfficeParsers.parseDocx(ByteArrayInputStream(zip("word/document.xml" to doc, *extra))).bodyHtml
    }

    private fun p(text: String, pPr: String = "") = "<w:p>$pPr<w:r><w:t>$text</w:t></w:r></w:p>"

    @Test
    fun docxKeepsContentControlsTrackedInsertionsFieldsAndNestedTables() {
        val html = docx(
            "<w:sdt><w:sdtContent>${p("InsideBlockControl")}</w:sdtContent></w:sdt>" +
                "<w:p><w:ins><w:r><w:t>Inserted</w:t></w:r></w:ins><w:del><w:r><w:delText>Deleted</w:delText></w:r></w:del>" +
                "<w:fldSimple><w:r><w:t>FieldValue</w:t></w:r></w:fldSimple>" +
                "<w:sdt><w:sdtContent><w:r><w:t>InlineControl</w:t></w:r></w:sdtContent></w:sdt></w:p>" +
                "<w:tbl><w:tr><w:tc>${p("Outer")}<w:tbl><w:tr><w:tc>${p("NestedCell")}</w:tc></w:tr></w:tbl></w:tc></w:tr></w:tbl>" +
                "<w:p><w:r><w:t>e</w:t><w:noBreakHyphen/><w:t>mail</w:t></w:r></w:p>"
        )
        listOf("InsideBlockControl", "Inserted", "FieldValue", "InlineControl", "Outer", "NestedCell", "e\u2011mail").forEach {
            assertTrue("DOCX lost: $it", html.contains(it))
        }
        assertFalse("Tracked deletions must stay hidden", html.contains("Deleted"))
    }

    @Test
    fun docxNumberedListsKeepTheirNumbers() {
        fun item(text: String) = p(text, """<w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="3"/></w:numPr></w:pPr>""")
        val numbering = """<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            <w:abstractNum w:abstractNumId="7"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/></w:lvl></w:abstractNum>
            <w:num w:numId="3"><w:abstractNumId w:val="7"/></w:num></w:numbering>"""
        val html = docx(item("First") + p("Interruption") + item("Second"), "word/numbering.xml" to numbering)
        assertTrue(html, html.contains("<ol"))
        assertTrue(html, Regex("""<li[^>]*value="2"[^>]*>Second</li>""").containsMatchIn(html))
    }

    @Test
    fun documentTextThatLooksLikeAnEventHandlerIsNotDeleted() {
        assertTrue(docx(p("Set online = yes and once = 5 here")).contains("Set online = yes and once = 5 here"))
        val attack = StructuredParsers.sanitizeHtmlForOfflineView("""<a title="a>b" onclick="x()">t</a><p>on time = now</p>""")
        assertFalse(attack.contains("onclick"))
        assertTrue(attack.contains("on time = now"))
    }

    @Test
    fun pptxKeepsGroupedShapesLineBreaksAndWholeWords() {
        val ns = """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main""""
        val slide = """<p:sld $ns><p:cSld><p:spTree>
            <p:grpSp><p:sp><p:txBody><a:p><a:r><a:t>Grouped</a:t></a:r></a:p></p:txBody></p:sp></p:grpSp>
            <p:sp><p:txBody><a:p><a:r><a:t>Line1</a:t></a:r><a:br/><a:r><a:t>Line2</a:t></a:r></a:p></p:txBody></p:sp>
            <p:graphicFrame><a:tbl><a:tr><a:tc><a:txBody><a:p><a:r><a:t>Hel</a:t></a:r><a:r><a:t>lo</a:t></a:r></a:p></a:txBody></a:tc></a:tr></a:tbl></p:graphicFrame>
            </p:spTree></p:cSld></p:sld>"""
        val html = OfficeParsers.parsePptx(ByteArrayInputStream(zip("ppt/slides/slide1.xml" to slide))).slides.single().bodyHtml
        assertTrue(html, html.contains("Grouped"))
        assertTrue(html, html.contains("Line1<br/>Line2"))
        assertTrue(html, html.contains("Hello"))
    }

    private val odfNs = """xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0""""

    private fun odf(kind: String, body: String) = ByteArrayInputStream(
        zip("content.xml" to "<office:document-content $odfNs><office:body><office:$kind>$body</office:$kind></office:body></office:document-content>")
    )

    private fun cell(text: String) = "<table:table-cell><text:p>$text</text:p></table:table-cell>"

    @Test
    fun odsKeepsCellPositionsAcrossGapsMergesAndGroups() {
        val s = OfficeParsers.parseOds(
            odf(
                "spreadsheet",
                """<table:table table:name="S">
                <table:table-row table:number-rows-repeated="3"><table:table-cell table:number-columns-repeated="1024"/></table:table-row>
                <table:table-row>${cell("A4")}<table:table-cell table:number-columns-repeated="10"/>${cell("L4")}</table:table-row>
                <table:table-row>${cell("Merged")}<table:covered-table-cell/>${cell("C5")}</table:table-row>
                <table:table-row-group><table:table-row>${cell("A6")}</table:table-row></table:table-row-group>
                <table:table-row table:number-rows-repeated="1048570"><table:table-cell table:number-columns-repeated="1024"/></table:table-row>
                </table:table>"""
            )
        ).sheets.single()
        assertEquals("A4", s.rows[3][0])
        assertEquals("L4", s.rows[3][11])
        assertEquals("C5", s.rows[4][2])
        assertEquals("A6", s.rows[5][0])
        assertEquals(6, s.rows.size)
        assertFalse(s.isTruncated)
    }

    @Test
    fun odtAndOdpKeepSectionsHeaderRowsAndGroupedText() {
        val odt = OfficeParsers.parseOdt(
            odf(
                "text",
                "<text:section><text:p>InSection</text:p></text:section>" +
                    "<table:table><table:table-header-rows><table:table-row>${cell("HeaderCell")}</table:table-row></table:table-header-rows>" +
                    "<table:table-row>${cell("BodyCell")}</table:table-row></table:table>"
            )
        ).bodyHtml
        listOf("InSection", "<th>", "HeaderCell", "BodyCell").forEach { assertTrue("ODT lost: $it", odt.contains(it)) }

        val odp = OfficeParsers.parseOdp(
            odf(
                "presentation",
                "<draw:page><draw:g><draw:frame><draw:text-box><text:p>GroupedText</text:p></draw:text-box></draw:frame></draw:g>" +
                    "<draw:custom-shape><text:p>ShapeText</text:p></draw:custom-shape></draw:page>"
            )
        ).slides.single().bodyHtml
        assertTrue(odp, odp.contains("GroupedText"))
        assertTrue(odp, odp.contains("ShapeText"))
    }

    // endregion

    // region Text formats

    @Test
    fun csvTreatsInchMarksInsideAFieldAsText() {
        val t = StructuredParsers.parseCsvTable("Item,Price\nMonitor 24\" wide,100\nDesk,200\n")
        assertEquals(3, t.rows.size)
        assertEquals("Monitor 24\" wide", t.rows[1][0])
        assertEquals("200", t.rows[2][1])
    }

    @Test
    fun csvDetectsPipeDelimiter() {
        assertEquals(listOf("a", "b", "c"), StructuredParsers.parseCsvTable("a|b|c\n1|2|3").rows[0])
    }

    @Test
    fun rtfKeepsSmartPunctuationAndDoesNotDuplicateOrDropCharacters() {
        fun text(body: String) = StructuredParsers.rtfToHtml("{\\rtf1\\ansi $body}").replace(Regex("<[^>]+>"), "")
        assertEquals("It\u2019s", text("It\\u8217\\'92s"))
        assertEquals("It\u2019s", text("\\uc0 It\\u8217 s"))
        assertEquals("\u201CHi\u201D \u2013 a", text("\\ldblquote Hi\\rdblquote  \\endash  a"))
        assertEquals("a\u00A0b", text("a\\~b"))
        assertEquals("Привет", StructuredParsers.rtfToHtml("{\\rtf1\\ansi\\ansicpg1251 \\'cf\\'f0\\'e8\\'e2\\'e5\\'f2}").replace(Regex("<[^>]+>"), ""))
        assertFalse("Table cells must not run together", text("A\\cell B\\cell\\row").contains("AB"))
    }

    @Test
    fun markdownJoinsWrappedLinesAndKeepsListStructure() {
        val para = StructuredParsers.markdownToHtml("first line\nsecond line\n\nnext _it_ snake_case_name")
        assertTrue(para, para.contains("first line second line"))
        assertEquals(para, 2, Regex("<p>").findAll(para).count())
        assertTrue(para, para.contains("<em>it</em>"))
        assertTrue(para, para.contains("snake_case_name"))

        val nested = StructuredParsers.markdownToHtml("- a\n  - b\n- c").replace("\n", "")
        assertEquals("<ul><li>a<ul><li>b</li></ul></li><li>c</li></ul>", nested)

        val numbered = StructuredParsers.markdownToHtml("3. three\n4. four")
        assertTrue(numbered, numbered.contains("""<ol start="3">"""))

        val link = StructuredParsers.markdownToHtml("[x](https://e.com/_a_/__b__ \"Title\")")
        assertTrue(link, link.contains("""<a href="https://e.com/_a_/__b__">x</a>"""))
        assertTrue(StructuredParsers.markdownToHtml("Title\n=====").contains("<h1>Title</h1>"))
    }

    @Test
    fun legacyWindowsTextIsDecodedInsteadOfShowingReplacementMarks() {
        val decoded = TextStreamDecoder.decode(ByteArrayInputStream("Café – “naïve”".toByteArray(charset("windows-1252"))))
        assertEquals("Café – “naïve”", decoded.text)
        assertEquals("windows-1252", decoded.charsetName)

        val utf8 = TextStreamDecoder.decode(ByteArrayInputStream("नमस्ते Café".toByteArray(Charsets.UTF_8)))
        assertEquals("नमस्ते Café", utf8.text)
        assertEquals("UTF-8", utf8.charsetName)

        val cut = TextStreamDecoder.decode(ByteArrayInputStream("é".repeat(50).toByteArray(Charsets.UTF_8)), maxChars = 7)
        assertEquals("é".repeat(7), cut.text)
        assertTrue(cut.isTruncated)
    }

    @Test
    fun jsonRowsHaveUniqueIdsEvenWithDotsInKeys() {
        val root = StructuredTreeParsers.parseJsonElement("""{"a.b":1,"a":{"b":2},"c[0]":3,"c":[4]}""").getOrThrow()
        val rows = StructuredTreeParsers.flattenJson(root, StructuredTreeParsers.collectJsonExpandablePaths(root))
        assertEquals("Duplicate ids crash LazyColumn", rows.size, rows.map { it.id }.toSet().size)
    }

    // endregion

    // region Detection, archives, EPUB

    @Test
    fun textStartingWithBmIsNotMistakenForABitmap() {
        assertEquals(null, SignatureSniffer.sniff("BMW service history 2025, all receipts".toByteArray()))
        val bmpHeader = ByteArray(54).apply { this[0] = 0x42; this[1] = 0x4D; this[10] = 54; this[14] = 40 }
        assertEquals("image/bmp", SignatureSniffer.sniff(bmpHeader)?.mimeType)
    }

    @Test
    fun sourceCodeAndOtherTextFilesOpenAsText() {
        listOf("py", "kt", "java", "js", "css", "sql", "sh", "properties", "toml", "srt").forEach {
            assertEquals(it, EngineId.TEXT_ENGINE, FormatRegistry.findByExtension(it)?.engineId)
        }
        assertEquals(EngineId.TEXT_ENGINE, FormatRegistry.findByMime("text/x-python")?.engineId)
        assertEquals(EngineId.HTML_SVG_ENGINE, FormatRegistry.findByMime("text/html")?.engineId)
    }

    @Test
    fun plusSignsInFileNamesSurvive() {
        assertEquals("C++ notes.txt", FilenameHelper.sanitizeDisplayName("C++%20notes.txt", null))
        assertEquals("OEBPS/a+b c.xhtml", SafeZipReader.resolveRelativePath("OEBPS/x.opf", "a+b%20c.xhtml"))
    }

    @Test
    fun zipListingReportsRealSizesForStreamedZips() {
        val listing = SafeZipReader.listZip(ByteArrayInputStream(zip("a.txt" to "hello world")))
        assertEquals(11L, listing.entries.single().uncompressedSize)
        assertEquals(11L, listing.totalUncompressedBytes)
    }

    @Test
    fun epubWithOversizedImageStillOpensAndSvgCoverIsInlined() {
        val epub = zip(
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="o.opf"/></rootfiles></container>""",
            "huge.png" to ByteArray(9 * 1024 * 1024),
            "cover.jpg" to byteArrayOf(1, 2, 3),
            "o.opf" to """<package><metadata/><manifest><item id="c" href="c.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c"/></spine></package>""",
            "c.xhtml" to """<html><body><svg><image xlink:href="cover.jpg"/></svg><p>Readable</p></body></html>"""
        )
        val chapter = EpubParser.parse(ByteArrayInputStream(epub)).chapters.single().bodyHtml
        assertTrue(chapter.contains("Readable"))
        assertTrue(chapter, chapter.contains("data:image/jpeg;base64,"))
    }

    // endregion
}
