package app.combcode

import org.junit.Assert.*
import org.junit.Test

class TicketTest {
    private val now = 1_800_000_000_000L

    @Test fun futureTicketIsValid() {
        val p = Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000 + 90_000}\nGate 4, row 7", now)!!
        assertEquals(1, p.tone); assertTrue(p.label.startsWith("Valid until ")); assertEquals("Gate 4, row 7", p.title)
        assertTrue(p.detail.startsWith("Valid for another 1 d 1 h."))
    }

    @Test fun pastTicketIsExpired() {
        val p = Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000 - 1}\nGate 4", now)!!
        assertEquals(2, p.tone); assertTrue(p.label.startsWith("Expired ")); assertTrue(p.detail.contains("shown for reference only"))
    }

    @Test fun exactlyAtExpiryIsStillValid() {
        assertEquals(1, Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000}\nx", now)!!.tone)
    }

    @Test fun emptyBodyAndCrlfParse() {
        assertEquals("", Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000 + 5}", now)!!.title)
        assertEquals("a\nb", Payloads.ticket("PRISM-TICKET/1\r\nEXP:${now / 1000 + 5}\r\na\nb", now)!!.title)
    }

    @Test fun malformedFallsBackToPlainText() {
        for (t in listOf("PRISM-TICKET/2\nEXP:5\nx", "PRISM-TICKET/1\nEXP:abc\nx", "PRISM-TICKET/1\nx", "hello", "PRISM-TICKET/1\nEXP:99999999999999999999\nx"))
            assertNull(t, Payloads.ticket(t, now))
    }

    @Test fun pastLabelsMinutesAndSeconds() {
        assertTrue(Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000 + 30}\nx", now)!!.detail.startsWith("Valid for another under a minute."))
        assertTrue(Payloads.ticket("PRISM-TICKET/1\nEXP:${now / 1000 + 600}\nx", now)!!.detail.startsWith("Valid for another 10 min."))
    }
}
