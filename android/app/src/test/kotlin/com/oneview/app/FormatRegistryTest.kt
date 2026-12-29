package com.oneview.app

import com.oneview.app.core.detection.FormatRegistry
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.EngineId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FormatRegistryTest {

    @Test
    fun pdfResolvesToActivePdfRenderer() {
        val fmt = FormatRegistry.findByExtension("PDF")
        assertNotNull(fmt)
        assertEquals(EngineId.PDF_RENDERER, fmt?.engineId)
        assertEquals(CapabilityLevel.LEVEL_1, fmt?.capabilityLevel)
    }

    @Test
    fun genericOctetStreamDoesNotMatchAnyFormat() {
        assertNull(FormatRegistry.findByMime("application/octet-stream"))
    }

    @Test
    fun officeAndOdfModernFormatsResolveToActiveOfficeEngine() {
        listOf("docx", "xlsx", "pptx", "odt", "ods", "odp").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull("Expected $ext to be recognized", fmt)
            assertEquals("Expected $ext to be Level 1", CapabilityLevel.LEVEL_1, fmt?.capabilityLevel)
            assertEquals(EngineId.OFFICE_ENGINE, fmt?.engineId)
        }
    }

    @Test
    fun legacyBinaryOfficeAndProprietaryArchivesRemainHonestlyLevel0() {
        listOf("doc", "xls", "ppt", "xlsb", "odg", "odf").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull("Expected $ext to be recognized", fmt)
            assertEquals("Expected $ext to remain Level 0", CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
            assertEquals(EngineId.OFFICE_BOUNDARY, fmt?.engineId)
        }
        listOf("rar", "7z").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull("Expected $ext to be recognized", fmt)
            assertEquals(CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
            assertEquals(EngineId.ARCHIVE_BOUNDARY, fmt?.engineId)
        }
    }

    @Test
    fun epubAndArchivesResolveToOfflineEngines() {
        val epub = FormatRegistry.findByMime("application/epub+zip")
        assertNotNull(epub)
        assertEquals(CapabilityLevel.LEVEL_2, epub?.capabilityLevel)
        assertEquals(EngineId.EBOOK_ENGINE, epub?.engineId)

        listOf("zip", "cbz", "jar", "tar", "gz", "tgz").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull(fmt)
            assertEquals(EngineId.ARCHIVE_ENGINE, fmt?.engineId)
            assertEquals(CapabilityLevel.LEVEL_2, fmt?.capabilityLevel)
        }
    }

    @Test
    fun htmlSvgMarkdownRtfResolveToRichWebEngine() {
        listOf("html", "htm", "xhtml", "svg", "md", "markdown", "rtf").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull(fmt)
            assertEquals(EngineId.HTML_SVG_ENGINE, fmt?.engineId)
            assertEquals(CapabilityLevel.LEVEL_2, fmt?.capabilityLevel)
        }
    }

    @Test
    fun mimeWithCharsetParameterNormalizesCleanly() {
        val fmt = FormatRegistry.findByMime("text/plain; charset=utf-8")
        assertNotNull(fmt)
        assertEquals("plain_text", fmt?.id)
        assertEquals(EngineId.TEXT_ENGINE, fmt?.engineId)
    }
}
