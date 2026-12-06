package app.combcode

import android.graphics.BitmapFactory
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Walks every golden scene through the exact gate sequence the scan loop uses (flat -> lattice -> locator ->
 *  budget policy -> decode), so a gate or locator change can be measured end to end on the emulator. */
class ProdPathTest {
    @Test fun prod() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "1").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0
        var flatN = 0; var latN = 0; var boxed = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            n++; if (expRead) exp++
            val ts = System.currentTimeMillis()
            if (CodeLike.flat(bmp)) {
                flatN++
                android.util.Log.i("PROD", JSONObject().put("scene", k).put("expect_read", expRead).put("flat", true).put("rejected", "flat").put("read", false).put("match", false).put("ms", 0).toString())
                continue
            }
            val lz = LatticeGate.score(bmp)
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            engine!!.locateGate(bmp) { gb = it; gl.countDown() }
            gl.await(5, TimeUnit.SECONDS)
            val gms = System.currentTimeMillis() - ts
            if (gb != null) boxed++
            if (gb == null && lz < ScanPolicy.LATTICE_REJECT) {
                latN++
                android.util.Log.i("PROD", JSONObject().put("scene", k).put("expect_read", expRead).put("flat", false).put("lz", lz.toDouble()).put("boxed", false).put("gate_ms", gms).put("rejected", "lattice").put("read", false).put("match", false).put("ms", System.currentTimeMillis() - ts).toString())
                continue
            }
            val budget = if (gb == null && lz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, false)) else ScanPolicy.budget(false, gb != null)
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, budget) { res = it; latch.countDown() }
            latch.await(20, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            if (got) read++
            if (got && !match) wrong++
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            android.util.Log.i("PROD", JSONObject().put("scene", k).put("expect_read", expRead).put("flat", false).put("lz", lz.toDouble()).put("boxed", gb != null).put("gate_ms", gms).put("budget", budget).put("read", got).put("match", match).put("cut", stopped).put("ms", total).toString())
        }
        android.util.Log.i("PROD_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("flat_rejects", flatN).put("lattice_rejects", latN).put("boxed", boxed).toString())
        sc.close()
    }
}
