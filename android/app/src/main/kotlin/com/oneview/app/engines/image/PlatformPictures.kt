package com.oneview.app.engines.image

import android.graphics.Bitmap
import android.graphics.Color
import com.awxkee.jxlcoder.JxlCoder
import com.oneview.app.engines.extra.ascii
import com.oneview.app.engines.extra.be16
import com.oneview.app.engines.extra.be32
import com.oneview.app.engines.pdf.PdfPages
import java.io.ByteArrayOutputStream
import java.io.File

/** Pictures that need native code but that Android's own picture reader does not know. */
internal object PlatformPictures {

    fun decode(b: ByteArray, cacheDir: File): Bitmap? = when {
        b.be16(0) == 0xFF0A || b.ascii(4, 4) == "JXL " -> JxlCoder.decode(b)
        b.ascii(4, 4) == "jP  " || b.be32(0) == 0xFF4FFF51.toInt() -> jpeg2000(b, cacheDir)
        else -> null
    }

    /** PDF files may contain JPEG 2000 pictures, so Android's PDF reader can draw them. */
    private fun jpeg2000(b: ByteArray, cacheDir: File): Bitmap {
        val at = if (b.be32(0) == 0xFF4FFF51.toInt()) 0 else (0..minOf(b.size - 4, 1 shl 20)).firstOrNull { b.be32(it) == 0xFF4FFF51.toInt() } ?: -1
        require(at >= 0) { "Damaged JPEG 2000 picture" }
        val w = b.be32(at + 8) - b.be32(at + 16); val h = b.be32(at + 12) - b.be32(at + 20)
        require(w in 1..30_000 && h in 1..30_000) { "Damaged JPEG 2000 picture" }
        val shrink = maxOf(1, (maxOf(w, h) + 4095) / 4096)
        val pages = PdfPages.of(pdf(b, w, h), cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(maxOf(1, w / shrink), maxOf(1, h / shrink), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            pages.draw(0, bitmap)
            return bitmap
        } finally { pages.close() }
    }

    /** A one-page PDF that is exactly as large as its picture. */
    internal fun pdf(picture: ByteArray, w: Int, h: Int): ByteArray {
        // PDF pages are limited to 14,400 units.
        val scale = minOf(1.0, 14_000.0 / maxOf(w, h)); val pw = Math.ceil(w * scale).toInt(); val ph = Math.ceil(h * scale).toInt()
        val out = ByteArrayOutputStream(); val places = ArrayList<Int>()
        fun put(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun item(head: String, data: ByteArray? = null) { places.add(out.size()); put("${places.size} 0 obj\n$head"); if (data != null) { put("\nstream\n"); out.write(data); put("\nendstream") }; put("\nendobj\n") }
        put("%PDF-1.5\n")
        item("<</Type/Catalog/Pages 2 0 R>>")
        item("<</Type/Pages/Kids[3 0 R]/Count 1>>")
        item("<</Type/Page/Parent 2 0 R/MediaBox[0 0 $pw $ph]/Resources<</XObject<</P 5 0 R>>>>/Contents 4 0 R>>")
        val draw = "q $pw 0 0 $ph 0 0 cm /P Do Q".toByteArray()
        item("<</Length ${draw.size}>>", draw)
        item("<</Type/XObject/Subtype/Image/Width $w/Height $h/Filter/JPXDecode/Length ${picture.size}>>", picture)
        val table = out.size()
        put("xref\n0 ${places.size + 1}\n0000000000 65535 f \n" + places.joinToString("") { it.toString().padStart(10, '0') + " 00000 n \n" } + "trailer<</Size ${places.size + 1}/Root 1 0 R>>\nstartxref\n$table\n%%EOF")
        return out.toByteArray()
    }
}
