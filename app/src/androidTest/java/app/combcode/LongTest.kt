package app.combcode

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.getOrNull
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class LongTest {
    @get:Rule val rule = createEmptyComposeRule()
    private fun shot(dir: File, name: String) {
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        FileOutputStream(File(dir, name)).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun words(n: Int): String { val sb = StringBuilder(); var i = 0; while (sb.length < n) { sb.append("word").append(i++).append(' ') }; return sb.toString().take(n) }
    private fun waitTag(tag: String) = rule.waitUntil(30000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test fun long() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.filesDir, "long"); dir.deleteRecursively(); dir.mkdirs()
        for (n in listOf(1000, 3000)) {
            val sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "").putExtra("demo_result", words(n)))
            waitTag("result_card"); Thread.sleep(1500); shot(dir, "result_$n.png")
            if (n == 3000) { rule.onNodeWithTag("result_text").performTouchInput { swipeUp() }; Thread.sleep(700); shot(dir, "result_3000_scrolled.png") }
            sc.close()
        }
        for (n in listOf(1000, 3000)) {
            val sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", ""))
            Thread.sleep(1500)
            rule.onNodeWithTag("nav_create").performClick(); waitTag("create_text"); Thread.sleep(600)
            rule.onNodeWithTag("create_text").performTextReplacement(words(n)); Thread.sleep(3000)
            val got = rule.onNodeWithTag("create_text").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text?.length
            android.util.Log.i("LONG", "typed=$n field_len=$got")
            shot(dir, "create_${n}_kb.png")
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent 111").close(); Thread.sleep(4000); shot(dir, "create_$n.png")
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input swipe 540 1800 540 700 300").close(); Thread.sleep(1500); shot(dir, "create_${n}_scrolled.png")
            sc.close()
        }
        android.util.Log.i("LONG", "done")
    }
}
