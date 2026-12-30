package com.oneview.app

import com.oneview.app.core.detection.FormatRegistry
import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.EngineId
import com.oneview.app.engines.epub.EpubParser
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.StructuredParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Targeted regression tests for defects uncovered during the end-to-end QA audit
 * (QA-003, QA-004, QA-005, QA-006, QA-008, QA-009, QA-016) plus previously
 * uncovered format edge cases (EPUB 2 NCX, empty ZIP, duplicate ZIP entries,
 * XLSX >64 column truncation).
 */
class QaRegressionTest {

    private fun openFixture(name: String): InputStream =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
            "Missing fixture: fixtures/$name"
        }

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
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

    private fun buildTarHeader(name: String, sizeBytes: Long): ByteArray {
        val header = ByteArray(512)
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nameBytes, 0, header, 0, minOf(nameBytes.size, 100))
        val sizeOctal = String.format("%011o", sizeBytes).toByteArray(Charsets.US_ASCII)
        System.arraycopy(sizeOctal, 0, header, 124, sizeOctal.size)
        header[156] = '0'.code.toByte()
        "ustar".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
        return header
    }

    @Test
    fun misnamedZipAndGzipDoNotRouteToTextEngine() {
        val zipSig = SignatureSniffer.sniff(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        val gzipSig = SignatureSniffer.sniff(byteArrayOf(0x1F, 0x8B.toByte(), 0x08, 0x00))

        val misnamedZip = SignatureSniffer.resolveFormat("txt", "text/plain", zipSig)
        assertNotNull(misnamedZip)
        assertEquals(EngineId.ARCHIVE_ENGINE, misnamedZip!!.engineId)

        val misnamedGzip = SignatureSniffer.resolveFormat("csv", "text/csv", gzipSig)
        assertNotNull(misnamedGzip)
        assertEquals(EngineId.ARCHIVE_ENGINE, misnamedGzip!!.engineId)

        // Legitimate ZIP-based Office & EPUB formats still route correctly
        val docx = SignatureSniffer.resolveFormat("docx", "application/zip", zipSig)
        assertEquals(EngineId.OFFICE_ENGINE, docx?.engineId)
        val epub = SignatureSniffer.resolveFormat("epub", "application/zip", zipSig)
        assertEquals(EngineId.EBOOK_ENGINE, epub?.engineId)
    }

    @Test
    fun ooxmlAndMarkdownMimeAliasesResolveProperly() {
        val officeMimes = listOf(
            "application/vnd.ms-word.document.macroenabled.12",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
            "application/vnd.ms-excel.sheet.macroenabled.12",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
        )
        officeMimes.forEach { mime ->
            val resolved = FormatRegistry.findByMime(mime)
            assertNotNull("Expected FormatRegistry match for $mime", resolved)
            assertEquals("Expected OFFICE_ENGINE for $mime", EngineId.OFFICE_ENGINE, resolved!!.engineId)
        }

        val mdAlias = FormatRegistry.findByMime("text/x-markdown")
        assertNotNull(mdAlias)
        assertEquals(EngineId.HTML_SVG_ENGINE, mdAlias!!.engineId)
    }

    @Test
    fun utf16LeXmlParsesCleanlyAndBlocksXxeEntity() {
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val validXml = """<?xml version="1.0" encoding="UTF-16"?><root><item>Hello</item></root>"""
        val validBytes = bom + validXml.toByteArray(Charsets.UTF_16LE)
        val doc = SafeXmlParser.parse(validBytes)
        assertEquals("root", doc.documentElement.localName ?: doc.documentElement.tagName)
        assertEquals("Hello", doc.documentElement.textContent.trim())

        val xxeXml = """<?xml version="1.0" encoding="UTF-16"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><foo>&xxe;</foo>"""
        val xxeBytes = bom + xxeXml.toByteArray(Charsets.UTF_16LE)
        var rejected = false
        try {
            SafeXmlParser.parse(xxeBytes)
        } catch (_: SecurityException) {
            rejected = true
        }
        assertTrue("Expected SecurityException for UTF-16LE XXE entity declaration", rejected)
    }

    @Test
    fun doctypeWithInternalSubsetStrippedSafely() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html [
              <!ELEMENT html (body)>
            ]>
            <html><body><p>Clean</p></body></html>""".trimIndent()
        val doc = SafeXmlParser.parse(xml.toByteArray(Charsets.UTF_8))
        assertEquals("html", doc.documentElement.localName ?: doc.documentElement.tagName)
        assertTrue(doc.documentElement.textContent.contains("Clean"))
    }

    @Test
    fun tarCumulativeSkipBudgetStopsMultiEntryBomb() {
        val payload = ByteArray(1024)
        val tar = ByteArrayOutputStream().apply {
            write(buildTarHeader("a.bin", payload.size.toLong()))
            write(payload)
            write(buildTarHeader("b.bin", payload.size.toLong()))
            write(payload)
            write(buildTarHeader("c.bin", payload.size.toLong()))
            write(payload)
            write(ByteArray(1024)) // EOF blocks
        }.toByteArray()

        val listing = SafeZipReader.listTar(
            input = ByteArrayInputStream(tar),
            gzipCompressed = false,
            maxEntries = 100,
            maxTotalSkippedBytes = 1536L
        )
        assertTrue("Expected cumulative skip cap to mark listing truncated", listing.isTruncated)
        assertEquals(2, listing.entries.size)
    }

    @Test
    fun emptyZipAndDuplicateEntryZipListCleanly() {
        val emptyListing = openFixture("empty.zip").use { SafeZipReader.listZip(it) }
        assertTrue(emptyListing.entries.isEmpty())
        assertFalse(emptyListing.isTruncated)

        val dupListing = openFixture("sample_duplicates.zip").use { SafeZipReader.listZip(it) }
        assertEquals(3, dupListing.entries.size)
        assertEquals(2, dupListing.entries.count { it.name == "notes/readme.txt" })
        assertTrue(dupListing.entries.any { it.displayName.contains("résumé") })
    }

    @Test
    fun htmlAndSvgSanitizersStripSlashHandlersAndUnclosedTags() {
        val dirtyHtml = """<div><img/onerror="alert(1)" src="x.png"><a href="javascript:alert(2)">go</a><script>evil()</div>"""
        val cleanHtml = StructuredParsers.sanitizeHtmlForOfflineView(dirtyHtml)
        assertFalse(cleanHtml.contains("onerror", ignoreCase = true))
        assertFalse(cleanHtml.contains("javascript:", ignoreCase = true))
        assertFalse(cleanHtml.contains("<script", ignoreCase = true))

        val dirtySvg = """<svg><rect width="10" height="10"/><img/onerror=alert(1)><iframe src="https://evil"><script>alert(2)</svg>"""
        val cleanSvg = StructuredParsers.sanitizeSvgForOfflineView(dirtySvg)
        assertFalse(cleanSvg.contains("onerror", ignoreCase = true))
        assertFalse(cleanSvg.contains("<iframe", ignoreCase = true))
        assertFalse(cleanSvg.contains("<script", ignoreCase = true))
        assertTrue(cleanSvg.contains("<rect"))
    }

    @Test
    fun rtfDecodesSupplementaryUnicodeAndEuroWithoutCrash() {
        val rtf = """{\rtf1\ansi Hello \u8364? and \u128512? done}"""
        val html = StructuredParsers.rtfToHtml(rtf)
        assertTrue(html.contains("€"))
        assertTrue(html.contains("😀"))
        assertTrue(html.contains("done"))
    }

    @Test
    fun docxWithUppercaseXmlEntryNamesParsesCleanly() {
        val docXml = """<?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body><w:p><w:r><w:t>Case-Insensitive DOCX</w:t></w:r></w:p></w:body>
            </w:document>""".trimIndent().toByteArray(Charsets.UTF_8)
        val zipBytes = buildZip(listOf("WORD/DOCUMENT.XML" to docXml))
        val parsed = OfficeParsers.parseDocx(ByteArrayInputStream(zipBytes))
        assertTrue(parsed.bodyHtml.contains("Case-Insensitive DOCX"))
    }

    @Test
    fun xlsxTruncatesBeyond64Columns() {
        val workbookXml = """<?xml version="1.0" encoding="UTF-8"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets><sheet name="Wide" sheetId="1" r:id="rId1"/></sheets>
            </workbook>""".trimIndent().toByteArray(Charsets.UTF_8)
        val relsXml = """<?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            </Relationships>""".trimIndent().toByteArray(Charsets.UTF_8)
        val cells = (0 until 70).joinToString("") { idx ->
            val col = OfficeParsers.columnIndexToLabel(idx)
            """<c r="${col}1" t="inlineStr"><is><t>C$idx</t></is></c>"""
        }
        val sheetXml = """<?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData><row r="1">$cells</row></sheetData>
            </worksheet>""".trimIndent().toByteArray(Charsets.UTF_8)

        val zipBytes = buildZip(
            listOf(
                "xl/workbook.xml" to workbookXml,
                "xl/_rels/workbook.xml.rels" to relsXml,
                "xl/worksheets/sheet1.xml" to sheetXml
            )
        )
        val workbook = OfficeParsers.parseXlsx(ByteArrayInputStream(zipBytes))
        assertEquals(1, workbook.sheets.size)
        assertTrue("Expected >64 columns to set isTruncated", workbook.sheets[0].isTruncated)
        assertEquals(64, workbook.sheets[0].maxColumns)
    }

    @Test
    fun epub2NcxFixtureAndEntityUnescapeWork() {
        val book = openFixture("sample_epub2.epub").use { EpubParser.parse(it) }
        assertEquals("EPUB 2 Regression Book", book.title)
        assertEquals("ONEVIEW QA", book.author)
        assertEquals(2, book.chapters.size)
        assertEquals(2, book.toc.size)
        assertEquals("Opening & Setup", book.toc[0].title)
        assertEquals("Final Notes", book.toc[1].title)
        assertFalse(book.chapters[0].bodyHtml.contains("onerror", ignoreCase = true))
        assertTrue(book.chapters[0].bodyHtml.contains("EPUB 2 chapter one content."))
    }
}
