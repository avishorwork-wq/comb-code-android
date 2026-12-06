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

class ParityTest {
    @Test fun scenes() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val out = JSONObject(); val rows = org.json.JSONArray()
        out.put("engine_ready", engine?.ready == true)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITY", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("ms", r?.ms ?: -1).put("json", (r?.json ?: "timeout").take(120)).toString())
            rows.put(JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("ms", r?.ms ?: -1)
                .put("json", (r?.json ?: "timeout").take(200)))
        }
        out.put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("rows", rows)
        out.remove("rows"); android.util.Log.i("PARITY_SUMMARY", out.toString())
    }

    @Test fun scenesProd() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0; var gateNull = 0; var cut = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            if (CodeLike.flat(bmp)) { n++; if (g.optBoolean("expect_read")) exp++; android.util.Log.i("PARITYB", JSONObject().put("scene", k).put("expect_read", g.optBoolean("expect_read")).put("read", false).put("match", false).put("gate_null", true).put("gate_ms", 0).put("cut", false).put("ms", 0).put("flat", true).toString()); continue }
            val ts = System.currentTimeMillis()
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            engine!!.locateGate(bmp) { gb = it; gl.countDown() }
            gl.await(5, TimeUnit.SECONDS)
            val gms = System.currentTimeMillis() - ts
            if (gb == null) gateNull++
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, 6000) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { cut++; val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITYB", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("gate_null", gb == null).put("gate_ms", gms).put("cut", stopped).put("ms", total).put("z", LatticeGate.score(bmp).toDouble()).toString())
        }
        android.util.Log.i("PARITYB_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("gate_null", gateNull).put("cut", cut).toString())
    }
    @Test fun scenesNoGate() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0; var gateNull = 0; var cut = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            val ts = System.currentTimeMillis()
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            gl.countDown()
            val gms = System.currentTimeMillis() - ts
            if (gb == null) gateNull++
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, 6000) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { cut++; val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITYN", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("gate_null", gb == null).put("gate_ms", gms).put("cut", stopped).put("ms", total).toString())
        }
        android.util.Log.i("PARITYN_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("gate_null", gateNull).put("cut", cut).toString())
    }
    @Test fun scenesA2() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0; var gateNull = 0; var cut = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            val ts = System.currentTimeMillis()
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            gl.countDown()
            val gms = System.currentTimeMillis() - ts
            if (gb == null) gateNull++
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { cut++; val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITYC", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("gate_null", gb == null).put("gate_ms", gms).put("cut", stopped).put("ms", total).toString())
        }
        android.util.Log.i("PARITYC_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("gate_null", gateNull).put("cut", cut).toString())
    }
    @Test fun scenesProd2() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0; var gateNull = 0; var cut = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            if (CodeLike.flat(bmp)) { n++; if (g.optBoolean("expect_read")) exp++; android.util.Log.i("PARITYB2", JSONObject().put("scene", k).put("expect_read", g.optBoolean("expect_read")).put("read", false).put("match", false).put("gate_null", true).put("gate_ms", 0).put("cut", false).put("ms", 0).put("flat", true).toString()); continue }
            val ts = System.currentTimeMillis()
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            engine!!.locateGate(bmp) { gb = it; gl.countDown() }
            gl.await(5, TimeUnit.SECONDS)
            val gms = System.currentTimeMillis() - ts
            if (gb == null) gateNull++
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, 6000) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { cut++; val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITYB2", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("gate_null", gb == null).put("gate_ms", gms).put("cut", stopped).put("ms", total).toString())
        }
        android.util.Log.i("PARITYB2_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("gate_null", gateNull).put("cut", cut).toString())
    }
    @Test fun scenesNoGate2() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts")
        val golden = JSONObject(File(dir, "golden.json").readText())
        val step = (File(dir, "step.txt").takeIf { it.exists() }?.readText()?.trim() ?: "6").toInt()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val keys = golden.keys().asSequence().sorted().toList()
        var n = 0; var read = 0; var exp = 0; var wrong = 0; var gateNull = 0; var cut = 0
        for ((i, k) in keys.withIndex()) {
            if (i % step != 0) continue
            val g = golden.getJSONObject(k)
            val f = File(dir, k.let { if (it.startsWith("scenes/")) it else "scenes/$it" })
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }) ?: continue
            val ts = System.currentTimeMillis()
            val gl = CountDownLatch(1); var gb: FloatArray? = null
            gl.countDown()
            val gms = System.currentTimeMillis() - ts
            if (gb == null) gateNull++
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(bmp, 6000) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            val total = System.currentTimeMillis() - ts
            val expected = g.optString("expected_text"); val expRead = g.optBoolean("expect_read")
            val got = r != null && r.ok
            val match = got && r!!.json.contains(expected)
            val stopped = r != null && !r.ok && r.json.contains("restarted")
            if (stopped) { cut++; val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            n++; if (expRead) exp++; if (got) read++
            if (got && !match) wrong++
            android.util.Log.i("PARITYN2", JSONObject().put("scene", k).put("expect_read", expRead).put("read", got).put("match", match).put("gate_null", gb == null).put("gate_ms", gms).put("cut", stopped).put("ms", total).toString())
        }
        android.util.Log.i("PARITYN2_SUMMARY", JSONObject().put("scenes", n).put("expected_reads", exp).put("reads", read).put("wrong", wrong).put("gate_null", gateNull).put("cut", cut).toString())
    }
}
