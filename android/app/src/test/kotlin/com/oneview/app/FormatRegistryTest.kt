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
    fun officeAndOdfFormatsRemainHonestlyLevel0() {
        listOf("docx", "xlsx", "pptx", "odt", "ods", "odp").forEach { ext ->
            val fmt = FormatRegistry.findByExtension(ext)
            assertNotNull("Expected $ext to be recognized", fmt)
            assertEquals("Expected $ext to be Level 0", CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
            assertEquals(EngineId.OFFICE_BOUNDARY, fmt?.engineId)
        }
    }

    @Test
    fun epubMapsToBoundaryAtLevel0() {
        val fmt = FormatRegistry.findByMime("application/epub+zip")
        assertNotNull(fmt)
        assertEquals(CapabilityLevel.LEVEL_0, fmt?.capabilityLevel)
        assertEquals(EngineId.EBOOK_BOUNDARY, fmt?.engineId)
    }

    @Test
    fun mimeWithCharsetParameterNormalizesCleanly() {
        val fmt = FormatRegistry.findByMime("text/plain; charset=utf-8")
        assertNotNull(fmt)
        assertEquals("plain_text", fmt?.id)
        assertEquals(EngineId.TEXT_ENGINE, fmt?.engineId)
    }
}
