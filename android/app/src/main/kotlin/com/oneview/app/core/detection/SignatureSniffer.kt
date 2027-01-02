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

    private val PACKED_TYPES = setOf(
        "application/x-bzip2", "application/x-xz", "application/zstd", "application/x-compress",
        "application/x-lz4", "application/x-lzma", "application/x-unix-package"
    )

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

        if (isBmpHeader(bytes)) {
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

        mediaOrArchive(bytes)?.let { return it }

        if (bytes.size >= 5) {
            val headAscii = bytes.take(256).toByteArray().toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            val headLower = headAscii.lowercase()
            if (headLower.startsWith("{\\rtf")) {
                return SignatureMatch("application/rtf", "RTF document")
            }
            if (headLower.contains("progid=\"excel.sheet\"")) return SignatureMatch("application/x-gnumeric", "Excel XML spreadsheet")
            if (headLower.contains("progid=\"word.document\"")) return SignatureMatch("application/vnd.ms-xpsdocument", "Word XML document")
            if (headLower.startsWith("<svg") || (headLower.startsWith("<?xml") && headLower.contains("<svg"))) {
                return SignatureMatch("image/svg+xml", "SVG vector image")
            }
            if (headLower.startsWith("<!doctype html") || headLower.startsWith("<html")) {
                return SignatureMatch("text/html", "HTML document")
            }
        }

        return null
    }

    private fun mediaOrArchive(bytes: ByteArray): SignatureMatch? {
        fun text(at: Int, length: Int) = if (bytes.size >= at + length) String(bytes, at, length, Charsets.ISO_8859_1) else ""
        fun byte(at: Int) = if (at < bytes.size) bytes[at].toInt() and 0xFF else -1
        val start = text(0, 4)
        return when {
            text(4, 4) == "jP  " || (byte(0) == 0xFF && byte(1) == 0x4F && byte(2) == 0xFF && byte(3) == 0x51) -> SignatureMatch("image/jp2", "JPEG 2000 picture")
            text(4, 4) == "JXL " || (byte(0) == 0xFF && byte(1) == 0x0A) -> SignatureMatch("image/jxl", "JPEG XL picture")
            text(0, 8) == "AT&TFORM" -> SignatureMatch("image/vnd.djvu", "DjVu document")
            Regex("AC10[0-9]{2}").matches(text(0, 6)) -> SignatureMatch("image/vnd.dwg", "AutoCAD drawing")
            text(4, 12) == "Standard Jet" || text(4, 12) == "Standard ACE" -> SignatureMatch("application/x-msaccess", "Access database")
            start == "!BDN" -> SignatureMatch("application/vnd.ms-outlook-pst", "Outlook data file")
            text(0, 7) == "BLENDER" -> SignatureMatch("application/x-blender", "Blender scene")
            text(4, 4) == "ftyp" -> when (val brand = text(8, 4).trim().lowercase()) {
                "heic", "heix", "hevc", "heim", "heis", "mif1", "msf1" -> SignatureMatch("image/heif", "HEIF image")
                "avif", "avis" -> SignatureMatch("image/avif", "AVIF image")
                "m4a", "m4b" -> SignatureMatch("audio/mp4", "MPEG-4 audio")
                else -> SignatureMatch(if (brand == "qt") "video/quicktime" else "video/mp4", "MPEG-4 video")
            }
            start.startsWith("ID3") -> SignatureMatch("audio/mpeg", "MP3 audio")
            byte(0) == 0xFF && byte(1) in setOf(0xFB, 0xFA, 0xF3, 0xF2, 0xE3, 0xE2) -> SignatureMatch("audio/mpeg", "MP3 audio")
            byte(0) == 0xFF && byte(1) in setOf(0xF1, 0xF9) -> SignatureMatch("audio/aac", "AAC audio")
            start == "fLaC" -> SignatureMatch("audio/flac", "FLAC audio")
            start == "OggS" -> SignatureMatch(if (text(28, 7) == "\u0080theora") "video/ogg" else "audio/ogg", "Ogg media")
            start == "RIFF" && text(8, 4) == "WAVE" -> SignatureMatch("audio/wav", "WAV audio")
            start == "RIFF" && text(8, 4) == "AVI " -> SignatureMatch("video/x-msvideo", "AVI video")
            start == "MThd" -> SignatureMatch("audio/midi", "MIDI music")
            text(0, 5) == "#!AMR" -> SignatureMatch("audio/amr", "AMR audio")
            byte(0) == 0x1A && byte(1) == 0x45 && byte(2) == 0xDF && byte(3) == 0xA3 ->
                SignatureMatch(if (String(bytes, Charsets.ISO_8859_1).contains("webm")) "video/webm" else "video/x-matroska", "Matroska/WebM media")
            byte(0) == 0x47 && byte(188) == 0x47 -> SignatureMatch("video/mp2t", "MPEG transport stream")
            byte(0) == 0 && byte(1) == 0 && byte(2) == 1 && byte(3) == 0xBA -> SignatureMatch("video/mpeg", "MPEG video")
            start == "II*\u0000" || start == "MM\u0000*" -> SignatureMatch("image/tiff", "TIFF image")
            byte(0) == 0 && byte(1) == 0 && byte(2) == 1 && byte(3) == 0 && byte(4) in 1..64 && byte(5) == 0 ->
                SignatureMatch("image/x-icon", "ICO image")
            start.startsWith("BZh") && byte(3) in 0x31..0x39 -> SignatureMatch("application/x-bzip2", "BZIP2 archive")
            byte(0) == 0xFD && text(1, 4) == "7zXZ" -> SignatureMatch("application/x-xz", "XZ archive")
            text(257, 5) == "ustar" -> SignatureMatch("application/x-tar", "TAR archive")
            start == "8BPS" -> SignatureMatch("image/vnd.adobe.photoshop", "Photoshop picture")
            start == "qoif" -> SignatureMatch("image/qoi", "QOI picture")
            start == "DDS " -> SignatureMatch("image/vnd-ms.dds", "DirectX texture")
            byte(0) == 0x76 && byte(1) == 0x2F && byte(2) == 0x31 && byte(3) == 0x01 -> SignatureMatch("image/x-exr", "OpenEXR picture")
            text(0, 10) == "#?RADIANCE" || text(0, 6) == "#?RGBE" -> SignatureMatch("image/vnd.radiance", "HDR picture")
            text(0, 9) == "SIMPLE  =" -> SignatureMatch("application/fits", "FITS picture")
            text(128, 4) == "DICM" -> SignatureMatch("application/dicom", "Medical picture (DICOM)")
            start == "icns" -> SignatureMatch("image/icns", "Mac icon")
            start == "RIFF" && text(8, 4) == "ACON" -> SignatureMatch("image/icns", "Animated pointer")
            start == "glTF" -> SignatureMatch("model/gltf-binary", "glTF 3D model")
            text(0, 18) == "Kaydara FBX Binary" -> SignatureMatch("application/x-fbx", "FBX 3D model")
            text(0, 15) == "SQLite format 3" -> SignatureMatch("application/vnd.sqlite3", "SQLite database")
            text(0, 6) == "bplist" -> SignatureMatch("application/x-bplist", "Binary property list")
            start == "wOFF" -> SignatureMatch("font/woff", "Web font")
            start == "wOF2" -> SignatureMatch("font/woff2", "Web font")
            start == "OTTO" -> SignatureMatch("font/otf", "OpenType font")
            start == "ttcf" -> SignatureMatch("font/collection", "Font collection")
            byte(0) == 0 && byte(1) == 1 && byte(2) == 0 && byte(3) == 0 && byte(4) == 0 && byte(5) in 4..64 -> SignatureMatch("font/ttf", "TrueType font")
            (byte(0) == 0xD4 && byte(1) == 0xC3 && byte(2) == 0xB2 && byte(3) == 0xA1) || (byte(0) == 0x0A && byte(1) == 0x0D && byte(2) == 0x0D && byte(3) == 0x0A) ->
                SignatureMatch("application/vnd.tcpdump.pcap", "Network capture")
            byte(0) == 0x28 && byte(1) == 0xB5 && byte(2) == 0x2F && byte(3) == 0xFD -> SignatureMatch("application/zstd", "Zstandard archive")
            byte(0) == 0x1F && byte(1) == 0x9D -> SignatureMatch("application/x-compress", "Unix compressed file")
            byte(0) == 0x04 && byte(1) == 0x22 && byte(2) == 0x4D && byte(3) == 0x18 -> SignatureMatch("application/x-lz4", "LZ4 archive")
            byte(0) == 0x5D && byte(1) == 0 && byte(2) == 0 && byte(12) in setOf(0, 0xFF) -> SignatureMatch("application/x-lzma", "LZMA archive")
            start == "MSCF" || start == "xar!" || text(0, 7) == "!<arch>" || text(0, 5) == "07070" ||
                (byte(0) == 0xED && byte(1) == 0xAB && byte(2) == 0xEE && byte(3) == 0xDB) || (byte(0) == 0x60 && byte(1) == 0xEA) ||
                (byte(0) == 0xC7 && byte(1) == 0x71) -> SignatureMatch("application/x-unix-package", "Package or cabinet archive")
            byte(0) == 0x30 && byte(1) == 0x26 && byte(2) == 0xB2 && byte(3) == 0x75 -> SignatureMatch("video/x-ms-wmv", "Windows Media")
            text(0, 3) == "FLV" -> SignatureMatch("video/x-flv", "Flash video")
            start == ".RMF" -> SignatureMatch("video/vnd.rn-realvideo", "RealMedia")
            start == "FORM" && text(8, 3) == "AIF" -> SignatureMatch("audio/aiff", "AIFF audio")
            start == ".snd" -> SignatureMatch("audio/basic", "AU audio")
            start == "caff" -> SignatureMatch("audio/x-caf", "CAF audio")
            start == "MAC " -> SignatureMatch("audio/x-ape", "Monkey's Audio")
            start == "wvpk" -> SignatureMatch("audio/x-wavpack", "WavPack audio")
            text(60, 8) == "BOOKMOBI" || text(60, 8) == "TEXtREAd" -> SignatureMatch("application/x-mobipocket-ebook", "Kindle/Mobipocket book")
            else -> null
        }
    }

    /**
     * "BM" alone also starts ordinary text ("BMW ..."), so once enough bytes are available the
     * reserved fields and the DIB header size are checked too.
     */
    private fun isBmpHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 2 || bytes[0] != 0x42.toByte() || bytes[1] != 0x4D.toByte()) return false
        if (bytes.size < 18) return bytes.drop(2).none { it in 0x20..0x7E }
        val reservedIsZero = (6..9).all { bytes[it] == 0.toByte() }
        val dibHeaderSize = (0..3).fold(0L) { acc, i -> acc or ((bytes[14 + i].toLong() and 0xFF) shl (8 * i)) }
        return reservedIsZero && dibHeaderSize in 12L..124L
    }

    /** True when a header with no known signature contains only text bytes (any charset). */
    fun looksLikeText(header: ByteArray): Boolean =
        header.isNotEmpty() && header.none { b ->
            val v = b.toInt() and 0xFF
            v < 0x20 && v != 0x09 && v != 0x0A && v != 0x0C && v != 0x0D && v != 0x1B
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
            com.oneview.app.core.model.EngineId.CONVERTED_ENGINE,
            com.oneview.app.core.model.EngineId.EXTRA_ENGINE
        )
        val zipCandidate = listOfNotNull(byExt, byMime).firstOrNull { it.engineId in zipFamilyEngines }

        return when {
            sniffed?.mimeType == "application/pdf" -> FormatRegistry.findById("pdf")
            sniffed?.mimeType == "image/svg+xml" -> FormatRegistry.findById("markdown_html_svg_rtf")
            sniffed?.mimeType == "text/html" -> FormatRegistry.findById("markdown_html_svg_rtf")
            sniffed?.mimeType == "application/rtf" -> FormatRegistry.findById("markdown_html_svg_rtf")
            bySniff?.engineId == com.oneview.app.core.model.EngineId.EXTRA_ENGINE -> bySniff
            sniffed?.mimeType?.startsWith("image/") == true || sniffed?.mimeType in setOf("application/dicom", "application/fits") -> FormatRegistry.findById("raster_image")
            // Blender packs its scenes with ordinary compression.
            extension.equals("blend", true) && sniffed?.mimeType in setOf("application/zstd", "application/gzip") -> byExt
            sniffed?.mimeType == "application/zip" -> zipCandidate ?: FormatRegistry.findById("archive_zip")
            sniffed?.mimeType == "application/gzip" -> zipCandidate ?: FormatRegistry.findById("archive_zip")
            sniffed?.mimeType in setOf("application/vnd.rar", "application/x-7z-compressed") || sniffed?.mimeType in PACKED_TYPES ->
                FormatRegistry.findById("archive_other")
            // Audio-only files may use a video container, so a matching media extension or MIME type wins.
            sniffed?.mimeType?.startsWith("audio/") == true || sniffed?.mimeType?.startsWith("video/") == true ->
                listOfNotNull(byExt, byMime, bySniff).firstOrNull { it.engineId == com.oneview.app.core.model.EngineId.MEDIA_ENGINE }
            sniffed?.mimeType == "application/x-mobipocket-ebook" -> FormatRegistry.findById("ebook_other")
            sniffed?.mimeType == "application/x-ole-storage" ->
                listOfNotNull(byExt, byMime).firstOrNull { it.engineId in zipFamilyEngines } ?: FormatRegistry.findById("legacy_word")
            else -> byExt ?: byMime ?: bySniff
        }
    }
}
