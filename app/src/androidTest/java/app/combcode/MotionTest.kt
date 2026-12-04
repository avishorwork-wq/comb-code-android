package app.combcode

import android.content.Intent
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class MotionTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test fun motion() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.filesDir, "motion"); dir.deleteRecursively(); dir.mkdirs()
        val i = Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "https://getcombcode.github.io/")
        val sc = ActivityScenario.launch<MainActivity>(i)
        rule.mainClock.autoAdvance = false
        var n = 0
        fun frame() {
            rule.mainClock.advanceTimeBy(33)
            android.util.Log.i("MOTION", "t n=" + n + " clock=" + rule.mainClock.currentTime)
            Thread.sleep(30)
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            FileOutputStream(File(dir, "f%04d.png".format(n++))).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        repeat(150) { frame() }          // intro, hover, code appears, snap, read, card
        repeat(30) { frame() }           // hold
        rule.onNodeWithTag("nav_create").performClick()
        repeat(50) { frame() }
        rule.onNodeWithTag("nav_scan").performClick()
        repeat(50) { frame() }
        rule.onNodeWithTag("nav_create").performClick()
        repeat(30) { frame() }
        rule.onNodeWithTag("chip_Wi-Fi").performClick()
        repeat(30) { frame() }
        rule.onNodeWithTag("f_ssid").performClick(); rule.onNodeWithTag("f_ssid").performTextReplacement("Cafe Net")
        rule.onNodeWithTag("f_pass").performClick(); rule.onNodeWithTag("f_pass").performTextReplacement("secret123")
        repeat(30) { frame() }
        rule.onNodeWithTag("chip_None").performClick()
        repeat(30) { frame() }
        rule.onNodeWithTag("chip_Contact").performClick()
        repeat(30) { frame() }
        sc.close()
        val sc2 = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "WIFI:T:WPA;S:Cafe Net;P:secret123;;"))
        repeat(170) { frame() }
        android.util.Log.i("MOTION", "frames=$n")
        sc2.close()
    }
}
