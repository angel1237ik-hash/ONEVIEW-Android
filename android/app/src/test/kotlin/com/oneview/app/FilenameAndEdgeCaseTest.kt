package com.oneview.app

import com.oneview.app.core.detection.FilenameHelper
import com.oneview.app.core.detection.FormatRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameAndEdgeCaseTest {

    @Test
    fun sanitizesUrlEncodedAndMessyExternalProviderFilenames() {
        assertEquals(
            "Quarterly Report.pdf",
            FilenameHelper.sanitizeDisplayName("Quarterly%20Report.pdf", null)
        )
        assertEquals(
            "notes.md",
            FilenameHelper.sanitizeDisplayName("  /some/path\\notes.md\u0000  ", null)
        )
        assertEquals(
            "shared.docx",
            FilenameHelper.sanitizeDisplayName(null, "content://authority/docs/shared%2Edocx")
        )
        assertEquals("Document", FilenameHelper.sanitizeDisplayName("", ""))
    }

    @Test
    fun extractsExtensionsSafelyForDotfilesAndDoubleExtensions() {
        assertEquals("pdf", FilenameHelper.extractExtension("Report.PDF"))
        assertEquals("", FilenameHelper.extractExtension(".gitignore"))
        assertEquals("", FilenameHelper.extractExtension("README"))
        assertEquals("gz", FilenameHelper.extractExtension("backup.tar.gz"))
        assertTrue(FilenameHelper.isTarGzName("backup.tar.gz"))
        assertTrue(FilenameHelper.isTarGzName("archive.TGZ"))
        assertFalse(FilenameHelper.isTarGzName("notes.txt.gz"))
    }

    @Test
    fun formatRegistryRecognizesExternalMimeAliases() {
        assertNotNull(FormatRegistry.findByMime("text/x-markdown"))
        assertNotNull(FormatRegistry.findByMime("application/vnd.comicbook+zip"))
        assertNotNull(FormatRegistry.findByMime("application/java-archive"))
        assertNotNull(FormatRegistry.findByMime("application/pdf; charset=binary"))
    }
}
