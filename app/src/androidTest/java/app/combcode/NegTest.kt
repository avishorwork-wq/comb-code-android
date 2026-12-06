package app.combcode

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Code-free frames: features and production-path latency, plus CodeLike features of the 772 golden scenes. Emulator only. */
class NegTest {
    private fun px(w: Int, h: Int, f: (Int, Int, Random) -> Int, seed: Long): Bitmap {
        val r = Random(seed); val a = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) a[y * w + x] = f(x, y, r)
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }
    private fun rgb(r: Int, g: Int, b: Int) = Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    private fun blobs(w: Int, h: Int, seed: Long, n: Int, rmin: Int, rmax: Int, bg: Int, dark: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); c.drawColor(bg)
        val r = Random(seed); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(n) { val k = if (dark) 70 else 255; p.color = rgb(r.nextInt(k), r.nextInt(k), r.nextInt(k)); c.drawCircle(r.nextInt(w).toFloat(), r.nextInt(h).toFloat(), (rmin + r.nextInt(rmax - rmin)).toFloat(), p) }
        return bmp
    }
    private fun negatives(): List<Pair<String, Bitmap>> {
        val W = 1280; val H = 720; val L = ArrayList<Pair<String, Bitmap>>()
        L += "noise_uniform" to px(W, H, { _, _, r -> rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)) }, 1)
        L += "noise_gray" to px(W, H, { _, _, r -> val v = r.nextInt(256); rgb(v, v, v) }, 2)
        L += "noise_lowlight" to px(W, H, { _, _, r -> val v = 12 + r.nextInt(14); rgb(v, v, v + r.nextInt(4)) }, 3)
        L += "noise_lowlight_color" to px(W, H, { _, _, r -> rgb(10 + r.nextInt(22), 10 + r.nextInt(22), 10 + r.nextInt(22)) }, 4)
        L += "gradient" to px(W, H, { x, y, _ -> rgb(x * 255 / W, y * 255 / H, 128) }, 5)
        L += "stripes_color" to px(W, H, { x, _, _ -> val k = (x / 24) % 6; intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)[k] }, 6)
        L += "checker_bw_40" to px(W, H, { x, y, _ -> if (((x / 40) + (y / 40)) % 2 == 0) Color.WHITE else Color.BLACK }, 7)
        L += "checker_bw_8" to px(W, H, { x, y, _ -> if (((x / 8) + (y / 8)) % 2 == 0) Color.WHITE else Color.BLACK }, 8)
        L += "grid_color_big" to px(W, H, { x, y, _ -> val k = ((x / 64) * 7 + (y / 64) * 13) % 6; intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)[k] }, 9)
        L += "grid_color_small" to px(W, H, { x, y, _ -> val k = ((x / 12) * 7 + (y / 12) * 13 + (x / 12) * (y / 12)) % 6; intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)[k] }, 10)
        L += "random_cells_color_16" to px(W, H, { x, y, _ -> val rr = Random(((x / 16) * 7919 + (y / 16) * 104729).toLong()); intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA, Color.BLACK, Color.WHITE)[rr.nextInt(8)] }, 11)
        L += "random_cells_bw_16" to px(W, H, { x, y, _ -> val rr = Random(((x / 16) * 7919 + (y / 16) * 104729).toLong()); if (rr.nextBoolean()) Color.WHITE else Color.BLACK }, 12)
        L += "wood" to px(W, H, { x, y, r -> val v = 150 + (40 * Math.sin(y / 9.0 + 3 * Math.sin(x / 180.0))).toInt() + r.nextInt(8); rgb(v, v * 3 / 4, v / 2) }, 13)
        L += "blobs_big_bright" to blobs(W, H, 14, 60, 40, 160, Color.WHITE, false)
        L += "blobs_small_bright" to blobs(W, H, 15, 600, 6, 24, Color.GRAY, false)
        L += "blobs_dark" to blobs(W, H, 16, 300, 10, 60, Color.BLACK, true)
        L += "foliage" to px(W, H, { x, y, r -> val n = (Math.sin(x / 7.0) * Math.cos(y / 5.0) * 40).toInt(); rgb(40 + n + r.nextInt(40), 90 + n + r.nextInt(70), 30 + r.nextInt(30)) }, 17)
        L += "text_page" to Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE); val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = Color.BLACK; p.textSize = 22f; val r = Random(18); for (i in 0 until 30) c.drawText((1..60).map { ('a' + r.nextInt(26)) }.joinToString(""), 20f, 28f + i * 23f, p) }
        L += "text_page_color_bg" to Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.rgb(250, 230, 150)); val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = Color.rgb(20, 20, 120); p.textSize = 30f; val r = Random(19); for (i in 0 until 22) c.drawText((1..50).map { ('A' + r.nextInt(26)) }.joinToString(""), 20f, 34f + i * 32f, p) }
        L += "dark_edges" to px(W, H, { x, y, _ -> if ((x / 3 + y / 3) % 17 == 0) rgb(60, 60, 70) else rgb(20, 20, 24) }, 20)
        L += "qr_like" to px(W, H, { x, y, _ -> val cx = (x - 340) / 20; val cy = (y - 80) / 20; if (x < 340 || x >= 340 + 21 * 20 || y < 80 || y >= 80 + 21 * 20) Color.WHITE else if (Random((cx * 31 + cy * 17).toLong()).nextBoolean()) Color.BLACK else Color.WHITE }, 21)
        L += "color_mosaic_photo" to px(W, H, { x, y, r -> val a = (x / 40 + y / 30) % 5; val base = intArrayOf(Color.rgb(200, 60, 50), Color.rgb(60, 140, 200), Color.rgb(230, 200, 60), Color.rgb(70, 160, 80), Color.rgb(160, 90, 180))[a]; val j = r.nextInt(30) - 15; rgb(Color.red(base) + j, Color.green(base) + j, Color.blue(base) + j) }, 22)
        L += "flat_gray" to px(W, H, { _, _, _ -> Color.GRAY }, 23)
        L += "flat_black" to px(W, H, { _, _, _ -> Color.BLACK }, 24)
        return L
    }

    @Test
    fun policyBudgets() {
        org.junit.Assert.assertEquals(ScanPolicy.FULL_BUDGET_MS, ScanPolicy.budget(true, true))
        org.junit.Assert.assertEquals(ScanPolicy.FULL_BUDGET_MS, ScanPolicy.budget(true, false))
        org.junit.Assert.assertEquals(ScanPolicy.BOXED_BUDGET_MS, ScanPolicy.budget(false, true))
        org.junit.Assert.assertEquals(ScanPolicy.BLIND_BUDGET_MS, ScanPolicy.budget(false, false))
        android.util.Log.i("PARITYX", "{\"kind\":\"policy\",\"full\":" + ScanPolicy.FULL_BUDGET_MS + ",\"blind\":" + ScanPolicy.BLIND_BUDGET_MS + "}")
    }

    @Test fun negFeatures() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        for (k in golden.keys().asSequence().sorted().toList()) {
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: continue
            val F = CodeLike.features(bmp); val g = golden.getJSONObject(k)
            android.util.Log.i("PARITYX", JSONObject().put("kind", "pos").put("scene", k).put("read", g.optBoolean("expect_read")).put("w", bmp.width).put("sat", F.satFrac.toDouble()).put("bins", F.hueBins).put("edge", F.edgeFrac.toDouble()).put("sb", F.satBlocks).put("lum", F.lum.toDouble()).put("lb", F.lumBlocks).put("ms", F.ms).toString())
        }
        for ((n, bmp) in negatives()) {
            val F = CodeLike.features(bmp)
            android.util.Log.i("PARITYX", JSONObject().put("kind", "neg").put("scene", n).put("w", bmp.width).put("sat", F.satFrac.toDouble()).put("bins", F.hueBins).put("edge", F.edgeFrac.toDouble()).put("sb", F.satBlocks).put("lum", F.lum.toDouble()).put("lb", F.lumBlocks).put("ms", F.ms).toString())
        }
        android.util.Log.i("PARITYX_SUMMARY", "features done")
    }

    /** Production path on code-free frames: flat skip, locator gate, blind decode capped at 6 s. */
    @Test fun negLatency() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        Thread.sleep(3000)
        for ((n, bmp) in negatives()) {
            val s = System.currentTimeMillis()
            val flat = CodeLike.flat(bmp)
            var gateMs = -1L; var boxed = false; var decMs = -1L; var ok = false; var read = ""
            if (!flat) {
                val l = CountDownLatch(1)
                engine!!.locateGate(bmp) { gb -> boxed = gb != null; gateMs = System.currentTimeMillis() - s; l.countDown() }
                l.await(20, TimeUnit.SECONDS)
                val d = CountDownLatch(1); val ds = System.currentTimeMillis()
                engine!!.decode(bmp, ScanPolicy.budget(false, boxed)) { r -> ok = r.ok; read = r.json.take(60); decMs = System.currentTimeMillis() - ds; d.countDown() }
                d.await(20, TimeUnit.SECONDS)
                if (decMs >= ScanPolicy.BLIND_BUDGET_MS - 100) Thread.sleep(2500)
            }
            android.util.Log.i("PARITYX", JSONObject().put("kind", "lat").put("scene", n).put("flat", flat).put("gate_ms", gateMs).put("boxed", boxed).put("decode_ms", decMs).put("ok", ok).put("r", read).put("total_ms", System.currentTimeMillis() - s).toString())
        }
        android.util.Log.i("PARITYX_SUMMARY", "latency done")
    }

    /** Time-to-reject on code-free frames through the production budgets (abort, no engine restart), time-to-read of a real code right after each reject, and main-thread frame pacing while this runs. Emulator only. */
    @Test fun streamReject() {
        var engine: ReaderEngine? = null
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        Thread.sleep(3000)
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val key = golden.keys().asSequence().sorted().first { golden.getJSONObject(it).optBoolean("expect_read") && it.contains("bend1_1") }
        val code = BitmapFactory.decodeFile(File(dir, if (key.startsWith("scenes/")) key else "scenes/$key").path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })!!
        // frame pacing on the main thread: a continuous animation asks for a frame every vsync; gaps are what a user would see as jank
        val deltas = java.util.Collections.synchronizedList(ArrayList<Long>())
        val run = java.util.concurrent.atomic.AtomicBoolean(true)
        val ch = arrayOfNulls<android.view.Choreographer>(1)
        val cb = object : android.view.Choreographer.FrameCallback {
            var last = 0L
            override fun doFrame(ns: Long) { if (last != 0L) deltas.add((ns - last) / 1_000_000); last = ns; if (run.get()) ch[0]!!.postFrameCallback(this) }
        }
        sc.onActivity { ch[0] = android.view.Choreographer.getInstance(); ch[0]!!.postFrameCallback(cb) }
        fun readCode(): Long {
            var ms = -1L; val l = CountDownLatch(1); val s = System.currentTimeMillis()
            engine!!.decode(code, ScanPolicy.FULL_BUDGET_MS) { r -> ms = if (r.ok) System.currentTimeMillis() - s else -2L; if (!r.ok) android.util.Log.i("PARITYX", "readfail " + r.json.take(100)); l.countDown() }
            l.await(20, TimeUnit.SECONDS); return ms
        }
        readCode()
        for ((n, bmp) in negatives()) {
            if (CodeLike.flat(bmp)) continue
            val s = System.currentTimeMillis(); var boxed = false
            val zz = LatticeGate.score(bmp)
            var ok = true
            if (zz >= ScanPolicy.LATTICE_REJECT) {
                val l = CountDownLatch(1)
                engine!!.locateGate(bmp) { gb -> boxed = gb != null; l.countDown() }
                l.await(20, TimeUnit.SECONDS)
                val d = CountDownLatch(1)
                val bud = if (zz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, boxed)) else ScanPolicy.budget(false, boxed)
                engine!!.decode(bmp, bud) { r -> ok = r.ok; d.countDown() }
                d.await(20, TimeUnit.SECONDS)
            } else ok = false
            val reject = System.currentTimeMillis() - s
            val rd = readCode(); val rd2 = readCode(); val rd3 = readCode()
            android.util.Log.i("PARITYX", JSONObject().put("kind", "rej").put("scene", n).put("boxed", boxed).put("rejected", !ok).put("reject_ms", reject).put("z", LatticeGate.score(bmp).toDouble()).put("next_read_ms", rd).put("read2_ms", rd2).put("read3_ms", rd3).toString())
        }
        run.set(false); Thread.sleep(100)
        val a = ArrayList(deltas).sorted()
        android.util.Log.i("PARITYX", JSONObject().put("kind", "pace").put("frames", a.size).put("max_ms", a.lastOrNull() ?: -1).put("p99_ms", if (a.isEmpty()) -1 else a[(a.size * 0.99).toInt().coerceAtMost(a.size - 1)]).put("over33", a.count { it > 33 }).put("over50", a.count { it > 50 }).put("over100", a.count { it > 100 }).toString())
        android.util.Log.i("PARITYX_SUMMARY", "stream reject done")
    }
}
