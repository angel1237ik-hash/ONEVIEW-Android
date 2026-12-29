package com.oneview.app

import com.oneview.app.engines.office.OfficeParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficeParsersTest {

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun parsesColumnIndicesAndLabelsCorrectly() {
        assertEquals(0, OfficeParsers.parseColumnIndex("A1"))
        assertEquals(25, OfficeParsers.parseColumnIndex("Z9"))
        assertEquals(26, OfficeParsers.parseColumnIndex("AA1"))
        assertEquals("A", OfficeParsers.columnIndexToLabel(0))
        assertEquals("Z", OfficeParsers.columnIndexToLabel(25))
        assertEquals("AA", OfficeParsers.columnIndexToLabel(26))
    }

    @Test
    fun parsesDocxHeadingsStylesListsTablesAndImages() {
        val docx = buildZip(
            mapOf(
                "word/_rels/document.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="media/logo.png"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "word/media/logo.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
                "word/document.xml" to """
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <w:body>
                        <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Project Brief</w:t></w:r></w:p>
                        <w:p><w:r><w:rPr><w:b/><w:i/></w:rPr><w:t>Styled Text</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/></w:numPr></w:pPr><w:r><w:t>Bullet One</w:t></w:r></w:p>
                        <w:tbl>
                          <w:tr><w:tc><w:p><w:r><w:t>Header</w:t></w:r></w:p></w:tc></w:tr>
                          <w:tr><w:tc><w:p><w:r><w:t>CellVal</w:t></w:r></w:p></w:tc></w:tr>
                        </w:tbl>
                        <w:p><w:r><w:drawing><a:blip r:embed="rId1"/></w:drawing></w:r></w:p>
                      </w:body>
                    </w:document>
                """.trimIndent().toByteArray()
            )
        )
        val parsed = OfficeParsers.parseDocx(ByteArrayInputStream(docx))
        assertTrue(parsed.bodyHtml.contains("<h1>Project Brief</h1>"))
        assertTrue(parsed.bodyHtml.contains("<em><strong>Styled Text</strong></em>"))
        assertTrue(parsed.bodyHtml.contains("<li>Bullet One</li>"))
        assertTrue(parsed.bodyHtml.contains("<th>Header</th>"))
        assertTrue(parsed.bodyHtml.contains("<td>CellVal</td>"))
        assertTrue(parsed.bodyHtml.contains("data:image/png;base64,"))
    }

    @Test
    fun parsesXlsxMultipleSheetsSharedStringsSparseCellsAndBooleans() {
        val xlsx = buildZip(
            mapOf(
                "xl/workbook.xml" to """
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="Summary" sheetId="1" r:id="rId1"/>
                      </sheets>
                    </workbook>
                """.trimIndent().toByteArray(),
                "xl/_rels/workbook.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "xl/sharedStrings.xml" to """
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Item</t></si>
                      <si><t>Active</t></si>
                    </sst>
                """.trimIndent().toByteArray(),
                "xl/worksheets/sheet1.xml" to """
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="C1" t="s"><v>1</v></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="inlineStr"><is><t>Report</t></is></c>
                          <c r="B2"><f>1+2</f><v>3</v></c>
                          <c r="C2" t="b"><v>1</v></c>
                        </row>
                      </sheetData>
                    </worksheet>
                """.trimIndent().toByteArray()
            )
        )
        val wb = OfficeParsers.parseXlsx(ByteArrayInputStream(xlsx))
        assertEquals(1, wb.sheets.size)
        assertEquals("Summary", wb.sheets[0].sheetName)
        assertEquals("Item", wb.sheets[0].rows[0][0])
        assertEquals("", wb.sheets[0].rows[0][1]) // sparse B1 preserved!
        assertEquals("Active", wb.sheets[0].rows[0][2])
        assertEquals("Report", wb.sheets[0].rows[1][0])
        assertEquals("3", wb.sheets[0].rows[1][1])
        assertEquals("TRUE", wb.sheets[0].rows[1][2])
    }

    @Test
    fun parsesPptxSlidesTablesAndSpeakerNotes() {
        val pptx = buildZip(
            mapOf(
                "ppt/presentation.xml" to """
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
                    </p:presentation>
                """.trimIndent().toByteArray(),
                "ppt/_rels/presentation.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide1.xml"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "ppt/slides/_rels/slide1.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId2" Target="../notesSlides/notesSlide1.xml"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "ppt/slides/slide1.xml" to """
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:txBody><a:p><a:r><a:t>Welcome Deck</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:txBody><a:p><a:r><a:t>Offline Viewer</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent().toByteArray(),
                "ppt/notesSlides/notesSlide1.xml" to """
                    <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                             xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody>
                        <a:p><a:r><a:t>Remember to demo offline mode.</a:t></a:r></a:p>
                      </p:txBody></p:sp></p:spTree></p:cSld>
                    </p:notes>
                """.trimIndent().toByteArray()
            )
        )
        val deck = OfficeParsers.parsePptx(ByteArrayInputStream(pptx))
        assertEquals(1, deck.slides.size)
        assertEquals("Welcome Deck", deck.slides[0].title)
        assertTrue(deck.slides[0].bodyHtml.contains("Offline Viewer"))
        assertEquals("Remember to demo offline mode.", deck.slides[0].speakerNotes)
    }

    @Test
    fun parsesOdtOdsAndOdpDocuments() {
        val odt = buildZip(
            mapOf(
                "content.xml" to """
                    <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                                             xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                      <office:body><office:text>
                        <text:h text:outline-level="1">ODT Heading</text:h>
                        <text:p>Hello OpenDocument</text:p>
                      </office:text></office:body>
                    </office:document-content>
                """.trimIndent().toByteArray()
            )
        )
        val parsedOdt = OfficeParsers.parseOdt(ByteArrayInputStream(odt))
        assertTrue(parsedOdt.bodyHtml.contains("<h1>ODT Heading</h1>"))
        assertTrue(parsedOdt.bodyHtml.contains("Hello OpenDocument"))

        val ods = buildZip(
            mapOf(
                "content.xml" to """
                    <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                                             xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"
                                             xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                      <office:body><office:spreadsheet>
                        <table:table table:name="Budget">
                          <table:table-row>
                            <table:table-cell><text:p>Category</text:p></table:table-cell>
                            <table:table-cell><text:p>Amount</text:p></table:table-cell>
                          </table:table-row>
                          <table:table-row>
                            <table:table-cell><text:p>Books</text:p></table:table-cell>
                            <table:table-cell table:number-columns-repeated="1"><text:p>42</text:p></table:table-cell>
                          </table:table-row>
                        </table:table>
                      </office:spreadsheet></office:body>
                    </office:document-content>
                """.trimIndent().toByteArray()
            )
        )
        val parsedOds = OfficeParsers.parseOds(ByteArrayInputStream(ods))
        assertEquals("Budget", parsedOds.sheets[0].sheetName)
        assertEquals("Books", parsedOds.sheets[0].rows[1][0])
        assertEquals("42", parsedOds.sheets[0].rows[1][1])

        val odp = buildZip(
            mapOf(
                "content.xml" to """
                    <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                                             xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
                                             xmlns:presentation="urn:oasis:names:tc:opendocument:xmlns:presentation:1.0"
                                             xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                      <office:body><office:presentation>
                        <draw:page draw:name="Intro Slide">
                          <draw:frame><draw:text-box><text:p>ODP Body</text:p></draw:text-box></draw:frame>
                          <presentation:notes><draw:frame><draw:text-box><text:p>Speaker tip</text:p></draw:text-box></draw:frame></presentation:notes>
                        </draw:page>
                      </office:presentation></office:body>
                    </office:document-content>
                """.trimIndent().toByteArray()
            )
        )
        val parsedOdp = OfficeParsers.parseOdp(ByteArrayInputStream(odp))
        assertEquals("Intro Slide", parsedOdp.slides[0].title)
        assertTrue(parsedOdp.slides[0].bodyHtml.contains("ODP Body"))
        assertEquals("Speaker tip", parsedOdp.slides[0].speakerNotes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedDocxMissingDocumentXml() {
        val bad = buildZip(mapOf("random.xml" to "<root/>".toByteArray()))
        OfficeParsers.parseDocx(ByteArrayInputStream(bad))
    }
}
