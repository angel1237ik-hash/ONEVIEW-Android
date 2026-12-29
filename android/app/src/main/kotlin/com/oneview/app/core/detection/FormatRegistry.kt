package com.oneview.app.core.detection

import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.FormatDefinition

/**
 * Central Format Registry — single source of truth for Android detection and routing.
 * Capability levels strictly reflect genuinely implemented offline engines in this build.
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
            passwordSupported = true,
            knownLimitations = "Uses framework PdfRenderer (API 21+); password support requires API 35+. Search/selection pending androidx.pdf integration.",
            testStatus = "CI built (device runtime pending)"
        ),
        FormatDefinition(
            id = "plain_text",
            label = "Plain Text, CSV, TSV, JSON & XML",
            category = DocumentCategory.TEXT,
            extensions = setOf("txt", "log", "json", "xml", "xsl", "xsd", "yaml", "yml", "csv", "tsv", "ini", "cfg", "conf", "rst"),
            mimeTypes = setOf("text/plain", "text/csv", "text/tab-separated-values", "application/json", "text/xml", "application/xml"),
            detectionStrategy = "UTF-8/UTF-16 BOM decoding + MIME + extension",
            engineId = EngineId.TEXT_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Bounded streaming reader (512,000 chars); CSV/TSV table capped at 2,000 rows × 64 columns with explicit truncation notice.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "markdown_html_svg_rtf",
            label = "Markdown, HTML, SVG & RTF",
            category = DocumentCategory.WEB,
            extensions = setOf("md", "markdown", "html", "htm", "xhtml", "svg", "rtf"),
            mimeTypes = setOf("text/markdown", "text/x-markdown", "text/html", "application/xhtml+xml", "image/svg+xml", "application/rtf", "text/rtf"),
            detectionStrategy = "Magic bytes (RTF/SVG/HTML) + MIME + extension",
            engineId = EngineId.HTML_SVG_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Rendered offline in sandboxed WebView (JavaScript, network, and file access disabled) with Raw Source toggle. External images/scripts are blocked for privacy.",
            testStatus = "Unit tested (device runtime pending)"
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
            testStatus = "CI built (device runtime pending)"
        ),
        FormatDefinition(
            id = "ooxml_word",
            label = "Microsoft Word (DOCX)",
            category = DocumentCategory.WORD,
            extensions = setOf("docx", "docm", "dotx"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-word.document.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.template"
            ),
            detectionStrategy = "ZIP container + extension/MIME",
            engineId = EngineId.OFFICE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Basic offline view: renders headings, styled text, lists, tables, and embedded images. Complex layouts, charts, macros, and encrypted files may differ from desktop Word.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "ooxml_excel",
            label = "Microsoft Excel (XLSX)",
            category = DocumentCategory.SPREADSHEET,
            extensions = setOf("xlsx", "xlsm", "xltx"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel.sheet.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.template"
            ),
            detectionStrategy = "ZIP container + extension/MIME",
            engineId = EngineId.OFFICE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Basic offline view: multi-sheet tables and cached formula values (capped at 2,000 rows × 64 columns per sheet). Live formula recalculation and charts are not evaluated.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "ooxml_powerpoint",
            label = "Microsoft PowerPoint (PPTX)",
            category = DocumentCategory.PRESENTATION,
            extensions = setOf("pptx", "pptm", "ppsx"),
            mimeTypes = setOf(
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.presentation.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
            ),
            detectionStrategy = "ZIP container + extension/MIME",
            engineId = EngineId.OFFICE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Basic offline view: paged slides with titles, text, tables, embedded images, and speaker notes. Animations and custom SmartArt layouts are simplified.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "opendocument_supported",
            label = "OpenDocument (ODT, ODS, ODP)",
            category = DocumentCategory.WORD,
            extensions = setOf("odt", "ods", "odp"),
            mimeTypes = setOf(
                "application/vnd.oasis.opendocument.text",
                "application/vnd.oasis.opendocument.spreadsheet",
                "application/vnd.oasis.opendocument.presentation"
            ),
            detectionStrategy = "ZIP container + OASIS MIME + extension",
            engineId = EngineId.OFFICE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Basic offline view parsed from content.xml (headings, lists, tables, slides, embedded images, speaker notes).",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "epub",
            label = "EPUB eBook",
            category = DocumentCategory.EBOOK,
            extensions = setOf("epub"),
            mimeTypes = setOf("application/epub+zip"),
            detectionStrategy = "ZIP mimetype/container.xml + extension",
            engineId = EngineId.EBOOK_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Offline EPUB 2/3 reader with chapter navigation, NCX/NAV Table of Contents, font size control, and inline local images. DRM-encrypted books are blocked honestly.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "archive_zip",
            label = "ZIP, CBZ, JAR, TAR & GZIP Archives",
            category = DocumentCategory.ARCHIVE,
            extensions = setOf("zip", "cbz", "jar", "tar", "gz", "tgz"),
            mimeTypes = setOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/java-archive", "application/x-tar", "application/gzip", "application/x-gzip"),
            detectionStrategy = "Magic bytes (PK / GZIP) + extension",
            engineId = EngineId.ARCHIVE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Safe streaming browser with Zip-Slip/Zip-Bomb guards (max 2,000 entries). Inline preview available for text/image entries inside ZIP/CBZ; TAR/GZ is listing-only.",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "legacy_office",
            label = "Legacy Office (DOC, XLS, PPT, XLSB)",
            category = DocumentCategory.WORD,
            extensions = setOf("doc", "dot", "xls", "xlt", "xlsb", "ppt", "pps"),
            mimeTypes = setOf("application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint"),
            detectionStrategy = "OLE2 magic bytes + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Legacy binary Office formats (DOC, XLS, PPT, XLSB) are not supported offline yet; convert to DOCX/XLSX/PPTX or open with another app.",
            testStatus = "Level 0 boundary"
        ),
        FormatDefinition(
            id = "opendocument_other",
            label = "OpenDocument Graphics/Formula (ODG, ODF)",
            category = DocumentCategory.WORD,
            extensions = setOf("odg", "odf"),
            mimeTypes = setOf("application/vnd.oasis.opendocument.graphics"),
            detectionStrategy = "ZIP container + extension",
            engineId = EngineId.OFFICE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "ODG/ODF drawing and formula packages are not yet supported offline.",
            testStatus = "Level 0 boundary"
        ),
        FormatDefinition(
            id = "archive_proprietary",
            label = "RAR & 7-Zip Archives",
            category = DocumentCategory.ARCHIVE,
            extensions = setOf("rar", "7z"),
            mimeTypes = setOf("application/vnd.rar", "application/x-7z-compressed"),
            detectionStrategy = "Magic bytes (Rar!/7z) + extension",
            engineId = EngineId.ARCHIVE_BOUNDARY,
            capabilityLevel = CapabilityLevel.LEVEL_0,
            offlineSupported = false,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Native RAR/7Z decoders are not bundled yet. Open with a dedicated archive app.",
            testStatus = "Level 0 boundary"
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
