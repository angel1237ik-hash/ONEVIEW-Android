package com.oneview.app

import com.oneview.app.engines.epub.EpubDrmException
import com.oneview.app.engines.epub.EpubParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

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

    private fun sampleEpub3(extraEntries: Map<String, ByteArray> = emptyMap()): ByteArray {
        val base = linkedMapOf(
            "mimetype" to "application/epub+zip".toByteArray(),
            "META-INF/container.xml" to """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
            """.trimIndent().toByteArray(),
            "OEBPS/content.opf" to """
                <?xml version="1.0"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Sample Book</dc:title>
                    <dc:creator>ONEVIEW Author</dc:creator>
                    <dc:language>en</dc:language>
                  </metadata>
                  <manifest>
                    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="img1" href="images/dot.png" media-type="image/png"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                  </spine>
                </package>
            """.trimIndent().toByteArray(),
            "OEBPS/nav.xhtml" to """
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                  <body>
                    <nav epub:type="toc"><ol>
                      <li><a href="ch1.xhtml">First Chapter</a></li>
                      <li><a href="ch2.xhtml">Second Chapter</a></li>
                    </ol></nav>
                  </body>
                </html>
            """.trimIndent().toByteArray(),
            "OEBPS/ch1.xhtml" to """
                <html><body><h1>Intro</h1><p>Welcome!</p><script>evil()</script><img src="images/dot.png"/></body></html>
            """.trimIndent().toByteArray(),
            "OEBPS/ch2.xhtml" to """
                <html><body><h1>Ending</h1><p>Goodbye.</p></body></html>
            """.trimIndent().toByteArray(),
            "OEBPS/images/dot.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        )
        base.putAll(extraEntries)
        return buildZip(base)
    }

    @Test
    fun parsesEpub3MetadataTocChaptersImagesAndSanitizesScripts() {
        val book = EpubParser.parse(ByteArrayInputStream(sampleEpub3()))
        assertEquals("Sample Book", book.title)
        assertEquals("ONEVIEW Author", book.author)
        assertEquals("en", book.language)
        assertEquals(2, book.chapters.size)
        assertEquals("First Chapter", book.toc[0].title)
        assertEquals("Second Chapter", book.toc[1].title)
        assertTrue(book.chapters[0].bodyHtml.contains("data:image/png;base64,"))
        assertFalse(book.chapters[0].bodyHtml.contains("<script"))
    }

    @Test(expected = EpubDrmException::class)
    fun detectsDrmEncryptedContentInEncryptionXml() {
        val drmXml = """
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
                <EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
              </EncryptedData>
            </encryption>
        """.trimIndent().toByteArray()
        EpubParser.parse(ByteArrayInputStream(sampleEpub3(mapOf("META-INF/encryption.xml" to drmXml))))
    }

    @Test
    fun allowsStandardFontObfuscationWithoutFalseDrmError() {
        val fontObf = """
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
                <EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
              </EncryptedData>
            </encryption>
        """.trimIndent().toByteArray()
        val book = EpubParser.parse(ByteArrayInputStream(sampleEpub3(mapOf("META-INF/encryption.xml" to fontObf))))
        assertEquals(2, book.chapters.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZipWithoutContainerXml() {
        val emptyZip = buildZip(mapOf("hello.txt" to "hi".toByteArray()))
        EpubParser.parse(ByteArrayInputStream(emptyZip))
    }
}
