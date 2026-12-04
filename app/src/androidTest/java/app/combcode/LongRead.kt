package app.combcode

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Does the reader itself read long codes, and how fast? Clean renders (white quiet zone) at native encoder scale and downscaled. */
class LongRead {
    private fun sheet(payload: ByteArray, ecc: Int, mode: Int, scale: Int): Bitmap? {
        val r = Native.encode(payload, -1, ecc, mode, scale) ?: return null
        val cw = r[0]; val ch = r[1]
        val code = Bitmap.createBitmap(IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
        val pad = maxOf(cw, ch) / 12
        val out = Bitmap.createBitmap(cw + 2 * pad, ch + 2 * pad, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(code, pad.toFloat(), pad.toFloat(), null) }
        return out
    }
    private fun text(len: Int): String { val sb = StringBuilder(); var k = 0; while (sb.length < len) sb.append("word").append(k++).append(' '); return sb.toString().take(len) }
    @Test fun run() {
        var engine: ReaderEngine? = null
        val sc = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a -> engine = ReaderEngine(a, a.findViewById<ViewGroup>(android.R.id.content)) }
        val t0 = System.currentTimeMillis()
        while (engine?.ready != true && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200)
        val eng = engine!!
        fun read(b: Bitmap): Pair<Boolean, Long> {
            val l = CountDownLatch(1); var r: ReaderEngine.Result? = null
            eng.decode(b) { r = it; l.countDown() }; l.await(20, TimeUnit.SECONDS)
            return (r?.ok == true) to (r?.ms ?: -1L)
        }
        // warm-up with a small code
        sheet("https://getcombcode.github.io/".toByteArray(), 1, 0, 12)?.let { b -> val w = Bitmap.createScaledBitmap(b, 900, 900 * b.height / b.width, true); repeat(3) { read(w) } }
        for (len in intArrayOf(36, 100, 300, 600, 1000, 1500, 2000, 3000)) for (ecc in intArrayOf(1, 3)) for (mode in intArrayOf(0, 1)) {
            val p = text(len).toByteArray()
            val s = sheet(p, ecc, mode, 12)
            if (s == null) { android.util.Log.i("LREAD", "len=$len ecc=$ecc mode=$mode encode failed: ${Native.lastError()}"); continue }
            val sb = StringBuilder("len=$len ecc=$ecc mode=$mode native=${s.width}x${s.height}:")
            for (w in intArrayOf(s.width, 2400, 1600, 1200, 900, 640)) {
                if (w > s.width) continue
                val b = if (w == s.width) s else Bitmap.createScaledBitmap(s, w, w * s.height / s.width, true)
                val (ok, ms) = read(b); val (ok2, ms2) = read(b)
                sb.append(" w$w=${if (ok) "OK" else "no"}/${ms}ms,${if (ok2) "OK" else "no"}/${ms2}ms")
            }
            android.util.Log.i("LREAD", sb.toString())
        }
        android.util.Log.i("LREAD", "done")
    }
}
