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
            extensions = setOf(
                "txt", "log", "json", "xml", "xsl", "xsd", "yaml", "yml", "csv", "tsv", "ini", "cfg", "conf", "rst",
                "properties", "toml", "env", "nfo", "m3u", "m3u8", "opml", "plist", "ass", "ssa", "sbv", "lrc", "asc", "ps", "eps", "srt", "vtt", "tex", "diff", "patch",
                "py", "kt", "kts", "java", "js", "mjs", "ts", "tsx", "jsx", "css", "scss", "c", "h", "cpp", "hpp", "cc",
                "cs", "go", "rs", "rb", "php", "swift", "dart", "sql", "sh", "bash", "bat", "ps1", "gradle", "r", "lua", "pl"
            ),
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
            label = "Images (JPEG, PNG, WEBP, GIF, BMP, HEIC, TIFF, ICO, RAW, PSD, TGA, EXR, DICOM and more)",
            category = DocumentCategory.IMAGE,
            extensions = setOf(
                "jpg", "jpeg", "jpe", "jfif", "png", "webp", "gif", "bmp", "ico", "cur", "wbmp", "heic", "heif", "avif", "tif", "tiff",
                "dng", "cr2", "nef", "nrw", "arw", "orf", "raf", "rw2", "pef", "srw",
                "psd", "psb", "tga", "pcx", "pnm", "ppm", "pgm", "pbm", "pam", "pfm", "qoi", "sgi", "rgb", "bw", "ras", "sun", "xbm", "xpm",
                "dds", "hdr", "exr", "fits", "fit", "fts", "dcm", "dicom", "jp2", "j2k", "jpf", "jpx", "j2c", "jpc", "jxl"
            ),
            mimeTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp", "image/jp2", "image/jxl", "application/dicom", "application/fits"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.IMAGE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "HEIC needs Android 9+, AVIF needs Android 12+. TIFF shows the first page; fax-compressed TIFF is not supported.",
            testStatus = "CI built (device runtime pending)"
        ),
        FormatDefinition(
            id = "ooxml_word",
            label = "Microsoft Word (DOCX)",
            category = DocumentCategory.WORD,
            extensions = setOf("docx", "docm", "dotx", "dotm"),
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
            extensions = setOf("xlsx", "xlsm", "xltx", "xltm", "xlam"),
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
            extensions = setOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm", "ppam"),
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
            extensions = setOf("odt", "ods", "odp", "ott", "ots", "otp", "sxw", "stw", "sxc", "stc", "sxi", "sti"),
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
            extensions = setOf("zip", "cbz", "jar", "tar", "gz", "tgz", "apk", "xapk", "apks", "aar", "war"),
            mimeTypes = setOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/java-archive", "application/x-tar", "application/gzip", "application/x-gzip", "application/vnd.android.package-archive"),
            detectionStrategy = "Magic bytes (PK / GZIP) + extension",
            engineId = EngineId.ARCHIVE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Safe streaming browser with Zip-Slip/Zip-Bomb guards (max 2,000 entries). Inline preview available for text/image entries .",
            testStatus = "Unit tested (device runtime pending)"
        ),
        FormatDefinition(
            id = "legacy_word",
            label = "Word 97-2003 (DOC)",
            category = DocumentCategory.WORD,
            extensions = setOf("doc", "dot"),
            mimeTypes = setOf("application/msword"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Text, headings, lists, tables and inline pictures. Page layout is not reproduced.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "legacy_excel",
            label = "Excel 97-2003 and Binary (XLS, XLSB)",
            category = DocumentCategory.SPREADSHEET,
            extensions = setOf("xls", "xlt", "xlsb"),
            mimeTypes = setOf("application/vnd.ms-excel", "application/vnd.ms-excel.sheet.binary.macroenabled.12"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Cell values with number formats. Charts and macros are not shown.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "legacy_powerpoint",
            label = "PowerPoint 97-2003 (PPT)",
            category = DocumentCategory.PRESENTATION,
            extensions = setOf("ppt", "pps", "pot"),
            mimeTypes = setOf("application/vnd.ms-powerpoint"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Slide text, pictures and notes in reading order.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "opendocument_drawing",
            label = "OpenDocument Drawing (ODG)",
            category = DocumentCategory.PRESENTATION,
            extensions = setOf("odg", "otg"),
            mimeTypes = setOf("application/vnd.oasis.opendocument.graphics"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Text and pictures of each drawing page.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "ebook_other",
            label = "FictionBook and Kindle (FB2, MOBI, AZW)",
            category = DocumentCategory.EBOOK,
            extensions = setOf("fb2", "mobi", "azw", "azw3", "prc"),
            mimeTypes = setOf("application/x-fictionbook+xml", "application/x-mobipocket-ebook", "application/vnd.amazon.ebook", "application/vnd.amazon.mobi8-ebook"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Text and pictures. DRM-protected books cannot be opened.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "email",
            label = "Saved Email (EML, MSG)",
            category = DocumentCategory.EMAIL,
            extensions = setOf("eml", "msg"),
            mimeTypes = setOf("message/rfc822", "application/vnd.ms-outlook"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.CONVERTED_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Headers, message text and attachment names.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "audio",
            label = "Music and Sound",
            category = DocumentCategory.AUDIO,
            extensions = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "mid", "midi", "mka", "m4b", "mp2", "mpga", "wma", "aif", "aiff", "aifc", "au", "snd", "caf", "ac3", "eac3", "dts", "wv", "tta", "ape", "spx", "voc", "w64", "ra", "dsf", "dff", "mpc", "kar", "rmi", "mod", "xm", "s3m", "it"),
            mimeTypes = setOf("audio/mpeg", "audio/mp4", "audio/aac", "audio/wav", "audio/x-wav", "audio/ogg", "audio/opus", "audio/flac", "audio/amr", "audio/midi"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.MEDIA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Uses the device's own decoders, and the bundled VLC decoders for everything else.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "video",
            label = "Video",
            category = DocumentCategory.VIDEO,
            extensions = setOf("mp4", "m4v", "mkv", "webm", "3gp", "3g2", "mov", "avi", "mpg", "mpeg", "m2ts", "mts", "ogv", "wmv", "asf", "flv", "f4v", "vob", "rm", "rmvb", "mxf", "divx", "m2v", "m1v", "mpe", "ogm", "dv", "mjpeg", "mjpg", "264", "h264", "265", "h265", "hevc", "y4m", "nut", "amv"),
            mimeTypes = setOf("video/mp4", "video/x-matroska", "video/webm", "video/3gpp", "video/quicktime", "video/x-msvideo", "video/mpeg", "video/mp2t"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.MEDIA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Uses the device's own decoders, and the bundled VLC decoders for everything else. Copy-protected video cannot be played.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "archive_other",
            label = "7-Zip, RAR, ISO, CAB, DEB, RPM and other Archives",
            category = DocumentCategory.ARCHIVE,
            extensions = setOf("7z", "rar", "cb7", "cbr", "cbt", "bz2", "tbz", "tbz2", "xz", "txz", "zst", "tzst", "lzma", "lz4", "z", "iso", "cab", "deb", "ar", "a", "rpm", "cpio", "arj", "xar", "pkg"),
            mimeTypes = setOf("application/vnd.rar", "application/x-rar-compressed", "application/x-7z-compressed", "application/x-bzip2", "application/x-xz", "application/x-cbr", "application/x-cbt", "application/zstd", "application/x-compress", "application/x-lzma", "application/x-lz4", "application/x-unix-package"),
            detectionStrategy = "Magic bytes + MIME + extension",
            engineId = EngineId.ARCHIVE_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_2,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = true,
            passwordSupported = false,
            knownLimitations = "Browse contents and preview text and pictures. Compressed RAR entries can be listed but not previewed.",
            testStatus = "Unit and device tests"
        ),
        FormatDefinition(
            id = "model_3d",
            label = "3D Models",
            category = DocumentCategory.OTHER,
            extensions = setOf("stl", "obj", "ply", "off", "gltf", "glb", "3mf", "amf", "dae", "fbx", "wrl", "blend"),
            mimeTypes = setOf("model/stl", "model/obj", "model/gltf+json", "model/gltf-binary", "model/3mf", "application/x-fbx", "application/x-blender"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Shape and plain colours; textures and animation are not shown.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "drawing",
            label = "CAD Drawings, Plotter and Printer Paths, Vector",
            category = DocumentCategory.IMAGE,
            extensions = setOf("dxf", "dwg", "gcode", "nc", "plt", "hpgl", "svgz"),
            mimeTypes = setOf("image/vnd.dxf", "image/vnd.dwg", "image/x-dwg", "application/acad", "image/svg+xml-compressed"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Lines, outlines and text of 2D drawings. 3D solids and hatch patterns are not shown.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "map",
            label = "Maps and GPS Tracks",
            category = DocumentCategory.OTHER,
            extensions = setOf("gpx", "tcx", "kml", "kmz", "geojson", "shp"),
            mimeTypes = setOf("application/gpx+xml", "application/vnd.google-earth.kml+xml", "application/vnd.google-earth.kmz", "application/geo+json"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Drawn on a small built-in outline map (coasts, borders, large cities); no streets, because the app is offline.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "data_table",
            label = "Databases and Data Tables",
            category = DocumentCategory.SPREADSHEET,
            extensions = setOf("db", "sqlite", "sqlite3", "db3", "gpkg", "dbf", "npy", "npz", "gnumeric", "slk", "dif", "pcap", "pcapng", "cap", "fods", "mdb", "accdb", "accde", "mde"),
            mimeTypes = setOf("application/vnd.sqlite3", "application/x-sqlite3", "application/vnd.tcpdump.pcap", "application/x-dbf", "application/x-gnumeric", "application/x-msaccess", "application/msaccess", "application/vnd.ms-access"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "First 2,000 rows and 64 columns of each table, read-only.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "other_document",
            label = "Other Documents (XPS, AbiWord, Notebook, Contacts, Calendar)",
            category = DocumentCategory.WORD,
            extensions = setOf("xps", "oxps", "abw", "zabw", "fodt", "ipynb", "ics", "vcf", "xmind", "url", "webloc", "cer", "crt", "der", "pem", "p7b", "torrent"),
            mimeTypes = setOf("application/vnd.ms-xpsdocument", "application/oxps", "application/x-bplist", "text/calendar", "text/vcard", "text/x-vcard", "application/x-bittorrent", "application/x-x509-ca-cert", "application/pkix-cert", "application/x-ipynb+json"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Content is shown in a simple layout.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "visio_slides",
            label = "Visio and Flat Presentations",
            category = DocumentCategory.PRESENTATION,
            extensions = setOf("vsdx", "vsdm", "vstx", "fodp"),
            mimeTypes = setOf("application/vnd.ms-visio.drawing"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Theme effects such as shadows and gradients are not shown.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "mailbox",
            label = "Mailboxes",
            category = DocumentCategory.EMAIL,
            extensions = setOf("mbox", "emlx", "pst", "ost"),
            mimeTypes = setOf("application/mbox", "application/vnd.ms-outlook-pst"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "First 200 messages of a mailbox, first 500 of an Outlook data file.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "web_archive",
            label = "Saved Web Pages",
            category = DocumentCategory.WEB,
            extensions = setOf("mht", "mhtml"),
            mimeTypes = setOf("multipart/related", "application/x-mimearchive"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Remote content is blocked for privacy.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "font",
            label = "Fonts",
            category = DocumentCategory.OTHER,
            extensions = setOf("ttf", "otf", "ttc", "woff", "woff2"),
            mimeTypes = setOf("font/ttf", "font/otf", "font/collection", "font/woff", "font/woff2", "application/x-font-ttf"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Sample text in the font.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "djvu",
            label = "DjVu Scanned Books",
            category = DocumentCategory.PDF,
            extensions = setOf("djvu", "djv"),
            mimeTypes = setOf("image/vnd.djvu", "image/x-djvu", "image/vnd.djvu+multipage"),
            detectionStrategy = "Magic bytes + extension",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Pages are shown as pictures; their hidden text cannot be searched.",
            testStatus = "Unit + device test"
        ),
        FormatDefinition(
            id = "design_preview",
            label = "Design Files and Icons",
            category = DocumentCategory.IMAGE,
            extensions = setOf("kra", "ora", "sketch", "procreate", "pages", "numbers", "key", "icns", "ani"),
            mimeTypes = setOf("application/x-krita", "image/openraster", "image/icns"),
            detectionStrategy = "Extension + magic bytes",
            engineId = EngineId.EXTRA_ENGINE,
            capabilityLevel = CapabilityLevel.LEVEL_1,
            offlineSupported = true,
            editingSupported = false,
            searchSupported = false,
            passwordSupported = false,
            knownLimitations = "Sketch, Pages, Numbers and Keynote show their content in a simple form; Procreate shows its saved preview picture.",
            testStatus = "Unit + device test"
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
            // Any other text type (text/x-python, text/css, ...) is still readable as plain text.
            ?: when (norm.substringBefore('/')) {
                "text" -> findById("plain_text")
                "audio" -> findById("audio")
                "video" -> findById("video")
                "image" -> findById("raster_image")
                else -> null
            }
    }

    fun findById(id: String): FormatDefinition? = formats.firstOrNull { it.id == id }
}
