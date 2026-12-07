package app.combcode

import org.junit.Assert.*
import org.junit.Test

class QuadLeadTest {
    private fun sq(x: Float, y: Float, s: Float = 200f) = floatArrayOf(x, y, x + s, y, x + s, y + s, x, y + s)

    @Test fun steadyMotionIsLeadByTheLatency() {
        val l = QuadLead(); var out = FloatArray(8)
        for (i in 0 until 10) { val t = i * 66L; out = l.update(sq(100f + i * 12f, 50f), t, t + 50) }
        // 12 px per 66 ms; the code is now 50 ms further on
        val truth = 100f + 9 * 12f + 12f * 50 / 66
        assertEquals(truth, out[0], 1.5f)
    }

    @Test fun stopDropsTheLead() {
        val l = QuadLead()
        for (i in 0 until 8) { val t = i * 66L; l.update(sq(100f + i * 12f, 50f), t, t + 50) }
        val out = l.update(sq(100f + 7 * 12f, 50f), 8 * 66L, 8 * 66L + 50)
        assertEquals(100f + 7 * 12f, out[0], 0.01f)
    }

    @Test fun reversalDropsTheLead() {
        val l = QuadLead()
        for (i in 0 until 8) { val t = i * 66L; l.update(sq(100f + i * 12f, 50f), t, t + 50) }
        val out = l.update(sq(100f + 7 * 12f - 10f, 50f), 8 * 66L, 8 * 66L + 50)
        assertEquals(100f + 7 * 12f - 10f, out[0], 0.01f)
    }

    @Test fun jitterGetsNoLead() {
        val l = QuadLead(); var out = FloatArray(8); val r = java.util.Random(3)
        for (i in 0 until 30) { val t = i * 66L; out = l.update(sq(100f + r.nextFloat() * 0.5f, 50f), t, t + 50) }
        assertEquals(100f, out[0], 1.0f)
    }

    @Test fun leadIsCapped() {
        val l = QuadLead(); var out = FloatArray(8)
        for (i in 0 until 8) { val t = i * 66L; out = l.update(sq(100f + i * 100f, 50f), t, t + 500) }
        assertTrue(out[0] - (100f + 7 * 100f) <= 50.01f)
    }

    @Test fun firstFrameAndResetPassThrough() {
        val l = QuadLead(); val q = sq(10f, 10f)
        assertArrayEquals(q, l.update(q, 0, 50), 0f)
        for (i in 1 until 6) l.update(sq(10f + i * 20f, 10f), i * 66L, i * 66L + 50)
        l.reset(); assertArrayEquals(q, l.update(q, 1000, 1050), 0f)
    }
}
