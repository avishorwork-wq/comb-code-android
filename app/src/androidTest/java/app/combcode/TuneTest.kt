package app.combcode

import android.util.Log
import org.junit.Test

class TuneTest {
    @Test fun configIsClampedAndSafe() {
        val d = TuneConfig.get("satGlare")
        val bad = TuneConfig.apply("not json")
        val n = TuneConfig.apply("""{"satGlare":9,"evMs":1,"focusMs":"x","zoomMax":99,"evil":5}""")
        Log.i("TUNE", "RESULT default=$d badApplied=$bad applied=$n sat=${TuneConfig.get("satGlare")} ev=${TuneConfig.get("evMs")} focus=${TuneConfig.get("focusMs")} zoom=${TuneConfig.get("zoomMax")}")
        assert(bad == 0 && TuneConfig.get("satGlare") == 0.30f && TuneConfig.get("evMs") == 150f && TuneConfig.get("zoomMax") == 6f)
        TuneConfig.apply("""{"satGlare":0.06,"evMs":450,"zoomMax":4,"focusMs":1800}""")
    }

    private fun frame(): android.graphics.Bitmap {
        val r = Native.encode("https://getcombcode.github.io/secure".toByteArray(), -1, 1, 0, 12)!!
        val cw = r[0]; val ch = r[1]
        val code = android.graphics.Bitmap.createBitmap(IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }, cw, ch, android.graphics.Bitmap.Config.ARGB_8888)
        val out = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out); c.drawColor(android.graphics.Color.WHITE)
        c.drawBitmap(android.graphics.Bitmap.createScaledBitmap(code, 560, (560f * ch / cw).toInt(), true), 360f, 80f, null)
        return out
    }
    /** Time-to-read of a good frame with the adaptation stats running concurrently vs not at all, plus per-frame cost of the stats. */
    @Test fun adaptationCost() {
        var engine: ReaderEngine? = null
        val sc = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<android.view.ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val f = frame()
        val box = floatArrayOf(360f, 80f, 560f, 560f, 1280f, 720f)
        val costs = ArrayList<Double>()
        repeat(60) { val a = System.nanoTime(); FrameStats.measure(f, box); costs.add((System.nanoTime() - a) / 1e6) }
        costs.sort()
        Log.i("TUNE", "RESULT statscost_ms median=%.2f p95=%.2f max=%.2f frame=1280x720".format(costs[30], costs[56], costs[59]))
        fun run(label: String, adapt: Boolean) {
            val ms = ArrayList<Long>(); val ok = ArrayList<Boolean>()
            repeat(25) {
                val stop = java.util.concurrent.atomic.AtomicBoolean(false)
                val th = if (adapt) Thread { while (!stop.get()) FrameStats.measure(f, box) }.also { it.start() } else null
                val latch = java.util.concurrent.CountDownLatch(1); var res: ReaderEngine.Result? = null
                val a = System.nanoTime()
                engine!!.decode(f) { res = it; latch.countDown() }
                latch.await(15, java.util.concurrent.TimeUnit.SECONDS)
                ms.add((System.nanoTime() - a) / 1_000_000); ok.add(res?.ok == true)
                stop.set(true); th?.join()
            }
            ms.sort()
            Log.i("TUNE", "RESULT ttr $label ok=${ok.count { it }}/25 median=${ms[12]} p95=${ms[23]} max=${ms[24]}")
        }
        run("off_a", false); run("on", true); run("off_b", false)
        sc.close()
    }
}
