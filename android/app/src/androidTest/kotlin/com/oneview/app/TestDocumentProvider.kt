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
import java.io.FileNotFoundException
import java.io.FileOutputStream

/**
 * Serves real binary/text fixtures from androidTest assets plus dynamically generated
 * valid PDF, PNG, JSON, corrupt image, wrong-MIME, extension-less, and inaccessible URIs
 * over real Android content:// URIs without requiring any storage permissions.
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

    private fun ensureGeneratedFile(name: String): File {
        val ctx = checkNotNull(context)
        val dir = File(ctx.cacheDir, "qa_generated_docs").apply { mkdirs() }
        val file = File(dir, name)
        if (file.exists() && file.length() > 0L) return file

        when (name) {
            "generated_sample.pdf", "no_extension_pdf", "wrong_mime_pdf.bin" -> {
                val doc = PdfDocument()
                repeat(2) { pageIdx ->
                    val info = PdfDocument.PageInfo.Builder(595, 842, pageIdx + 1).create()
                    val page = doc.startPage(info)
                    val c = page.canvas
                    c.drawColor(Color.WHITE)
                    val titlePaint = Paint().apply {
                        color = Color.parseColor("#0B0F1A")
                        textSize = 28f
                        isAntiAlias = true
                        isFakeBoldText = true
                    }
                    val bodyPaint = Paint().apply {
                        color = Color.parseColor("#334155")
                        textSize = 18f
                        isAntiAlias = true
                    }
                    c.drawText("ONEVIEW Runtime PDF Test", 48f, 96f, titlePaint)
                    c.drawText("Page ${pageIdx + 1} of 2", 48f, 140f, bodyPaint)
                    c.drawText("Rendered on Android PdfRenderer (offline).", 48f, 185f, bodyPaint)
                    val boxPaint = Paint().apply {
                        color = if (pageIdx == 0) Color.parseColor("#2563EB") else Color.parseColor("#7C3AED")
                    }
                    c.drawRect(48f, 230f, 547f, 360f, boxPaint)
                    val whiteText = Paint().apply {
                        color = Color.WHITE
                        textSize = 20f
                        isAntiAlias = true
                    }
                    c.drawText("Hardware Canvas Verified — Page ${pageIdx + 1}", 72f, 302f, whiteText)
                    doc.finishPage(page)
                }
                FileOutputStream(file).use { doc.writeTo(it) }
                doc.close()
            }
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
                // Valid PNG magic header followed by truncated garbage to trigger Coil onError (QA-011)
                file.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52, 0xFF.toByte(), 0xFE.toByte()))
            }
            "valid.json" -> {
                file.writeText(
                    """{"app":"ONEVIEW","version":"0.3.0","offline":true,"permissions":0,"formats":["pdf","docx","xlsx","pptx","epub","csv","json"]}""",
                    Charsets.UTF_8
                )
            }
            else -> {
                val assetPath = "fixtures/$name"
                ctx.assets.open(assetPath).use { input ->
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
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> displayName
                OpenableColumns.SIZE -> file?.length() ?: 0L
                else -> null
            }
        }.toTypedArray()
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
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
