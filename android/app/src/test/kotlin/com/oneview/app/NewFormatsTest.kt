package com.oneview.app

import com.oneview.app.core.detection.FormatRegistry
import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.model.EngineId
import com.oneview.app.engines.archive.ExtendedArchives
import com.oneview.app.engines.legacy.BinaryInspector
import com.oneview.app.engines.legacy.ConvertedDocuments
import com.oneview.app.engines.legacy.TiffDecoder
import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.ParsedOfficeDocument
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.Base64

/** Samples were saved by Microsoft Office, ffmpeg and bsdtar, not by this project's own code. */
class NewFormatsTest {

    private fun fixture(name: String): ByteArray =
        listOf("src/androidTest/assets/fixtures/$name", "app/src/androidTest/assets/fixtures/$name")
            .map(::File).first { it.exists() }.readBytes()

    private fun engineFor(name: String): EngineId? {
        val head = fixture(name).let { it.copyOf(minOf(it.size, 512)) }
        return SignatureSniffer.resolveFormat(name.substringAfterLast('.'), null, SignatureSniffer.sniff(head))?.engineId
    }

    @Test
    fun wordDocKeepsHeadingsBoldListsTablesAndPictures() {
        val html = (ConvertedDocuments.parse(fixture("real_word.doc"), "doc") as ParsedOfficeDocument.RichHtml).bodyHtml
        assertTrue(html, Regex("<h1[^>]*>.*Quarterly Report").containsMatchIn(html))
        assertTrue(html, html.contains("Café costs"))
        assertTrue(html, Regex("<(b|strong)>₹500 bold").containsMatchIn(html))
        assertTrue(html, html.contains("&amp; plain &lt;text&gt;."))
        assertTrue(html, html.contains("1.&ensp;First step") && html.contains("2.&ensp;Second step"))
        assertTrue(html, Regex("<td[^>]*>.*?Pen.*?</td>.*?<td[^>]*>.*?10", RegexOption.DOT_MATCHES_ALL).containsMatchIn(html))
        assertTrue(html, html.contains("<img") && html.contains("data:image/png;base64,"))
        assertTrue(html, html.contains("The end."))
    }

    private fun checkWorkbook(book: ParsedOfficeDocument.Workbook) {
        assertEquals(listOf("Sales", "Names"), book.sheets.map { it.sheetName })
        val sales = book.sheets[0]
        assertEquals(listOf("Product", "Amount"), sales.rows[0])
        assertEquals(true, sales.cellMeta[0 to 0]?.isBold)
        assertEquals(listOf("Café ₹", "1,234.50"), sales.rows[1])
        assertEquals("2023-03-15", sales.rows[2][1])
        assertEquals("2469", sales.rows[3][1])
        assertEquals("Hi Product", sales.rows[4][1])
        assertEquals("#DIV/0!", sales.rows[5][1])
        assertEquals(listOf("", ""), sales.rows[6])
        assertEquals(listOf("After gap", "25%"), sales.rows[7])
        assertEquals(2, sales.cellMeta[8 to 0]?.colSpan)
        val names = book.sheets[1].rows
        assertEquals(900, names.size)
        names.forEachIndexed { i, row ->
            assertEquals("Customer number ${i + 1} with a longer name ${(0x0905 + (i + 1) % 30).toChar()}", row[0])
        }
    }

    @Test fun excelXlsShowsValuesFormatsAndEveryString() =
        checkWorkbook(ConvertedDocuments.parse(fixture("real_excel.xls"), "xls") as ParsedOfficeDocument.Workbook)

    @Test fun excelXlsbShowsValuesFormatsAndEveryString() =
        checkWorkbook(ConvertedDocuments.parse(fixture("real_excel.xlsb"), "xlsb") as ParsedOfficeDocument.Workbook)

    @Test
    fun powerPointPptShowsSlidesPicturesAndNotes() {
        val deck = ConvertedDocuments.parse(fixture("real_slides.ppt"), "ppt") as ParsedOfficeDocument.Deck
        assertEquals(2, deck.slides.size)
        assertEquals("Launch Plan ₹", deck.slides[0].title)
        assertTrue(deck.slides[0].bodyHtml, deck.slides[0].bodyHtml.contains("<li>First point</li><li>Second point</li>"))
        assertEquals("Remember to smile", deck.slides[0].speakerNotes)
        assertTrue(deck.slides[1].bodyHtml, deck.slides[1].bodyHtml.contains("Caption under picture"))
        assertTrue(deck.slides[1].bodyHtml, deck.slides[1].bodyHtml.contains("data:image/png;base64,"))
    }

    @Test
    fun damagedOfficeFilesFailCleanly() {
        for ((name, ext) in listOf("real_word.doc" to "doc", "real_excel.xls" to "xls", "real_slides.ppt" to "ppt", "real_excel.xlsb" to "xlsb")) {
            val good = fixture(name)
            val random = java.util.Random(7)
            repeat(40) {
                val bad = good.copyOf(if (it % 2 == 0) good.size else 1 + random.nextInt(good.size))
                repeat(60) { bad[random.nextInt(bad.size)] = random.nextInt(256).toByte() }
                val start = System.nanoTime()
                try { ConvertedDocuments.parse(bad, ext) } catch (_: Exception) { }
                assertTrue("$name took too long", System.nanoTime() - start < 10_000_000_000L)
            }
        }
    }

    @Test
    fun tiffDecoderMatchesOriginalPixels() {
        val rgb = fixture("t_expected.rgb")
        val expected = IntArray(64 * 48) { i ->
            (0xFF shl 24) or ((rgb[i * 3].toInt() and 255) shl 16) or ((rgb[i * 3 + 1].toInt() and 255) shl 8) or (rgb[i * 3 + 2].toInt() and 255)
        }
        for (kind in listOf("raw", "lzw", "deflate", "packbits")) {
            val picture = TiffDecoder.decode(fixture("t_$kind.tiff"))
            assertEquals(64, picture.width)
            assertArrayEquals(kind, expected, picture.argb)
        }
    }

    @Test
    fun sevenZipAndCompressedTarsCanBeListedAndRead() {
        fun channel() = SeekableInMemoryByteChannel(fixture("real.7z"))
        assertTrue(ExtendedArchives.list7z(channel()).entries.any { it.name == "docs/readme.txt" })
        assertEquals("hello from inside", String(ExtendedArchives.read7z(channel(), "docs/readme.txt", 1000)!!).trim())
        for (name in listOf("real.tar.bz2", "real.tar.xz")) {
            val (listing, isTar) = ExtendedArchives.listCompressed(fixture(name).inputStream(), name)
            assertTrue(name, isTar)
            assertTrue(name, listing.entries.any { it.name == "docs/readme.txt" })
            assertEquals("hello from inside", String(ExtendedArchives.readTarEntry(fixture(name).inputStream(), "docs/readme.txt", 1000)!!).trim())
        }
        assertEquals("hello from inside", String(ExtendedArchives.readTarEntry(fixture("real.tar").inputStream(), "docs/readme.txt", 1000)!!).trim())
    }

    /** No RAR writer is available here, so these archives are built from the published header layout. */
    @Test
    fun rarArchivesAreListedAndStoredFilesAreReadable() {
        val data = "stored text".toByteArray()
        val name = "a/note.txt".toByteArray()
        val rar4 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00))
            write(byteArrayOf(0, 0, 0x73, 0, 0, 13, 0, 0, 0, 0, 0, 0, 0))
            for (method in listOf(0x33, 0x30)) {
                val fileName = if (method == 0x30) name else "b.bin".toByteArray()
                val header = ByteBuffer.allocate(32 + fileName.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                header.putShort(0).put(0x74).putShort(0x8000.toShort()).putShort((32 + fileName.size).toShort())
                    .putInt(data.size).putInt(data.size).put(0).putInt(0).putInt(0).put(29).put(method.toByte())
                    .putShort(fileName.size.toShort()).putInt(0).put(fileName)
                write(header.array())
                write(data)
            }
        }.toByteArray()
        val rar5 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))
            write(byteArrayOf(0, 0, 0, 0, 3, 1, 0, 0))
            val body = byteArrayOf(2, 2, data.size.toByte(), 0, data.size.toByte(), 0, 0, 0, name.size.toByte()) + name
            write(byteArrayOf(0, 0, 0, 0, body.size.toByte())); write(body); write(data)
        }.toByteArray()
        assertEquals(setOf("a/note.txt", "b.bin"), ExtendedArchives.listRar(rar4.inputStream()).entries.map { it.name }.toSet())
        assertNull(ExtendedArchives.readRarEntry(rar4.inputStream(), "b.bin", 100))
        for (rar in listOf(rar4, rar5)) assertEquals("stored text", String(ExtendedArchives.readRarEntry(rar.inputStream(), "a/note.txt", 100)!!))
    }

    @Test
    fun emailShowsDecodedHeadersBodyAndAttachments() {
        val b64 = Base64.getEncoder().encodeToString("<html><body><p>Namaste ₹</p><script>x()</script></body></html>".toByteArray())
        val eml = """
            |From: =?UTF-8?B?${Base64.getEncoder().encodeToString("Asha ₹".toByteArray())}?= <a@example.com>
            |To: b@example.com
            |Subject: =?UTF-8?Q?Caf=C3=A9_menu?=
            |Content-Type: multipart/mixed; boundary="XX"
            |
            |--XX
            |Content-Type: text/html; charset=utf-8
            |Content-Transfer-Encoding: base64
            |
            |$b64
            |--XX
            |Content-Type: application/pdf; name="bill.pdf"
            |Content-Disposition: attachment; filename="bill.pdf"
            |
            |x
            |--XX--
        """.trimMargin().replace("\n", "\r\n").toByteArray()
        val html = (ConvertedDocuments.parse(eml, "eml") as ParsedOfficeDocument.RichHtml).bodyHtml
        for (part in listOf("Café menu", "Asha ₹", "Namaste ₹", "bill.pdf")) assertTrue("$part missing in $html", html.contains(part))
        assertFalse(html, html.contains("<script"))
    }

    @Test
    fun fictionBookShowsTitleAndChapters() {
        val fb2 = """<?xml version="1.0" encoding="UTF-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><author><first-name>Ann</first-name><last-name>Lee</last-name></author><book-title>My Book</book-title></title-info></description><body><section><title><p>Chapter 1</p></title><p>Hello <strong>world</strong></p></section></body></FictionBook>"""
        val html = (ConvertedDocuments.parse(fb2.toByteArray(), "fb2") as ParsedOfficeDocument.RichHtml).bodyHtml
        for (part in listOf("My Book", "Ann Lee", "Chapter 1", "Hello <b>world</b>")) assertTrue("$part missing in $html", html.contains(part))
    }

    private fun mobi(encryption: Int): ByteArray {
        // "Hello " then a back-reference (distance 6, length 6) and "!" in PalmDOC compression.
        val text = "<p>Hello ".toByteArray() + byteArrayOf(0x80.toByte(), ((6 shl 3) or 3).toByte()) + "!</p>".toByteArray()
        val head = ByteBuffer.allocate(16).putShort(2).putShort(0).putInt(20).putShort(1).putShort(4096).putShort(encryption.toShort()).putShort(0).array()
        val out = ByteBuffer.allocate(78 + 16 + 2 + head.size + text.size)
        out.position(60); out.put("TEXtREAd".toByteArray()); out.position(76); out.putShort(2)
        out.putInt(96).putInt(0).putInt(96 + head.size).putInt(1).putShort(0).put(head).put(text)
        return out.array()
    }

    @Test
    fun kindleBookIsDecompressedAndDrmIsReported() {
        val html = (ConvertedDocuments.parse(mobi(0), "mobi") as ParsedOfficeDocument.RichHtml).bodyHtml
        assertTrue(html, html.contains("Hello Hello !"))
        assertThrows(OfficeEncryptedException::class.java) { ConvertedDocuments.parse(mobi(2), "mobi") }
    }

    @Test
    fun everyNewTypeReachesItsViewerEvenWithAWrongExtension() {
        for (name in listOf("tone.mp3", "tone.m4a", "tone.wav", "tone.flac", "tone.ogg", "clip.mp4", "clip.mkv", "clip.webm")) {
            assertEquals(name, EngineId.MEDIA_ENGINE, engineFor(name))
            val sniffed = SignatureSniffer.sniff(fixture(name).copyOf(512))
            assertEquals("$name without extension", EngineId.MEDIA_ENGINE, SignatureSniffer.resolveFormat("", null, sniffed)?.engineId)
        }
        for (name in listOf("real_word.doc", "real_excel.xls", "real_excel.xlsb", "real_slides.ppt")) assertEquals(name, EngineId.CONVERTED_ENGINE, engineFor(name))
        for (name in listOf("real.7z", "real.tar", "real.tar.bz2", "real.tar.xz")) assertEquals(name, EngineId.ARCHIVE_ENGINE, engineFor(name))
        assertEquals(EngineId.IMAGE_ENGINE, engineFor("t_lzw.tiff"))
        for (ext in listOf("heic", "avif", "ico", "dng")) assertEquals(ext, EngineId.IMAGE_ENGINE, FormatRegistry.findByExtension(ext)?.engineId)
        // A TypeScript source must not be mistaken for an MPEG .ts video.
        val source = "export const a: number = 1;\n".repeat(20).toByteArray()
        assertEquals(EngineId.TEXT_ENGINE, SignatureSniffer.resolveFormat("ts", "video/mp2t", SignatureSniffer.sniff(source))?.engineId)
    }

    @Test
    fun unknownFilesShowTheirReadableTextAndHex() {
        val text = BinaryInspector.describe("x.xyz", 20, byteArrayOf(0, 1, 2) + "Secret label".toByteArray() + byteArrayOf(0, 9))
        assertTrue(text, text.contains("Secret label") && text.contains("00 01 02 53"))
    }
}
