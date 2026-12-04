package app.combcode

import android.content.Intent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** Clock-logged frames of every enter/exit transition (33 ms of compose clock per frame) and light-theme screenshots. Emulator, synthetic feed, not a camera. */
class AnimTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var n = 0
    private lateinit var dir: File

    private fun frame(tag: String, scale: Boolean = true) {
        rule.mainClock.advanceTimeBy(33)
        Thread.sleep(30)
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val out = if (scale) android.graphics.Bitmap.createScaledBitmap(bmp, 360, bmp.height * 360 / bmp.width, true) else bmp
        val has = rule.onAllNodesWithTag("result_card").fetchSemanticsNodes().isNotEmpty()
        android.util.Log.i("ANIM", "$tag n=$n clock=${rule.mainClock.currentTime} card=$has")
        FileOutputStream(File(dir, "%s_%04d.png".format(tag, n++))).use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun frames(tag: String, k: Int) = repeat(k) { frame(tag) }

    @Test fun anim() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        dir = File(ctx.filesDir, "anim"); dir.deleteRecursively(); dir.mkdirs()
        val sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "https://getcombcode.github.io/"))
        rule.mainClock.autoAdvance = false
        frames("a_scan", 190)           // intro, snap, card in (card logs card=true when composed)
        frames("b_hold", 20)
        rule.onNodeWithTag("torch").performClick(); frames("c_torch_on", 12)
        rule.onNodeWithTag("torch").performClick(); frames("d_torch_off", 12)
        rule.onNodeWithText("Rescan").performClick(); frames("e_rescan", 16)
        frames("f_after_rescan", 20)
        rule.onNodeWithTag("nav_create").performClick(); frames("g_create_in", 16)
        rule.onNodeWithTag("chip_Wi-Fi").performClick(); frames("h_type_wifi", 16)
        rule.onNodeWithTag("chip_Text or link").performClick(); frames("i_type_text", 16)
        rule.onNodeWithTag("create_text").performTextReplacement("x".repeat(5000)); frames("j_counter_over", 16)
        rule.onNodeWithTag("create_text").performTextReplacement("https://getcombcode.github.io/"); frames("k_counter_ok", 12)
        rule.onNodeWithText("Lock with password").performClick(); frames("l_lock_on", 16)
        rule.onNodeWithText("Sign").performClick(); frames("m_sign_on", 16)
        sc.close()
    }

    @Test fun light() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        dir = File(ctx.filesDir, "light"); dir.deleteRecursively(); dir.mkdirs()
        fun launch(vararg e: Pair<String, String>): ActivityScenario<MainActivity> {
            val i = Intent(ctx, MainActivity::class.java).putExtra("demo_theme", "light")
            e.forEach { i.putExtra(it.first, it.second) }
            return ActivityScenario.launch(i)
        }
        var sc = launch("demo_feed" to "https://getcombcode.github.io/"); rule.mainClock.autoAdvance = false
        frames("l1_idle", 40); frame("l1_idle", false)
        frames("l2_card", 170); frame("l2_card", false)
        rule.onNodeWithTag("nav_create").performClick(); frames("l3_create", 40); frame("l3_create", false)
        rule.onNodeWithTag("chip_Wi-Fi").performClick(); frames("l4_wifi", 30); frame("l4_wifi", false)
        rule.onNodeWithTag("chip_Text or link").performClick(); frames("l5_text", 30)
        rule.onNodeWithText("Lock with password").performClick(); frames("l6_lock", 30); frame("l6_lock", false)
        sc.close()
        sc = launch("demo_feed" to "https://getcombcode.github.io/secure", "demo_secure" to "tampered"); rule.mainClock.autoAdvance = false
        frames("l7_tampered", 190); frame("l7_tampered", false)
        sc.close()
        sc = launch("demo_feed" to "WIFI:T:WPA;S:Cafe Net;P:secret123;;"); rule.mainClock.autoAdvance = false
        frames("l8_wifi", 190); frame("l8_wifi", false)
        sc.close()
        sc = launch("demo_feed" to "", "demo_result" to "word0 word1 ".repeat(120)); rule.mainClock.autoAdvance = false
        frames("l9_long", 190); frame("l9_long", false)
        sc.close()
        android.util.Log.i("ANIM", "light done")
    }
}
