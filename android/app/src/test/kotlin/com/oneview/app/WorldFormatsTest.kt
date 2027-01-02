package com.oneview.app

import com.oneview.app.core.detection.FormatRegistry
import com.oneview.app.core.detection.SignatureSniffer
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.detection.ProtectedFiles
import com.oneview.app.engines.extra.DatabaseFiles
import com.oneview.app.engines.extra.ExtraContent
import com.oneview.app.engines.extra.ProtectedFileException
import com.oneview.app.engines.extra.ExtraFormats
import com.oneview.app.engines.extra.MeshRenderer
import com.oneview.app.engines.extra.PackageArchives
import com.oneview.app.engines.extra.RasterDecoders
import com.oneview.app.engines.archive.ExtendedArchives
import com.oneview.app.engines.office.ParsedOfficeDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/** Opens the samples of the wider format catalogue (androidTest/assets/fixtures/w_*) without a device. */
class WorldFormatsTest {

    private val folder = File("src/androidTest/assets/fixtures")
    private fun bytes(name: String) = File(folder, name).readBytes()

    /** Runs every case and reports all failures together. */
    private fun <T> all(cases: Iterable<T>, check: (T) -> Unit) {
        val problems = cases.mapNotNull { c -> runCatching { check(c) }.exceptionOrNull()?.let { "$c: $it" } }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", "\n"))
    }

    private fun parse(name: String) = ExtraFormats.parse(bytes(name), name.substringAfterLast('.'), name)

    private fun text(content: ExtraContent): String = when (content) {
        is ExtraContent.Drawing -> content.svg
        is ExtraContent.Document -> when (val d = content.document) {
            is ParsedOfficeDocument.RichHtml -> d.bodyHtml
            is ParsedOfficeDocument.Workbook -> d.sheets.joinToString("\n") { s -> s.sheetName + "\n" + s.rows.joinToString("\n") { it.joinToString("|") } }
            is ParsedOfficeDocument.Deck -> d.slides.joinToString("\n") { it.bodyHtml }
        }
        else -> ""
    }

    @Test
    fun `every sample is routed to a real viewer`() = all(folder.list()!!.filter { it.startsWith("w_") && it != "w_expected.rgb" }) { name ->
        val head = bytes(name).let { it.copyOf(minOf(512, it.size)) }
        val format = SignatureSniffer.resolveFormat(name.substringAfterLast('.'), null, SignatureSniffer.sniff(head))
        assertTrue("no viewer", format != null && format.engineId != EngineId.UNSUPPORTED)
    }

    @Test
    fun `extensions belong to one format only`() {
        val repeated = FormatRegistry.formats.flatMap { f -> f.extensions.map { it to f.id } }.groupBy({ it.first }, { it.second }).filter { it.value.size > 1 }
        assertEquals(emptyMap<String, List<String>>(), repeated)
    }

    @Test
    fun `documents and tables show their content`() = all(listOf(
        "w_data.dbf" to "ONEVIEWTEST|42", "w_data.npy" to "4|5|6|7", "w_data.npz" to "1|0", "w_data.pcap" to "10.0.0.1:5353", "w_data.gnumeric" to "ONEVIEWTEST",
        "w_data.slk" to "ONEVIEWTEST|42.5", "w_data.dif" to "ONEVIEWTEST|42.5", "w_excel.xml" to "ONEVIEWTEST|42.5", "w_data.torrent" to "dir/a.txt", "w_data.plist" to "ONEVIEWTEST",
        "w_card.vcf" to "+1 555 0100", "w_calendar.ics" to "2027-01-05 09:30 UTC", "w_mail.mbox" to "Hello two", "w_note.ipynb" to "data:image/png", "w_flow.vsdx" to "ONEVIEWTEST",
        "w_flat.fodt" to "Flat text", "w_abi.abw" to "<b>bold</b>", "w_link.url" to "https://example.org/ONEVIEWTEST", "w_page.mht" to "ONEVIEWTEST", "w_print.xps" to "ONEVIEWTEST",
        "w_word.xml" to "ONEVIEWTEST", "w_cert.cer" to "ONEVIEWTEST", "w_cert.pem" to "ONEVIEWTEST", "w_font.woff2" to "font/woff2", "w_font.woff" to "quick brown fox", "w_font.otf" to "\uD804\uDD07", "w_design.xmind" to "Leaf",
        "w_map.gpx" to "ONEVIEWTEST", "w_map.kml" to "Area", "w_map.kmz" to "Area", "w_map.geojson" to "<circle", "w_map.shp" to "Z\"", "w_plan.dxf" to "ONEVIEWTEST", "w_print.gcode" to "<path",
        "w_plot.plt" to "<path", "w_icon.svgz" to "<rect",
        "w_data.pcapng" to "10.0.0.1:5353", "w_flat.fods" to "ONEVIEWTEST|42.5", "w_flat.fodp" to "ONEVIEWTEST slide", "w_mail.emlx" to "ONEVIEWTEST body", "w_print.oxps" to "ONEVIEWTEST", "w_map.tcx" to "km",
        "w_slides.key" to "Slide 2", "w_table.numbers" to "101|2009-10-01|Rent", "w_report.pages" to "Sample pages document", "w_draw.sketch" to "ONEVIEWTEST", "w_flow2.vsdx" to "Nothing fancy.",
        "w_plan2004.dwg" to "The quick brown fox", "w_plan2007.dwg" to "The quick brown fox", "w_plan2010.dwg" to "The quick brown fox", "w_plan2018.dwg" to "<path"
    )) { (name, expected) -> text(parse(name)).let { assertTrue("missing $expected in ${it.take(300)}", it.contains(expected)) } }

    @Test
    fun `design files show their saved picture`() = all(listOf("w_design.kra", "w_design.ora", "w_design.pages", "w_design.sketch", "w_picture.icns", "w_pointer.ani")) { name ->
        assertTrue((parse(name) as ExtraContent.Picture).bytes.size > 1_000)
    }

    @Test
    fun `3D models have their surfaces and can be drawn`() = all(listOf(
        "w_model.stl" to 12, "w_text.stl" to 12, "w_model.obj" to 12, "w_model.ply" to 12, "w_text.ply" to 12, "w_model.glb" to 12, "w_model.fbx" to 12, "w_model.3mf" to 4, "w_model.off" to 4, "w_model.gltf" to 1, "w_model.wrl" to 3, "w_model.amf" to 6, "w_model.dae" to 6, "w_model.blend" to 74
    )) { (name, triangles) ->
        val mesh = (parse(name) as ExtraContent.Model).mesh
        assertEquals(triangles, mesh.triangleCount)
        val drawn = MeshRenderer(mesh).render(200, 200, -0.6f, 0.45f, 1f, 0).count { it != 0 }
        assertTrue("only $drawn pixels", drawn in 1_500..36_000)
    }

    @Test
    fun `pictures decode to the original pixels`() {
        val expected = bytes("w_expected.rgb")
        // Formats with 8 bits per colour must match exactly; the others keep grey or wide-range values.
        all(listOf("tga", "pcx", "ppm", "pam", "qoi", "sgi", "ras", "psd", "psb")) { ext ->
            val p = RasterDecoders.decode(bytes("w_picture.$ext"), ext)!!
            assertEquals(160 to 120, p.width to p.height)
            val off = p.argb.indices.sumOf { i -> (0..2).sumOf { c -> abs((p.argb[i] shr (16 - 8 * c) and 255) - (expected[i * 3 + c].toInt() and 255)).toLong() } } / (p.argb.size * 3.0)
            assertTrue("average difference $off", off < 1.5)
        }
        all(listOf("pgm", "pbm", "pfm", "xbm", "exr", "hdr", "fits", "dds", "xpm")) { ext ->
            val p = RasterDecoders.decode(bytes("w_picture.$ext"), ext)!!
            assertTrue("one flat colour", p.argb.toSet().size >= 2)
            assertTrue("transparent", p.argb.any { it ushr 24 == 255 })
        }
        val scan = RasterDecoders.decode(bytes("w_scan.dcm"), "dcm")!!
        assertEquals(64, scan.width)
        assertTrue((scan.argb[0] and 255) < 10 && (scan.argb.last() and 255) > 245)
    }

    /** How dark each quarter of a page is: top left, top right, bottom left, bottom right. */
    private fun quarters(p: IntArray, w: Int, h: Int) = (0..3).map { q -> (0 until h / 2).sumOf { y -> (0 until w / 2).count { x -> p[(y + q / 2 * (h / 2)) * w + x + q % 2 * (w / 2)] and 255 < 128 } } }

    @Test
    fun `DjVu pages are drawn the right way up`() {
        // These samples are not in the repository, because their licence is unknown (see fixtures_sources.txt).
        org.junit.Assume.assumeTrue(File(folder, "w_page.djvu").exists() && File(folder, "w_book.djvu").exists())
        val picture = (parse("w_page.djvu") as ExtraContent.Pages).file
        assertEquals(1, picture.pageCount)
        // A boy with both arms raised: dark in the middle, white in the corners.
        val p = picture.render(0, 192, 256)
        for (corner in listOf(0, 191, 255 * 192, 255 * 192 + 191)) assertTrue("corner is dark", p[corner] and 255 > 200)
        assertTrue("middle is light", p[100 * 192 + 96] and 255 < 100)
        val book = (parse("w_book.djvu") as ExtraContent.Pages).file
        assertEquals(6, book.pageCount)
        val (w, h) = book.size(0)
        val page = book.render(0, 600, 600 * h / w)
        assertTrue("${quarters(page, 600, 600 * h / w)}", quarters(page, 600, 600 * h / w).let { q -> q[0] > 1_000 && q[2] > 1_000 })
    }

    @Test
    fun `older Pages files open as their saved PDF`() = assertEquals("%PDF", String((parse("w_old.pages") as ExtraContent.Pdf).bytes, 0, 4))

    @Test
    fun `JPEG 2000 pictures are wrapped in a correct PDF`() {
        val pdf = com.oneview.app.engines.image.PlatformPictures.pdf(byteArrayOf(1, 2, 3), 30_000, 10)
        val text = String(pdf, Charsets.ISO_8859_1)
        val table = text.substringAfter("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref", table))
        Regex("(\\d{10}) 00000 n").findAll(text).forEachIndexed { i, m -> assertTrue(text.startsWith("${i + 1} 0 obj", m.groupValues[1].toInt())) }
        assertTrue(text.contains("MediaBox[0 0 14000 5]"))
    }

    @Test
    fun `Access databases show their tables and say when they are locked`() {
        val book = DatabaseFiles.access(File(folder, "w_data.mdb")) as ParsedOfficeDocument.Workbook
        assertEquals(listOf("Batch", "Menus", "Titles", "Tracks"), book.sheets.map { it.sheetName })
        assertEquals("TitleID", book.sheets[2].rows[0][0])
        val fruit = DatabaseFiles.access(File(folder, "w_fruit.mdb")) as ParsedOfficeDocument.Workbook
        assertEquals(listOf(listOf("Name", "Qty"), listOf("ONEVIEWTEST", "42")), fruit.sheets.single().rows)
        // With a default value, a rule and a calculated column.
        val orders = DatabaseFiles.access(File(folder, "w_orders.accdb")) as ParsedOfficeDocument.Workbook
        assertEquals(listOf(listOf("Id", "Item", "Qty", "Twice"), listOf("1", "ONEVIEWTEST", "42", "84")), orders.sheets.single().rows)
        assertTrue(runCatching { DatabaseFiles.access(File(folder, "locked_data.accdb")) }.exceptionOrNull() is ProtectedFileException)
    }

    @Test
    fun `mail saved by Apple Mail ends where the message ends`() = assertTrue(!text(parse("w_mail.emlx")).contains("plist"))

    @Test
    fun `locked files are explained and ordinary files are not called locked`() {
        for ((name, app) in listOf("locked_book.acsm" to "Adobe", "locked_film.m4v" to "app you bought")) assertTrue(name, ProtectedFiles.reason(bytes(name), name.substringAfterLast('.')).orEmpty().contains(app))
        all(folder.list()!!.filter { it.startsWith("w_") }) { name -> assertEquals(null, ProtectedFiles.reason(bytes(name).let { it.copyOf(minOf(it.size, 512 * 1024)) }, name.substringAfterLast('.'))) }
    }

    @Test
    fun `the licence notices that VLC asks for are included`() {
        val notices = File("src/main/assets/third_party_notices.txt").readText()
        for (words in listOf("libVLC 3.6.5", "https://code.videolan.org/videolan/libvlcjni", "GNU LESSER GENERAL PUBLIC LICENSE", "Apache License", "Natural Earth", "Lev Matyushkin", "Albert Domenech")) assertTrue(words, notices.contains(words, ignoreCase = true))
        assertTrue("the notices name another version of VLC", File("../gradle/libs.versions.toml").readText().contains("libvlc = \"3.6.5\""))
    }

    @Test
    fun `packages list and extract their files`() = all(listOf("cpio", "xar", "iso", "a", "cab", "arj", "rpm")) { ext ->
        val original = File(folder, "w_expected.rgb").length() // 160 x 120 x 3
        assertEquals(57_600L, original)
        Files.newByteChannel(File(folder, "w_archive.$ext").toPath()).use { channel ->
            val entry = PackageArchives.list(channel).entries.first { it.name.endsWith("base.png", true) }
            val data = PackageArchives.read(channel, entry.name, 1_000_000)!!
            assertEquals(entry.uncompressedSize, data.size.toLong())
            assertEquals(0x50, data[1].toInt())
        }
    }

    @Test
    fun `debian packages show the files inside`() = Files.newByteChannel(File(folder, "w_package.deb").toPath()).use { channel ->
        assertTrue(PackageArchives.list(channel).entries.map { it.name }.containsAll(listOf("data/usr/x.txt", "control/control")))
        assertEquals("hi", String(PackageArchives.read(channel, "data/usr/x.txt", 100)!!))
    }

    @Test
    fun `compressed tar variants open`() = all(listOf("Z", "lzma")) { ext ->
        assertEquals("base.png", ExtendedArchives.listCompressed(bytes("w_archive.tar.$ext").inputStream(), "x.tar.$ext").first.entries.single().name)
    }

    @Test
    fun `damaged files never hang or escape as errors`() = all(folder.list()!!.filter { it.startsWith("w_") && it != "w_model2.blend" && File(folder, it).length() < 150_000 }) { name ->
        val good = bytes(name)
        val random = java.util.Random(7)
        repeat(6) { round ->
            val bad = if (round < 2) good.copyOf(good.size * (round + 1) / 3) else good.copyOf().also { b -> repeat(20) { b[random.nextInt(minOf(b.size, 600))] = random.nextInt(256).toByte() } }
            val ext = name.substringAfterLast('.')
            val started = System.nanoTime()
            try { ExtraFormats.parse(bad, ext, name) } catch (_: Exception) { }
            try { RasterDecoders.decode(bad, ext) } catch (_: Exception) { }
            assertTrue("too slow", System.nanoTime() - started < 5_000_000_000L)
        }
    }
}
