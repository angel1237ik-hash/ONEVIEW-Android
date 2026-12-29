package com.oneview.app

import com.oneview.app.core.io.ArchiveLimitException
import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.io.UnsafeArchiveException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SafeZipAndXmlTest {

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                if (!name.endsWith("/")) zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildTarEntry(name: String, content: ByteArray): ByteArray {
        val header = ByteArray(512)
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nameBytes, 0, header, 0, nameBytes.size)
        val sizeOctal = String.format("%011o", content.size).toByteArray(Charsets.US_ASCII)
        System.arraycopy(sizeOctal, 0, header, 124, sizeOctal.size)
        header[156] = '0'.code.toByte()
        val paddedLen = ((content.size + 511) / 512) * 512
        val data = ByteArray(paddedLen)
        System.arraycopy(content, 0, data, 0, content.size)
        return header + data
    }

    @Test(expected = UnsafeArchiveException::class)
    fun rejectsZipSlipParentTraversal() {
        SafeZipReader.sanitizeEntryPath("../../etc/passwd")
    }

    @Test(expected = UnsafeArchiveException::class)
    fun rejectsZipSlipBackslashTraversal() {
        SafeZipReader.sanitizeEntryPath("docs\\..\\..\\secret.txt")
    }

    @Test(expected = UnsafeArchiveException::class)
    fun rejectsWindowsDrivePrefix() {
        SafeZipReader.sanitizeEntryPath("C:/Windows/win.ini")
    }

    @Test(expected = UnsafeArchiveException::class)
    fun rejectsRelativeEscapeOutsideRoot() {
        SafeZipReader.resolveRelativePath("OEBPS/content.opf", "../../outside.xml")
    }

    @Test
    fun resolvesValidRelativeArchivePath() {
        val resolved = SafeZipReader.resolveRelativePath("OEBPS/content.opf", "Text/ch1.xhtml#sec1")
        assertEquals("OEBPS/Text/ch1.xhtml", resolved)
    }

    @Test
    fun listsZipEntriesAndReadsSingleEntrySafely() {
        val zipBytes = buildZip(
            mapOf(
                "docs/" to ByteArray(0),
                "docs/readme.txt" to "Hello Archive".toByteArray(Charsets.UTF_8),
                "docs/notes.md" to "# Notes".toByteArray(Charsets.UTF_8)
            )
        )
        val listing = SafeZipReader.listZip(ByteArrayInputStream(zipBytes))
        assertEquals(3, listing.entries.size)
        assertFalse(listing.isTruncated)

        val read = SafeZipReader.readZipEntryBytes(ByteArrayInputStream(zipBytes), "docs/readme.txt")
        assertEquals("Hello Archive", read?.toString(Charsets.UTF_8))
    }

    @Test(expected = ArchiveLimitException::class)
    fun enforcesStreamingByteCapAgainstZipBombs() {
        val bigPayload = ByteArray(2048) { 'A'.code.toByte() }
        val zipBytes = buildZip(mapOf("bomb.txt" to bigPayload))
        SafeZipReader.readZipEntryBytes(ByteArrayInputStream(zipBytes), "bomb.txt", maxBytes = 512)
    }

    @Test
    fun listsTarAndGzipTarEntries() {
        val tar = buildTarEntry("folder/hello.txt", "hello world".toByteArray()) + ByteArray(1024)
        val tarListing = SafeZipReader.listTar(ByteArrayInputStream(tar), gzipCompressed = false)
        assertEquals(1, tarListing.entries.size)
        assertEquals("folder/hello.txt", tarListing.entries[0].name)

        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(tar) }
        val gzListing = SafeZipReader.listTar(ByteArrayInputStream(gzOut.toByteArray()), gzipCompressed = true)
        assertEquals(1, gzListing.entries.size)
        assertTrue(gzListing.formatLabel.contains("GZIP"))
    }

    @Test(expected = SecurityException::class)
    fun rejectsXmlWithCustomEntityDeclaration() {
        val xxe = """<?xml version="1.0"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><root>&xxe;</root>"""
        SafeXmlParser.parse(xxe.toByteArray(Charsets.UTF_8))
    }
}
