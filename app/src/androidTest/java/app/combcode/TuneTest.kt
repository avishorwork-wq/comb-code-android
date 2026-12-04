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

    /** Parallel decode: 1 engine vs 2 engines (2 worker WebViews) on a stream of unreadable frames ending in a readable one. */
    fun parallelDecode() {
        val engines = ArrayList<ReaderEngine>()
        val sc = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> val root = a.findViewById<android.view.ViewGroup>(android.R.id.content); repeat(2) { engines.add(ReaderEngine(a, root)) } }
        val t0 = System.currentTimeMillis()
        while (!(engines.size == 2 && engines.all { it.ready }) && System.currentTimeMillis() - t0 < 90000) Thread.sleep(200)
        val good = frame()
        val bad = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888).also { val c = android.graphics.Canvas(it); c.drawColor(0xFF777777.toInt()); val p = android.graphics.Paint(); p.color = 0xFF999999.toInt(); for (i in 0 until 40) c.drawRect(i * 32f, 100f, i * 32f + 14f, 600f, p) }
        val N = 12
        fun run(n: Int, label: String) {
            val ttr = ArrayList<Long>(); val jank = ArrayList<Long>(); val ok = ArrayList<Boolean>()
            repeat(6) {
                val main = android.os.Handler(android.os.Looper.getMainLooper()); var last = System.nanoTime(); var mx = 0L; val stop = java.util.concurrent.atomic.AtomicBoolean(false)
                val tick = object : Runnable { override fun run() { val now = System.nanoTime(); mx = maxOf(mx, (now - last) / 1_000_000); last = now; if (!stop.get()) main.postDelayed(this, 8) } }
                main.post(tick)
                val idle = java.util.concurrent.LinkedBlockingQueue<Int>(); for (e in 0 until n) idle.add(e)
                val done = java.util.concurrent.CountDownLatch(1); var res = false
                val a = System.nanoTime(); var sent = 0
                while (sent < N && done.count > 0) {
                    val e = idle.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                    val isGood = sent == N - 1; sent++
                    engines[e].decode(if (isGood) good else bad) { r -> if (isGood) { res = r.ok; done.countDown() }; idle.add(e) }
                }
                done.await(20, java.util.concurrent.TimeUnit.SECONDS)
                ttr.add((System.nanoTime() - a) / 1_000_000); ok.add(res); stop.set(true); jank.add(mx)
                Thread.sleep(500)
            }
            ttr.sort()
            Log.i("TUNE", "RESULT parallel $label engines=$n ok=${ok.count { it }}/6 ttr_median=${ttr[3]} max=${ttr[5]} mainStallMax=${jank.max()}ms cpus=${Runtime.getRuntime().availableProcessors()}")
        }
        run(1, "single_a"); run(2, "dual"); run(1, "single_b")
        sc.close()
    }

    /** How long a frame WITHOUT a readable code occupies the reader (this is what delays the next frame's read). */
    @Test fun failCost() {
        var engine: ReaderEngine? = null
        val sc = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<android.view.ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val rnd = java.util.Random(1)
        fun mk(kind: String): android.graphics.Bitmap {
            val b = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            when (kind) {
                "blank" -> c.drawColor(0xFF808080.toInt())
                "noise" -> { val px = IntArray(1280 * 720) { val g = 100 + rnd.nextInt(60); 0xFF000000.toInt() or (g shl 16) or (g shl 8) or g }; b.setPixels(px, 0, 1280, 0, 0, 1280, 720) }
                "text" -> { c.drawColor(android.graphics.Color.WHITE); val p = android.graphics.Paint(); p.textSize = 40f; for (i in 0 until 16) c.drawText("The quick brown fox jumps over the lazy dog $i", 20f, 40f + i * 44f, p) }
                "blurcode" -> { val g = frame(); val sm = android.graphics.Bitmap.createScaledBitmap(g, 64, 36, true); return android.graphics.Bitmap.createScaledBitmap(sm, 1280, 720, true) }
                else -> { c.drawColor(0xFF777777.toInt()); val p = android.graphics.Paint(); p.color = 0xFF999999.toInt(); for (i in 0 until 40) c.drawRect(i * 32f, 100f, i * 32f + 14f, 600f, p) }
            }
            return b
        }
        for (k in listOf("blank", "noise", "text", "blurcode", "stripes")) {
            val ms = ArrayList<Long>()
            repeat(3) { val l = java.util.concurrent.CountDownLatch(1); var r: ReaderEngine.Result? = null; val b = mk(k)
                engine!!.decode(b) { r = it; l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS); ms.add(r?.ms ?: -1) }
            Log.i("TUNE", "RESULT failcost $k ms=$ms")
            val gm = ArrayList<Long>(); var boxed = 0
            repeat(5) { val l = java.util.concurrent.CountDownLatch(1); var bb: FloatArray? = null; val b = mk(k); val a = System.nanoTime()
                engine!!.locateGate(b) { bb = it; l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS); gm.add((System.nanoTime() - a) / 1_000_000); if (bb != null) boxed++ }
            Log.i("TUNE", "RESULT gate $k roundtrip_ms=$gm boxed=$boxed/5")
        }
        run { val l = java.util.concurrent.CountDownLatch(1); var out = ""
            engine!!.evalDebug("(function(){try{return JSON.stringify({t:typeof PrismBoundedWorker,s:typeof (typeof PrismBoundedWorker!=='undefined'&&PrismBoundedWorker.stop),w:typeof window.PrismBoundedWorker,a:typeof AsyncPrismReader})}catch(e){return 'ERR '+e.message}})()") { out = it; l.countDown() }
            l.await(10, java.util.concurrent.TimeUnit.SECONDS); Log.i("TUNE", "RESULT jsprobe $out") }
        // watchdog: a slow frame is stopped at 1.5 s and the next good frame reads right after
        run { val st = mk("stripes"); val good0 = frame()
            repeat(3) {
                val l = java.util.concurrent.CountDownLatch(1); var r1: ReaderEngine.Result? = null; val a = System.nanoTime()
                engine!!.decode(st, 1500L) { r1 = it; l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS)
                val t1 = (System.nanoTime() - a) / 1_000_000
                val l2 = java.util.concurrent.CountDownLatch(1); var r2: ReaderEngine.Result? = null; val a2 = System.nanoTime()
                engine!!.decode(good0, 1500L) { r2 = it; l2.countDown() }; l2.await(20, java.util.concurrent.TimeUnit.SECONDS)
                Log.i("TUNE", "RESULT watchdog slow_frame_ms=$t1 ok1=${r1?.ok} msg=${r1?.json?.take(40)} | next_good_ms=${(System.nanoTime() - a2) / 1_000_000} ok2=${r2?.ok}")
            } }
        // good frame: gate + decode vs decode alone
        val good = frame()
        fun gd(): Long { val l = java.util.concurrent.CountDownLatch(1); var ok = false; val a = System.nanoTime()
            engine!!.locateGate(good) { engine!!.decode(good) { r -> ok = r.ok; l.countDown() } }; l.await(20, java.util.concurrent.TimeUnit.SECONDS); return if (ok) (System.nanoTime() - a) / 1_000_000 else -1 }
        fun d0(): Long { val l = java.util.concurrent.CountDownLatch(1); var ok = false; val a = System.nanoTime()
            engine!!.decode(good) { r -> ok = r.ok; l.countDown() }; l.await(20, java.util.concurrent.TimeUnit.SECONDS); return if (ok) (System.nanoTime() - a) / 1_000_000 else -1 }
        val g = (1..15).map { gd() }.sorted(); val d = (1..15).map { d0() }.sorted()
        Log.i("TUNE", "RESULT good gate+decode median=${g[7]} p95=${g[13]} fails=${g.count { it < 0 }} | decode only median=${d[7]} p95=${d[13]} fails=${d.count { it < 0 }}")
        sc.close()
    }
}
