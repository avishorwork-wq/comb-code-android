package app.combcode

import java.util.Random
import org.junit.Assert.*
import org.junit.Test

class VisualLockTest {
    private fun box(x: Float, y: Float, s: Float = 300f) = floatArrayOf(x, y, s, s, 1280f, 720f)

    @Test fun jitterNeverMovesAHeldLock() {
        val l = VisualLock(); val r = Random(7)
        var first: FloatArray? = null; var moves = 0; var prev: FloatArray? = null
        for (i in 0 until 600) {
            val o = l.update(box(400f + r.nextFloat() * 20 - 10, 200f + r.nextFloat() * 20 - 10, 300f + r.nextFloat() * 12 - 6), i * 33L)
            if (o != null) { if (first == null) first = o; if (prev != null && !prev.contentEquals(o)) moves++; prev = o }
        }
        assertNotNull(first); assertEquals(0, moves)
    }

    @Test fun oneOddBoxIsIgnored() {
        val l = VisualLock()
        for (i in 0 until 5) l.update(box(400f, 200f), i * 33L)
        val held = l.update(box(400f, 200f), 200L)!!
        assertTrue(l.update(box(900f, 50f, 120f), 233L)!!.contentEquals(held))
        assertTrue(l.update(box(400f, 200f), 266L)!!.contentEquals(held))
    }

    @Test fun realMoveIsFollowedAfterConfirmation() {
        val l = VisualLock()
        for (i in 0 until 5) l.update(box(400f, 200f), i * 33L)
        var out: FloatArray? = null
        for (i in 0 until 4) out = l.update(box(520f, 260f), 300L + i * 33L)
        assertEquals(520f, out!![0], 1f)
    }

    @Test fun jumpElsewhereNeedsThreeAgreeingBoxes() {
        val l = VisualLock()
        for (i in 0 until 5) l.update(box(100f, 100f), i * 33L)
        assertEquals(100f, l.update(box(800f, 400f), 300L)!![0], 0.1f)
        assertEquals(100f, l.update(box(800f, 400f), 333L)!![0], 0.1f)
        assertEquals(800f, l.update(box(800f, 400f), 366L)!![0], 0.1f)
    }

    @Test fun lossIsHeldThenDropped() {
        val l = VisualLock()
        for (i in 0 until 5) l.update(box(400f, 200f), i * 33L)
        val held = l.update(box(400f, 200f), 200L)!!
        assertTrue(l.update(null, 500L)!!.contentEquals(held))
        assertTrue(l.update(null, 1100L)!!.contentEquals(held))
        assertNull(l.update(null, 1300L))
    }

    @Test fun noCodeNeverLocks() {
        val l = VisualLock()
        for (i in 0 until 100) assertNull(l.update(null, i * 33L))
        assertNull(l.update(box(10f, 10f), 4000L))   // a single detection is not a lock
    }
}
