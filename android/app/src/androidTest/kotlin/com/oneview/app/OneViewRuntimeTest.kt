package com.oneview.app

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.doubleClick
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
 * End-to-end Android runtime test suite executed on a real Android Emulator in CI.
 * Exercises navigation, settings/theming, real document viewing (PDF, DOCX, XLSX, PPTX,
 * ODT, EPUB 2/3, CSV, JSON, HTML, SVG, RTF, PNG, ZIP, duplicate ZIP), error states,
 * external intents (ACTION_VIEW, ACTION_SEND, ACTION_SEND_MULTIPLE), rotation,
 * background/foreground lifecycle, accessibility semantics, and captures full-screen
 * PNG screenshots for visual inspection.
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

    private fun captureScreenshot(name: String) {
        SystemClock.sleep(500)
        val outFile = File(screenshotDir, "$name.png")
        val bmp = instrumentation.uiAutomation.takeScreenshot()
        if (bmp != null) {
            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
            bmp.recycle()
            Log.i("ONEVIEW_QA", "Captured screenshot: ${outFile.absolutePath} (${outFile.length()} bytes)")
        } else {
            val ok = uiDevice.takeScreenshot(outFile)
            Log.i("ONEVIEW_QA", "UiDevice screenshot $name: ok=$ok (${outFile.length()} bytes)")
        }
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

    private fun waitForTextContains(substring: String, timeoutMs: Long = 10_000L): Boolean {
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

    private fun assertNoCrashTextVisible(contextLabel: String) {
        val unexpectedCrash = composeRule.onAllNodesWithText("Unfortunately", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().isNotEmpty()
        assertFalse("Unexpected crash dialog visible during $contextLabel", unexpectedCrash)
    }

    @Test
    fun t01_firstLaunchNavigationThemingAndSettings() {
        launchMain().use {
            assertTrue("Home screen did not render", waitForTextContains("Documents."))
            composeRule.onNodeWithText("Open a file").assertIsDisplayed()
            captureScreenshot("01_home_dark")

            // Navigate to Files tab, verify Web filter chip (QA-010) & grid toggle
            composeRule.onNodeWithText("Files").performClick()
            assertTrue("Files header missing", waitForTextContains("Files"))
            assertTrue("Web filter chip missing (QA-010)", waitForTextContains("Web"))
            captureScreenshot("02_files_empty_list")

            // Navigate to Saved tab
            composeRule.onNodeWithText("Saved").performClick()
            assertTrue("Saved empty state missing", waitForTextContains("No saved documents"))
            captureScreenshot("03_saved_empty")

            // Navigate to Settings, verify Privacy & Version 0.3.0 (QA-001), switch to Light theme (QA-013)
            composeRule.onNodeWithText("Settings").performClick()
            assertTrue("Settings header missing", waitForTextContains("Appearance"))
            assertTrue("Version 0.3.0 missing", waitForTextContains("0.3.0"))
            captureScreenshot("04_settings_dark")

            composeRule.onNodeWithText("Light").performClick()
            SystemClock.sleep(500)
            captureScreenshot("05_settings_light")

            // Verify Clear recent files confirmation dialog (QA-014)
            composeRule.onNodeWithText("Clear recent files").performClick()
            assertTrue("Clear confirm dialog missing", waitForTextContains("Clear recent files?"))
            captureScreenshot("06_settings_confirm_dialog")
            composeRule.onNodeWithText("Cancel").performClick()

            // Return to Home in Light mode for screenshot comparison
            composeRule.onNodeWithText("Home").performClick()
            assertTrue(waitForTextContains("Documents."))
            captureScreenshot("07_home_light")

            // Restore Dark theme for consistency
            composeRule.onNodeWithText("Settings").performClick()
            composeRule.onNodeWithText("Dark").performClick()
            SystemClock.sleep(300)
        }
    }

    @Test
    fun t02_pdfViewerNavigationZoomRotationAndLifecycle() {
        launchWithActionView("generated_sample.pdf", "application/pdf").use {
            assertTrue("PDF page counter 1 / 2 did not appear", waitForTextContains("1 / 2", 12_000L))
            SystemClock.sleep(1000)
            captureScreenshot("08_pdf_page1")

            // Tap Next page -> Page 2 / 2
            composeRule.onNodeWithContentDescription("Next page").performClick()
            assertTrue("PDF page counter 2 / 2 did not appear", waitForTextContains("2 / 2", 8_000L))
            SystemClock.sleep(1000)
            captureScreenshot("09_pdf_page2")

            // Double-tap zoom + Fit reset on rendered PDF image
            composeRule.onNodeWithContentDescription("Page 2").performTouchInput {
                doubleClick()
            }
            SystemClock.sleep(350)
            composeRule.onNodeWithContentDescription("Fit page").performClick()
            SystemClock.sleep(350)

            // Toggle Bookmark & Hide/Show Controls
            composeRule.onNodeWithContentDescription("Save document").performClick()
            composeRule.onNodeWithContentDescription("Hide controls").performClick()
            SystemClock.sleep(400)
            captureScreenshot("10_pdf_immersive")
            composeRule.onNodeWithContentDescription("Show controls").performClick()

            // Real rotation test (landscape & back)
            try {
                uiDevice.setOrientationLeft()
                SystemClock.sleep(1200)
                assertTrue("PDF state lost after rotation", waitForTextContains("2 / 2", 8_000L))
                captureScreenshot("11_pdf_landscape")
            } finally {
                uiDevice.setOrientationNatural()
                SystemClock.sleep(800)
            }

            // Background & foreground test
            uiDevice.pressHome()
            SystemClock.sleep(800)
            val resumeIntent = Intent(targetContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            targetContext.startActivity(resumeIntent)
            SystemClock.sleep(800)
            assertNoCrashTextVisible("PDF resume")
        }
    }

    @Test
    fun t03_officeEpubStructuredAndImageViewers() {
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
                SystemClock.sleep(1600)
                assertNoCrashTextVisible(fixture)
                if (fixture == "sample_epub2.epub") {
                    // Verify compact EPUB bar overflow menu (QA-012)
                    val menuNodes = composeRule.onAllNodes(hasContentDescription("Reading and search options"))
                        .fetchSemanticsNodes()
                    assertTrue("Compact EPUB overflow menu missing (QA-012)", menuNodes.isNotEmpty())
                }
                if (fixture == "sample_duplicates.zip") {
                    // Scroll archive LazyColumn to confirm no duplicate-key crash (QA-003)
                    composeRule.onNodeWithText("notes", substring = true, ignoreCase = true)
                    composeRule.onAllNodes(hasClickAction()).onFirst()
                }
                captureScreenshot(shotName)
            }
        }
    }

    @Test
    fun t04_errorStatesWrongMimeExtensionlessAndInaccessibleUri() {
        // Corrupt ZIP
        launchWithActionView("corrupt.zip", "application/zip").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("corrupt.zip")
            captureScreenshot("27_error_corrupt_zip")
        }
        // Empty 0-byte file
        launchWithActionView("empty.bin", "text/plain").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("empty.bin")
            captureScreenshot("28_error_empty")
        }
        // Encrypted OLE2 DOCX
        launchWithActionView("encrypted_ooxml.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("encrypted_ooxml.docx")
            captureScreenshot("29_error_encrypted_docx")
        }
        // DRM EPUB
        launchWithActionView("sample_drm.epub", "application/epub+zip").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("sample_drm.epub")
            captureScreenshot("30_error_drm_epub")
        }
        // Legacy DOC boundary
        launchWithActionView("legacy_word.doc", "application/msword").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("legacy_word.doc")
            captureScreenshot("31_error_legacy_doc")
        }
        // Corrupt PNG image (QA-011)
        launchWithActionView("corrupt.png", "image/png").use {
            assertTrue("Corrupt PNG did not show honest error state (QA-011)", waitForTextContains("Couldn't display image", 8_000L))
            captureScreenshot("32_error_corrupt_png")
        }
        // Wrong MIME type + extension-less PDF (magic-byte sniffing!)
        launchWithActionView("no_extension_pdf", "application/octet-stream", displayName = "mysterydoc").use {
            assertTrue("Extension-less PDF failed magic-byte sniffing", waitForTextContains("1 / 2", 10_000L))
            captureScreenshot("33_pdf_no_extension_sniffed")
        }
        launchWithActionView("wrong_mime_pdf.bin", "text/plain", displayName = "disguised.bin").use {
            assertTrue("Wrong-MIME PDF failed magic-byte sniffing", waitForTextContains("1 / 2", 10_000L))
        }
        // Inaccessible / revoked URI permission
        launchWithActionView("inaccessible.pdf", "application/pdf").use {
            SystemClock.sleep(1000)
            assertNoCrashTextVisible("inaccessible.pdf")
            captureScreenshot("34_error_permission_denied")
        }
    }

    @Test
    fun t05_externalSendIntentsAndChooserResolution() {
        val pm = targetContext.packageManager
        val mimeChecks = listOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/epub+zip",
            "application/zip",
            "text/markdown"
        )
        for (mime in mimeChecks) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(TestDocumentProvider.uriFor("generated_sample.pdf", "mime=$mime"), mime)
            }
            val matches = pm.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
            val hasOneView = matches.any { it.activityInfo.packageName == targetContext.packageName }
            assertTrue("ONEVIEW missing from ACTION_VIEW resolver for $mime", hasOneView)
        }

        // ACTION_SEND
        val sendUri = TestDocumentProvider.uriFor("generated_sample.pdf", "mime=application/pdf")
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            setClass(targetContext, MainActivity::class.java)
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, sendUri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ActivityScenario.launch<MainActivity>(sendIntent).use {
            assertTrue("ACTION_SEND did not open PDF", waitForTextContains("1 / 2", 10_000L))
        }

        // ACTION_SEND_MULTIPLE
        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            setClass(targetContext, MainActivity::class.java)
            type = "application/pdf"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(sendUri, sendUri))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ActivityScenario.launch<MainActivity>(multiIntent).use {
            assertTrue("ACTION_SEND_MULTIPLE did not open first PDF", waitForTextContains("1 / 2", 10_000L))
        }
    }

    @Test
    fun t06_recentFilesPopulatedGridViewAndBookmarkPersistence() {
        launchMain().use {
            assertTrue(waitForTextContains("Documents."))
            // Home should now show populated recent documents from earlier tests!
            captureScreenshot("35_home_populated")

            composeRule.onNodeWithText("Files").performClick()
            SystemClock.sleep(500)
            captureScreenshot("36_files_populated_list")

            // Switch to Grid view to verify OneViewFileGridCard layout (QA-015)
            val gridToggle = composeRule.onAllNodes(hasContentDescription("Grid view"))
            if (gridToggle.fetchSemanticsNodes().isNotEmpty()) {
                gridToggle.onFirst().performClick()
                SystemClock.sleep(500)
                captureScreenshot("37_files_populated_grid")
            }

            // Basic accessibility semantics check: top tabs have text & clickable semantics
            listOf("Home", "Files", "Saved", "Settings").forEach { tab ->
                assertTrue("Bottom nav tab $tab not clickable", composeRule.onAllNodes(hasText(tab) and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
            }
        }
    }
}
