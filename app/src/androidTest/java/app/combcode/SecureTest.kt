package app.combcode

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class SecureTest {
    @get:Rule val rule = createEmptyComposeRule()
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    // Vectors produced by the Python port (byte-compatible with the live site's comb-secure.html).
    private val data = "https://getcombcode.github.io/secure-test"
    private val fp = "55C1-4195-0C81-EFA1"
    private val signed = "505343020268747470733a2f2f676574636f6d62636f64652e6769746875622e696f2f7365637572652d7465737404aea41ddc2e04c1b689a6120429ef10ff5a59fccf69d4b2332edf3cae5d3eae1e4a42c4c865127b5d25a0aaa3c9321db70fe3be327b7444e26dc42bd73c52afce2f0ee01ef8dd2717e0ac92412ac1b0f124a3af803ac9690f9425e6ad0a980654be3c9f1cf91ebd3754cac413a247ca3a44041022d65292ed9eb75f835db5211c"
    private val pbkdf2 = "505343020101000927c00000fbb497a6b8e60759f81916892d4cc429ec03500fadc2aad4075ecf8820b58d31ae1fb3cc526ee30823781243523a62bb6394e95ec82dc906ea0282bb83b79b6e9f552d5bd77bdafb6f152a4cfb0513a024be57f6fd"
    private val argonSigned = "5053430203020000200001010a1d4a5fa2d59a4442a04952194cd0e5f06acfb830541b1fb5d1d403050b6881b992bebb3755c0a7b315a2072dd563b46d7fd1fa5007b59dbb9c4b852034526113c884f301dcef7157281703e58743a664060227f504aea41ddc2e04c1b689a6120429ef10ff5a59fccf69d4b2332edf3cae5d3eae1e4a42c4c865127b5d25a0aaa3c9321db70fe3be327b7444e26dc42bd73c52afce730040aa59f87a4f8f5a0e0f21b778812acdfce3efecaccf322434c91bbbca4265c3b18c281fe7b7c54b498b017f3e3269c30c9526ff09031fc365be77943e3a"

    @Test fun vectors() {
        val log = StringBuilder()
        fun chk(name: String, ok: Boolean) { log.append(name).append(if (ok) " PASS" else " FAIL").append('\n'); android.util.Log.i("SECURE", name + (if (ok) " PASS" else " FAIL")) }
        val r1 = Secure.open(hex(signed), "", null)
        chk("site-signed valid", r1.signatureValid == 1 && String(r1.bytes!!) == data && r1.signerFingerprint == fp)
        val tam = hex(signed); tam[6] = (tam[6].toInt() xor 1).toByte()
        val r2 = Secure.open(tam, "", null)
        chk("tampered rejected", r2.signatureValid == 0 && r2.bytes == null)
        val r3 = Secure.open(hex(pbkdf2), "correct horse", null)
        chk("site-pbkdf2 opens", r3.bytes != null && String(r3.bytes!!) == data)
        val r4 = Secure.open(hex(pbkdf2), "wrong", null)
        chk("wrong password rejected", r4.bytes == null && r4.err != null)
        chk("needs password", Secure.open(hex(pbkdf2), "", null).needsPassword)
        val r5 = Secure.open(hex(argonSigned), "correct horse", null)
        chk("site-argon2id+signed opens", r5.bytes != null && String(r5.bytes!!) == data && r5.signatureValid == 1 && r5.signerFingerprint == fp)
        // round trip with the app's own seal (default 128 MiB Argon2id)
        val (priv, pub) = Secure.generateSigningKey()
        val t0 = System.currentTimeMillis()
        val sealed = Secure.seal(data.toByteArray(), "pw-ok", "argon2id", priv, pub)
        val rr = Secure.open(sealed, "pw-ok", null)
        chk("app roundtrip locked+signed (" + (System.currentTimeMillis() - t0) + " ms incl. seal+open)", rr.bytes != null && String(rr.bytes!!) == data && rr.signatureValid == 1)
        val list = listOf(Issuers.Issuer("Test Issuer", Secure.fingerprint(pub)))
        val rd = SecureReader.interpret(sealed, list)
        chk("interpret locked", rd is Reading.Locked && rd.sig.state == SigInfo.VERIFIED && rd.sig.name == "Test Issuer")
        val ru = SecureReader.unlock(sealed, "pw-ok", list)
        chk("unlock ok", ru is Reading.Plain && ru.text == data)
        val rb = SecureReader.unlock(sealed, "nope", list)
        chk("unlock wrong", rb is Reading.Bad)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val iss = SecureReader.issuers(ctx)
        chk("bundled issuers loaded", iss.any { it.name == "Comb Code demo" })
        File(ctx.filesDir, "secure.log").writeText(log.toString())
        assertFalse(log.toString(), log.contains("FAIL"))
    }

    private fun shot(dir: File, name: String) {
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        FileOutputStream(File(dir, name)).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun launch(kind: String): ActivityScenario<MainActivity> {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        return ActivityScenario.launch(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "https://getcombcode.github.io/secure").putExtra("demo_secure", kind))
    }

    private var dirG: File? = null
    private fun await(tag: String, present: Boolean = true) {
        try { rule.waitUntil(45000) { (rule.onAllNodesWithTagCount(tag) > 0) == present } }
        catch (e: Throwable) { shot(dirG!!, "FAIL_" + tag + "_" + System.currentTimeMillis() % 100000 + ".png"); throw e }
    }

    @Test fun flows() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.filesDir, "secure"); dir.deleteRecursively(); dir.mkdirs(); dirG = dir
        // long plain payload (isolates payload size from signing)
        var sc0 = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("demo_feed", "https://getcombcode.github.io/" + "x".repeat(150)))
        try { await("result_card") } catch (e: Throwable) { android.util.Log.i("SECURE", "long plain FAILED") }
        Thread.sleep(800); shot(dir, "long_plain.png"); sc0.close()
        // signed, verified signer
        var sc = launch("signed")
        await("sig_badge")
        Thread.sleep(1200); shot(dir, "signed_verified.png"); sc.close()
        // tampered
        sc = launch("tampered")
        await("result_card")
        Thread.sleep(1200); shot(dir, "tampered.png"); sc.close()
        // locked + signed: sheet, wrong pw, right pw
        sc = launch("locked_signed")
        await("pw_field")
        Thread.sleep(1200); shot(dir, "locked_sheet.png")
        rule.onNodeWithTag("pw_field").performClick(); Thread.sleep(400)
        rule.onNodeWithTag("pw_field").performTextReplacement("wrongpass"); Thread.sleep(600); shot(dir, "locked_typed.png")
        rule.onNodeWithTag("pw_unlock").performClick()
        await("pw_error")
        Thread.sleep(700); shot(dir, "locked_wrong.png")
        rule.onNodeWithTag("pw_field").performTextInput("") // keep focus
        sc.close()
        sc = launch("locked_signed")
        await("pw_field")
        rule.onNodeWithTag("pw_field").performClick(); Thread.sleep(400)
        rule.onNodeWithTag("pw_field").performTextReplacement(DemoKey.PW); Thread.sleep(500)
        rule.onNodeWithTag("pw_unlock").performClick()
        await("pw_field", false)
        Thread.sleep(1500); shot(dir, "unlocked_verified.png")
        sc.close()
        android.util.Log.i("SECURE", "flows done")
    }
}
private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String): Int =
    onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
