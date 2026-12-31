package com.oneview.app

import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.JsonValueKind
import com.oneview.app.engines.structured.ReaderTheme
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.structured.StructuredTreeParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * JVM regression tests for the ONEVIEW Android rendering & structured viewing overhaul.
 * Covers JSON/XML tree parsers, ReaderTheme HTML wrapping, Markdown/RTF upgrades,
 * DOCX styling/headers/footers/colspan, XLSX styles/formats/formulas/merges,
 * and PPTX aspect ratio/background/subtitle vs bullet differentiation.
 *
 * NOTE: Written against pure JVM APIs (no Robolectric or Android device required).
 */
class StructuredTreeAndOverhaulTest {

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
    fun jsonTreeParsesExpandsSearchesAndDetectsKinds() {
        val raw = """
            {
              "app": "ONEVIEW",
              "version": 3,
              "offline": true,
              "notes": null,
              "nested": { "items": ["pdf", "docx"] }
            }
        """.trimIndent()
        val parsed = StructuredTreeParsers.parseJsonElement(raw)
        assertTrue(parsed.isSuccess)
        val root = parsed.getOrThrow()

        // Collapsed root shows 1 row
        val collapsed = StructuredTreeParsers.flattenJson(root, emptySet())
        assertEquals(1, collapsed.size)
        assertEquals(JsonValueKind.OBJECT, collapsed[0].kind)
        assertTrue(collapsed[0].isExpandable)

        // Expanded depth 1 shows root + 5 direct children
        val depth1 = StructuredTreeParsers.collectJsonExpandablePaths(root, maxDepth = 0)
        val expanded = StructuredTreeParsers.flattenJson(root, depth1)
        assertEquals(6, expanded.size)
        assertTrue(expanded.any { it.path == "$.app" && it.kind == JsonValueKind.STRING })
        assertTrue(expanded.any { it.path == "$.version" && it.kind == JsonValueKind.NUMBER })
        assertTrue(expanded.any { it.path == "$.offline" && it.kind == JsonValueKind.BOOLEAN })
        assertTrue(expanded.any { it.path == "$.notes" && it.kind == JsonValueKind.NULL })

        // Search auto-expands matching nested branch
        val searched = StructuredTreeParsers.flattenJson(root, emptySet(), searchQuery = "docx")
        assertTrue(searched.any { it.path == "$.nested.items[1]" && it.valuePreview == "\"docx\"" })
    }

    @Test
    fun jsonTreeReturnsFailureOnMalformedSyntax() {
        val bad = StructuredTreeParsers.parseJsonElement("""{"bad": [1, 2}""")
        assertTrue(bad.isFailure)
    }

    @Test
    fun xmlTreeParsesNamespacesAttributesXPathsAndBlocksXxe() {
        val xml = """
            <ns:catalog xmlns:ns="https://example.com/ns" version="2">
              <ns:book id="b1"><ns:title>Offline Reading</ns:title></ns:book>
            </ns:catalog>
        """.trimIndent()
        val parsed = StructuredTreeParsers.parseXmlTree(xml)
        assertTrue(parsed.isSuccess)
        val root = parsed.getOrThrow()
        assertEquals("ns:catalog", root.tagName)
        assertEquals("https://example.com/ns", root.namespaceUri)
        assertTrue(root.attributes.any { it.first == "version" && it.second == "2" })

        val allExpanded = StructuredTreeParsers.collectXmlExpandablePaths(root, maxDepth = 4)
        val rows = StructuredTreeParsers.flattenXml(root, allExpanded)
        assertTrue(rows.any { it.node.tagName == "ns:title" && it.node.textValue == "Offline Reading" })
        assertTrue(rows.any { it.node.path.contains("/ns:book[0]/ns:title[0]") })

        val searched = StructuredTreeParsers.flattenXml(root, emptySet(), searchQuery = "Offline")
        assertTrue(searched.any { it.node.tagName == "ns:title" })

        val xxe = """<!DOCTYPE a [<!ENTITY x SYSTEM "file:///etc/passwd">]><a>&x;</a>"""
        assertTrue(StructuredTreeParsers.parseXmlTree(xxe).isFailure)
    }

    @Test
    fun markdownRendersCodeLanguageHeaderAndSafeInlineDataImagesOnly() {
        val md = """
            ```kotlin
            val ok = true
            ```
            ![Inline](data:image/png;base64,iVBORw0KGgo=)
            ![Remote](https://evil.example/tracker.png)
        """.trimIndent()
        val html = StructuredParsers.markdownToHtml(md)
        assertTrue(html.contains("""<div class="ov-code-lang">kotlin</div>"""))
        assertTrue(html.contains("""<img src="data:image/png;base64,iVBORw0KGgo=" alt="Inline"/>"""))
        assertFalse(html.contains("https://evil.example"))
        assertTrue(html.contains("[Image: Remote]"))
    }

    @Test
    fun rtfAppliesColorTableFontSizesAndImmediateParagraphAlignment() {
        val rtf = """{\rtf1\ansi{\colortbl;\red255\green0\blue0;}\pard\qc\cf1\fs32 Centered Red\par\pard\qr Right\par}"""
        val html = StructuredParsers.rtfToHtml(rtf)
        assertTrue(html.contains("""<p style="text-align:center">"""))
        assertTrue(html.contains("color:#FF0000"))
        assertTrue(html.contains("font-size:16.0pt"))
        assertTrue(html.contains("Centered Red"))
        assertTrue(html.contains("""<p style="text-align:right">"""))
        assertTrue(html.contains("Right"))
    }

    @Test
    fun wrapOfflineHtmlSupportsLightSepiaAndDarkReaderThemes() {
        val sepia = StructuredParsers.wrapOfflineHtmlDocument(
            bodyHtml = "<p>Chapter</p>",
            isDarkTheme = false,
            readerTheme = ReaderTheme.SEPIA,
            maxWidthPx = 720
        )
        assertTrue(sepia.contains("#F8F1E3"))
        assertTrue(sepia.contains("max-width: 720px;"))

        val light = StructuredParsers.wrapOfflineHtmlDocument(
            bodyHtml = "<p>Chapter</p>",
            isDarkTheme = true,
            readerTheme = ReaderTheme.LIGHT
        )
        assertTrue(light.contains("background: #FFFFFF;"))
    }

    @Test
    fun docxPreservesHeaderFooterAlignmentColorsSizesShadingAndColspan() {
        val docx = buildZip(
            mapOf(
                "word/header1.xml" to """
                    <w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:p><w:r><w:t>Confidential Header</w:t></w:r></w:p>
                    </w:hdr>
                """.trimIndent().toByteArray(),
                "word/footer1.xml" to """
                    <w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:p><w:r><w:t>Page Footer</w:t></w:r></w:p>
                    </w:ftr>
                """.trimIndent().toByteArray(),
                "word/document.xml" to """
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p>
                          <w:pPr><w:jc w:val="center"/></w:pPr>
                          <w:r>
                            <w:rPr>
                              <w:color w:val="2563EB"/>
                              <w:sz w:val="36"/>
                              <w:shd w:fill="FEF08A"/>
                            </w:rPr>
                            <w:t>Styled Banner</w:t>
                          </w:r>
                        </w:p>
                        <w:tbl>
                          <w:tr>
                            <w:tc>
                              <w:tcPr><w:gridSpan w:val="2"/><w:shd w:fill="E2E8F0"/></w:tcPr>
                              <w:p><w:r><w:t>Merged Header</w:t></w:r></w:p>
                            </w:tc>
                          </w:tr>
                        </w:tbl>
                      </w:body>
                    </w:document>
                """.trimIndent().toByteArray()
            )
        )
        val doc = OfficeParsers.parseDocx(ByteArrayInputStream(docx))
        assertTrue(doc.bodyHtml.contains("""<div class="ov-hf">Confidential Header</div>"""))
        assertTrue(doc.bodyHtml.contains("""<div class="ov-hf-footer">Page Footer</div>"""))
        assertTrue(doc.bodyHtml.contains("text-align:center"))
        assertTrue(doc.bodyHtml.contains("color:#2563EB"))
        assertTrue(doc.bodyHtml.contains("font-size:18.0pt"))
        assertTrue(doc.bodyHtml.contains("background-color:#FEF08A"))
        assertTrue(doc.bodyHtml.contains("colspan=\"2\""))
        assertTrue(doc.bodyHtml.contains("background-color:#E2E8F0"))
    }

    @Test
    fun xlsxParsesStylesNumberFormatsFormulasAndMergeCells() {
        val xlsx = buildZip(
            mapOf(
                "xl/workbook.xml" to """
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="Metrics" sheetId="1" r:id="rId1"/></sheets>
                    </workbook>
                """.trimIndent().toByteArray(),
                "xl/_rels/workbook.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "xl/styles.xml" to """
                    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <numFmts count="1">
                        <numFmt numFmtId="164" formatCode="$#,##0.00"/>
                      </numFmts>
                      <fonts count="2">
                        <font/>
                        <font><b/><color rgb="FF112233"/></font>
                      </fonts>
                      <fills count="3">
                        <fill><patternFill patternType="none"/></fill>
                        <fill><patternFill patternType="gray125"/></fill>
                        <fill><patternFill patternType="solid"><fgColor rgb="FFE0F2FE"/></patternFill></fill>
                      </fills>
                      <cellXfs count="4">
                        <xf numFmtId="0" fontId="0" fillId="0"/>
                        <xf numFmtId="9" fontId="1" fillId="2"><alignment horizontal="center"/></xf>
                        <xf numFmtId="14" fontId="0" fillId="0"/>
                        <xf numFmtId="164" fontId="0" fillId="0"/>
                      </cellXfs>
                    </styleSheet>
                """.trimIndent().toByteArray(),
                "xl/worksheets/sheet1.xml" to """
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="inlineStr"><is><t>Merged Title</t></is></c>
                        </row>
                        <row r="2">
                          <c r="A2" s="1"><v>0.25</v></c>
                          <c r="B2" s="2"><v>45658</v></c>
                          <c r="C2" s="3"><f>SUM(D2:E2)</f><v>1234.5</v></c>
                        </row>
                      </sheetData>
                      <mergeCells count="1">
                        <mergeCell ref="A1:C1"/>
                      </mergeCells>
                    </worksheet>
                """.trimIndent().toByteArray()
            )
        )
        val wb = OfficeParsers.parseXlsx(ByteArrayInputStream(xlsx))
        val sheet = wb.sheets[0]
        assertEquals("25%", sheet.rows[1][0])
        assertEquals("2025-01-01", sheet.rows[1][1])
        assertEquals("$1,234.50", sheet.rows[1][2])

        val mergeMeta = sheet.cellMeta[0 to 0]
        assertNotNull(mergeMeta)
        assertEquals(3, mergeMeta!!.colSpan)
        assertEquals(1, mergeMeta.rowSpan)

        val pctMeta = sheet.cellMeta[1 to 0]
        assertNotNull(pctMeta)
        assertTrue(pctMeta!!.isBold)
        assertEquals("#112233", pctMeta.textColorHex)
        assertEquals("#E0F2FE", pctMeta.bgColorHex)
        assertEquals("center", pctMeta.horizontalAlign)

        val fxMeta = sheet.cellMeta[1 to 2]
        assertNotNull(fxMeta)
        assertEquals("=SUM(D2:E2)", fxMeta!!.formula)
    }

    @Test
    fun pptxExtractsAspectRatioBackgroundColorSubtitleAndParagraphVsBullets() {
        val pptx = buildZip(
            mapOf(
                "ppt/presentation.xml" to """
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldSz cx="9144000" cy="6858000"/>
                      <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
                    </p:presentation>
                """.trimIndent().toByteArray(),
                "ppt/_rels/presentation.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide1.xml"/>
                    </Relationships>
                """.trimIndent().toByteArray(),
                "ppt/slides/slide1.xml" to """
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld>
                        <p:bg><p:bgPr><a:solidFill><a:srgbClr val="0F172A"/></a:solidFill></p:bgPr></p:bg>
                        <p:spTree>
                          <p:sp>
                            <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                            <p:txBody><a:p><a:r><a:rPr><a:solidFill><a:srgbClr val="38BDF8"/></a:solidFill></a:rPr><a:t>Overview</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                          <p:sp>
                            <p:nvSpPr><p:nvPr><p:ph type="subTitle"/></p:nvPr></p:nvSpPr>
                            <p:txBody><a:p><a:r><a:t>Quarterly Update</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                          <p:sp>
                            <p:txBody><a:p><a:r><a:t>Single paragraph note</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                          <p:sp>
                            <p:txBody>
                              <a:p><a:r><a:t>Point One</a:t></a:r></a:p>
                              <a:p><a:r><a:t>Point Two</a:t></a:r></a:p>
                            </p:txBody>
                          </p:sp>
                        </p:spTree>
                      </p:cSld>
                    </p:sld>
                """.trimIndent().toByteArray()
            )
        )
        val deck = OfficeParsers.parsePptx(ByteArrayInputStream(pptx))
        val slide = deck.slides[0]
        assertEquals(4f / 3f, slide.aspectRatio, 0.01f)
        assertEquals("#0F172A", slide.bgColorHex)
        assertTrue(slide.bodyHtml.contains("color:#38BDF8"))
        assertTrue(slide.bodyHtml.contains("<p>Single paragraph note</p>"))
        assertTrue(slide.bodyHtml.contains("<ul><li>Point One</li><li>Point Two</li></ul>"))
    }
}
