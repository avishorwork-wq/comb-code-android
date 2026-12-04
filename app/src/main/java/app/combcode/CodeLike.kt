package app.combcode

import android.graphics.Bitmap

/** Fast native test: does this frame contain anything colourful and cell-textured enough to be a Comb code? Pure Kotlin, a few ms, no WebView. */
object CodeLike {
    data class F(val satFrac: Float, val hueBins: Int, val edgeFrac: Float, val satBlocks: Int, val ms: Long, val lum: Float = 0f, val lumBlocks: Int = 0)

    fun features(src: Bitmap): F {
        val t0 = System.nanoTime()
        val w = 320; val h = (src.height * 320f / src.width).toInt().coerceAtLeast(8)
        val b = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); if (b !== src) b.recycle()
        val hue = IntArray(w * h) { -1 }
        val hist = IntArray(12); var sat = 0
        for (i in px.indices) {
            val c = px[i]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
            val mx = maxOf(r, g, bl); val mn = minOf(r, g, bl)
            if (mx < 50 || (mx - mn) * 100 < 35 * mx) continue
            val d = (mx - mn).toFloat()
            var hh = when (mx) { r -> ((g - bl) / d) % 6f; g -> (bl - r) / d + 2f; else -> (r - g) / d + 4f }
            if (hh < 0) hh += 6f
            val bin = ((hh / 6f) * 12).toInt().coerceIn(0, 11)
            hue[i] = bin; hist[bin]++; sat++
        }
        val satFrac = sat.toFloat() / px.size
        val bins = hist.count { sat > 0 && it * 100 >= sat * 3 }
        // edges among saturated pixels: neighbour has another hue bin or is unsaturated (cell boundaries)
        var edge = 0
        for (y in 0 until h - 1) for (x in 0 until w - 1) {
            val i = y * w + x; if (hue[i] < 0) continue
            if (hue[i + 1] != hue[i] || hue[i + w] != hue[i]) edge++
        }
        val edgeFrac = if (sat > 0) edge.toFloat() / sat else 0f
        // 16x16 blocks that are mostly saturated and hue-diverse
        var blocks = 0
        var by = 0
        while (by + 16 <= h) { var bx = 0
            while (bx + 16 <= w) {
                var s = 0; var m = 0
                for (y in by until by + 16) for (x in bx until bx + 16) { val hb = hue[y * w + x]; if (hb >= 0) { s++; m = m or (1 shl hb) } }
                if (s >= 100 && Integer.bitCount(m) >= 3) blocks++
                bx += 16 }
            by += 16 }
        // luminance detail: pixels whose neighbour differs by >10 levels; and 16x16 blocks with at least 12% such pixels (cell-scale texture, works in low light)
        val lu = IntArray(w * h) { val c = px[it]; (((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8 }
        var le = 0; val ed = BooleanArray(w * h)
        for (y in 0 until h - 1) for (x in 0 until w - 1) { val i = y * w + x; if (Math.abs(lu[i] - lu[i + 1]) > 10 || Math.abs(lu[i] - lu[i + w]) > 10) { ed[i] = true; le++ } }
        var lb = 0; var by2 = 0
        while (by2 + 16 <= h) { var bx2 = 0
            while (bx2 + 16 <= w) { var e = 0; for (y in by2 until by2 + 16) for (x in bx2 until bx2 + 16) if (ed[y * w + x]) e++; if (e >= 31) lb++; bx2 += 16 }
            by2 += 16 }
        return F(satFrac, bins, edgeFrac, blocks, (System.nanoTime() - t0) / 1_000_000, le.toFloat() / px.size, lb)
    }

    /** Frame with no detail at all (lens cap, black, flat colour). On all 772 golden scenes the least detailed readable one has lum 0.0024; flat junk is 0.000. Threshold 0.001. */
    fun flat(src: Bitmap): Boolean = features(src).lum < 0.001f
}
