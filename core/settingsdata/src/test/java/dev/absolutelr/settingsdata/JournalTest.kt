package dev.absolutelr.settingsdata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class JournalTest {
    private class Memory(var text: String? = null) : Disk { override fun read() = text; override fun write(text: String) { this.text = text } }
    private fun change(setting: String = "screen.brightness", why: String? = null) = Change(0, setting, "Brillo", "40", "120", "38 %", "71 %", 1_798_000_000_000, why == null, why)

    @Test fun newest_first_and_each_one_with_its_number() {
        val j = Journal(Memory())
        j.add(change("a")); j.add(change("b")); j.add(change("c"))
        assertEquals(listOf("c", "b", "a"), j.all.value!!.map { it.setting })
        assertEquals(listOf(3L, 2L, 1L), j.all.value!!.map { it.id })
    }

    @Test fun it_is_the_same_after_closing_the_app() {
        val m = Memory()
        val odd = change().copy(title = "Tono\tcon\ntodo \\ \\t", before = "", undoes = 4, undone = true, why = "No\r\nfue", ok = false)
        Journal(m).apply { add(change()); add(odd) }
        val again = Journal(m)
        assertNull(again.all.value)
        assertEquals(listOf(odd.copy(id = 2), change().copy(id = 1)), again.load())
    }

    @Test fun a_broken_line_only_loses_itself() {
        val m = Memory()
        Journal(m).apply { add(change("a")); add(change("b")); add(change("c")) }
        val l = m.text!!.split('\n').toMutableList(); l[1] = l[1].take(9)
        assertEquals(listOf("c", "a"), Journal(Memory(l.joinToString("\n"))).load().map { it.setting })
        assertTrue(Journal(Memory("basura\n\n\t\t")).load().isEmpty())
    }

    @Test fun it_does_not_grow_for_ever() {
        val j = Journal(Memory(), limit = 5)
        repeat(12) { j.add(change("s$it")) }
        assertEquals(listOf("s11", "s10", "s9", "s8", "s7"), j.all.value!!.map { it.setting })
        assertEquals(13L, j.add(change()).id)
    }

    @Test fun marking_one_leaves_the_others() {
        val m = Memory()
        val j = Journal(m); j.add(change("a")); j.add(change("b"))
        j.edit(1) { it.copy(undone = true) }
        assertEquals(listOf(false, true), Journal(m).load().map { it.undone })
        j.clear()
        assertTrue(Journal(m).load().isEmpty())
    }

    @Test fun the_file_is_never_left_half_written() {
        val dir = Files.createTempDirectory("lr").toFile()
        val f = File(dir, "historial")
        val d = FileDisk(f)
        assertNull(d.read())
        d.write("uno"); d.write("dos")
        assertEquals("dos", d.read())
        assertEquals(listOf("historial"), dir.list()!!.toList())
        dir.deleteRecursively()
    }
}
