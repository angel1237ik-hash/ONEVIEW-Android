package com.oneview.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.extra.MeshDocumentSession
import com.oneview.app.engines.image.ImageDocumentSession
import com.oneview.app.engines.media.MediaDocumentSession
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.pdf.PdfDocumentSession
import com.oneview.app.engines.web.RichWebDocumentSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream
import kotlin.reflect.KClass

/** Opens one real file of every type in the wider format catalogue and looks at what appears. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class WorldFilesTest {

    @get:Rule(order = 0)
    val errors = ErrorCollector()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val samples = instrumentation.context.assets.list("fixtures")!!.filter { it.startsWith("w_") && it != "w_expected.rgb" }

    private val videos = setOf("wmv", "flv", "avi", "vob", "rm", "mov", "mpg", "ogv", "ts")
    private val sounds = setOf("wma", "aiff", "au", "caf", "ac3", "mp2", "wv", "tta", "spx", "voc", "m4a")
    private val drawings = setOf("gpx", "kml", "kmz", "geojson", "shp", "dxf", "gcode", "plt", "svgz", "tcx", "dwg")

    private fun expected(name: String): KClass<out DocumentSession> = when (name.substringAfterLast('.')) {
        in videos, in sounds -> MediaDocumentSession::class
        in drawings -> RichWebDocumentSession::class
        "djvu" -> PdfDocumentSession::class
        else -> when {
            name == "w_old.pages" -> PdfDocumentSession::class
            name.startsWith("w_picture") || name.startsWith("w_scan") || name.startsWith("w_pointer") -> ImageDocumentSession::class
            name.startsWith("w_design") && !name.endsWith("xmind") -> ImageDocumentSession::class
            name.startsWith("w_model") || name.startsWith("w_text") -> MeshDocumentSession::class
            name.startsWith("w_archive") || name.startsWith("w_package") -> ArchiveDocumentSession::class
            else -> OfficeDocumentSession::class
        }
    }

    private fun part(name: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) { errors.addError(AssertionError("$name: ${t.message?.lineSequence()?.firstOrNull() ?: t.toString()}", t)) }
    }

    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** Opens each file through the app's own screen and collects the pictures on one sheet. */
    private fun gallery(title: String, files: List<String>, ready: SemanticsMatcher = hasContentDescription("Hide controls"), check: (String) -> Unit = {}) {
        val w = 216; val h = 480
        val columns = 9
        val sheet = Bitmap.createBitmap(w * columns, ((files.size + columns - 1) / columns).coerceAtLeast(1) * (h + 24), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(Color.DKGRAY) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE; textSize = 18f }
        files.forEachIndexed { i, name ->
            part(name) {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setClass(context, MainActivity::class.java)
                    setDataAndType(TestDocumentProvider.uriFor(name, null), "application/octet-stream")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ActivityScenario.launch<MainActivity>(intent).use {
                    try {
                        compose.waitUntil(12_000) { exists(ready) }
                        if (expected(name) == PdfDocumentSession::class) compose.waitUntil(12_000) { exists(hasContentDescription("Page 1")) }
                        check(name)
                    } finally {
                        // Web pages draw a moment later than the rest of the screen.
                        SystemClock.sleep(if (expected(name) == RichWebDocumentSession::class || name.endsWith("vsdx") || name.endsWith("sketch") || name.endsWith("woff2")) 1_800 else 600)
                        val x = i % columns * w
                        val y = i / columns * (h + 24)
                        instrumentation.uiAutomation.takeScreenshot()?.let { canvas.drawBitmap(it, null, Rect(x, y + 24, x + w - 4, y + 24 + h), paint) }
                        canvas.drawText(name.removePrefix("w_").take(22), x + 4f, y + 18f, paint)
                    }
                }
            }
        }
        keep(title, sheet)
    }

    private fun save(title: String) { SystemClock.sleep(600); instrumentation.uiAutomation.takeScreenshot()?.let { keep(title, it) } }

    private fun keep(title: String, picture: Bitmap) {
        val file = File(context.getExternalFilesDir(null), "$title.png")
        FileOutputStream(file).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        for (command in listOf("mkdir -p /data/local/tmp/oneview_qa", "cp ${file.absolutePath} /data/local/tmp/oneview_qa/$title.png"))
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun texts() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }

    /** The position must move, which only happens when sound or pictures are really decoded. */
    private fun plays(name: String) {
        assertTrue("does not play; on screen: ${texts().take(8)}", runCatching { compose.waitUntil(12_000) { exists(hasText("0:02")) || exists(hasText("0:01")) } }.isSuccess)
        Log.i("ONEVIEW_QA", "PLAYS $name ${texts().filter { it.contains(':') }}")
    }

    @Test
    fun a_everySampleGetsItsViewer() {
        val router = (context.applicationContext as OneViewApplication).documentRouter
        for (name in samples + "system_Roboto-Regular.ttf") part(name) {
            val uri: Uri = TestDocumentProvider.uriFor(name, null)
            val started = SystemClock.uptimeMillis()
            when (val result = runBlocking { router.routeAndOpen(uri) }) {
                is LoadResult.Success -> {
                    val session = result.data.session
                    Log.i("ONEVIEW_QA", "OPENED $name as ${session.javaClass.simpleName} in ${SystemClock.uptimeMillis() - started} ms")
                    session.close()
                    assertTrue("shown as ${session.javaClass.simpleName}", expected(name).isInstance(session))
                }
                is LoadResult.Failure -> throw AssertionError("error ${result.error}")
                else -> throw AssertionError("$result")
            }
        }
    }

    @Test
    fun b_documentsAndData() = gallery("w1_documents", samples.filter { expected(it) == OfficeDocumentSession::class } + "system_Roboto-Regular.ttf") { name ->
        // Default values and rules in an Access file must not keep its rows from showing.
        if (name.startsWith("w_orders") || name.startsWith("w_fruit")) compose.waitUntil(8_000) { exists(hasText("ONEVIEWTEST", substring = true)) }
        // This font makes a page of more than 2 MB, which Android used to leave empty.
        if (name.startsWith("system_")) assertTrue("the page is empty", runCatching { compose.waitUntil(8_000) { brightPixels() > 2_000 } }.isSuccess)
    }

    private fun brightPixels(): Int {
        val shot = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        return (shot.height * 4 / 10 until shot.height * 8 / 10 step 2).sumOf { y -> (0 until shot.width step 2).count { x -> shot.getPixel(x, y) and 255 > 180 } }
    }

    @Test
    fun c_picturesAndDrawings() = gallery("w2_pictures", samples.filter { expected(it) in setOf(ImageDocumentSession::class, RichWebDocumentSession::class, PdfDocumentSession::class) })

    @Test
    fun d_modelsTurn() = gallery("w3_models", samples.filter { expected(it) == MeshDocumentSession::class }) { name ->
        compose.waitUntil(8_000) { exists(hasContentDescription("3D model")) }
        if (name.endsWith(".glb")) {
            val before = instrumentation.uiAutomation.takeScreenshot()
            compose.onAllNodes(hasContentDescription("3D model")).onFirst().performTouchInput { swipe(percentOffset(0.8f, 0.5f), percentOffset(0.6f, 0.4f), 400) }
            repeat(3) { SystemClock.sleep(300); compose.waitForIdle() }
            assertTrue("the model did not turn", !before.sameAs(instrumentation.uiAutomation.takeScreenshot()))
        }
    }

    @Test
    fun e_archivesShowTheirFiles() = gallery("w4_archives", samples.filter { expected(it) == ArchiveDocumentSession::class }) { name ->
        val inside = if (name.startsWith("w_package")) "data" else if (name.endsWith(".lz4")) "w_archive" else "base.png"
        compose.waitUntil(8_000) { exists(hasText(inside, substring = true, ignoreCase = true)) }
        if (inside == "base.png") {
            compose.onAllNodes(hasText(inside, substring = true, ignoreCase = true)).onFirst().performClick()
            compose.waitUntil(8_000) { exists(hasContentDescription("base.png", substring = true, ignoreCase = true)) }
        }
    }

    @Test
    fun h_lockedFilesSayWhy() = gallery("w7_locked", listOf("locked_book.acsm", "locked_film.m4v", "locked_data.accdb"), hasText("protected", substring = true, ignoreCase = true)) { name ->
        assertTrue("no advice; on screen: ${texts()}", texts().any { it.contains("app", ignoreCase = true) || it.contains("Access") })
    }

    @Test
    fun i_licencesAreShown() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(12_000) { exists(hasContentDescription("Settings")) || exists(hasText("Settings")) }
            compose.onAllNodes(if (exists(hasContentDescription("Settings"))) hasContentDescription("Settings") else hasText("Settings")).onFirst().performClick()
            compose.waitUntil(8_000) { exists(hasScrollToNodeAction()) }
            compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Open-source licences"))
            compose.onAllNodes(hasText("Open-source licences")).onFirst().performClick()
            compose.waitUntil(8_000) { exists(hasText("libVLC is free software", substring = true)) }
            assertTrue(exists(hasText("VLC source code")))
            save("w8_licences")
        }
    }

    @Test
    fun f_soundsPlay() = gallery("w5_sounds", samples.filter { it.substringAfterLast('.') in sounds }, check = ::plays)

    @Test
    fun g_videosPlay() = gallery("w6_videos", samples.filter { it.substringAfterLast('.') in videos }, check = ::plays)
}
