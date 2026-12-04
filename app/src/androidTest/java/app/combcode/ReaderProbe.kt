package app.combcode

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ReaderProbe {
    private fun codeBmp(payload: ByteArray, ecc: Int, mode: Int, w: Int): Bitmap? {
        val r = Native.encode(payload, -1, ecc, mode, 12) ?: return null
        val cw = r[0]; val ch = r[1]
        val px = IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }
        val code = Bitmap.createBitmap(px, cw, ch, Bitmap.Config.ARGB_8888)
        val pad = 28
        val sheet = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(sheet); c.drawColor(android.graphics.Color.WHITE); c.drawBitmap(code, pad.toFloat(), pad.toFloat(), null)
        val h = (sheet.height * w.toFloat() / sheet.width).toInt()
        val scaled = Bitmap.createScaledBitmap(sheet, w, h, true)
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val oc = android.graphics.Canvas(out); oc.drawColor(0xFF333840.toInt()); oc.drawBitmap(scaled, (1080 - w) / 2f, 500f, null)
        return out
    }
    @Test fun probe() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val rnd = ByteArray(171).also { java.security.SecureRandom().nextBytes(it) }
        val txt180 = ("https://getcombcode.github.io/" + "x".repeat(150)).toByteArray()
        val signed = DemoKey.payload("https://getcombcode.github.io/secure", "signed")
        val locked = DemoKey.payload("https://getcombcode.github.io/secure", "locked")
        val cases = listOf("plain180" to txt180, "random171" to rnd, "signed" to signed, "locked" to locked, "plain36" to "https://getcombcode.github.io/secure".toByteArray())
        for ((name, p) in cases) for (w in intArrayOf(640)) for (ecc in intArrayOf(1)) for (att in 1..3) {
            val b = codeBmp(p, ecc, 0, w)
            if (b == null) { android.util.Log.i("PROBE", "$name w=$w ecc=$ecc encode failed: ${Native.lastError()}"); continue }
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(b) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            android.util.Log.i("PROBE", "$name#$att len=${p.size} w=$w ecc=$ecc ok=${r?.ok} ms=${r?.ms} ${(r?.json ?: "timeout").take(50)}")
        }
        for (len in intArrayOf(300, 600, 1000, 1500)) for (ecc in 0..3) {
            val sb = StringBuilder(); var k = 0; while (sb.length < len) { sb.append("word").append(k++).append(' ') }
            val b = codeBmp(sb.toString().take(len).toByteArray(), ecc, 0, 900)
            if (b == null) { android.util.Log.i("PROBE", "long len=$len ecc=$ecc encode failed: ${Native.lastError()}"); continue }
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(b) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            android.util.Log.i("PROBE", "long len=$len ecc=$ecc ok=${r?.ok} ms=${r?.ms}")
        }
        for (len in intArrayOf(600, 1000, 1500, 3000)) for (w in intArrayOf(1600, 2400)) {
            val ecc = if (len > 2300) 3 else 1
            val sb = StringBuilder(); var k = 0; while (sb.length < len) { sb.append("word").append(k++).append(' ') }
            val b = codeBmp(sb.toString().take(len).toByteArray(), ecc, 0, w)
            if (b == null) { android.util.Log.i("PROBE", "big len=$len w=$w ecc=$ecc encode failed: ${Native.lastError()}"); continue }
            val latch = CountDownLatch(1); var res: ReaderEngine.Result? = null
            engine!!.decode(b) { res = it; latch.countDown() }
            latch.await(15, TimeUnit.SECONDS)
            val r = res
            android.util.Log.i("PROBE", "big len=$len w=$w ecc=$ecc ok=${r?.ok} ms=${r?.ms}")
        }
        sc.close()
    }
}
