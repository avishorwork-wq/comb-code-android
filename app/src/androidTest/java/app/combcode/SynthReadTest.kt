package app.combcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import org.json.JSONObject
import org.junit.Test
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/** End-to-end read measurement on freshly rendered codes over synthetic backgrounds, walked through the exact
 *  scan-loop gate sequence (flat -> lattice -> locator -> budget -> decode). Complements the golden-set walk,
 *  whose legacy scenes only exercise the gates. */
class SynthReadTest {
    private fun busyBg(rnd: java.util.Random, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(90 + rnd.nextInt(80), 90 + rnd.nextInt(80), 90 + rnd.nextInt(80)))
        val p = Paint()
        for (i in 0 until 260) {
            p.color = Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360f, 0.45f + rnd.nextFloat() * 0.55f, 0.25f + rnd.nextFloat() * 0.75f))
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h; val r = 8f + rnd.nextFloat() * 90f
            if (rnd.nextBoolean()) c.drawCircle(x, y, r, p) else c.drawRect(x, y, x + r * 2, y + r * 1.5f, p)
        }
        return b
    }

    @Test fun synth() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val rnd = java.util.Random(20261206)
        val al = "abcdefghijklmnopqrstuvwxyz0123456789/.:"
        var n = 0; var read = 0; var wrong = 0; var boxed = 0; var latN = 0
        for (cw0 in intArrayOf(640, 640, 0)) for (pl in listOf("https://getcombcode.github.io/secure", "clean-control-0123456789")) {
            val r0 = Native.encode(pl.toByteArray(), -1, 1, 0, 12)
            if (r0 != null) {
                val cw = r0[0]; val ch = r0[1]
                val px = IntArray(cw * ch) { r0[2 + it] or 0xFF000000.toInt() }
                val code = Bitmap.createBitmap(px, cw, ch, Bitmap.Config.ARGB_8888)
                val sheet = Bitmap.createBitmap(cw + 56, ch + 56, Bitmap.Config.ARGB_8888)
                val cs = Canvas(sheet); cs.drawColor(Color.WHITE); cs.drawBitmap(code, 28f, 28f, null)
                val frame = if (cw0 == 0) sheet else {
                    val sh = (sheet.height * cw0.toFloat() / sheet.width).toInt()
                    val sc2 = Bitmap.createScaledBitmap(sheet, cw0, sh, true)
                    val o = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                    val oc = Canvas(o); oc.drawColor(0xFF333840.toInt()); oc.drawBitmap(sc2, (1080 - cw0) / 2f, 500f, null); o
                }
                val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
                engine!!.decode(frame, ScanPolicy.FULL_BUDGET_MS) { res = it; latch.countDown() }
                latch.await(20, TimeUnit.SECONDS)
                val r = res
                android.util.Log.i("SYNR_CTRL", JSONObject().put("pl", pl.length).put("w", cw0).put("src", "${sheet.width}x${sheet.height}").put("read", r != null && r.ok).put("ms", r?.ms ?: -1)
                    .put("err", if (r == null || r.ok) "" else r.json.take(120)).toString())
            }
        }
        for (bgKind in 0..1) for (w in intArrayOf(150, 250, 350, 500, 700)) for (rep in 0..2) {
            var txt = ""; val len = 10 + rnd.nextInt(30)
            for (i in 0 until len) txt += al[rnd.nextInt(al.length)]
            val r0 = Native.encode(txt.toByteArray(), -1, 1, 0, 12) ?: continue
            val cw = r0[0]; val ch = r0[1]
            val px = IntArray(cw * ch) { r0[2 + it] or 0xFF000000.toInt() }
            val code = Bitmap.createBitmap(px, cw, ch, Bitmap.Config.ARGB_8888)
            val pad = 28
            val sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
            val cs = Canvas(sheet); cs.drawColor(Color.WHITE); cs.drawBitmap(code, pad.toFloat(), pad.toFloat(), null)
            val hh = (sheet.height * w.toFloat() / sheet.width).toInt()
            val scaled = Bitmap.createScaledBitmap(sheet, w, hh, true)
            val W = 1280; val H = 720
            val bmp = if (bgKind == 0) busyBg(rnd, W, H) else Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(0xFF808080.toInt()) }
            val cx = w / 2f + 20 + rnd.nextFloat() * (W - w - 40); val cy = hh / 2f + 20 + rnd.nextFloat() * (H - hh - 40)
            Canvas(bmp).drawBitmap(scaled, cx - w / 2f, cy - hh / 2f, null)
            n++
            val ts = System.currentTimeMillis()
            if (CodeLike.flat(bmp)) {
                android.util.Log.i("SYNR", JSONObject().put("bg", bgKind).put("w", w).put("flat", true).put("rejected", "flat").put("read", false).put("ms", 0).toString()); continue
            }
            val lz = LatticeGate.score(bmp)
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            engine!!.locateGate(bmp) { gb = it; gl.countDown() }
            gl.await(5, TimeUnit.SECONDS)
            if (gb != null) boxed++
            if (gb == null && lz < ScanPolicy.LATTICE_REJECT) {
                latN++
                android.util.Log.i("SYNR", JSONObject().put("bg", bgKind).put("w", w).put("lz", lz.toDouble()).put("boxed", false).put("rejected", "lattice").put("read", false).put("ms", System.currentTimeMillis() - ts).toString()); continue
            }
            val budget = if (gb == null && lz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, false)) else ScanPolicy.budget(false, gb != null)
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, budget) { res = it; latch.countDown() }
            latch.await(20, TimeUnit.SECONDS)
            val r = res
            val got = r != null && r.ok
            val match = got && r!!.json.contains(txt)
            if (got) read++
            if (got && !match) wrong++
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            android.util.Log.i("SYNR", JSONObject().put("bg", bgKind).put("w", w).put("lz", lz.toDouble()).put("boxed", gb != null).put("budget", budget).put("read", got).put("match", match).put("cut", stopped)
                .put("err", if (r == null || r.ok) "" else r!!.json.take(100)).put("ms", System.currentTimeMillis() - ts).toString())
        }
        android.util.Log.i("SYNR_SUMMARY", JSONObject().put("scenes", n).put("reads", read).put("wrong", wrong).put("boxed", boxed).put("lattice_rejects", latN).toString())
        sc.close()
    }
}
