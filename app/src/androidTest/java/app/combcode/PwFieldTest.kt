package app.combcode

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class PwFieldTest {
    @get:Rule val rule = createComposeRule()
    private fun chk(name: String, ok: Boolean, info: String = "") { android.util.Log.i("PWF", (if (ok) "PASS " else "FAIL ") + name + " " + info) }

    @Test fun longPassword() {
        var pwd by mutableStateOf("")
        rule.setContent {
            Box(Modifier.fillMaxWidth().padding(22.dp)) {
                CreatePasswordField(pwd, { pwd = it }, TextFieldDefaults.colors(), Color(0xFF8AB4F8)) { pwd = Secure.generatePassphrase() }
            }
        }
        val f = rule.onNodeWithTag("create_pw")
        val h0 = f.fetchSemanticsNode().size.height
        val long = Secure.generatePassphrase() + "-" + Secure.generatePassphrase() + "-" + Secure.generatePassphrase() + "-" + Secure.generatePassphrase()
        f.performTextInput(long)
        rule.waitForIdle()
        val got = f.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        chk("every character kept", got == long, "len=" + long.length + " got=" + got.length)
        val n = f.fetchSemanticsNode()
        chk("wraps in place, within the screen width", n.size.height > h0 && n.boundsInRoot.right <= rule.onRoot().fetchSemanticsNode().boundsInRoot.right + 1, "h0=" + h0 + " h=" + n.size.height + " bounds=" + n.boundsInRoot)
        // caret to the middle, type there
        n.config[SemanticsActions.SetSelection].action?.invoke(long.length / 2, long.length / 2, false)
        rule.waitForIdle()
        f.performTextInput("XYZ")
        rule.waitForIdle()
        val want = long.substring(0, long.length / 2) + "XYZ" + long.substring(long.length / 2)
        chk("edit in the middle", f.fetchSemanticsNode().config[SemanticsProperties.EditableText].text == want)
        // caret to the start, still all there
        f.fetchSemanticsNode().config[SemanticsActions.SetSelection].action?.invoke(0, 0, false)
        rule.waitForIdle()
        chk("caret at start, text intact", f.fetchSemanticsNode().config[SemanticsProperties.EditableText].text == want)
        chk("generate button still shown", rule.onNodeWithTag("create_pw_generate").isDisplayed())
        f.performTextReplacement("a\nb")
        rule.waitForIdle()
        chk("no line breaks in a password", f.fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "ab")
        f.performTextReplacement(long)
        rule.waitForIdle()
        val img = rule.onRoot().captureToImage().asAndroidBitmap()
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        ctx.openFileOutput("pw.png", 0).use { img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
