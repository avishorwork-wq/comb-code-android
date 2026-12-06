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

    private fun busy(rnd: java.util.Random, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(90 + rnd.nextInt(80), 90 + rnd.nextInt(80), 90 + rnd.nextInt(80)))
        val p = android.graphics.Paint()
        val n = w * h / 3500
        for (i in 0 until n) {
            p.color = Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360f, 0.45f + rnd.nextFloat() * 0.55f, 0.25f + rnd.nextFloat() * 0.75f))
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h; val r = w / 160f + rnd.nextFloat() * w / 14f
            if (rnd.nextBoolean()) c.drawCircle(x, y, r, p) else c.drawRect(x, y, x + r * 2, y + r * 1.5f, p)
        }
        return b
    }

    /** The upload path: the whole photo goes to decodeStill (sync read capped at 2 s, then the async still reader), no gates. */
    @Test fun still() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val rnd = java.util.Random(11)
        for ((W, H) in listOf(4000 to 3000, 1600 to 1200)) {
            val bg = busy(rnd, W, H)
            for (txt in listOf("Test", "https://getcombcode.github.io/")) for (frac in doubleArrayOf(0.02, 0.03, 0.05, 0.08, 0.11, 0.14, 0.2, 0.35)) {
                val r0 = Native.encode(txt.toByteArray(), -1, 1, 0, 12) ?: continue
                val cw = r0[0]; val ch = r0[1]
                val code = Bitmap.createBitmap(IntArray(cw * ch) { r0[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
                val pad = 28
                val sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
                Canvas(sheet).also { it.drawColor(Color.WHITE); it.drawBitmap(code, pad.toFloat(), pad.toFloat(), null) }
                val w = Math.max(24, Math.round(W * frac).toInt()); val hh = sheet.height * w / sheet.width
                val scaled = Bitmap.createScaledBitmap(sheet, w, hh, true)
                val img = bg.copy(Bitmap.Config.ARGB_8888, true)
                Canvas(img).drawBitmap(scaled, 20 + rnd.nextFloat() * (W - w - 40), 20 + rnd.nextFloat() * (H - hh - 40), null)
                val codeW = w * cw.toFloat() / (cw + 2 * pad)
                val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
                engine!!.decodePhoto(img, ScanPolicy.STILL_BUDGET_MS) { res = it; latch.countDown() }
                latch.await(40, TimeUnit.SECONDS)
                val r = res
                if (r != null && !r.ok && r.json.contains("restarted")) { val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
                android.util.Log.i("STILL", JSONObject().put("fix", true).put("img", "${W}x$H").put("payloadLen", txt.length).put("cols", cw).put("codeW", Math.round(codeW)).put("pctImgW", Math.round(codeW * 1000f / W) / 10.0).put("pxPerCol", Math.round(codeW * 10f / cw) / 10.0)
                    .put("read", r != null && r.ok && r.json.replace("\\/", "/").contains(txt)).put("ms", r?.ms ?: -1).put("err", if (r == null || r.ok) "" else r.json.take(60)).toString())
            }
        }
        sc.close()
    }
}
