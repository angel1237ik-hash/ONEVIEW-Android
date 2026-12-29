package com.oneview.app.core.detection

import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.FormatDefinition

/**
 * Central Format Registry — single source of truth for Android detection and routing.
 * No extension is marked as supported unless a real engine exists in this build.
 */
object FormatRegistry {

    val formats: List<FormatDefinition> = listOf(
        FormatDefinition(
            id = "pdf",
            label = "PDF Document",
            category = DocumentCategory.PDF,
            extensions = setOf("pdf"),
            mimeTypes = setOf("application/pdf"),
            detectionStrategy = "Magic bytes (%PDF-) + MIME + extension",
            engineId = EngineId.PDF_RENDERER,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = true, // Android 15+ (API 35) PdfRenderer.LoadParams
            knownLimitations = "Uses framework PdfRenderer (API 21+); password support requires API 35+. Search/selection pending androidx.pdf integration (API 31 ext 13+).",
            testStatus = "Pending Android SDK build verification"
        ),
        FormatDefinition(
            id = "plain_text",
            label = "Plain Text, Markdown & Structured Text",
            category = DocumentCategory.TEXT,
            extensions = setOf("txt", "log", "md", "markdown", "json", "xml", "yaml", "yml", "csv", "tsv", "ini", "cfg", "conf", "rst"),
            mimeTypes = setOf("text/plain", "text/markdown", "text/csv", "text/tab-separated-values", "application/json", "text/xml", "application/xml"),
            detectionStrategy = "UTF-8 decoding check + MIME + extension",
            engineId = EngineId.TEXT_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Streaming UTF-8 reader capped at 8 MB per session for low-memory safety.",
            testStatus = "Pending Android SDK build verification"
        ),
        FormatDefinition(
            id = "raster_image",
            label = "Common Images (JPEG, PNG, WEBP, GIF, BMP)",
            category = DocumentCategory.IMAGE,
            extensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp"),
            mimeTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.IMAGE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Sampled BitmapFactory decoding + Coil 3. Multi-page TIFF and HEIC vary by API level.",
            testStatus = "Pending Android SDK build verification"
        ),
        FormatDefinition(
            id = "ms_word",
            label = "Microsoft Word (DOCX, DOC, RTF)",
            category = DocumentCategory.WORD,
            extensions = setOf("docx", "doc", "docm", "dotx", "dot", "rtf"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword",
                "application/rtf",
                "text/rtf"
            ),
            detectionStrategy = "OOXML ZIP / OLE2 signature + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Blocker: Requires verified embeddable Office engine (LibreOfficeKit/Collabora MPL-2.0 or ONLYOFFICE AGPLv3/Commercial).",
            testStatus = "Planned (Phase 6)"
        ),
        FormatDefinition(
            id = "ms_excel",
            label = "Microsoft Excel (XLSX, XLS, XLSM, XLSB)",
            category = DocumentCategory.SPREADSHEET,
            extensions = setOf("xlsx", "xls", "xlsm", "xlsb", "xltx", "xlt"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel"
            ),
            detectionStrategy = "OOXML ZIP / OLE2 signature + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Blocker: Requires verified Office engine (Phase 6).",
            testStatus = "Planned (Phase 6)"
        ),
        FormatDefinition(
            id = "ms_powerpoint",
            label = "Microsoft PowerPoint (PPTX, PPT, PPSX)",
            category = DocumentCategory.PRESENTATION,
            extensions = setOf("pptx", "ppt", "pptm", "pps", "ppsx"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint"
            ),
            detectionStrategy = "OOXML ZIP / OLE2 signature + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Blocker: Requires verified Office engine (Phase 6).",
            testStatus = "Planned (Phase 6)"
        ),
        FormatDefinition(
            id = "opendocument",
            label = "OpenDocument (ODT, ODS, ODP)",
            category = DocumentCategory.WORD,
            extensions = setOf("odt", "ods", "odp", "odg", "odf"),
            mimeTypes = setOf(
                "application/vnd.oasis.opendocument.text",
                "application/vnd.oasis.opendocument.spreadsheet",
                "application/vnd.oasis.opendocument.presentation",
                "application/vnd.oasis.opendocument.graphics"
            ),
            detectionStrategy = "ZIP container + OASIS MIME + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Blocker: Deferred to Phase 7 verified Office/ODF engine.",
            testStatus = "Planned (Phase 7)"
        ),
        FormatDefinition(
            id = "epub",
            label = "EPUB eBook",
            category = DocumentCategory.EBOOK,
            extensions = setOf("epub"),
            mimeTypes = setOf("application/epub+zip"),
            detectionStrategy = "ZIP mimetype entry + extension",
            engineId = EngineId.EBOOK_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Target engine verified: Readium Kotlin Toolkit 3.4.0 (BSD-3-Clause). Integration planned Phase 8.",
            testStatus = "Planned (Phase 8)"
        ),
        FormatDefinition(
            id = "archive_zip",
            label = "ZIP & Archive Packages",
            category = DocumentCategory.ARCHIVE,
            extensions = setOf("zip", "cbz", "rar", "7z", "tar", "gz"),
            mimeTypes = setOf("application/zip", "application/vnd.rar", "application/x-7z-compressed"),
            detectionStrategy = "Magic bytes + extension",
            engineId = EngineId.ARCHIVE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Android safe archive browser planned in Phase 9.",
            testStatus = "Planned (Phase 9)"
        )
    )

    fun findByExtension(extension: String): FormatDefinition? {
        val norm = extension.lowercase().trimStart('.')
        if (norm.isEmpty()) return null
        return formats.firstOrNull { norm in it.extensions }
    }

    fun findByMime(mimeType: String?): FormatDefinition? {
        val norm = mimeType?.lowercase()?.substringBefore(';')?.trim() ?: return null
        if (norm.isEmpty() || norm == "application/octet-stream") return null
        return formats.firstOrNull { norm in it.mimeTypes }
    }

    fun findById(id: String): FormatDefinition? = formats.firstOrNull { it.id == id }
}
