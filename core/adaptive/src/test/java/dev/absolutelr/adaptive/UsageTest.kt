package dev.absolutelr.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTest {
    private val min = 60_000L
    private fun e(kind: Int, pkg: String, at: Long, part: String = "A") = Trail(kind, pkg, part, at * min)
    private fun real(name: String) = javaClass.getResource("/android15/$name")!!.readText()

    @Test fun an_app_is_in_sight_while_one_of_its_screens_is() {
        val d = Usage.day(listOf(e(1, "a", 10, "Uno"), e(1, "a", 14, "Dos"), e(2, "a", 14, "Uno"), e(23, "a", 15, "Uno"), e(2, "a", 20, "Dos"), e(1, "b", 20), e(2, "b", 25)), 0, 60 * min)
        assertEquals(10 * min, d.apps["a"]!!.front); assertEquals(5 * min, d.apps["b"]!!.front); assertEquals(20 * min, d.apps["a"]!!.last); assertNull(d.front); assertNull(d.lit)
    }

    @Test fun what_works_behind_is_counted_only_out_of_sight() {
        val d = Usage.day(listOf(e(19, "m", 0, "Musica"), e(1, "m", 10), e(2, "m", 20), e(20, "m", 60, "Musica")), 0, 100 * min)
        assertEquals(10 * min, d.apps["m"]!!.front); assertEquals(50 * min, d.apps["m"]!!.behind)
        // it began before anybody looked, and it has not ended
        assertEquals(30 * min, Usage.day(listOf(e(1, "x", 0), e(2, "x", 1), e(20, "s", 30)), 0, 100 * min).apps["s"]!!.behind)
        assertEquals(70 * min, Usage.day(listOf(e(19, "s", 30)), 0, 100 * min).apps["s"]!!.behind)
        // two services at once are the same time once
        assertEquals(20 * min, Usage.day(listOf(e(19, "s", 10, "A"), e(19, "s", 15, "B"), e(20, "s", 25, "A"), e(20, "s", 30, "B")), 0, 100 * min).apps["s"]!!.behind)
    }

    @Test fun only_the_stretch_that_was_asked_for() {
        val d = Usage.day(listOf(e(15, "android", 0), e(1, "a", 5), e(2, "a", 40), e(16, "android", 45)), 30 * min, 60 * min)
        assertEquals(10 * min, d.apps["a"]!!.front); assertEquals(15 * min, d.lit)
        assertEquals("ya estaba encendida", 5 * min, Usage.day(listOf(e(16, "android", 5)), 0, 60 * min).lit)
    }

    @Test fun going_home_is_not_going_to_another_app() {
        val h = setOf("home")
        assertEquals(0, Usage.day(listOf(e(1, "a", 1), e(2, "a", 2), e(1, "home", 2), e(2, "home", 3), e(1, "a", 3)), 0, 9 * min, h).hops)
        val d = Usage.day(listOf(e(1, "a", 1), e(2, "a", 2), e(1, "home", 2), e(2, "home", 3), e(1, "b", 3), e(2, "b", 4), e(1, "a", 4)), 0, 9 * min, h)
        assertEquals(2, d.hops); assertEquals("a", d.front)
    }

    @Test fun turning_the_phone_off_ends_everything() {
        val d = Usage.day(listOf(e(1, "a", 1), e(19, "s", 1), e(26, "android", 5), e(27, "android", 50), e(1, "b", 51)), 0, 60 * min)
        assertEquals(4 * min, d.apps["a"]!!.front); assertEquals(4 * min, d.apps["s"]!!.behind); assertEquals("b", d.front)
    }

    @Test fun following_who_is_in_sight() {
        val s = Sight(setOf("home")); s.feed(listOf(e(1, "a", 1))); assertEquals("a", s.front); s.feed(listOf(e(1, "a", 2, "B"), e(2, "a", 2))); assertEquals("a", s.front)
        s.feed(listOf(e(2, "a", 3, "B"), e(1, "home", 3))); assertEquals("home", s.front); assertEquals(0, s.hops(4 * min))
        s.feed(listOf(e(2, "home", 4), e(1, "b", 4), e(2, "b", 5), e(1, "a", 5))); assertEquals(2, s.hops(6 * min)); assertEquals(1, s.hops(14 * min + min / 2)); assertEquals(0, s.hops(20 * min))
        s.feed(listOf(e(16, "android", 21))); assertNull(s.front)
    }

    @Test fun what_was_going_on_is_not_forgotten_when_the_process_ends() {
        val m = Mind(start = setOf(Mood.BATTERY)); val p = Pulse(0, screen = true, level = 25, charging = false)
        assertEquals("entre los dos límites sigue igual", setOf(Mood.BATTERY), m.step(p).moods); assertTrue(Mind().step(p).moods.isEmpty())
        assertEquals(setOf(Mood.BATTERY), m.step(Pulse(1, true, 25, charging = true)).left)
    }

    // ------------------------------------------------------------ who is running, without the bridge

    @Test fun who_is_running_in_the_words_of_android() {
        val usual = Alive.usual(real("procstats.txt")); assertEquals(91L * 1024, usual["com.android.systemui"]); assertEquals((7.8 * 1024).toLong(), usual["com.android.networkstack.process"])
        val c = Alive.parse(real("activity_lru.txt"), usual, 5)!!
        val by = c.all.associateBy { it.name }
        assertEquals(Weight.FRONT, by["com.google.android.apps.nexuslauncher"]!!.weight); assertEquals(Weight.READY, by["com.google.android.apps.maps"]!!.weight); assertEquals(Weight.RECENT, by["com.google.android.contacts"]!!.weight)
        assertEquals(10143, by["com.google.android.gms"]!!.uid); assertEquals(42L * 1024, by["com.google.android.apps.nexuslauncher"]!!.own)
        val chrome = c.all.filter { it.name.startsWith("com.android.chrome") }; assertEquals(3, chrome.size); assertTrue(chrome.all { it.uid == 10145 })
        assertTrue(c.all.size > 40); assertNull(Alive.parse("nada", usual, 0))
    }

    @Test fun sizes_as_android_writes_them() { assertEquals(512L, Alive.size("512KB")); assertEquals(1_048_576L, Alive.size("1.0GB")); assertNull(Alive.size("x")) }

    // ------------------------------------------------------------ what is kept

    @Test fun notes_and_returns_are_the_same_after_closing() {
        val n = Note(5, Note.Kind.MEMORY, "uno\ndos\t\\n"); val m = Note.read(n.write())!!; assertEquals("uno\ndos \\n", m.text); assertEquals(Note.Kind.MEMORY, m.kind); assertNull(Note.read("basura"))
        val r = mapOf("com.foo" to Return(3, 2)); assertEquals(r, Ledger.returns(Ledger.write(r))); assertTrue(Ledger.returns(null).isEmpty())
    }

    @Test fun the_storage_that_fills_up() {
        fun s(day: Float, mb: Int) = Sample((day * 86_400_000).toLong(), 0, 1, 2, level = 50, charging = false, storage = mb)
        val v = Filling.perDay((0..40).map { s(it / 4f, 50_000 - it * 250 + it % 3 * 30) })!!; assertTrue("$v", v in -1100f..-900f)
        assertNull(Filling.perDay((0..40).map { s(it / 40f, 50_000 - it * 250) }))
        val f = Doctor.look(Facts(0, storage = 20_000L to 100_000L, filling = v)).findings.single { it.id == "store.fast" }; assertNotNull(f); assertTrue(f.evidence, "20 días" in f.evidence)
    }

    // ------------------------------------------------------------ what is not usual

    /** A life of [days], one record each quarter of an hour, with the phone resting at night. [last]: how the last day is. */
    private fun life(days: Int, last: (Sample) -> Sample = { it }): List<Sample> { val r = java.util.Random(4); val n = days * 96
        return (0 until n).map { i -> val night = i % 96 < 32; val s = Sample(i * 900_000L, i * 900_000L, 3000 + r.nextInt(500) - (if (night) 0 else 400), 7400, level = 60, charging = false, celsius = 29f + r.nextFloat() * 3 + (if (night) 0 else 3), cpu = (if (night) 2 else 18) + r.nextInt(5), screen = if (night) 0 else 80); if (i >= n - 96) last(s) else s }
    }
    private val end = 6 * 86_400_000L

    @Test fun a_normal_day_is_not_strange() { assertTrue(Odd.look(life(6), null, end)!!.isEmpty()); assertNull("un día solo no dice qué es lo habitual", Odd.look(life(2), null, 2 * 86_400_000L)) }

    @Test fun a_day_that_is_not_like_the_others() {
        val o = Odd.look(life(6) { it.copy(available = it.available - 900, cpu = if (it.screen == 0) 31 else it.cpu) }, null, end)!!
        assertEquals(listOf("room", "idle"), o.map { it.id })
        val f = Doctor.look(Facts(0, odd = o)); assertEquals(2, f.findings.size); assertTrue(f.findings[0].evidence, "lo habitual acá es" in f.findings[0].evidence)
        assertTrue("un poco peor no alcanza", Odd.look(life(6) { it.copy(available = it.available - 250) }, null, end)!!.isEmpty())
    }
}
