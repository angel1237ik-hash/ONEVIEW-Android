package com.oneview.app

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Taps the controls of every screen and checks that each tap has its effect. Controls that were on
 * screen but never tapped are written to the log as "UNTAPPED" so gaps in this test stay visible.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EveryButtonTest {

    @get:Rule(order = 0)
    val errors = ErrorCollector()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private companion object {
        val seen = sortedSetOf<String>()
        val tapped = sortedSetOf<String>()
    }

    private fun part(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            errors.addError(AssertionError("$name: ${t.message?.lineSequence()?.firstOrNull()}", t))
        }
    }

    private fun main(block: () -> Unit) {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { block() }
    }

    private fun open(name: String, mime: String, block: () -> Unit) = part(name) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, MainActivity::class.java)
            setDataAndType(TestDocumentProvider.uriFor(name, "mime=${Uri.encode(mime)}"), mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ActivityScenario.launch<MainActivity>(intent).use {
            try {
                await("viewer toolbar", hasContentDescription("More options"))
                await("open document", hasContentDescription("Hide controls"))
                block()
            } catch (t: Throwable) {
                shot("fail_" + name.replace(Regex("\\W+"), "_"))
                val texts = runCatching {
                    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
                        .take(25).joinToString(" | ") { it.config[SemanticsProperties.Text].joinToString() }
                }.getOrDefault("?")
                throw AssertionError("${t.message?.lineSequence()?.firstOrNull()} [on screen: $texts]", t)
            }
        }
    }

    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun await(what: String, matcher: SemanticsMatcher, present: Boolean = true, timeout: Long = 12_000L) {
        try {
            compose.waitUntil(timeout) { exists(matcher) == present }
        } catch (_: Throwable) {
            throw AssertionError(if (present) "$what did not appear" else "$what did not go away")
        }
    }

    private fun awaitText(text: String) = await("\"$text\"", hasText(text, substring = true))
    private fun awaitNoText(text: String) = await("\"$text\"", hasText(text, substring = true), present = false)

    private fun noteControls() {
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
            val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: "(no label) ${node.config} at ${node.boundsInRoot}"
            seen.add(label)
        }
    }

    private fun tapNode(label: String, matcher: SemanticsMatcher, last: Boolean = false) {
        val clickable = matcher and hasClickAction()
        await("Button $label", clickable)
        noteControls()
        tapped.add(label)
        compose.onAllNodes(clickable).let { if (last) it.onLast() else it.onFirst() }.performClick()
        compose.waitForIdle()
    }

    private fun tap(description: String) = tapNode(description, hasContentDescription(description))
    private fun tapText(text: String) = tapNode(text, hasText(text), last = true)

    private fun type(text: String) {
        await("text field", hasSetTextAction())
        compose.onAllNodes(hasSetTextAction()).onFirst().run { performTextClearance(); performTextInput(text) }
        compose.waitForIdle()
    }

    private fun screen(): Bitmap {
        compose.waitForIdle()
        return instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
    }

    /** For effects that are only drawn: the middle of the screen must look different afterwards. */
    private fun changesScreen(what: String, action: () -> Unit) {
        SystemClock.sleep(900)
        val before = screen()
        action()
        val deadline = SystemClock.uptimeMillis() + 6_000L
        var changed = 0
        while (SystemClock.uptimeMillis() < deadline && changed < 60) {
            SystemClock.sleep(300)
            val after = screen()
            changed = 0
            for (y in before.height / 5 until before.height * 4 / 5 step 4) for (x in 0 until before.width step 4) {
                val a = before.getPixel(x, y)
                val b = after.getPixel(x, y)
                if (abs((a and 255) - (b and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) > 40) changed++
            }
            after.recycle()
        }
        before.recycle()
        assertTrue("$what changed nothing on screen", changed >= 60)
    }

    private fun shot(name: String) {
        runCatching {
            val file = File(context.getExternalFilesDir(null), "$name.png")
            FileOutputStream(file).use { screen().compress(Bitmap.CompressFormat.PNG, 100, it) }
            instrumentation.uiAutomation.executeShellCommand("mkdir -p /data/local/tmp/oneview_qa").close()
            SystemClock.sleep(100)
            instrumentation.uiAutomation.executeShellCommand("cp ${file.absolutePath} /data/local/tmp/oneview_qa/$name.png").close()
            SystemClock.sleep(200)
        }
    }

    private fun waitForPackage(matches: (String?) -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + 8_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val top = device.executeShellCommand("dumpsys activity activities").lineSequence()
                .firstOrNull { it.contains("topResumedActivity=") }?.substringAfter(" u0 ")?.substringBefore('/')
            if (matches(top)) return true
            SystemClock.sleep(200)
        }
        return false
    }

    /** Android's picker redraws while it loads, which can invalidate an element that was just found. */
    private fun tapInPicker(what: String, selector: androidx.test.uiautomator.BySelector) {
        repeat(5) {
            val target = device.wait(Until.findObject(selector), 10_000L) ?: throw AssertionError("Picker: no $what")
            try {
                target.click()
                return
            } catch (_: androidx.test.uiautomator.StaleObjectException) {
                SystemClock.sleep(300)
            }
        }
        throw AssertionError("Picker: $what kept changing")
    }

    private fun leavesAppAndReturns(what: String, action: () -> Unit) {
        action()
        assertTrue("$what opened nothing", waitForPackage { it != context.packageName })
        // Being the active screen is not enough: wait until the other app has really drawn something.
        val drawn = device.wait(Until.hasObject(By.pkg(java.util.regex.Pattern.compile("com\\.(google\\.)?android\\.(intentresolver|documentsui)"))), 10_000L)
        SystemClock.sleep(1_000)
        shot("80_" + what.replace(' ', '_'))
        assertTrue("$what was never drawn", drawn == true)
        device.pressBack()
        assertTrue("$what: Back did not return to ONEVIEW", waitForPackage { it == context.packageName })
    }

    @Test
    fun b1_homeShowsEveryCategory() {
        open("tone.mp3", "audio/mpeg") { tap("Save document") }
        open("sample.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document") { awaitText("Theme") }
        main {
            awaitText("Documents.")
            shot("70_home_categories")
            val labels = listOf("PDF", "Docs", "Sheets", "Slides", "Books", "Images", "Music", "Videos", "Text", "Archives", "Web", "Email")
            for (label in labels) part("Category $label") {
                compose.onAllNodes(hasText(label) and hasClickAction()).onFirst().assertIsDisplayed()
                tapNode(label, hasText(label))
                await("selected $label filter", hasText(label) and isSelected())
                compose.onAllNodes(hasText(label) and isSelected()).onFirst().assertIsDisplayed()
                if (label == "Music") {
                    awaitText("tone.mp3")
                    awaitNoText("sample.docx")
                    shot("71_files_music")
                }
                tapText("Home")
                awaitText("Documents.")
            }
            part("Home search") {
                type("zzzz"); awaitText("No matches found"); tap("Clear search")
                type("tone"); awaitText("tone.mp3"); tap("Clear search")
            }
            part("See all") { tapText("See all"); await("Files screen", hasContentDescription("Sort files")); tapText("Home") }
            part("Open a file") { leavesAppAndReturns("file picker") { tapText("Open a file") } }
        }
    }

    @Test
    fun b2_pickingAFileOpensIt() {
        // Read to the end, otherwise the command is stopped before it has written the picture.
        device.executeShellCommand("screencap -p /sdcard/Download/oneview_pick.png")
        main {
            awaitText("Documents.")
            tapText("Open a file")
            tapInPicker("menu", By.desc("Show roots"))
            tapInPicker("Downloads", By.text("Downloads"))
            assertTrue("The file is not offered", device.wait(Until.hasObject(By.textContains("oneview_pick")), 12_000L) == true)
            shot("72_picker")
            tapInPicker("file", By.textContains("oneview_pick"))
            await("picked picture", hasContentDescription("Rotate image"), timeout = 15_000L)
            awaitText("oneview_pick")
            tap("Back")
            awaitText("Documents.")
        }
    }

    @Test
    fun b3_filesSavedAndSettings() {
        open("tone.mp3", "audio/mpeg") { }
        open("sample.zip", "application/zip") { }
        main {
            tapText("Files")
            for (field in listOf("Name", "Size", "Type", "Date")) part("Sort by $field") { tap("Sort files"); tapText("Sort by $field")
                // The newest file must be on top by itself, however long the list is; the other orders may need scrolling.
                if (field != "Date") compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("sample.zip", substring = true))
                awaitText("sample.zip")
            }
            part("Grid and list") { tap("Grid view"); await("list button", hasContentDescription("List view")); awaitText("sample.zip"); shot("73_files_grid"); tap("Actions for sample.zip"); tapText("Open"); await("archive", hasContentDescription("Search archive")); tap("Back"); tap("List view") }
            part("Files search") { type("sample.zip"); awaitNoText("tone.mp3"); tap("Clear search"); awaitText("tone.mp3") }
            for (chip in listOf("All", "PDF", "Docs", "Sheets", "Slides", "Books", "Images", "Text", "Web", "Music", "Videos", "Archives", "Email", "More")) part("Filter $chip") {
                compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(chip))
                tapNode(chip, hasText(chip) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
                await("selected $chip", hasText(chip) and isSelected())
            }
            shot("73_files_empty_category")
            part("Row menu") {
                compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("All"))
                tapText("All")
                type("sample.zip")
                tap("Actions for sample.zip")
                if (exists(hasText("Remove from Saved"))) { tapText("Remove from Saved"); tap("Actions for sample.zip") }
                tapText("Save document")
                tapText("Saved")
                awaitText("sample.zip")
                shot("74_saved")
                tap("Actions for sample.zip"); tapText("Remove from Saved"); awaitNoText("sample.zip")
                tapText("Files"); awaitText("sample.zip"); type("sample.zip")
                tap("Actions for sample.zip"); tapText("Open"); await("archive", hasContentDescription("Search archive")); tap("Back")
                type("sample.zip"); tap("Actions for sample.zip"); tapText("Remove from history"); awaitText("No files found")
            }
            tapText("Settings")
            for (choice in listOf("System", "Light", "Dark", "Violet", "Blue")) part("Setting $choice") {
                tapText(choice)
                await("selected $choice", hasText(choice) and isSelected())
                if (choice == "Light") { tapText("Home"); shot("75_home_light"); tapText("Settings") }
            }
            part("Remember position") {
                val switch = compose.onAllNodes(isToggleable() and hasText("Remember reading position")).onFirst()
                await("switch on", isToggleable() and isOn()); switch.performClick(); await("switch off", isToggleable() and isOff()); switch.performClick(); await("switch on", isToggleable() and isOn())
            }
            part("Clear temporary files") { tapText("Clear temporary files") }
            part("Clear recent") {
                tapText("Clear recent files"); tapText("Cancel"); awaitNoText("Clear recent files?")
                tapText("Clear recent files"); tapText("Clear"); awaitNoText("Clear recent files?")
                tapText("Files"); if (exists(hasContentDescription("Clear search"))) tap("Clear search"); awaitText("No files opened yet")
            }
        }
    }

    @Test
    fun b4_viewerControls() {
        open("pdf_10pages.pdf", "application/pdf") {
            tapNode("Page counter", hasText("/ 10", substring = true)); type("5"); tapText("Go"); awaitText("5 / 10")
            tap("Page thumbnails"); await("thumbnail", hasContentDescription("Thumbnail page 1")); shot("76_pdf_thumbnails"); tap("Thumbnail page 1"); awaitText("1 / 10")
            tap("Next page"); awaitText("2 / 10"); tap("Previous page"); awaitText("1 / 10")
            tap("Fit page"); await("Fit width", hasContentDescription("Fit width")); tap("Fit width")
            tap("Page thumbnails"); tapText("Close")
            tap("Save document"); tap("Remove bookmark"); await("unsaved", hasContentDescription("Save document"))
            tap("More options"); tapText("File details"); awaitText("Detected MIME"); tapText("Close")
            tap("Hide controls"); await("toolbar", hasContentDescription("More options"), present = false); tap("Show controls")
            tap("Hide controls"); compose.waitForIdle(); device.pressBack(); await("toolbar after Back", hasContentDescription("More options"))
            leavesAppAndReturns("open with another app") { tap("More options"); tapText("Open with another app") }
        }
        open("mystery.xyz", "application/octet-stream") {
            tap("Search text"); type("Secret"); awaitNoText("HEX VIEW"); tap("Clear search"); awaitText("HEX VIEW")
            type("Secret"); awaitNoText("HEX VIEW"); tap("Search text"); awaitText("HEX VIEW")
            for (button in listOf("Toggle line numbers", "Larger text", "Smaller text", "Toggle wrap")) changesScreen(button) { tap(button) }
        }
        open("sample_large.csv", "text/csv") {
            awaitText("Item 1"); tap("View raw source"); awaitText("1,Item 1,10"); tap("View as table"); await("table", hasContentDescription("Jump to cell"))
            tap("Jump to cell"); type("B50"); tapText("Jump"); awaitText("Item 49")
            tap("Jump to cell"); tapText("Cancel")
            tap("Search text"); type("Item 77"); await("other rows", hasText("Item 48") , present = false); tap("Search text"); awaitText("Item 4")
        }
        open("real_excel.xls", "application/vnd.ms-excel") {
            tapNode("Cell", hasText("1,234.50")); awaitText("B2"); tap("Copy cell value")
            changesScreen("Enlarge cells") { tap("Enlarge cells") }; changesScreen("Shrink cells") { tap("Shrink cells") }
            tapText("Names"); awaitText("Customer number 1 "); tapText("Sales"); awaitText("After gap")
            tap("Filter rows"); type("Merged"); awaitNoText("After gap"); tap("Filter rows"); awaitText("After gap")
            shot("77_sheet_toolbar")
        }
        open("valid.json", "application/json") {
            tap("Collapse all"); awaitNoText("[0]"); tap("Expand all"); awaitText("[0]")
            tapNode("Tree row", hasText("formats", substring = true)); awaitNoText("[0]"); tapNode("Tree row", hasText("formats", substring = true)); awaitText("[0]")
            tap("Copy JSONPath"); awaitText("Copied path")
            tap("View raw source"); await("tree button", hasContentDescription("View tree")); tap("View tree")
            tap("Search text"); type("version"); awaitNoText("offline"); tap("Search text"); awaitText("offline")
        }
        open("sample.xml", "application/xml") {
            tap("View raw source"); tap("View tree"); tap("Collapse all"); tap("Expand all"); tap("Copy XPath")
        }
        open("sample.html", "text/html") {
            tap("Show source"); awaitText("Visible paragraph"); tap("Search source"); type("zzz"); awaitText("No matching lines"); tap("Search source"); awaitText("Visible paragraph"); tap("Show rendered view")
            changesScreen("Larger text") { tap("Larger text") }; changesScreen("Smaller text") { tap("Smaller text") }
            changesScreen("Find") { tap("Find in document"); type("Visible"); tap("Next match") }
        }
        open("real_word.doc", "application/msword") {
            for (theme in listOf("Sepia", "Light", "Dark")) changesScreen("Theme $theme") { tapText(theme) }
            changesScreen("Larger text") { tap("Larger text") }; changesScreen("Smaller text") { tap("Smaller text") }
            changesScreen("Find") { tap("Find in document"); type("step"); tap("Next match") }
        }
        open("sample.epub", "application/epub+zip") {
            if (exists(hasText("Ch 2", substring = true))) tap("Previous chapter")
            awaitText("Ch 1"); changesScreen("Next chapter") { tap("Next chapter") }; awaitText("Ch 2"); tap("Previous chapter"); awaitText("Ch 1")
            tap("Table of contents"); shot("78_epub_contents"); tapText("Close")
            tap("Table of contents"); tapNode("Contents row", hasText("Chapter Two", substring = true)); awaitText("Ch 2"); tap("Previous chapter"); awaitText("Ch 1")
            tapNode("Chapter counter", hasText("Ch 1", substring = true)); type("2"); tapText("Go"); awaitText("Ch 2")
            for (size in listOf("Larger text", "Smaller text")) changesScreen(size) { tap("Reading and search options"); tapText(size); device.pressBack() }
            tap("Reading and search options"); tapText("Find in chapter"); type("a"); tap("Next match")
            tap("Reading and search options"); tapText("Hide search"); await("search box", hasSetTextAction(), present = false)
        }
        open("real_slides.ppt", "application/vnd.ms-powerpoint") {
            if (exists(hasText("Slide 2 / 2"))) tap("Previous slide")
            changesScreen("Next slide") { tap("Next slide") }; awaitText("Slide 2 / 2"); tap("Previous slide"); awaitText("Slide 1 / 2")
            tap("Speaker notes"); awaitText("Remember to smile"); tapText("Close")
            tap("Slide thumbnails"); tapNode("Slide thumbnail", hasText("#2")); awaitText("Slide 2 / 2")
            tapNode("Slide counter", hasText("Slide 2 / 2")); type("1"); tapText("Go"); awaitText("Slide 1 / 2")
        }
        open("real.7z", "application/x-7z-compressed") {
            tap("File readme.txt"); awaitText("hello from inside"); tapText("Close")
            tap("File pic.png"); await("picture", hasContentDescription("pic.png")); tapText("Close")
            tap("Sort by size"); tap("Sort by name")
            tap("Search archive"); type("readme"); await("other files", hasContentDescription("File pic.png"), present = false); tap("Search archive"); await("all files", hasContentDescription("File pic.png"))
            tap("Read as comic pages"); await("comic page", hasContentDescription("Comic page 1")); tap("Browse archive files")
        }
        open("sample.cbz", "application/vnd.comicbook+zip") {
            await("comic page", hasContentDescription("Comic page 1"))
            compose.onAllNodes(hasContentDescription("Comic page 1")).onFirst().performTouchInput { swipeLeft() }
            awaitText("2 / 2")
        }
        open("t_lzw.tiff", "image/tiff") {
            changesScreen("Rotate image") { tap("Rotate image") }; changesScreen("Fit to screen") { tap("Fit to screen") }
        }
    }

    @Test
    fun b5_playerControls() {
        open("clip.mp4", "video/mp4") {
            await("playing", hasContentDescription("Pause")); tap("Pause"); await("paused", hasContentDescription("Play"))
            compose.onAllNodes(hasContentDescription("Playback position")).onFirst().performTouchInput { swipe(percentOffset(0.1f, 0.5f), percentOffset(0.8f, 0.5f), 400) }
            awaitText("0:04"); tapped.add("Playback position")
            tap("Back 10 seconds"); awaitText("0:00")
            tap("Forward 10 seconds"); compose.waitUntil(5_000) { compose.onAllNodes(hasText("0:06")).fetchSemanticsNodes().size == 2 }
            tap("Back 10 seconds")
            for (speed in listOf("1.5×", "2×", "0.5×", "1×")) { compose.onAllNodes(hasContentDescription("Playback speed", substring = true)).onFirst().performClick(); awaitText(speed) }
            tap("Play"); await("playing", hasContentDescription("Pause"))
            shot("79_video_playing")
            await("end of video", hasContentDescription("Play"), timeout = 15_000L)
            tap("Play"); await("replay after the end", hasContentDescription("Pause")); awaitText("0:01")
        }
        open("tone.wav", "audio/wav") {
            tap("Repeat"); await("repeat on", hasContentDescription("Stop repeating"))
            SystemClock.sleep(5_500)
            await("still playing after the end", hasContentDescription("Pause"), timeout = 2_000L)
            tap("Stop repeating"); await("end of song", hasContentDescription("Play"), timeout = 10_000L)
        }
    }

    @Test
    fun b5b_errorScreenButtons() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, MainActivity::class.java)
            setDataAndType(TestDocumentProvider.uriFor("corrupt.pdf", "mime=application%2Fpdf"), "application/pdf")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ActivityScenario.launch<MainActivity>(intent).use {
            tapText("View file details"); awaitText("Detected MIME"); tapText("Close")
            leavesAppAndReturns("error screen hand-over") { tapText("Open with another app") }
            tap("Back"); awaitText("Documents.")
        }
    }

    @Test
    fun b6_reportControlsNeverTapped() {
        val missing = seen - tapped
        Log.i("OneViewQA", "TAPPED ${tapped.size}: ${tapped.joinToString(" | ")}")
        Log.i("OneViewQA", "UNTAPPED ${missing.size}: ${missing.joinToString(" | ")}")
    }
}
