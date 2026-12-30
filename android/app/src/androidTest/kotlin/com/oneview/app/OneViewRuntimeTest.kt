package com.oneview.app

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream

/**
 * End-to-end Android runtime test suite executed on a headless Android emulator in CI.
 * Includes explicit P0 PDF rendering verification: non-seekable pipe PDFs (ESPIPE),
 * 10-page / landscape / mixed-size / corrupt / truncated / empty PDFs, real pixel-content
 * assertions confirming rendered PDF pages are NOT blank, rotation, lifecycle, repeated
 * open/close stability, all document viewers, error states, external intents, and screenshots.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class OneViewRuntimeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val targetContext get() = instrumentation.targetContext
    private val uiDevice get() = UiDevice.getInstance(instrumentation)

    private lateinit var screenshotDir: File

    @Before
    fun setUp() {
        screenshotDir = File(targetContext.getExternalFilesDir(null), "qa_screenshots").apply {
            mkdirs()
        }
    }

    private fun captureScreenshot(name: String): Bitmap? {
        SystemClock.sleep(500)
        val outFile = File(screenshotDir, "$name.png")
        val bmp = instrumentation.uiAutomation.takeScreenshot()
        if (bmp != null) {
            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
            mirrorScreenshotToTmp(outFile, name)
            Log.i("ONEVIEW_QA", "Captured screenshot: ${outFile.absolutePath} (${outFile.length()} bytes)")
            return bmp
        }
        val ok = uiDevice.takeScreenshot(outFile)
        if (ok) mirrorScreenshotToTmp(outFile, name)
        Log.i("ONEVIEW_QA", "UiDevice screenshot $name: ok=$ok (${outFile.length()} bytes)")
        return null
    }

    private fun mirrorScreenshotToTmp(outFile: File, name: String) {
        runCatching {
            val mk = instrumentation.uiAutomation.executeShellCommand("mkdir -p /data/local/tmp/oneview_qa")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(mk).use { it.readBytes() }
            val cp = instrumentation.uiAutomation.executeShellCommand("cp ${outFile.absolutePath} /data/local/tmp/oneview_qa/$name.png")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(cp).use { it.readBytes() }
        }
    }

    /**
     * Verifies the center region of a captured PDF screenshot contains meaningful visual
     * variation (multiple distinct colors, not a solid blank/black/transparent screen).
     */
    private fun assertHasVisibleContent(bmp: Bitmap?, label: String) {
        if (bmp == null) return
        val w = bmp.width
        val h = bmp.height
        val colors = HashSet<Int>()
        val startX = w / 6
        val endX = (w * 5) / 6
        val startY = h / 4
        val endY = (h * 3) / 4
        val stepX = ((endX - startX) / 40).coerceAtLeast(1)
        val stepY = ((endY - startY) / 40).coerceAtLeast(1)
        var y = startY
        while (y < endY) {
            var x = startX
            while (x < endX) {
                colors.add(bmp.getPixel(x, y))
                x += stepX
            }
            y += stepY
        }
        Log.i("ONEVIEW_QA", "Pixel variety for $label: ${colors.size} distinct sampled colors")
        assertTrue("Screenshot for $label appears blank (only ${colors.size} colors)", colors.size >= 4)
    }

    private fun launchMain(): ActivityScenario<MainActivity> {
        val intent = Intent(targetContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return ActivityScenario.launch(intent)
    }

    private fun launchWithActionView(
        name: String,
        mime: String,
        displayName: String? = null
    ): ActivityScenario<MainActivity> {
        val query = buildList {
            add("mime=${Uri.encode(mime)}")
            if (displayName != null) add("displayName=${Uri.encode(displayName)}")
        }.joinToString("&")
        val uri = TestDocumentProvider.uriFor(name, query)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClass(targetContext, MainActivity::class.java)
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return ActivityScenario.launch(intent)
    }

    private fun waitForTextContains(substring: String, timeoutMs: Long = 12_000L): Boolean {
        return try {
            composeRule.waitUntil(timeoutMillis = timeoutMs) {
                composeRule.onAllNodesWithText(substring, substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun waitForContentDescription(desc: String, timeoutMs: Long = 12_000L): Boolean {
        return try {
            composeRule.waitUntil(timeoutMillis = timeoutMs) {
                composeRule.onAllNodes(hasContentDescription(desc))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun waitForAnyRenderedPdfPage(timeoutMs: Long = 12_000L): Boolean {
        return try {
            composeRule.waitUntil(timeoutMillis = timeoutMs) {
                composeRule.onAllNodes(hasContentDescription("Page 1") or hasContentDescription("Page 2"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun assertNoCrashTextVisible(contextLabel: String) {
        val unexpectedCrash = composeRule.onAllNodesWithText("Unfortunately", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().isNotEmpty()
        assertFalse("Unexpected crash dialog visible during $contextLabel", unexpectedCrash)
    }

    @Test
    fun t01_firstLaunchNavigationThemingAndSettings() {
        launchMain().use {
            assertTrue("Home screen did not render", waitForTextContains("Documents."))
            composeRule.onAllNodesWithText("Open a file").onFirst().assertIsDisplayed()
            captureScreenshot("01_home_dark")?.recycle()

            composeRule.onNodeWithText("Files").performClick()
            assertTrue("Files header missing", waitForTextContains("Files"))
            assertTrue("PDF filter chip missing", waitForTextContains("PDF"))
            runCatching {
                composeRule.onAllNodes(hasScrollToNodeAction()).onFirst()
                    .performScrollToNode(hasText("Web"))
            }
            assertTrue("Web filter chip missing (QA-010)", waitForTextContains("Web"))
            captureScreenshot("02_files_empty_list")?.recycle()

            composeRule.onNodeWithText("Saved").performClick()
            assertTrue("Saved empty state missing", waitForTextContains("No saved documents"))
            captureScreenshot("03_saved_empty")?.recycle()

            composeRule.onNodeWithText("Settings").performClick()
            assertTrue("Settings header missing", waitForTextContains("Appearance"))
            runCatching {
                composeRule.onAllNodes(hasScrollToIndexAction()).onFirst()
                    .performScrollToIndex(3)
            }
            assertTrue("Version 0.3.0 missing", waitForTextContains("0.3.0"))
            captureScreenshot("04_settings_dark")?.recycle()

            runCatching {
                composeRule.onAllNodes(hasScrollToIndexAction()).onFirst()
                    .performScrollToIndex(1)
            }
            composeRule.onNodeWithText("Light").performClick()
            SystemClock.sleep(500)
            captureScreenshot("05_settings_light")?.recycle()

            runCatching {
                composeRule.onAllNodes(hasScrollToIndexAction()).onFirst()
                    .performScrollToIndex(2)
            }
            composeRule.onNodeWithText("Clear recent files").performClick()
            assertTrue("Clear confirm dialog missing", waitForTextContains("Clear recent files?"))
            captureScreenshot("06_settings_confirm_dialog")?.recycle()
            composeRule.onNodeWithText("Cancel").performClick()

            composeRule.onNodeWithText("Home").performClick()
            assertTrue(waitForTextContains("Documents."))
            captureScreenshot("07_home_light")?.recycle()

            composeRule.onNodeWithText("Settings").performClick()
            composeRule.onNodeWithText("Dark").performClick()
            SystemClock.sleep(300)
        }
    }

    @Test
    fun t02_pdfSeekableAndNonSeekablePipeRenderingVerification() {
        // 1. Standard seekable PDF
        launchWithActionView("generated_sample.pdf", "application/pdf").use {
            assertTrue("PDF page counter 1 / 2 did not appear", waitForTextContains("1 / 2"))
            assertTrue("PDF Page 1 bitmap never rendered", waitForContentDescription("Page 1", 12_000L))
            val bmp1 = captureScreenshot("08_pdf_page1")
            assertHasVisibleContent(bmp1, "seekable PDF page 1")
            bmp1?.recycle()

            // Navigate to page 2
            composeRule.onNodeWithContentDescription("Next page").performClick()
            assertTrue("PDF page counter 2 / 2 did not appear", waitForTextContains("2 / 2"))
            assertTrue("PDF Page 2 bitmap never rendered", waitForContentDescription("Page 2", 12_000L))
            val bmp2 = captureScreenshot("09_pdf_page2")
            assertHasVisibleContent(bmp2, "seekable PDF page 2")
            bmp2?.recycle()

            // Double-tap zoom + Fit reset
            composeRule.onNodeWithContentDescription("Page 2").performTouchInput { doubleClick() }
            SystemClock.sleep(350)
            captureScreenshot("09b_pdf_zoomed")?.recycle()
            composeRule.onNodeWithContentDescription("Fit page").performClick()
            SystemClock.sleep(300)

            // Bookmark + immersive controls
            composeRule.onNodeWithContentDescription("Save document").performClick()
            composeRule.onNodeWithContentDescription("Hide controls").performClick()
            SystemClock.sleep(350)
            captureScreenshot("10_pdf_immersive")?.recycle()
            composeRule.onNodeWithContentDescription("Show controls").performClick()

            // Real rotation
            try {
                uiDevice.setOrientationLeft()
                SystemClock.sleep(1000)
                assertTrue("PDF state lost after rotation", waitForTextContains("2 / 2"))
                assertTrue("PDF Page 2 missing after rotation", waitForContentDescription("Page 2", 8_000L))
                val landBmp = captureScreenshot("11_pdf_landscape")
                assertHasVisibleContent(landBmp, "landscape rotated PDF")
                landBmp?.recycle()
            } finally {
                uiDevice.setOrientationNatural()
                SystemClock.sleep(700)
            }
        }

        // 2. P0 REGRESSION: Non-seekable pipe PDF (simulates Downloads/WhatsApp/Gmail/Drive ESPIPE)
        launchWithActionView("nonseekable_pipe.pdf", "application/pdf", displayName = "whatsapp_doc.pdf").use {
            assertTrue("Non-seekable pipe PDF failed to open (PDF-001)", waitForTextContains("1 / 2", 14_000L))
            assertTrue("Non-seekable pipe PDF Page 1 never rendered", waitForContentDescription("Page 1", 12_000L))
            val pipeBmp = captureScreenshot("11b_pdf_nonseekable_pipe")
            assertHasVisibleContent(pipeBmp, "non-seekable pipe PDF")
            pipeBmp?.recycle()
        }
    }

    @Test
    fun t03_pdfCorpusAndRepeatedLifecycleStability() {
        // 10-page PDF
        launchWithActionView("pdf_10pages.pdf", "application/pdf").use {
            assertTrue("10-page PDF did not load", waitForTextContains("1 / 10"))
            composeRule.onNodeWithContentDescription("Next page").performClick()
            assertTrue(waitForTextContains("2 / 10"))
            assertTrue("10-page PDF Page 2 never rendered", waitForContentDescription("Page 2", 10_000L))
            val b = captureScreenshot("11c_pdf_10pages")
            assertHasVisibleContent(b, "10-page PDF")
            b?.recycle()
        }
        // Landscape PDF
        launchWithActionView("pdf_landscape.pdf", "application/pdf").use {
            assertTrue("Landscape PDF did not load", waitForTextContains("1 / 2"))
            assertTrue("Landscape PDF Page 1 never rendered", waitForContentDescription("Page 1", 10_000L))
            val b = captureScreenshot("11d_pdf_native_landscape")
            assertHasVisibleContent(b, "native landscape PDF")
            b?.recycle()
        }
        // Mixed sizes PDF
        launchWithActionView("pdf_mixed_sizes.pdf", "application/pdf").use {
            assertTrue("Mixed-size PDF did not load", waitForTextContains("1 / 3"))
            assertTrue(waitForContentDescription("Page 1", 10_000L))
            composeRule.onNodeWithContentDescription("Next page").performClick()
            assertTrue(waitForTextContains("2 / 3"))
            assertTrue(waitForContentDescription("Page 2", 10_000L))
            composeRule.onNodeWithContentDescription("Next page").performClick()
            assertTrue(waitForTextContains("3 / 3"))
            assertTrue(waitForContentDescription("Page 3", 10_000L))
        }
        // Corrupt / truncated / empty PDFs must fail honestly without crashing
        launchWithActionView("corrupt.pdf", "application/pdf").use {
            assertTrue("Corrupt PDF did not show error UI", waitForTextContains("Open with another app"))
            captureScreenshot("11e_pdf_corrupt")?.recycle()
        }
        launchWithActionView("truncated.pdf", "application/pdf").use {
            assertTrue("Truncated PDF did not show error UI", waitForTextContains("Open with another app"))
        }
        launchWithActionView("empty.pdf", "application/pdf").use {
            assertTrue("Empty PDF did not show error UI", waitForTextContains("Open with another app"))
        }
        // Repeated open/close stress cycle (8 consecutive opens; Room DB restores Page 2 from t02)
        repeat(8) { idx ->
            launchWithActionView("generated_sample.pdf", "application/pdf").use {
                assertTrue(
                    "Stress cycle #$idx failed to render PDF",
                    waitForAnyRenderedPdfPage(10_000L)
                )
            }
        }
    }

    @Test
    fun t04_officeEpubStructuredAndImageViewers() {
        val viewerCases = listOf(
            Triple("sample.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "12_viewer_docx"),
            Triple("sample.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "13_viewer_xlsx"),
            Triple("sample.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "14_viewer_pptx"),
            Triple("sample.odt", "application/vnd.oasis.opendocument.text", "15_viewer_odt"),
            Triple("sample.epub", "application/epub+zip", "16_viewer_epub3"),
            Triple("sample_epub2.epub", "application/epub+zip", "17_viewer_epub2"),
            Triple("sample_large.csv", "text/csv", "18_viewer_csv"),
            Triple("valid.json", "application/json", "19_viewer_json"),
            Triple("sample_invalid.json", "application/json", "20_viewer_invalid_json"),
            Triple("sample.html", "text/html", "21_viewer_html"),
            Triple("sample.svg", "image/svg+xml", "22_viewer_svg"),
            Triple("sample.rtf", "application/rtf", "23_viewer_rtf"),
            Triple("generated_image.png", "image/png", "24_viewer_image_png"),
            Triple("sample.zip", "application/zip", "25_viewer_zip"),
            Triple("sample_duplicates.zip", "application/zip", "26_viewer_duplicates_zip")
        )
        for ((fixture, mime, shotName) in viewerCases) {
            launchWithActionView(fixture, mime).use {
                SystemClock.sleep(1500)
                assertNoCrashTextVisible(fixture)
                if (fixture == "sample_epub2.epub") {
                    assertTrue(
                        "Compact EPUB overflow menu missing (QA-012)",
                        composeRule.onAllNodes(hasContentDescription("Reading and search options"))
                            .fetchSemanticsNodes().isNotEmpty()
                    )
                }
                captureScreenshot(shotName)?.recycle()
            }
        }
    }

    @Test
    fun t05_errorStatesWrongMimeExtensionlessAndExternalIntents() {
        launchWithActionView("corrupt.zip", "application/zip").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("corrupt.zip"); captureScreenshot("27_error_corrupt_zip")?.recycle()
        }
        launchWithActionView("empty.bin", "text/plain").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("empty.bin"); captureScreenshot("28_error_empty")?.recycle()
        }
        launchWithActionView("encrypted_ooxml.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("encrypted_ooxml.docx"); captureScreenshot("29_error_encrypted_docx")?.recycle()
        }
        launchWithActionView("sample_drm.epub", "application/epub+zip").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("sample_drm.epub"); captureScreenshot("30_error_drm_epub")?.recycle()
        }
        launchWithActionView("legacy_word.doc", "application/msword").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("legacy_word.doc"); captureScreenshot("31_error_legacy_doc")?.recycle()
        }
        launchWithActionView("corrupt.png", "image/png").use {
            assertTrue(
                "Corrupt PNG missing honest error UI",
                waitForTextContains("Open with another app", 8_000L)
            )
            captureScreenshot("32_error_corrupt_png")?.recycle()
        }
        launchWithActionView("no_extension_pdf", "application/octet-stream", displayName = "mysterydoc").use {
            assertTrue("Extension-less PDF failed sniffing", waitForTextContains("1 / 2"))
        }
        launchWithActionView("wrong_mime_pdf.bin", "text/plain", displayName = "disguised.bin").use {
            assertTrue("Wrong-MIME PDF failed sniffing", waitForTextContains("1 / 2"))
        }
        launchWithActionView("inaccessible.pdf", "application/pdf").use {
            SystemClock.sleep(900); assertNoCrashTextVisible("inaccessible.pdf"); captureScreenshot("34_error_permission_denied")?.recycle()
        }

        // Chooser visibility check for own package
        val pm = targetContext.packageManager
        listOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/epub+zip",
            "application/zip",
            "text/markdown"
        ).forEach { mime ->
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(TestDocumentProvider.uriFor("generated_sample.pdf", "mime=$mime"), mime)
            }
            val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue("ONEVIEW missing from ACTION_VIEW resolver for $mime", matches.any { it.activityInfo.packageName == targetContext.packageName })
        }

        // ACTION_SEND & ACTION_SEND_MULTIPLE
        val sendUri = TestDocumentProvider.uriFor("generated_sample.pdf", "mime=application/pdf")
        ActivityScenario.launch<MainActivity>(
            Intent(Intent.ACTION_SEND).apply {
                setClass(targetContext, MainActivity::class.java)
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, sendUri)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        ).use {
            assertTrue("ACTION_SEND did not open PDF", waitForTextContains("1 / 2"))
        }
        ActivityScenario.launch<MainActivity>(
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                setClass(targetContext, MainActivity::class.java)
                type = "application/pdf"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(sendUri, sendUri))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        ).use {
            assertTrue("ACTION_SEND_MULTIPLE did not open first PDF", waitForTextContains("1 / 2"))
        }
    }

    @Test
    fun t06_recentFilesPopulatedGridAndAccessibility() {
        launchMain().use {
            assertTrue(waitForTextContains("Documents."))
            captureScreenshot("35_home_populated")?.recycle()
            composeRule.onNodeWithText("Files").performClick()
            SystemClock.sleep(500)
            captureScreenshot("36_files_populated_list")?.recycle()
            val gridToggle = composeRule.onAllNodes(hasContentDescription("Grid view"))
            if (gridToggle.fetchSemanticsNodes().isNotEmpty()) {
                gridToggle.onFirst().performClick()
                SystemClock.sleep(500)
                captureScreenshot("37_files_populated_grid")?.recycle()
            }
            listOf("Home", "Files", "Saved", "Settings").forEach { tab ->
                assertTrue("Nav tab $tab not clickable", composeRule.onAllNodes(hasText(tab) and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
            }
        }
    }
}
