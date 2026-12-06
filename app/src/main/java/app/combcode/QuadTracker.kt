package app.combcode

/**
 * Keeps the brackets on a code after it was read. The reader gives an exact (perspective) quad at read time;
 * the fast locator gives an axis-aligned box every analysis frame. The quad is carried along by the box's
 * motion (translation + uniform scale), so skew/rotation come from the read and move rigidly with the code.
 * predict=true adds clamped velocity extrapolation over the measured pipeline latency (off unless it measurably wins).
 */
class QuadTracker(var predict: Boolean = false, var maxLeadMs: Float = 60f) {
    private var base: FloatArray? = null      // 8 coords at read time, frame px
    private var ref: FloatArray? = null       // locator box [x,y,w,h] matched to base
    var fw = 0f; var fh = 0f
    private var lcx = 0f; private var lcy = 0f; private var lt = 0L; private var vx = 0f; private var vy = 0f
    private var haveS = false; private var decel = false

    fun reset() { base = null; ref = null; haveS = false; vx = 0f; vy = 0f }
    fun start(q: FloatArray) { base = q.copyOf(8); fw = q[8]; fh = q[9]; ref = null; haveS = false; vx = 0f; vy = 0f }
    val active get() = base != null

    /** box = [x,y,w,h,fw,fh] from the locator at time tMs (frame capture time). Returns quad[10] or null. */
    fun update(box: FloatArray, tMs: Long, latencyMs: Float = 0f): FloatArray? {
        val b = base ?: return null
        if (ref == null) ref = floatArrayOf(box[0], box[1], box[2], box[3])
        val r = ref!!
        val cx = box[0] + box[2] / 2; val cy = box[1] + box[3] / 2
        val rcx = r[0] + r[2] / 2; val rcy = r[1] + r[3] / 2
        if (lt != 0L && tMs > lt) {
            val dt = (tMs - lt).toFloat()
            val ivx = (cx - lcx) / dt; val ivy = (cy - lcy) / dt
            // sudden stop / direction change: velocity drops >40% or flips sign. Follow the measurement, no lead this frame.
            val prevSp = Math.hypot(vx.toDouble(), vy.toDouble()); val nowSp = Math.hypot(ivx.toDouble(), ivy.toDouble())
            decel = haveS && (ivx * vx + ivy * vy <= 0f || nowSp < 0.6 * prevSp)
            if (decel) { vx = ivx; vy = ivy } else { vx = if (haveS) vx * 0.6f + ivx * 0.4f else ivx; vy = if (haveS) vy * 0.6f + ivy * 0.4f else ivy }
            haveS = true
        }
        lcx = cx; lcy = cy; lt = tMs
        var px = cx; var py = cy
        if (predict && haveS && !decel) {
            val lead = minOf(latencyMs, maxLeadMs)
            val speed = Math.hypot(vx.toDouble(), vy.toDouble()).toFloat() * 1000f
            if (speed > 40f) { px += vx * lead; py += vy * lead }   // ignore sub-40px/s jitter
        }
        val s = ((box[2] / r[2]) + (box[3] / r[3])) / 2
        val out = FloatArray(10)
        // scale about the reference centre, then move to the (predicted) current centre
        var bcx = 0f; var bcy = 0f
        for (i in 0..3) { bcx += b[2 * i] / 4; bcy += b[2 * i + 1] / 4 }
        val ss = s.coerceIn(0.5f, 2f)
        for (i in 0..3) {
            out[2 * i] = (b[2 * i] - bcx) * ss + bcx + (px - rcx)
            out[2 * i + 1] = (b[2 * i + 1] - bcy) * ss + bcy + (py - rcy)
        }
        out[8] = fw; out[9] = fh
        return out
    }
}
