package app.combcode

import android.graphics.Bitmap

/**
 * Fast code-presence test. A Comb Code is a hexagonal lattice, so gradient directions inside it pile up at three
 * directions 60 degrees apart. Folding the direction angle by six makes that pile-up add up; clutter, noise and
 * single-direction stripes do not. The score is the strongest block's folded sum against what random directions
 * would give. About 10 ms on a camera frame, no decoding.
 */
object LatticeGate {
    private const val SIDE = 640
    private const val BLOCK = 64

    fun score(src: Bitmap): Float {
        val sc = SIDE.toFloat() / maxOf(src.width, src.height)
        val w = if (sc < 1f) (src.width * sc).toInt().coerceAtLeast(16) else src.width
        val h = if (sc < 1f) (src.height * sc).toInt().coerceAtLeast(16) else src.height
        val px = IntArray(w * h)
        if (sc < 1f) { val b = Bitmap.createScaledBitmap(src, w, h, true); b.getPixels(px, 0, w, 0, 0, w, h); if (b !== src) b.recycle() } else src.getPixels(px, 0, w, 0, 0, w, h)
        val l = FloatArray(w * h)
        for (i in px.indices) { val c = px[i]; l[i] = (((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255)) / 3f }
        // light smoothing against pixel noise
        val s = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val up = l[if (y > 0) i - w else i]; val dn = l[if (y < h - 1) i + w else i]
            val lf = l[if (x > 0) i - 1 else i]; val rt = l[if (x < w - 1) i + 1 else i]
            s[i] = (l[i] + up + dn + lf + rt) / 5f
        }
        val bw = w / BLOCK; val bh = h / BLOCK
        if (bw < 1 || bh < 1) return 0f
        val n = bw * bh
        val sw = FloatArray(n); val sw2 = FloatArray(n); val c6 = FloatArray(n); val s6 = FloatArray(n); val c2 = FloatArray(n); val s2 = FloatArray(n)
        for (y in 1 until bh * BLOCK - 1) for (x in 1 until bw * BLOCK - 1) {
            val i = y * w + x
            val gx = s[i + 1] - s[i - 1]; val gy = s[i + w] - s[i - w]
            val m2 = gx * gx + gy * gy
            if (m2 < 1e-6f) continue
            val m = Math.sqrt(m2.toDouble()).toFloat()
            // (gx + i gy)^k / m^(k-1) gives m*cos(k*theta), m*sin(k*theta) without trig
            val re2 = gx * gx - gy * gy; val im2 = 2f * gx * gy
            val re3 = re2 * gx - im2 * gy; val im3 = re2 * gy + im2 * gx
            val re6 = re3 * re3 - im3 * im3; val im6 = 2f * re3 * im3
            val m5 = m2 * m2 * m
            val b = (y / BLOCK) * bw + (x / BLOCK)
            sw[b] += m; sw2[b] += m2
            c2[b] += re2 / m; s2[b] += im2 / m
            c6[b] += re6 / m5; s6[b] += im6 / m5
        }
        var best = 0f
        for (b in 0 until n) {
            if (sw[b] <= 0f) continue
            val r2 = Math.hypot(c2[b].toDouble(), s2[b].toDouble()).toFloat() / sw[b]
            if (r2 >= 0.25f) continue   // one dominant direction: stripes, an edge, not a lattice
            val z = Math.hypot(c6[b].toDouble(), s6[b].toDouble()).toFloat() / Math.sqrt(sw2[b].toDouble()).toFloat()
            if (z > best) best = z
        }
        return best
    }
}
