package com.oneview.app.engines.extra

import android.content.ContentResolver
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.ArchiveLimitException
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.image.ImageDocumentSession
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.pdf.DjvuPages
import com.oneview.app.engines.pdf.PdfDocumentSession
import com.oneview.app.engines.pdf.PdfPages
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.web.RichWebDocumentSession
import com.oneview.app.engines.web.RichWebKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

sealed interface ExtraContent {
    class Document(val document: ParsedOfficeDocument) : ExtraContent
    class Drawing(val svg: String) : ExtraContent
    class Model(val mesh: Mesh) : ExtraContent
    /** An ordinary picture stored inside the file, still encoded. */
    class Picture(val bytes: ByteArray) : ExtraContent
    class Image(val raster: Raster) : ExtraContent
    class Pages(val file: DjvuFile) : ExtraContent
    /** A PDF stored inside the file. */
    class Pdf(val bytes: ByteArray) : ExtraContent
}

/** Chooses the reader for design, CAD, map, data, font and similar files. */
object ExtraFormats {

    private val MESHES = setOf("stl", "obj", "ply", "off", "gltf", "glb", "3mf", "amf", "dae", "fbx", "wrl")
    private val FONTS = setOf("ttf", "otf", "ttc", "woff", "woff2")
    private val PREVIEWS = listOf("mergedimage.png", "preview.png", "previews/preview.png", "preview-web.jpg", "QuickLook/Thumbnail.jpg", "QuickLook/Thumbnail.png", "Thumbnails/thumbnail.png", "previews/thumbnail.png", "thumbnail.png", "docProps/thumbnail.jpeg", "metadata/thumbnail.png")

    val extensions: Set<String> = MESHES + FONTS + setOf(
        "dxf", "gcode", "nc", "plt", "hpgl", "gpx", "tcx", "kml", "kmz", "geojson", "shp", "svgz",
        "dbf", "npy", "npz", "gnumeric", "slk", "dif", "pcap", "pcapng", "cap", "torrent", "ics", "vcf", "mbox", "emlx", "mht", "mhtml", "ipynb",
        "cer", "crt", "der", "pem", "p7b", "abw", "zabw", "fodt", "fods", "fodp", "xmind", "xps", "oxps", "vsdx", "vsdm", "vstx", "url", "webloc",
        "kra", "ora", "sketch", "procreate", "pages", "numbers", "key", "icns", "ani", "db", "sqlite", "sqlite3", "db3", "gpkg",
        "djvu", "djv", "dwg", "blend", "mdb", "accdb", "accde", "mde", "pst", "ost"
    )

    fun parse(b: ByteArray, extension: String, name: String): ExtraContent {
        val head = b.ascii(0, 600)
        fun text() = String(b, Charsets.UTF_8).removePrefix("\uFEFF")
        fun doc(d: ParsedOfficeDocument) = ExtraContent.Document(d)
        return when {
            head.startsWith("bplist") -> doc(DataParsers.binaryPlist(b))
            head.startsWith("icns") -> icns(b)
            head.startsWith("AT&TFORM") -> ExtraContent.Pages(DjvuFile(b))
            head.startsWith("AC10") -> drawing(b)
            head.startsWith("BLENDER") || extension == "blend" -> Blend(b).content()
            head.startsWith("RIFF") && b.ascii(8, 4) == "ACON" -> ani(b)
            extension in MESHES || head.startsWith("glTF") || head.startsWith("Kaydara FBX") -> ExtraContent.Model(MeshParsers.parse(b, extension))
            extension in FONTS || head.take(4) in setOf("OTTO", "ttcf", "wOFF", "wOF2") || b.be32(0) == 0x00010000 -> doc(DataParsers.font(b, name))
            head.contains("progid=\"Excel.Sheet\"") -> doc(DataParsers.excelXml(b))
            head.contains("progid=\"Word.Document\"") -> doc(DataParsers.flatWord(text()))
            extension == "svgz" -> ExtraContent.Drawing(String(Containers.gunzip(b), Charsets.UTF_8).also { require(it.contains("<svg")) { "Not an SVG picture" } })
            extension == "dxf" -> ExtraContent.Drawing(Drawings.dxf(text()))
            extension == "gcode" || extension == "nc" -> ExtraContent.Drawing(Drawings.gcode(text()))
            extension == "plt" || extension == "hpgl" -> ExtraContent.Drawing(Drawings.hpgl(text()))
            extension == "gpx" || extension == "tcx" -> ExtraContent.Drawing(Drawings.track(b))
            extension == "kml" -> ExtraContent.Drawing(Drawings.kml(b))
            extension == "kmz" -> ExtraContent.Drawing(Drawings.kml(Containers.entry(b) { it.endsWith(".kml", true) } ?: throw IllegalArgumentException("No map in this file")))
            extension == "geojson" -> ExtraContent.Drawing(Drawings.geoJson(text()))
            extension == "shp" -> ExtraContent.Drawing(Drawings.shapefile(b))
            extension == "dbf" -> doc(DataParsers.dbf(b))
            extension == "npy" || extension == "npz" -> doc(DataParsers.numpy(b))
            extension == "gnumeric" -> doc(DataParsers.gnumeric(b))
            extension == "slk" -> doc(DataParsers.slk(text()))
            extension == "dif" -> doc(DataParsers.dif(text()))
            extension in setOf("pcap", "pcapng", "cap") || b.i32(0) in setOf(0xA1B2C3D4.toInt(), 0x0A0D0D0A) -> doc(DataParsers.capture(b))
            extension == "torrent" -> doc(DataParsers.torrent(b))
            extension == "ics" -> doc(DataParsers.calendar(text()))
            extension == "vcf" -> doc(DataParsers.contacts(text()))
            extension == "mbox" -> doc(DataParsers.mailbox(b))
            extension == "emlx" -> {
                // The first line is the length of the message; Apple Mail's own notes follow it.
                val from = head.indexOf('\n') + 1
                val length = head.take(from).trim().toIntOrNull()?.takeIf { it in 1..b.size - from } ?: (b.size - from)
                doc(com.oneview.app.engines.legacy.EmailParsers.parseEml(b.copyOfRange(from, from + length)))
            }
            extension == "mht" || extension == "mhtml" -> doc(DataParsers.webArchive(b))
            extension == "ipynb" -> doc(DataParsers.notebook(text()))
            extension in setOf("cer", "crt", "der", "pem", "p7b") -> doc(DataParsers.certificate(b))
            extension == "abw" || extension == "zabw" -> doc(DataParsers.abiWord(b))
            extension in setOf("fodt", "fods", "fodp") -> doc(DataParsers.flatOpenDocument(b, extension))
            extension == "xmind" -> doc(DataParsers.mindMap(b))
            extension == "xps" || extension == "oxps" -> doc(DataParsers.xps(b))
            extension in setOf("vsdx", "vsdm", "vstx") -> doc(Visio(b).document())
            extension == "url" || extension == "webloc" -> doc(DataParsers.shortcut(text()))
            extension in setOf("pages", "numbers", "key") && b.u16(0) == 0x4B50 -> AppleDocuments.parse(b, extension)
            extension == "sketch" && b.u16(0) == 0x4B50 -> runCatching { Sketch(b).document() }.getOrNull()?.let { doc(it) } ?: preview(b)
            b.u16(0) == 0x4B50 -> preview(b)
            else -> throw IllegalArgumentException("Unrecognized content")
        }
    }

    /** The preview picture that design programs save inside their files. */
    private fun preview(b: ByteArray): ExtraContent {
        val found = Containers.entries(b) { n -> PREVIEWS.any { it.equals(n, true) } }
        return ExtraContent.Picture(PREVIEWS.firstNotNullOfOrNull { p -> found.entries.firstOrNull { it.key.equals(p, true) && it.value.isNotEmpty() }?.value } ?: throw IllegalArgumentException("No preview picture inside"))
    }

    /** An AutoCAD drawing, or its small saved picture when the drawing itself cannot be read. */
    private fun drawing(b: ByteArray): ExtraContent = try { ExtraContent.Drawing(DwgReader.drawing(b)) } catch (e: Exception) { ExtraContent.Picture(DwgReader.preview(b) ?: throw e) }

    /** The largest PNG or JPEG in a Mac icon. */
    private fun icns(b: ByteArray): ExtraContent {
        var at = 8
        var best: ByteArray? = null
        while (at + 8 <= b.size) {
            val size = b.be32(at + 4)
            if (size < 8 || at.toLong() + size > b.size) break
            val isPicture = b.be32(at + 8) == 0x89504E47.toInt() || b.be16(at + 8) == 0xFFD8
            if (isPicture && size - 8 > (best?.size ?: 0)) best = b.copyOfRange(at + 8, at + size)
            at += size
        }
        return ExtraContent.Picture(best ?: throw IllegalArgumentException("No supported picture in this icon"))
    }

    /** The first frame of an animated mouse pointer. */
    private fun ani(b: ByteArray): ExtraContent {
        val at = String(b, Charsets.ISO_8859_1).indexOf("icon", 12)
        require(at > 0) { "No picture in this pointer" }
        val size = b.i32(at + 4).coerceIn(0, b.size - at - 8)
        // Android reads icons but not pointers, which differ only in this type field.
        return ExtraContent.Picture(b.copyOfRange(at + 8, at + 8 + size).also { if (it.u16(2) == 2) it[2] = 1 })
    }
}

class MeshDocumentSession(override val metadata: DocumentMetadata, val mesh: Mesh) : DocumentSession {
    override val engineId = EngineId.EXTRA_ENGINE
    override val pageCount = 1
    override val supportsSearch = false
    override val supportsPassword = false
    override fun close() = Unit
}

/** Falls back to the text or raw view when a file is not what its name promises. */
class ExtraFormatsEngine(
    private val contentResolver: ContentResolver,
    private val cacheDir: File,
    private val textEngine: DocumentEngine,
    private val rawEngine: DocumentEngine
) : DocumentEngine {
    override val engineId = EngineId.EXTRA_ENGINE
    override val displayName = "Design, CAD, Map & Data Engine"
    override val capabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions = ExtraFormats.extensions
    override val isEditable = false

    override fun canHandle(metadata: DocumentMetadata) = metadata.engineId == EngineId.EXTRA_ENGINE

    override suspend fun open(uri: Uri, metadata: DocumentMetadata, password: String?): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        var bytes: ByteArray? = null
        try {
            if (metadata.detectedMimeType == "application/vnd.sqlite3") return@withContext LoadResult.Success(OfficeDocumentSession(metadata, fromDisk(uri, ::database)))
            if (metadata.detectedMimeType == "application/x-msaccess") return@withContext LoadResult.Success(OfficeDocumentSession(metadata, fromDisk(uri, DatabaseFiles::access)))
            if (metadata.detectedMimeType == "application/vnd.ms-outlook-pst") return@withContext LoadResult.Success(OfficeDocumentSession(metadata, fromDisk(uri, DatabaseFiles::outlook)))
            val b = contentResolver.openInputStream(uri)?.use { SafeZipReader.readBounded(it, MAX_FILE_BYTES) }
                ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)
            bytes = b
            val session: DocumentSession = when (val content = ExtraFormats.parse(b, metadata.extension.lowercase(), metadata.displayName)) {
                is ExtraContent.Document -> OfficeDocumentSession(metadata, content.document)
                is ExtraContent.Model -> MeshDocumentSession(metadata, content.mesh)
                is ExtraContent.Drawing -> RichWebDocumentSession(metadata, RichWebKind.SVG, content.svg, "", isTruncated = false)
                is ExtraContent.Pages -> PdfDocumentSession(metadata, DjvuPages(content.file))
                is ExtraContent.Pdf -> PdfDocumentSession(metadata, PdfPages.of(content.bytes, cacheDir))
                is ExtraContent.Image -> content.raster.let { ImageDocumentSession(metadata, uri, it.width, it.height, Bitmap.createBitmap(it.argb, it.width, it.height, Bitmap.Config.ARGB_8888)) }
                is ExtraContent.Picture -> {
                    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(content.bytes, 0, content.bytes.size, size)
                    val options = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(size.outWidth, size.outHeight) / inSampleSize > 4096) inSampleSize *= 2 }
                    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(content.bytes, 0, content.bytes.size, options)) { "Unreadable preview picture" }
                    ImageDocumentSession(metadata, uri, bitmap.width, bitmap.height, bitmap)
                }
            }
            LoadResult.Success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProtectedFileException) {
            LoadResult.Failure(DocumentError.UnsupportedFormat(userTitle = "Protected file", userMessage = e.message.orEmpty(), diagnostic = "protected"), metadata)
        } catch (e: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = e.message), metadata)
        } catch (e: ArchiveLimitException) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = e.message), metadata)
        } catch (e: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = e.message), metadata)
        } catch (e: Exception) {
            if (bytes == null && e is SecurityException) return@withContext LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = e.message), metadata)
            val isText = bytes?.let { SignatureSniffer.looksLikeText(it.copyOf(minOf(it.size, 4096))) } == true
            (if (isText) textEngine else rawEngine).open(uri, metadata, null)
        }
    }

    /** Database readers need a real file, so a private copy is made and deleted again. */
    private fun fromDisk(uri: Uri, read: (File) -> ParsedOfficeDocument): ParsedOfficeDocument {
        val copy = File.createTempFile("database", ".db", File(cacheDir, "viewer_tmp").apply { mkdirs() })
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                copy.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) { val n = input.read(buffer); if (n <= 0) break; total += n; if (total > MAX_DATABASE_BYTES) throw ArchiveLimitException("Database is too large"); out.write(buffer, 0, n) }
                }
            } ?: throw FileNotFoundException()
            return read(copy)
        } finally {
            listOf("", "-journal", "-wal", "-shm").forEach { File(copy.path + it).delete() }
        }
    }

    private fun database(copy: File): ParsedOfficeDocument =
            // The default handler deletes damaged files; here damage only means "show the raw view".
            SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS) { }.use { db ->
                val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name NOT LIKE 'sqlite_%' ORDER BY name LIMIT 50", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
                val sheets = tables.mapNotNull { table -> runCatching { table(db, table) }.getOrNull() }
                ParsedOfficeDocument.Workbook("SQLite", "Database tables, read-only.", sheets.ifEmpty { listOf(DataParsers.sheet("Database", listOf(listOf("This database has no tables")))) })
            }

    private fun table(db: SQLiteDatabase, name: String): ParsedTableData {
        val quoted = "\"" + name.replace("\"", "\"\"") + "\""
        return db.rawQuery("SELECT * FROM $quoted LIMIT 2000", null).use { c ->
            val rows = arrayListOf(c.columnNames.toList())
            while (c.moveToNext()) rows.add(List(c.columnCount) { i ->
                when (c.getType(i)) { Cursor.FIELD_TYPE_NULL -> ""; Cursor.FIELD_TYPE_BLOB -> "[${c.getBlob(i).size} bytes]"; else -> c.getString(i).take(2_000) }
            })
            DataParsers.sheet(name, rows)
        }
    }

    private companion object {
        const val MAX_FILE_BYTES = 64L * 1024 * 1024
        const val MAX_DATABASE_BYTES = 512L * 1024 * 1024
    }
}
