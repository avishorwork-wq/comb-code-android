package app.combcode

import android.graphics.*
import android.os.SystemClock
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.*

/**
 * Bracket tracking on a MOVING, SKEWED synthetic code through the real WebView locator and the real QuadTracker.
 * Emulator + synthetic frames: measures our pipeline latency and tracker error, NOT camera capture/ISP/display latency.
 */
class TrackTest {
    private val W = 1280; private val H = 720
    private lateinit var sheet: Bitmap
    private val sw get() = sheet.width.toFloat(); private val sh get() = sheet.height.toFloat()

    data class Pose(val cx: Float, val cy: Float, val s: Float, val rot: Float, val tilt: Float)

    /** corners of the code sheet in the frame for a pose: scale, rotation, and a trapezoid (top edge narrower by tilt) */
    private fun corners(p: Pose): FloatArray {
        val w = 340f * p.s; val h = w * sh / sw
        val pts = floatArrayOf(-w / 2, -h / 2, w / 2, -h / 2, w / 2, h / 2, -w / 2, h / 2)
        val r = Math.toRadians(p.rot.toDouble()); val c = cos(r).toFloat(); val sn = sin(r).toFloat()
        val out = FloatArray(8)
        for (i in 0..3) {
            var x = pts[2 * i]; var y = pts[2 * i + 1]
            val k = 1f - p.tilt * (if (y < 0) 0.5f else -0.0f) * 0.9f   // top corners pulled in
            x *= if (y < 0) (1f - p.tilt) else 1f
            y *= (1f - p.tilt * 0.25f)
            out[2 * i] = p.cx + x * c - y * sn; out[2 * i + 1] = p.cy + x * sn + y * c
        }
        return out
    }
    private fun render(p: Pose): Bitmap {
        val bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm); c.drawColor(0xFF33383F.toInt())
        val m = Matrix(); m.setPolyToPoly(floatArrayOf(0f, 0f, sw, 0f, sw, sh, 0f, sh), 0, corners(p), 0, 4)
        c.drawBitmap(sheet, m, Paint(Paint.FILTER_BITMAP_FLAG)); return bm
    }
    private fun centroid(q: FloatArray, n: Int = 4): Pair<Float, Float> { var x = 0f; var y = 0f; for (i in 0 until n) { x += q[2 * i]; y += q[2 * i + 1] }; return x / n to y / n }

    private val scen: Map<String, (Float) -> Pose> = mapOf(
        "pan_skew" to { t -> Pose(300f + 400f * t, 360f + 50f * sin(t * 3f), 1f, 12f, 0.18f) },
        "stop_skew" to { t -> Pose(300f + 400f * min(t, 1.0f), 360f, 1f, 10f, 0.15f) },
        "reverse_skew" to { t -> Pose(500f + 400f * (0.8f - abs(t - 0.8f)), 360f, 1f, -8f, 0.2f) },
        "straight_pan" to { t -> Pose(300f + 400f * t, 360f, 1f, 0f, 0f) },
        "tilt_sweep" to { t -> Pose(640f, 360f, 1f, 5f + 6f * t, min(0.05f + 0.15f * t, 0.35f)) }
    )

    @Test fun track() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.filesDir, "track"); dir.deleteRecursively(); dir.mkdirs()
        val r = Native.encode("https://getcombcode.github.io/secure".toByteArray(), -1, 1, 0, 12)!!
        val cw = r[0]; val ch = r[1]
        val code = Bitmap.createBitmap(IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
        val pad = maxOf(cw, ch) / 6
        sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
        Canvas(sheet).apply { drawColor(Color.WHITE); drawBitmap(code, pad.toFloat(), pad.toFloat(), null) }
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val eng = engine!!

        for ((name, f) in scen) {
            // initial read of the first pose
            val b0 = render(f(0f)); val latch0 = CountDownLatch(1); var res: ReaderEngine.Result? = null
            eng.decode(b0) { res = it; latch0.countDown() }; latch0.await(20, TimeUnit.SECONDS)
            val rq = res?.takeIf { it.ok }?.let { quadOf(it.json, W, H) }
            if (rq == null) { android.util.Log.i("TRACK", "$name initial read failed: ${res?.json?.take(60)}"); continue }
            val tc = corners(f(0f))
            android.util.Log.i("TRACK", "$name read quad=${rq.take(8).map { it.roundToInt() }} truthSheet=${tc.map { it.roundToInt() }}")
            val off = QuadTracker(false); val on = QuadTracker(true)
            off.start(rq); on.start(rq)
            data class S(val t2: Long, val tCap: Long, val qOff: FloatArray?, val qOn: FloatArray?)
            val samples = java.util.Collections.synchronizedList(ArrayList<S>())
            val start = SystemClock.elapsedRealtime()
            var frameImg: Bitmap? = null
            var saved = false; var nullBoxes = 0
            val total = if (name == "tilt_sweep") 1500L else 1600L
            var k = 0; var nCalls = 0
            while (SystemClock.elapsedRealtime() - start < total) {
                // keep-latest at 30 fps: next frame boundary
                val tCap = SystemClock.elapsedRealtime() - start
                val bm = render(f(tCap / 1000f))
                val latch = CountDownLatch(1)
                eng.onBox = { b ->
                    val t2 = SystemClock.elapsedRealtime() - start
                    if (b == null) nullBoxes++
                    if (b != null) {
                        val lat = (t2 - tCap).toFloat()
                        val a = off.update(b, tCap); val c = on.update(b, tCap, lat)
                        samples.add(S(t2, tCap, a, c))
                    }
                    latch.countDown()
                }
                eng.locate(bm); if (!latch.await(2, TimeUnit.SECONDS)) android.util.Log.i("TRACK", "$name locate timeout at $tCap"); nCalls++
                if (!saved && tCap > 700) { saved = true; frameImg = bm; saveOverlay(File(dir, "${name}_overlay.png"), bm, samples.lastOrNull()?.qOff, f((samples.lastOrNull()?.t2 ?: tCap) / 1000f), rq, tc) }
                k++
                val next = ((tCap / 33) + 1) * 33
                val wait = next - (SystemClock.elapsedRealtime() - start); if (wait > 0) Thread.sleep(wait)
            }
            android.util.Log.i("TRACK", "$name calls=$nCalls nullBoxes=$nullBoxes samples=${samples.size}")
            // metrics
            fun eval(sel: (S) -> FloatArray?, label: String) {
                val errs = ArrayList<Float>(); val lags = ArrayList<Float>(); var maxAfterStop = 0f
                val rc = centroid(rq); val c0 = centroid(tc)
                for (s in samples) {
                    val q = sel(s) ?: continue
                    val dc = centroid(q)
                    val dx = dc.first - rc.first; val dy = dc.second - rc.second
                    fun truthD(tt: Float): Pair<Float, Float> { val c = centroid(corners(f(tt))); return (c.first - c0.first) to (c.second - c0.second) }
                    val tr = truthD(s.t2 / 1000f)
                    val e = hypot(dx - tr.first, dy - tr.second); errs.add(e)
                    var best = 0f; var bd = Float.MAX_VALUE
                    var tau = 0f; while (tau <= 400f) { val tt = truthD(max(0f, (s.t2 - tau) / 1000f)); val d = hypot(dx - tt.first, dy - tt.second); if (d < bd) { bd = d; best = tau }; tau += 5f }
                    lags.add(best)
                    if (name == "stop_skew" && s.t2 > 1000) maxAfterStop = max(maxAfterStop, hypot(dx - tr.first, dy - tr.second))
                }
                val srt = errs.sorted(); val ls = lags.sorted()
                android.util.Log.i("TRACK", "RESULT $name $label n=${errs.size} errpx mean=${"%.1f".format(errs.average())} p95=${"%.1f".format(srt.getOrElse((srt.size * 0.95).toInt()) { 0f })} max=${"%.1f".format(srt.lastOrNull() ?: 0f)} lagms mean=${"%.0f".format(lags.average())} p95=${"%.0f".format(ls.getOrElse((ls.size * 0.95).toInt()) { 0f })} afterStopMaxErr=${"%.1f".format(maxAfterStop)}")
            }
            eval({ it.qOff }, "noPredict"); eval({ it.qOn }, "predict")
            val lat = samples.map { it.t2 - it.tCap }.sorted()
            android.util.Log.i("TRACK", "LOCATOR $name frame->box ms median=${lat.getOrElse(lat.size / 2) { 0 }} p95=${lat.getOrElse((lat.size * 0.95).toInt()) { 0 }} fps=${"%.1f".format(samples.size * 1000f / total)}")
        }
        sc.close()
        android.util.Log.i("TRACK", "done")
    }

    private fun saveOverlay(f: File, bm: Bitmap, disp: FloatArray?, pose: Pose, rq: FloatArray, tc: FloatArray) {
        val o = bm.copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(o)
        fun poly(q: FloatArray, col: Int, w: Float) { val p = Paint().apply { color = col; style = Paint.Style.STROKE; strokeWidth = w; isAntiAlias = true }
            val pa = Path(); pa.moveTo(q[0], q[1]); for (i in 1..3) pa.lineTo(q[2 * i], q[2 * i + 1]); pa.close(); c.drawPath(pa, p) }
        poly(corners(pose), 0xFFFF3030.toInt(), 3f)   // red: ground truth of the sheet right now
        if (disp != null) poly(disp, 0xFF30FF60.toInt(), 5f)  // green: displayed bracket quad
        FileOutputStream(f).use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
