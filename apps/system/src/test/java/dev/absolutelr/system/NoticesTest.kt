package dev.absolutelr.system

import dev.absolutelr.system.phone.Leaving
import dev.absolutelr.system.phone.NoticeAct
import dev.absolutelr.system.phone.Slot
import dev.absolutelr.system.phone.stillThere
import dev.absolutelr.system.phone.withHeads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private val file = NoticeAct("Archivar", 0, false)
    private val bin = NoticeAct("Eliminar", 1, false)
    private val answer = NoticeAct("Responder", 2, true)

    @Test fun `the button that was touched, and never another one that took its place`() {
        assertEquals(file, stillThere(listOf(file, bin, answer), file))
        assertEquals("it moved", file.copy(index = 1), stillThere(listOf(bin.copy(index = 0), file.copy(index = 1)), file))
        assertNull("another one is in its place", stillThere(listOf(bin.copy(index = 0)), file))
        assertNull("nothing is left", stillThere(emptyList(), file))
        assertNull("two with the same name: it does not guess", stillThere(listOf(file.copy(index = 3), file.copy(index = 4)), file))
    }

    @Test fun `an answer goes to the only place that takes one`() {
        assertEquals(answer.copy(title = "Contestar", index = 0), stillThere(listOf(answer.copy(title = "Contestar", index = 0), bin), answer))
        assertNull("two people: it does not guess", stillThere(listOf(NoticeAct("A Ana", 0, true), NoticeAct("A Beto", 1, true)), answer))
        assertNull(stillThere(listOf(file, bin), answer))
    }
}
