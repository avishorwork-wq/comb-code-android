package app.combcode

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Frames from a real phone screen recording (camera pointed at a Comb code on a laptop screen). Each frame goes through the scan loop's gates, then through a decode with no gate and a long budget, so a miss shows which stage dropped it. */
class VideoPathTest {
    @Test fun video() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.filesDir, "ts/vid")
        val files = dir.listFiles { f -> f.name.endsWith(".png") }?.sortedBy { it.name } ?: emptyList()
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        run {
            engine!!.evalDebug("window.__diag=null;" + "(async()=>{const o={w:typeof Worker,hc:navigator.hardwareConcurrency};try{const code=Prism.encode(new TextEncoder().encode('Hello, Comb!'),{ecc:1,mode:0});const c=Prism.render(code,10);const m=30,cv=document.createElement('canvas');cv.width=c.width+2*m;cv.height=c.height+2*m;const x=cv.getContext('2d');x.fillStyle='#fff';x.fillRect(0,0,cv.width,cv.height);x.drawImage(c,m,m);const img=x.getImageData(0,0,cv.width,cv.height);o.size=cv.width+'x'+cv.height;let t=performance.now();try{const r=Prism.readImage(img);o.sync=Math.round(performance.now()-t)+'ms '+String(r.text).slice(0,20)}catch(e){o.syncErr=String(e.message).slice(0,60)+' '+Math.round(performance.now()-t)}t=performance.now();try{const r=await AsyncPrismReader.read(img);o.async=Math.round(performance.now()-t)+'ms '+String(r.text).slice(0,20)}catch(e){o.asyncErr=String(e.message).slice(0,60)+' '+Math.round(performance.now()-t)}}catch(e){o.err=String(e.message).slice(0,80)}window.__diag=JSON.stringify(o)})()") { }
            val d0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - d0 < 30000) {
                val l = CountDownLatch(1); var v = "null"
                engine!!.evalDebug("window.__diag") { v = it; l.countDown() }
                l.await(2, TimeUnit.SECONDS)
                if (v != "null") { android.util.Log.i("VIDP_DIAG", v); break }
                Thread.sleep(500)
            }
        }
        fun run(b: Bitmap, budget: Long): ReaderEngine.Result? {
            val l = CountDownLatch(1); var r: ReaderEngine.Result? = null
            engine!!.decode(b, budget) { r = it; l.countDown() }
            l.await(30, TimeUnit.SECONDS)
            val x = r
            if (x != null && !x.ok && x.json.contains("restarted")) { val t1 = System.currentTimeMillis(); while (engine?.ready != true && System.currentTimeMillis() - t1 < 20000) Thread.sleep(50) }
            return x
        }
        var gateRead = 0; var rawRead = 0; var n = 0
        for (f in files) {
            val src = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: continue
            for (scale in intArrayOf(1, 2)) {
                val bmp = if (scale == 1) src else Bitmap.createScaledBitmap(src, src.width * 2, src.height * 2, true)
                val o = JSONObject().put("f", f.name).put("w", bmp.width)
                val flat = CodeLike.flat(bmp); o.put("flat", flat)
                val lz = LatticeGate.score(bmp); o.put("lz", lz.toDouble())
                val gl = CountDownLatch(1); var gb: FloatArray? = null
                engine!!.locateGate(bmp) { gb = it; gl.countDown() }
                gl.await(5, TimeUnit.SECONDS)
                o.put("boxed", gb != null)
                val rejected = flat || (gb == null && lz < ScanPolicy.LATTICE_REJECT)
                o.put("gate_reject", rejected)
                val budget = if (gb == null && lz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, false)) else ScanPolicy.budget(false, gb != null)
                if (!rejected) { val r = run(bmp, budget); o.put("gated_read", r != null && r.ok).put("gated_ms", r?.ms ?: -1).put("gated_err", if (r == null || r.ok) "" else r.json.take(60)); if (r != null && r.ok) gateRead++ }
                val r2 = run(bmp, ScanPolicy.FULL_BUDGET_MS)
                o.put("raw_read", r2 != null && r2.ok).put("raw_ms", r2?.ms ?: -1).put("raw_err", if (r2 == null || r2.ok) (if (r2 != null && r2.ok) r2.json.take(40) else "") else r2.json.take(60))
                if (r2 != null && r2.ok) rawRead++
                n++
                android.util.Log.i("VIDP", o.toString())
            }
        }
        android.util.Log.i("VIDP_SUMMARY", JSONObject().put("frames_x_scales", n).put("gated_reads", gateRead).put("raw_reads", rawRead).toString())
        sc.close()
    }
}
