package com.oneview.app

import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.io.UnsafeArchiveException
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.EngineId
import com.oneview.app.engines.epub.EpubDrmException
import com.oneview.app.engines.epub.EpubParser
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.text.TextStreamDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipException

/**
 * Integration tests driven by real binary and text fixture files in
 * src/test/resources/fixtures/ covering every supported format and edge case.
 */
class RealFixturesIntegrationTest {

    private fun openFixture(name: String): InputStream {
        return requireNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
            "Missing fixture: fixtures/$name"
        }
    }

    private fun readFixtureBytes(name: String): ByteArray = openFixture(name).use { it.readBytes() }

    @Test
    fun docxFixtureParsesStylingListLinkTableAndEmbeddedImage() {
        val doc = openFixture("sample.docx").use { OfficeParsers.parseDocx(it) }
        assertTrue(doc.bodyHtml.contains("<h1>ONEVIEW Word Fixture</h1>"))
        assertTrue(doc.bodyHtml.contains("<strong>Bold</strong>"))
        assertTrue(doc.bodyHtml.contains("<em>Italic</em>"))
        assertTrue(doc.bodyHtml.contains("<u>Underlined</u>"))
        assertTrue(doc.bodyHtml.contains("Checklist item one"))
        assertTrue(doc.bodyHtml.contains("https://example.com"))
        assertTrue(doc.bodyHtml.contains("data:image/png;base64,"))
        assertTrue(doc.bodyHtml.contains("Offline DOCX"))
    }

    @Test
    fun xlsxFixtureParsesMultipleSheetsSharedStringsBooleansAndCachedFormula() {
        val wb = openFixture("sample.xlsx").use { OfficeParsers.parseXlsx(it) }
        assertEquals(2, wb.sheets.size)
        val summary = wb.sheets[0]
        assertEquals("Summary", summary.sheetName)
        assertEquals("Metric", summary.rows[0][0])
        assertEquals("Pages", summary.rows[1][0])
        assertEquals("Slides", summary.rows[2][0])
        assertEquals("30", summary.rows[3][1])

        val flags = wb.sheets[1]
        assertEquals("Flags", flags.sheetName)
        assertEquals("TRUE", flags.rows[0][1])
        assertEquals("FALSE", flags.rows[1][1])
    }

    @Test
    fun pptxFixtureParsesOrderedSlidesImageTableAndSpeakerNotes() {
        val deck = openFixture("sample.pptx").use { OfficeParsers.parsePptx(it) }
        assertEquals(2, deck.slides.size)
        assertTrue(deck.slides[0].bodyHtml.contains("ONEVIEW Deck"))
        assertTrue(deck.slides[0].bodyHtml.contains("data:image/png;base64,"))
        assertEquals("Explain offline safety architecture.", deck.slides[0].speakerNotes)
        assertTrue(deck.slides[1].bodyHtml.contains("Compatibility Table"))
        assertTrue(deck.slides[1].bodyHtml.contains("PPTX"))
    }

    @Test
    fun odtOdsOdpFixturesParseCleanly() {
        val odt = openFixture("sample.odt").use { OfficeParsers.parseOdt(it) }
        assertTrue(odt.bodyHtml.contains("ODT Document Title"))
        assertTrue(odt.bodyHtml.contains("First ODT bullet"))
        assertTrue(odt.bodyHtml.contains("data:image/png;base64,"))
        assertTrue(odt.bodyHtml.contains("Cell A"))

        val ods = openFixture("sample.ods").use { OfficeParsers.parseOds(it) }
        assertEquals(1, ods.sheets.size)
        assertEquals("Budget", ods.sheets[0].sheetName)
        assertEquals("Offline", ods.sheets[0].rows[1][0])
        assertEquals("0", ods.sheets[0].rows[1][1])
        assertEquals("0", ods.sheets[0].rows[1][2])

        val odp = openFixture("sample.odp").use { OfficeParsers.parseOdp(it) }
        assertEquals(1, odp.slides.size)
        assertTrue(odp.slides[0].bodyHtml.contains("ODP Welcome Slide"))
        assertTrue(odp.slides[0].bodyHtml.contains("data:image/png;base64,"))
        assertEquals("ODP speaker note here.", odp.slides[0].speakerNotes)
    }

    @Test
    fun epubFixtureParsesNavTocChaptersInlineImageAndStripsScripts() {
        val book = openFixture("sample.epub").use { EpubParser.parse(it) }
        assertEquals("ONEVIEW Field Guide", book.title)
        assertEquals("ONEVIEW Team", book.author)
        assertEquals(2, book.chapters.size)
        assertEquals(2, book.toc.size)
        assertEquals("Chapter One: Welcome", book.toc[0].title)
        assertFalse(book.chapters[0].bodyHtml.contains("<script"))
        assertTrue(book.chapters[0].bodyHtml.contains("data:image/png;base64,"))
        assertTrue(book.chapters[1].bodyHtml.contains("Zero scripts"))
    }

    @Test(expected = EpubDrmException::class)
    fun drmEpubFixtureThrowsExplicitDrmException() {
        openFixture("sample_drm.epub").use { EpubParser.parse(it) }
    }

    @Test
    fun archivesZipCbzTarTarGzAndStandaloneGzipWorkSafely() {
        val zip = openFixture("sample.zip").use { SafeZipReader.listZip(it) }
        assertEquals(2, zip.entries.size)
        val txt = openFixture("sample.zip").use { SafeZipReader.readZipEntryBytes(it, "docs/readme.txt") }
        assertNotNull(txt)
        assertTrue(txt!!.toString(Charsets.UTF_8).contains("Hello from inside ZIP"))

        val cbz = openFixture("sample.cbz").use { SafeZipReader.listZip(it, formatLabel = "CBZ Comic Archive") }
        assertEquals(2, cbz.entries.size)
        assertEquals("CBZ Comic Archive", cbz.formatLabel)

        val tar = openFixture("sample.tar").use { SafeZipReader.listTar(it, gzipCompressed = false) }
        assertEquals(1, tar.entries.size)
        assertEquals("notes/info.txt", tar.entries[0].name)

        val tgz = openFixture("sample.tar.gz").use { SafeZipReader.listGzipAuto(it, "sample.tar.gz") }
        assertEquals("GZIP TAR Archive", tgz.formatLabel)
        assertEquals(1, tgz.entries.size)

        val gz = openFixture("sample_note.txt.gz").use { SafeZipReader.listGzipAuto(it, "sample_note.txt.gz") }
        assertEquals("GZIP File", gz.formatLabel)
        assertEquals("sample_note.txt", gz.entries[0].name)
        val gzText = openFixture("sample_note.txt.gz").use { SafeZipReader.readGzipPreviewBytes(it).toString(Charsets.UTF_8) }
        assertTrue(gzText.contains("Standalone gzip text preview works!"))
    }

    @Test(expected = UnsafeArchiveException::class)
    fun zipSlipFixtureIsBlocked() {
        openFixture("zipslip.zip").use { SafeZipReader.listZip(it) }
    }

    @Test(expected = ZipException::class)
    fun corruptZipFixtureIsRejected() {
        openFixture("corrupt.zip").use { SafeZipReader.listZip(it) }
    }

    @Test
    fun htmlSvgRtfCsvTsvJsonXmlUtf16FixturesHandleNormalAndEdgeCases() {
        val dirtyHtml = readFixtureBytes("sample.html").toString(Charsets.UTF_8)
        val cleanHtml = StructuredParsers.sanitizeHtmlForOfflineView(dirtyHtml)
        assertFalse(cleanHtml.contains("<script"))
        assertFalse(cleanHtml.contains("onclick"))
        assertTrue(cleanHtml.contains("Visible paragraph"))

        val dirtySvg = readFixtureBytes("sample.svg").toString(Charsets.UTF_8)
        val cleanSvg = StructuredParsers.sanitizeSvgForOfflineView(dirtySvg)
        assertFalse(cleanSvg.contains("<script"))
        assertFalse(cleanSvg.contains("onload"))
        assertTrue(cleanSvg.contains("<circle"))

        val rtfHtml = StructuredParsers.rtfToHtml(readFixtureBytes("sample.rtf").toString(Charsets.UTF_8))
        assertTrue(rtfHtml.contains("<strong>Bold RTF</strong>"))
        assertTrue(rtfHtml.contains("<em>italic</em>"))
        assertTrue(rtfHtml.contains("café"))

        val tsv = StructuredParsers.parseCsvTable(readFixtureBytes("sample.tsv").toString(Charsets.UTF_8), preferredDelimiter = '\t')
        assertEquals(3, tsv.rows.size)
        assertEquals("Alpha", tsv.rows[1][0])

        val largeCsv = StructuredParsers.parseCsvTable(readFixtureBytes("sample_large.csv").toString(Charsets.UTF_8))
        assertEquals(2000, largeCsv.rows.size)
        assertTrue(largeCsv.isTruncated)

        val invalidJson = StructuredParsers.formatJson(readFixtureBytes("sample_invalid.json").toString(Charsets.UTF_8))
        assertNotNull(invalidJson.warning)

        val xxeRes = StructuredParsers.formatXml(readFixtureBytes("sample_xxe.xml").toString(Charsets.UTF_8))
        assertNotNull(xxeRes.warning)
        var xxeBlocked = false
        try {
            SafeXmlParser.parse(readFixtureBytes("sample_xxe.xml"))
        } catch (_: SecurityException) {
            xxeBlocked = true
        }
        assertTrue(xxeBlocked)

        val decoded = openFixture("sample_utf16le.txt").use { TextStreamDecoder.decode(it) }
        assertEquals("UTF-16LE", decoded.charsetName)
        assertEquals("UTF-16 LE BOM test!", decoded.text)
    }

    @Test
    fun emptyEncryptedAndUnsupportedLegacyFixturesAreDetectedHonestly() {
        val empty = readFixtureBytes("empty.bin")
        assertEquals(0, empty.size)
        assertNull(SignatureSniffer.sniff(empty))

        val encDocxBytes = readFixtureBytes("encrypted_ooxml.docx")
        val encMatch = SignatureSniffer.sniff(encDocxBytes)
        assertEquals("application/x-ole-storage", encMatch?.mimeType)
        val encFmt = SignatureSniffer.resolveFormat("docx", null, encMatch)
        assertEquals(EngineId.OFFICE_ENGINE, encFmt?.engineId)

        for ((file, ext) in listOf("legacy_word.doc" to "doc", "legacy_excel.xls" to "xls", "legacy_ppt.ppt" to "ppt")) {
            val sniffed = SignatureSniffer.sniff(readFixtureBytes(file))
            val fmt = SignatureSniffer.resolveFormat(ext, null, sniffed)
            assertEquals("Expected Level 0 for $file", CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
            assertEquals(EngineId.OFFICE_BOUNDARY, fmt?.engineId)
        }

        for ((file, ext) in listOf("archive.rar" to "rar", "archive.7z" to "7z")) {
            val sniffed = SignatureSniffer.sniff(readFixtureBytes(file))
            val fmt = SignatureSniffer.resolveFormat(ext, null, sniffed)
            assertEquals("Expected Level 0 for $file", CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
            assertEquals(EngineId.ARCHIVE_BOUNDARY, fmt?.engineId)
        }

        // Empty byte stream rejected by listZip
        var emptyRejected = false
        try {
            SafeZipReader.listZip(ByteArrayInputStream(empty))
        } catch (_: ZipException) {
            emptyRejected = true
        }
        assertTrue(emptyRejected)
    }
}
