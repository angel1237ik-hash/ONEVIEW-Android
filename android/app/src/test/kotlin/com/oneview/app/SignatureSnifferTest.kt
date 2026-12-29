package com.oneview.app

import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.EngineId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SignatureSnifferTest {

    @Test
    fun detectsPdfMagicBytesEvenWhenMisnamed() {
        val header = "%PDF-1.7\n".toByteArray(Charsets.US_ASCII)
        val match = SignatureSniffer.sniff(header)
        assertNotNull(match)
        assertEquals("application/pdf", match?.mimeType)

        val resolved = SignatureSniffer.resolveFormat(
            extension = "bin",
            declaredMime = "application/octet-stream",
            sniffed = match
        )
        assertEquals("pdf", resolved?.id)
        assertEquals(EngineId.PDF_RENDERER, resolved?.engineId)
    }

    @Test
    fun detectsPngGifWebpBmpAndJpegSignatures() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val gif = "GIF89a".toByteArray(Charsets.US_ASCII)
        val webp = "RIFF\u0024\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1)
        val bmp = byteArrayOf(0x42, 0x4D, 0x00, 0x00)

        assertEquals("image/png", SignatureSniffer.sniff(png)?.mimeType)
        assertEquals("image/jpeg", SignatureSniffer.sniff(jpeg)?.mimeType)
        assertEquals("image/gif", SignatureSniffer.sniff(gif)?.mimeType)
        assertEquals("image/webp", SignatureSniffer.sniff(webp)?.mimeType)
        assertEquals("image/bmp", SignatureSniffer.sniff(bmp)?.mimeType)
    }

    @Test
    fun disambiguatesZipContainerToDocxOrEpubByExtension() {
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val sniffed = SignatureSniffer.sniff(zipHeader)
        assertEquals("application/zip", sniffed?.mimeType)

        val docx = SignatureSniffer.resolveFormat("docx", "application/zip", sniffed)
        assertEquals(EngineId.OFFICE_BOUNDARY, docx?.engineId)
        assertEquals(CapabilityLevel.LEVEL_0, docx?.capabilityLevel)

        val epub = SignatureSniffer.resolveFormat("epub", "application/zip", sniffed)
        assertEquals(EngineId.EBOOK_BOUNDARY, epub?.engineId)
        assertEquals(CapabilityLevel.LEVEL_0, epub?.capabilityLevel)

        val plainZip = SignatureSniffer.resolveFormat("zip", "application/zip", sniffed)
        assertEquals(EngineId.ARCHIVE_BOUNDARY, plainZip?.engineId)
    }

    @Test
    fun detectsOle2LegacyOfficeSignature() {
        val ole2 = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()
        )
        val sniffed = SignatureSniffer.sniff(ole2)
        assertEquals("application/x-ole-storage", sniffed?.mimeType)

        val doc = SignatureSniffer.resolveFormat("doc", "application/octet-stream", sniffed)
        assertEquals(EngineId.OFFICE_BOUNDARY, doc?.engineId)
        assertEquals(CapabilityLevel.LEVEL_0, doc?.capabilityLevel)
    }

    @Test
    fun unknownBytesWithoutKnownExtensionOrMimeReturnNull() {
        val randomBytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        assertNull(SignatureSniffer.sniff(randomBytes))
        assertNull(SignatureSniffer.resolveFormat("xyz", "application/octet-stream", null))
    }
}
