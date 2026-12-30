package com.oneview.app.core.detection

import com.oneview.app.core.model.FormatDefinition

data class SignatureMatch(
    val mimeType: String,
    val label: String
)

/**
 * Pure JVM-testable magic-byte sniffer and format resolution helper.
 * Disambiguates generic container MIME types (application/zip, application/octet-stream)
 * without requiring Android ContentResolver.
 */
object SignatureSniffer {

    fun sniff(bytes: ByteArray): SignatureMatch? {
        if (bytes.size >= 5 &&
            bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte() && bytes[4] == 0x2D.toByte()
        ) {
            return SignatureMatch("application/pdf", "PDF (%PDF-)")
        }

        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte()
        ) {
            return SignatureMatch("image/png", "PNG image")
        }

        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        ) {
            return SignatureMatch("image/jpeg", "JPEG image")
        }

        if (bytes.size >= 6 &&
            bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x38.toByte() &&
            (bytes[4] == 0x37.toByte() || bytes[4] == 0x39.toByte()) &&
            bytes[5] == 0x61.toByte()
        ) {
            return SignatureMatch("image/gif", "GIF image")
        }

        if (bytes.size >= 12 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
        ) {
            return SignatureMatch("image/webp", "WEBP image")
        }

        if (bytes.size >= 2 && bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()) {
            return SignatureMatch("image/bmp", "BMP image")
        }

        if (bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            ((bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) ||
                (bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()))
        ) {
            return SignatureMatch("application/zip", "ZIP container (PK)")
        }

        if (bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() && bytes[5] == 0xB1.toByte() &&
            bytes[6] == 0x1A.toByte() && bytes[7] == 0xE1.toByte()
        ) {
            return SignatureMatch("application/x-ole-storage", "Legacy Office container (OLE2)")
        }

        if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            return SignatureMatch("application/gzip", "GZIP archive")
        }

        if (bytes.size >= 6 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x61.toByte() &&
            bytes[2] == 0x72.toByte() && bytes[3] == 0x21.toByte() &&
            bytes[4] == 0x1A.toByte() && bytes[5] == 0x07.toByte()
        ) {
            return SignatureMatch("application/vnd.rar", "RAR archive")
        }

        if (bytes.size >= 6 &&
            bytes[0] == 0x37.toByte() && bytes[1] == 0x7A.toByte() &&
            bytes[2] == 0xBC.toByte() && bytes[3] == 0xAF.toByte() &&
            bytes[4] == 0x27.toByte() && bytes[5] == 0x1C.toByte()
        ) {
            return SignatureMatch("application/x-7z-compressed", "7-Zip archive")
        }

        if (bytes.size >= 5) {
            val headAscii = bytes.take(256).toByteArray().toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            val headLower = headAscii.lowercase()
            if (headLower.startsWith("{\\rtf")) {
                return SignatureMatch("application/rtf", "RTF document")
            }
            if (headLower.startsWith("<svg") || (headLower.startsWith("<?xml") && headLower.contains("<svg"))) {
                return SignatureMatch("image/svg+xml", "SVG vector image")
            }
            if (headLower.startsWith("<!doctype html") || headLower.startsWith("<html")) {
                return SignatureMatch("text/html", "HTML document")
            }
        }

        return null
    }

    fun resolveFormat(
        extension: String,
        declaredMime: String?,
        sniffed: SignatureMatch?
    ): FormatDefinition? {
        val byExt = FormatRegistry.findByExtension(extension)
        val byMime = FormatRegistry.findByMime(declaredMime)
        val bySniff = sniffed?.let { FormatRegistry.findByMime(it.mimeType) }

        val zipFamilyEngines = setOf(
            com.oneview.app.core.model.EngineId.OFFICE_ENGINE,
            com.oneview.app.core.model.EngineId.EBOOK_ENGINE,
            com.oneview.app.core.model.EngineId.ARCHIVE_ENGINE,
            com.oneview.app.core.model.EngineId.OFFICE_BOUNDARY
        )
        val zipCandidate = listOfNotNull(byExt, byMime).firstOrNull { it.engineId in zipFamilyEngines }

        return when {
            sniffed?.mimeType == "application/pdf" -> FormatRegistry.findById("pdf")
            sniffed?.mimeType == "image/svg+xml" -> FormatRegistry.findById("markdown_html_svg_rtf")
            sniffed?.mimeType == "text/html" -> FormatRegistry.findById("markdown_html_svg_rtf")
            sniffed?.mimeType == "application/rtf" -> FormatRegistry.findById("markdown_html_svg_rtf")
            sniffed?.mimeType?.startsWith("image/") == true -> FormatRegistry.findById("raster_image")
            sniffed?.mimeType == "application/zip" -> zipCandidate ?: FormatRegistry.findById("archive_zip")
            sniffed?.mimeType == "application/gzip" -> zipCandidate ?: FormatRegistry.findById("archive_zip")
            sniffed?.mimeType == "application/vnd.rar" || sniffed?.mimeType == "application/x-7z-compressed" ->
                FormatRegistry.findById("archive_proprietary")
            sniffed?.mimeType == "application/x-ole-storage" -> byExt ?: byMime ?: FormatRegistry.findById("legacy_office")
            else -> byExt ?: byMime ?: bySniff
        }
    }
}
