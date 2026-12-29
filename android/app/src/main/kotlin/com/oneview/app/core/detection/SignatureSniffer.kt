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

        return when {
            sniffed?.mimeType == "application/pdf" -> FormatRegistry.findById("pdf")
            sniffed?.mimeType?.startsWith("image/") == true -> FormatRegistry.findById("raster_image")
            sniffed?.mimeType == "application/zip" -> byExt ?: byMime ?: FormatRegistry.findById("archive_zip")
            sniffed?.mimeType == "application/x-ole-storage" -> byExt ?: byMime ?: FormatRegistry.findById("ms_word")
            else -> byExt ?: byMime ?: bySniff
        }
    }
}
