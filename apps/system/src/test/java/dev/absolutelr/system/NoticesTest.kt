package dev.absolutelr.system

import dev.absolutelr.system.phone.Leaving
import dev.absolutelr.system.phone.Slot
import dev.absolutelr.system.phone.withHeads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticesTest {
    @Test fun `what was just dismissed does not come back while Android takes it away`() {
        val l = Leaving(2_000)
        l.go(listOf("a"), now = 10_000)
        assertTrue(l.hides("a", posted = 9_000, now = 10_050))
        assertFalse("another one", l.hides("b", posted = 9_000, now = 10_050))
        assertFalse("a new message with the same key", l.hides("a", posted = 10_020, now = 10_050))
        assertFalse("Android did not take it away: it is shown again", l.hides("a", posted = 9_000, now = 12_001))
        assertFalse("the clock of the phone went back", l.hides("a", posted = 9_000, now = 500))
    }

    private val chat = listOf(Slot("head", "g", head = true, clearable = true), Slot("one", "g", false, true), Slot("two", "g", false, true), Slot("alone", "x", false, true))

    @Test fun `the heading of a group goes with its last notice, and not before`() {
        assertEquals(setOf("one"), withHeads(setOf("one"), chat))
        assertEquals(setOf("one", "two", "head"), withHeads(setOf("one", "two"), chat))
        assertEquals(setOf("alone"), withHeads(setOf("alone"), chat))
        assertEquals("one of another app is left alone", setOf("two", "head"), withHeads(setOf("two"), chat - chat[1]))
    }

    @Test fun `what cannot be dismissed stays`() {
        val fixed = chat.map { if (it.head) it.copy(clearable = false) else it }
        assertEquals(setOf("one", "two"), withHeads(setOf("one", "two"), fixed))
    }
}
