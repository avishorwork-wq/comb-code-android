package app.combcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import org.json.JSONObject
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** How small can a code be in a 1280x720 analysis frame before it stops reading? Each size is run twice: through the
 *  scan loop's gates (flat, lattice, locator, budget, decode) and straight into the decoder with the full budget. */
class SizeSweepTest {
    @Test fun sweep() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val rnd = java.util.Random(7)
        val payloads = listOf("Test", "https://getcombcode.github.io/", "https://getcombcode.github.io/secure-test/0123456789abcdef-0123456789abcdef-0123456789")
        for (txt in payloads) for (w in intArrayOf(60, 80, 100, 120, 140, 170, 200, 250)) for (rep in 0..1) {
            val r0 = Native.encode(txt.toByteArray(), -1, 1, 0, 12) ?: continue
            val cw = r0[0]; val ch = r0[1]
            val code = Bitmap.createBitmap(IntArray(cw * ch) { r0[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
            val pad = 28
            val sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
            Canvas(sheet).also { it.drawColor(Color.WHITE); it.drawBitmap(code, pad.toFloat(), pad.toFloat(), null) }
            val hh = (sheet.height * w.toFloat() / sheet.width).toInt()
            val scaled = Bitmap.createScaledBitmap(sheet, w, hh, true)
            val W = 1280; val H = 720
            val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas(bmp).drawColor(0xFF808080.toInt())
            val x = 20 + rnd.nextFloat() * (W - w - 40); val y = 20 + rnd.nextFloat() * (H - hh - 40)
            Canvas(bmp).drawBitmap(scaled, x, y, null)
            val codeW = w * cw.toFloat() / (cw + 2 * pad)
            fun dec(budget: Long): Boolean {
                val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
                engine!!.decode(bmp, budget) { res = it; latch.countDown() }
                latch.await(25, TimeUnit.SECONDS)
                val r = res
                if (r != null && !r.ok && r.json.contains("restarted")) { val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
                return r != null && r.ok && r.json.contains(txt)
            }
            val direct = dec(ScanPolicy.FULL_BUDGET_MS)
            val lz = LatticeGate.score(bmp)
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            engine!!.locateGate(bmp) { gb = it; gl.countDown() }
            gl.await(5, TimeUnit.SECONDS)
            val stage = if (gb == null && lz < ScanPolicy.LATTICE_REJECT) "rejected_lattice" else "decode"
            val gated = stage == "decode" && dec(if (gb == null && lz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, false)) else ScanPolicy.budget(false, gb != null))
            android.util.Log.i("SIZE", JSONObject().put("payloadLen", txt.length).put("cols", cw).put("sheetW", w).put("codeW", Math.round(codeW)).put("pctFrameW", Math.round(codeW * 1000f / W) / 10.0).put("pxPerCol", Math.round(codeW * 10f / (cw / 1.0)) / 10.0)
                .put("boxed", gb != null).put("lz", Math.round(lz * 100.0) / 100.0).put("gated", gated).put("stage", stage).put("direct", direct).toString())
        }
        sc.close()
    }
}
