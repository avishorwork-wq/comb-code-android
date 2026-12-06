package app.combcode

/**
 * Display-only lock for the finder brackets. It takes the locator's raw boxes and returns the box the overlay
 * should show. It never feeds the reader and the reader never reads it: it cannot change what gets decoded.
 *
 * - A new target is taken only after two agreeing detections.
 * - Small detection noise is ignored, so a held lock stays still.
 * - A real move is accepted after two agreeing detections, a jump to somewhere else after three.
 * - A single odd detection is ignored.
 * - Missing detections keep the last confident box for [holdMs].
 * Boxes are [x, y, w, h, frameW, frameH] in frame pixels.
 */
/**
 * The seam for the finder overlay. Anything that turns raw detections into the box to display fits here, so a learned
 * locator can replace [VisualLock] later without touching the screen code. Boxes are [x, y, w, h, frameW, frameH].
 */
interface BoxLock {
    fun update(box: FloatArray?, tMs: Long): FloatArray?
    fun reset()
}

class VisualLock(
    private val holdMs: Long = 1000L,
    private val noiseShift: Float = 0.05f,   // centre move below this fraction of the box size is noise
    private val noiseScale: Float = 0.07f,   // size change below this fraction is noise
    private val moveConfirm: Int = 2,
    private val jumpConfirm: Int = 3,
) : BoxLock {
    private var held: FloatArray? = null
    private var heldAt = 0L
    private var pend: FloatArray? = null
    private var pendN = 0

    override fun reset() { held = null; pend = null; pendN = 0 }

    /** [box] is the newest detection or null when the locator found nothing. Returns the box to show, or null. */
    override fun update(box: FloatArray?, tMs: Long): FloatArray? {
        val h = held
        if (box == null) {
            if (h != null && tMs - heldAt > holdMs) reset()
            return held
        }
        if (h == null) {
            val p = pend
            if (p != null && iou(p, box) > 0.5f) { pendN++ } else { pend = box.copyOf(); pendN = 1 }
            if (pendN >= 2) { held = avg(pend!!, box); heldAt = tMs; pend = null; pendN = 0 }
            return held
        }
        val s = maxOf(h[2], h[3])
        val shift = Math.hypot((box[0] + box[2] / 2 - h[0] - h[2] / 2).toDouble(), (box[1] + box[3] / 2 - h[1] - h[3] / 2).toDouble()).toFloat() / s
        val scale = Math.abs(maxOf(box[2], box[3]) - s) / s
        if (shift < noiseShift && scale < noiseScale) {   // same place: keep the lock still
            heldAt = tMs; pend = null; pendN = 0
            return held
        }
        val near = iou(h, box)
        val need = if (near >= 0.25f) moveConfirm else jumpConfirm
        val p = pend
        if (p != null && iou(p, box) > 0.6f) { pendN++; pend = avg(p, box) } else { pend = box.copyOf(); pendN = 1 }
        if (pendN >= need) { held = pend; heldAt = tMs; pend = null; pendN = 0 }
        else if (tMs - heldAt > holdMs) reset()
        return held
    }

    private fun avg(a: FloatArray, b: FloatArray) = FloatArray(6) { (a[it] + b[it]) / 2f }.also { it[4] = b[4]; it[5] = b[5] }

    private fun iou(a: FloatArray, b: FloatArray): Float {
        val x1 = maxOf(a[0], b[0]); val y1 = maxOf(a[1], b[1]); val x2 = minOf(a[0] + a[2], b[0] + b[2]); val y2 = minOf(a[1] + a[3], b[1] + b[3])
        val i = maxOf(0f, x2 - x1) * maxOf(0f, y2 - y1)
        val u = a[2] * a[3] + b[2] * b[3] - i
        return if (u <= 0f) 0f else i / u
    }
}
