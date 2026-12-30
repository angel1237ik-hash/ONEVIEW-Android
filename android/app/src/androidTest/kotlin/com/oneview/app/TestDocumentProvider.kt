package com.oneview.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream

/**
 * Serves real binary/text fixtures from androidTest assets plus dynamically generated
 * PDFs (standard, 10-page, landscape, mixed-size, corrupt, truncated, empty, wrong-MIME,
 * extension-less, inaccessible, AND a real non-seekable pipe stream via createPipe()
 * reproducing Downloads/WhatsApp/Gmail/Drive ESPIPE failures).
 */
class TestDocumentProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.oneview.app.test.documents"

        fun uriFor(name: String, query: String? = null): Uri {
            val builder = Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(name)
            if (!query.isNullOrBlank()) {
                builder.encodedQuery(query)
            }
            return builder.build()
        }
    }

    private fun writePdf(file: File, pages: List<Pair<Int, Int>>, label: String) {
        val doc = PdfDocument()
        pages.forEachIndexed { idx, (w, h) ->
            val info = PdfDocument.PageInfo.Builder(w, h, idx + 1).create()
            val page = doc.startPage(info)
            val c = page.canvas
            c.drawColor(Color.WHITE)
            val titlePaint = Paint().apply {
                color = Color.parseColor("#0B0F1A")
                textSize = 26f
                isAntiAlias = true
                isFakeBoldText = true
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#334155")
                textSize = 18f
                isAntiAlias = true
            }
            c.drawText(label, 40f, 84f, titlePaint)
            c.drawText("Page ${idx + 1} of ${pages.size} (${w}x${h} pt)", 40f, 126f, bodyPaint)
            val accent = Paint().apply {
                color = when (idx % 3) {
                    0 -> Color.parseColor("#2563EB")
                    1 -> Color.parseColor("#7C3AED")
                    else -> Color.parseColor("#059669")
                }
            }
            c.drawRect(40f, 160f, (w - 40).coerceAtLeast(80).toFloat(), (h / 2).coerceAtLeast(240).toFloat(), accent)
            val whitePaint = Paint().apply {
                color = Color.WHITE
                textSize = 20f
                isAntiAlias = true
            }
            c.drawText("ONEVIEW PDF Runtime Verified — #${idx + 1}", 64f, 224f, whitePaint)
            doc.finishPage(page)
        }
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
    }

    private fun ensureGeneratedFile(name: String): File {
        val ctx = checkNotNull(context)
        val dir = File(ctx.cacheDir, "qa_generated_docs").apply { mkdirs() }
        val file = File(dir, name)
        if (file.exists() && (file.length() > 0L || name == "empty.pdf")) return file

        when (name) {
            "generated_sample.pdf", "no_extension_pdf", "wrong_mime_pdf.bin", "nonseekable_pipe.pdf" ->
                writePdf(file, listOf(595 to 842, 595 to 842), "ONEVIEW Runtime PDF Test")
            "pdf_10pages.pdf" ->
                writePdf(file, List(10) { 595 to 842 }, "ONEVIEW 10-Page PDF")
            "pdf_landscape.pdf" ->
                writePdf(file, listOf(842 to 595, 842 to 595), "ONEVIEW Landscape PDF")
            "pdf_mixed_sizes.pdf" ->
                writePdf(file, listOf(595 to 842, 842 to 595, 420 to 600), "ONEVIEW Mixed Sizes")
            "corrupt.pdf" ->
                file.writeText("%PDF-1.7\nNOT A VALID PDF BODY\n%%EOF", Charsets.US_ASCII)
            "truncated.pdf" -> {
                val valid = File(dir, "generated_sample.pdf")
                if (!valid.exists()) writePdf(valid, listOf(595 to 842), "Truncate source")
                val bytes = valid.readBytes()
                file.writeBytes(bytes.copyOf(minOf(128, bytes.size)))
            }
            "empty.pdf" ->
                file.writeBytes(ByteArray(0))
            "generated_image.png" -> {
                val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(Color.parseColor("#0B0F1A"))
                val p = Paint().apply {
                    color = Color.parseColor("#3B82F6")
                    isAntiAlias = true
                }
                c.drawCircle(320f, 240f, 150f, p)
                val tp = Paint().apply {
                    color = Color.WHITE
                    textSize = 36f
                    isAntiAlias = true
                    textAlign = Paint.Align.CENTER
                }
                c.drawText("ONEVIEW PNG", 320f, 252f, tp)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
            }
            "corrupt.png" -> {
                file.writeBytes(
                    byteArrayOf(
                        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52, 0xFF.toByte(), 0xFE.toByte()
                    )
                )
            }
            "valid.json" -> {
                file.writeText(
                    """{"app":"ONEVIEW","version":"0.3.0","offline":true,"permissions":0,"formats":["pdf","docx","xlsx","pptx","epub","csv","json"]}""",
                    Charsets.UTF_8
                )
            }
            else -> {
                val assetName = if (name.endsWith(".gz", ignoreCase = true)) "$name.bin" else name
                ctx.assets.open("fixtures/$assetName").use { input ->
                    FileOutputStream(file).use { output -> input.copyTo(output) }
                }
            }
        }
        return file
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String {
        val overrideMime = uri.getQueryParameter("mime")
        if (!overrideMime.isNullOrBlank()) return overrideMime
        val name = uri.lastPathSegment ?: return "application/octet-stream"
        return when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "epub" -> "application/epub+zip"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "json" -> "application/json"
            "html" -> "text/html"
            "svg" -> "image/svg+xml"
            "rtf" -> "application/rtf"
            "png" -> "image/png"
            "zip" -> "application/zip"
            "doc" -> "application/msword"
            else -> "application/octet-stream"
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val name = uri.lastPathSegment ?: "unknown"
        if (name == "inaccessible.pdf") {
            throw SecurityException("Simulated revoked URI permission")
        }
        val file = runCatching { ensureGeneratedFile(name) }.getOrNull()
        val displayName = uri.getQueryParameter("displayName") ?: name
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row: Array<Any?> = Array(cols.size) { index ->
            when (cols[index]) {
                OpenableColumns.DISPLAY_NAME -> displayName
                OpenableColumns.SIZE -> if (name == "nonseekable_pipe.pdf") null else file?.length() ?: 0L
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment ?: throw FileNotFoundException("Missing segment")
        if (name == "inaccessible.pdf") {
            throw SecurityException("Simulated revoked URI permission")
        }
        val file = try {
            ensureGeneratedFile(name)
        } catch (e: Exception) {
            throw FileNotFoundException("Cannot load fixture $name: ${e.message}")
        }
        if (name == "nonseekable_pipe.pdf") {
            // Return a TRUE non-seekable pipe fd (ESPIPE on lseek), simulating Downloads/WhatsApp/Drive streams!
            val pipe = ParcelFileDescriptor.createPipe()
            val readEnd = pipe[0]
            val writeEnd = pipe[1]
            Thread({
                try {
                    FileInputStream(file).use { input ->
                        ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { output ->
                            input.copyTo(output)
                        }
                    }
                } catch (_: Throwable) {
                    runCatching { writeEnd.close() }
                }
            }, "test-pdf-pipe").apply {
                isDaemon = true
                start()
            }
            return readEnd
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
