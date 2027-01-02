package com.oneview.app.engines.pdf

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.oneview.app.engines.extra.DjvuFile
import java.io.File

/** A document made of fixed pages that are drawn one at a time. Calls never overlap. */
interface PageSource {
    val pageCount: Int
    fun size(index: Int): Pair<Int, Int>
    /** Draws the whole page over a white [bitmap] of the same shape. */
    fun draw(index: Int, bitmap: Bitmap)
    fun close()
}

class PdfPages(private val renderer: PdfRenderer, private val pfd: ParcelFileDescriptor, private val tempFile: File?) : PageSource {
    override val pageCount = renderer.pageCount
    override fun size(index: Int) = renderer.openPage(index).use { it.width to it.height }
    override fun draw(index: Int, bitmap: Bitmap) = renderer.openPage(index).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        runCatching { tempFile?.delete() }
    }

    companion object {
        /** Opens PDF data that was found inside another file. */
        fun of(data: ByteArray, cacheDir: File): PdfPages {
            val file = File.createTempFile("pages", ".pdf", File(cacheDir, "viewer_tmp").apply { mkdirs() })
            var pfd: ParcelFileDescriptor? = null
            try {
                file.writeBytes(data)
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                return PdfPages(PdfRenderer(pfd), pfd, file)
            } catch (e: Throwable) {
                pfd?.close()
                file.delete()
                throw e
            }
        }
    }
}

class DjvuPages(private val file: DjvuFile) : PageSource {
    override val pageCount = file.pageCount
    override fun size(index: Int) = file.size(index)
    override fun draw(index: Int, bitmap: Bitmap) = bitmap.setPixels(file.render(index, bitmap.width, bitmap.height), 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    override fun close() = Unit
}
