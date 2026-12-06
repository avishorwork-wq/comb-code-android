package app.combcode.widget

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import app.combcode.Secure
import app.combcode.SigningKey
import org.junit.Assert.*
import org.junit.Test

class WidgetSecureTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val text = "https://getcombcode.github.io/widget-check"
    private fun chk(n: String, ok: Boolean) { Log.i("WSEC", n + if (ok) " PASS" else " FAIL"); assertTrue(n, ok) }

    @Test fun modes() {
        val fp = Secure.fingerprint(SigningKey.get(ctx).second)
        WidgetStore.set(ctx, 9001, WidgetStore.PLAIN, "")
        chk("plain is the raw text", String(WidgetStore.payload(ctx, 9001, text)) == text)

        WidgetStore.set(ctx, 9002, WidgetStore.SIGNED, "")
        val s = Secure.open(WidgetStore.payload(ctx, 9002, text), "", null)
        chk("signed verifies with this device key", s.signatureValid == 1 && String(s.bytes!!) == text && s.signerFingerprint == fp)
        val bad = WidgetStore.payload(ctx, 9002, text); bad[bad.size / 2] = (bad[bad.size / 2].toInt() xor 1).toByte()
        chk("signed tamper rejected", Secure.open(bad, "", null).bytes == null)

        WidgetStore.set(ctx, 9003, WidgetStore.LOCKED, "pw-one")
        val l = WidgetStore.payload(ctx, 9003, text)
        chk("locked asks for the password", Secure.open(l, "", null).needsPassword)
        chk("locked wrong password rejected", Secure.open(l, "nope", null).bytes == null)
        chk("locked right password opens", String(Secure.open(l, "pw-one", null).bytes!!) == text)
        chk("password not stored in clear", !ctx.getSharedPreferences("widgets", 0).all.values.any { it.toString().contains("pw-one") })
        chk("text not in locked payload", !String(l, Charsets.ISO_8859_1).contains("widget-check"))

        WidgetStore.set(ctx, 9004, WidgetStore.BOTH, "pw-two")
        val b = Secure.open(WidgetStore.payload(ctx, 9004, text), "pw-two", null)
        chk("both: opens and signature valid", b.signatureValid == 1 && String(b.bytes!!) == text && b.signerFingerprint == fp)

        chk("each mode renders a code", listOf(9001, 9002, 9003, 9004).all { Code.renderCells(WidgetStore.payload(ctx, it, text)) != null })
    }

    @Test fun widgetsAreIndependent() {
        WidgetStore.set(ctx, 9011, WidgetStore.PLAIN, ""); WidgetStore.set(ctx, 9012, WidgetStore.LOCKED, "pw")
        chk("morph plain", Morph.run(ctx, "first widget", null, 9011))
        chk("morph locked", Morph.run(ctx, "second widget", null, 9012))
        val a = Code.load(ctx, 9011); val b = Code.load(ctx, 9012)
        chk("pictures differ per widget", !a.sameAs(b))
        val a2 = Code.renderCells("first widget")!!.bmp
        chk("plain widget picture is its own text", a.sameAs(a2))
        WidgetStore.forget(ctx, 9011)
        chk("forget clears mode", WidgetStore.mode(ctx, 9011) == WidgetStore.PLAIN && WidgetStore.mode(ctx, 9012) == WidgetStore.LOCKED)
    }
}
