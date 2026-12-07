package app.combcode

/**
 * Moves the tracked outline ahead by the time the measurement took to arrive, so the brackets sit on the code
 * where it is now and not where it was when the frame was taken. Each corner keeps a smoothed velocity; a stop
 * or reversal drops the lead at once, and slow drift gets none.
 */
class QuadLead(private val maxLeadMs: Float = 80f, private val maxLeadFrac: Float = 0.25f) {
    private var last: FloatArray? = null
    private var lastT = 0L
    private val v = FloatArray(8)
    private var have = false

    fun reset() { last = null; lastT = 0L; v.fill(0f); have = false }

    /** q = 8 corner coords measured on the frame captured at captureMs; returns the corners to draw at nowMs. */
    fun update(q: FloatArray, captureMs: Long, nowMs: Long): FloatArray {
        val p = last
        var stopped = false
        if (p != null && captureMs > lastT) {
            val dt = (captureMs - lastT).toFloat()
            var dot = 0f; var ns = 0f; var os = 0f
            val iv = FloatArray(8) { (q[it] - p[it]) / dt }
            for (i in 0 until 8) { dot += iv[i] * v[i]; ns += iv[i] * iv[i]; os += v[i] * v[i] }
            stopped = have && (dot <= 0f || ns < 0.36f * os)
            for (i in 0 until 8) v[i] = if (!have || stopped) iv[i] else v[i] * 0.6f + iv[i] * 0.4f
            have = true
        }
        last = q.copyOf(8); lastT = captureMs
        if (!have || stopped) return q.copyOf(8)
        var cvx = 0f; var cvy = 0f
        for (i in 0..3) { cvx += v[2 * i] / 4; cvy += v[2 * i + 1] / 4 }
        if (Math.hypot(cvx.toDouble(), cvy.toDouble()) < 0.04 && maxAbs(v) < 0.04f) return q.copyOf(8)
        val lead = minOf(maxOf(0f, (nowMs - captureMs).toFloat()), maxLeadMs)
        val size = Math.hypot((q[2] - q[0]).toDouble(), (q[3] - q[1]).toDouble()).toFloat()
        val cap = size * maxLeadFrac
        return FloatArray(8) { q[it] + (v[it] * lead).coerceIn(-cap, cap) }
    }

    private fun maxAbs(a: FloatArray): Float { var m = 0f; for (x in a) m = maxOf(m, Math.abs(x)); return m }
}
