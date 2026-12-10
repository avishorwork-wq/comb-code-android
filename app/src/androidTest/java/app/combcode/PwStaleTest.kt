package app.combcode

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

/** Changes the Create password and measures how long the preview keeps showing the old code. Dummy passwords only. */
class PwStaleTest {
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) { android.util.Log.i("PWS", s) }

    private fun hash(): Int {
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        val x0 = b.width / 4; val x1 = b.width * 3 / 4; val y0 = b.height * 15 / 100; val y1 = b.height * 40 / 100
        val px = IntArray((x1 - x0) * (y1 - y0)); b.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
        return px.contentHashCode()
    }

    private fun waitChange(from: Int, limitMs: Long): Long {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < limitMs) { rule.waitForIdle(); if (hash() != from) return System.currentTimeMillis() - t0; Thread.sleep(40) }
        return -1
    }

    @Test fun staleWindow() {
        rule.setContent { CreateScreen() }
        rule.waitForIdle(); Thread.sleep(1500)
        val h0 = hash()
        rule.onNodeWithText("Lock with password").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-AAAA-1111")
        val tA = waitChange(h0, 30000)
        log("first password: preview changed after " + tA + " ms")
        Thread.sleep(1500); val hA = hash()
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-BBBB-2222")
        val tB = waitChange(hA, 30000)
        log("second password: preview still the old code for " + tB + " ms")
        Thread.sleep(1500); val hB = hash()
        log("two different passwords give different previews: " + (hA != hB))
        // third change quickly after the second, while it may still be sealing
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-CCCC-3333")
        Thread.sleep(200)
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-DDDD-4444")
        val tD = waitChange(hB, 30000)
        log("two quick changes: preview first differs after " + tD + " ms")
        Thread.sleep(4000); val hD = hash()
        log("settled preview differs from previous: " + (hD != hB))
        // same value, protection check with each password
        val raw = "https://example.com/dummy".toByteArray()
        val s1 = Secure.seal(raw, "dummy-pass-AAAA-1111", "argon2id", null, null)
        val s2 = Secure.seal(raw, "dummy-pass-BBBB-2222", "argon2id", null, null)
        fun ok(p: ByteArray, pw: String) = Secure.open(p, pw, null).let { it.bytes != null && String(it.bytes!!) == String(raw) }
        log("seal A opens with A=" + ok(s1, "dummy-pass-AAAA-1111") + " with B=" + ok(s1, "dummy-pass-BBBB-2222"))
        log("seal B opens with B=" + ok(s2, "dummy-pass-BBBB-2222") + " with A=" + ok(s2, "dummy-pass-AAAA-1111"))
        val t = System.currentTimeMillis(); Secure.seal(raw, "dummy-pass-AAAA-1111", "argon2id", null, null); log("one seal takes " + (System.currentTimeMillis() - t) + " ms here")
    }
}
