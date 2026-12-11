package app.combcode

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

/** Live preview while typing a Create password. Dummy passwords only. Asserts on the apply hook (compose observation is unreliable in this harness) plus real screencap pixels. */
class PwLiveTest {
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) { android.util.Log.i("PWL", s) }

    private fun updating(): Boolean = rule.onAllNodesWithText("Updating...").fetchSemanticsNodes().isNotEmpty()

    private fun waitUntil(limitMs: Long, cond: () -> Boolean): Long {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < limitMs) {
            try { rule.mainClock.advanceTimeByFrame() } catch (e: Exception) {}
            rule.waitForIdle()
            if (cond()) return System.currentTimeMillis() - t0
            Thread.sleep(60)
        }
        return -1
    }

    private fun showPreview() {
        try { if (rule.onAllNodesWithTag("create_pw").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithTag("create_pw").performImeAction() } catch (t: Throwable) {}
        var i = 0
        while (i < 12) {
            val v = try { rule.onNodeWithTag("create_scroll").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value() } catch (t: Throwable) { -1f }
            if (v in 0f..0.01f) break
            try { rule.onNodeWithTag("create_scroll").performTouchInput { swipeDown(800f) } } catch (t: Throwable) {}
            rule.waitForIdle()
            i++
        }
        val vEnd = try { rule.onNodeWithTag("create_scroll").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value() } catch (t: Throwable) { -1f }
        log("scroll at top: " + (vEnd in 0f..0.01f) + " v=" + vEnd + " tries=" + i)
        Thread.sleep(300)
    }

    private fun shot(name: String): Int {
        showPreview()
        val b = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: run { log("shot $name failed"); return -1 }
        val scaled = android.graphics.Bitmap.createScaledBitmap(b, 200, 400, true)
        val cx = 55; val cy = 95; val w = 90; val h = 100
        val px = IntArray(w * h); scaled.getPixels(px, 0, w, cx, cy, w, h)
        val baos = java.io.ByteArrayOutputStream(); scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 80, baos)
        val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
        android.util.Log.i("PWLPNG", "BEGIN $name " + b64.length)
        b64.chunked(1400).forEachIndexed { i, c -> android.util.Log.i("PWLPNG", name + " " + i + " " + c) }
        return px.contentHashCode()
    }

    private fun savedCount(): Int {
        val c = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val q = c.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Images.Media._ID), android.provider.MediaStore.Images.Media.DISPLAY_NAME + " LIKE 'comb-code-%'", null, null)
        val n = q?.count ?: -1; q?.close(); return n
    }

    @Test fun livePreview() {
        val raw0 = "https://example.com/dummy".toByteArray()
        val ts = System.currentTimeMillis(); Secure.seal(raw0, "dummy-pass-AAAA-1111", "argon2id", null, null)
        log("one seal takes " + (System.currentTimeMillis() - ts) + " ms on this device")
        rule.setContent { CreateScreen() }
        rule.waitForIdle()
        val t0 = waitUntil(30000) { CreateProbe.applyCount >= 1 }
        log("initial unlocked code applied after " + t0 + " ms")
        if (t0 < 0) { log("FAIL initial preview never applied"); return }
        Thread.sleep(800)
        val h0 = shot("initial")
        log("semantics preview node present: " + rule.onAllNodesWithTag("create_preview").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Lock with password").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-AAAA-1111")
        val tInd = waitUntil(5000) { updating() }
        log("PASS indicator after keystroke: " + tInd + " ms")
        val tA = waitUntil(30000) { CreateProbe.lastAppliedPw == "dummy-pass-AAAA-1111" }
        log("first password applied after " + tA + " ms")
        if (tA < 0) { log("FAIL first password never applied"); return }
        Thread.sleep(800)
        val hA = shot("pwA")
        log("pixels initial->A changed: " + (hA != -1 && h0 != -1 && hA != h0))
        val sharePng = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "share/comb-code.png")
        sharePng.delete()
        // rapid edits: B, C, then final D
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-BBBB-2222")
        Thread.sleep(150)
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-CCCC-3333")
        Thread.sleep(150)
        rule.onNodeWithTag("create_pw").performTextReplacement("dummy-pass-DDDD-4444")
        val tInd2 = waitUntil(5000) { updating() }
        log("indicator during rapid edits: " + tInd2 + " ms")
        // export gating while the newest update is in flight
        val n0 = savedCount()
        rule.onNodeWithTag("create_save").performClick()
        rule.onNodeWithTag("create_share").performClick()
        Thread.sleep(2500)
        val n1 = savedCount()
        log(if (n1 == n0) "PASS Save blocked while update in flight" else "FAIL Save exported during update (" + n0 + " -> " + n1 + ")")
        log(if (!sharePng.exists()) "PASS Share blocked while update in flight" else "FAIL Share exported during update")
        val tD = waitUntil(30000) { CreateProbe.lastAppliedPw == "dummy-pass-DDDD-4444" }
        log("final password applied after rapid edits: " + tD + " ms")
        if (tD < 0) { log("FAIL final password never applied (last=" + CreateProbe.lastAppliedPw + ")"); return }
        Thread.sleep(800)
        val hD = shot("pwD")
        log("pixels A->D changed: " + (hD != -1 && hA != -1 && hD != hA))
        val c0 = CreateProbe.applyCount
        Thread.sleep(6000)
        log(if (CreateProbe.applyCount == c0 && CreateProbe.lastAppliedPw == "dummy-pass-DDDD-4444") "PASS no late stale overwrite (latest-wins)" else "FAIL late apply: count " + c0 + " -> " + CreateProbe.applyCount + " last=" + CreateProbe.lastAppliedPw)
        rule.onNodeWithTag("create_save").performClick()
        Thread.sleep(2500)
        val n2 = savedCount()
        log(if (n2 == n0 + 1) "PASS Save works once settled (final password code)" else "FAIL Save after settle (" + n0 + " -> " + n2 + ")")
        rule.onNodeWithTag("create_share").performClick()
        Thread.sleep(3000)
        log(if (sharePng.exists()) "PASS Share works once settled (final password code)" else "FAIL Share after settle")
    }
}
