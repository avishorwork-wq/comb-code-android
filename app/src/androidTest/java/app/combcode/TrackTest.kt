package app.combcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import org.json.JSONObject
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Follows a read code through a rotating, sliding, tilting sequence of camera-size frames and compares the outline with the true position. */
class TrackTest {
    private fun pose(cx: Float, cy: Float, w: Float, h: Float, ang: Double, tilt: Double): FloatArray {
        val c = Math.cos(ang); val s = Math.sin(ang)
        val pts = arrayOf(floatArrayOf(-w / 2, -h / 2), floatArrayOf(w / 2, -h / 2), floatArrayOf(w / 2, h / 2), floatArrayOf(-w / 2, h / 2))
        val o = FloatArray(8)
        for (i in 0..3) { val k = 1 + tilt * (if (pts[i][1] < 0) -1 else 1) * 0.5; val x = pts[i][0] * k; val y = pts[i][1].toDouble()
            o[2 * i] = (cx + x * c - y * s).toFloat(); o[2 * i + 1] = (cy + x * s + y * c).toFloat() }
        return o
    }

    @Test fun track() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val r0 = Native.encode("Hello, Comb!".toByteArray(), -1, 1, 0, 12)!!
        val cw = r0[0]; val ch = r0[1]
        val code = Bitmap.createBitmap(IntArray(cw * ch) { r0[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
        val pad = 28
        val sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
        Canvas(sheet).also { it.drawColor(Color.WHITE); it.drawBitmap(code, pad.toFloat(), pad.toFloat(), null) }
        val src = floatArrayOf(0f, 0f, sheet.width.toFloat(), 0f, sheet.width.toFloat(), sheet.height.toFloat(), 0f, sheet.height.toFloat())
        val W = 1280; val H = 720
        val sw = 330f; val sh = sw * sheet.height / sheet.width
        fun frame(p: FloatArray): Bitmap {
            val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(205, 205, 205))
            val m = Matrix(); m.setPolyToPoly(src, 0, p, 0, 4)
            c.drawBitmap(sheet, m, Paint(Paint.FILTER_BITMAP_FLAG)); return b
        }
        for ((dth, dx, tl) in listOf(Triple(1.0, 5f, 0.0), Triple(2.0, 8f, 0.0), Triple(3.0, 12f, 0.0), Triple(2.0, 12f, 0.02), Triple(5.0, 12f, 0.0))) {
            var ang = 0.0; var cx = 420f; var cy = 300f; var tilt = 0.0
            val p0 = pose(cx, cy, sw, sh, ang, tilt)
            val f0 = frame(p0)
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(f0, 6000) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val rr = res
            if (rr == null || !rr.ok) { android.util.Log.i("TRACK", JSONObject().put("dth", dth).put("dx", dx).put("tilt", tl).put("read", false).toString()); continue }
            val q10 = quadOf(rr.json, W, H)!!
            val codeW = Math.hypot((q10[2] - q10[0]).toDouble(), (q10[3] - q10[1]).toDouble())
            engine!!.trackStart(rr.json)
            val old = QuadTracker(predict = false); old.start(q10)
            val lead = QuadLead(); var eLag = 0.0; var eLead = 0.0; var eNew = 0.0; var eOld = 0.0; var mNew = 0.0; var mOld = 0.0; var n = 0; var lost = 0; var msSum = 0L; var msMax = 0L
            for (i in 1..30) {
                ang += dth * Math.PI / 180; cx += dx; cy += dx * 0.3f; tilt += tl
                val pi = pose(cx, cy, sw, sh, ang, tilt)
                val fr = frame(pi)
                val m = Matrix(); m.setPolyToPoly(p0, 0, pi, 0, 4)
                val tq = FloatArray(8) { q10[it] }; m.mapPoints(tq)
                val tt = System.currentTimeMillis()
                val l2 = CountDownLatch(1); var nq: FloatArray? = null; var lo = false
                engine!!.track(fr) { q, l -> nq = q; lo = l; l2.countDown() }
                l2.await(10, TimeUnit.SECONDS)
                val dt = System.currentTimeMillis() - tt; msSum += dt; msMax = maxOf(msMax, dt)
                val gl = CountDownLatch(1); var gb: FloatArray? = null
                engine!!.locateGate(fr, notify = false) { gb = it; gl.countDown() }
                gl.await(5, TimeUnit.SECONDS)
                var oq: FloatArray? = null
                gb?.let { b -> oq = old.update(b, i * 66L) }
                fun err(a: FloatArray?): Double { if (a == null) return 1.0; var s = 0.0; for (k in 0..3) s += Math.hypot((a[2 * k] - tq[2 * k]).toDouble(), (a[2 * k + 1] - tq[2 * k + 1]).toDouble()); return s / 4 / codeW }
                if (nq != null) {
                    val tc = i * 66L
                    val rq = nq!!
                    val lq = lead.update(rq, tc, tc + dt)
                    val f = dt / 66.0
                    val pd = pose(cx + dx * f.toFloat(), cy + dx * 0.3f * f.toFloat(), sw, sh, ang + dth * Math.PI / 180 * f, tilt + tl * f)
                    val md = Matrix(); md.setPolyToPoly(p0, 0, pd, 0, 4)
                    val td = FloatArray(8) { q10[it] }; md.mapPoints(td)
                    fun e2(a: FloatArray): Double { var s = 0.0; for (k in 0..3) s += Math.hypot((a[2 * k] - td[2 * k]).toDouble(), (a[2 * k + 1] - td[2 * k + 1]).toDouble()); return s / 4 / codeW }
                    eLag += e2(rq); eLead += e2(lq)
                }
                if (nq == null) lost++
                val en = err(nq); val eo = err(oq)
                eNew += en; eOld += eo; mNew = maxOf(mNew, en); mOld = maxOf(mOld, eo); n++
            }
            android.util.Log.i("TRACK", JSONObject().put("dth", dth).put("dx", dx).put("tilt", tl).put("read", true).put("codeW", Math.round(codeW)).put("newMean", Math.round(eNew / n * 1000) / 1000.0).put("newMax", Math.round(mNew * 1000) / 1000.0).put("oldMean", Math.round(eOld / n * 1000) / 1000.0).put("oldMax", Math.round(mOld * 1000) / 1000.0).put("newNull", lost).put("msMean", msSum / n).put("lagErr", Math.round(eLag / n * 1000) / 1000.0).put("leadErr", Math.round(eLead / n * 1000) / 1000.0).put("msMax", msMax).toString())
            engine!!.trackStop()
        }
        sc.close()
    }
}
