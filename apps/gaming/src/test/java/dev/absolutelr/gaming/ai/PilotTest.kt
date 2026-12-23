package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.perf.Limit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine playing against a phone that does not exist ([FakePhone]). It proves that the decisions make sense and that they
 * are undone when they do not; it says nothing about how much a real phone gains.
 */
class PilotTest {
    private val heavyGpu = FakeGame("GPU pesado", 6f, 11.5f)
    private val heavyCpu = FakeGame("CPU pesado", 13f, 6f)
    private val light = FakeGame("Liviano", 4f, 4.5f)
    private val uneven = FakeGame("Irregular", 9f, 9f, noise = 0.25f, scenes = 0.3f)
    private val extreme = FakeGame("Extremo", 15f, 21f, scenes = 0.2f)
    private val ninety = FakeGame("90 justos", 5f, 9f, scenes = 0.1f)
    private val games = listOf(heavyGpu, heavyCpu, light, uneven, extreme, ninety)

    private fun Played.path() = tunes.fold(ArrayList<Pair<Tune, Int>>()) { a, t -> if (a.isEmpty() || a.last().first != t) a.add(t to 1) else a[a.size - 1] = t to a.last().second + 1; a }.joinToString(" > ") { "${it.first.cap}@${it.first.hz}(${it.second})" }
    private fun Played.say() = decisions.joinToString("\n") { "${it.second}s ${it.goal} ${it.from.words} -> ${it.to.words}: ${it.verdict} ${it.trust} kept=${it.kept}\n   ${it.why}\n   ${it.result}" }

    /** Long sessions, with and without the engine, same game and same phone. The numbers of the table go to docs/LR-AI.md. */
    @Test fun `long sessions are cooler, more even and with no more hitches`() {
        val report = StringBuilder("juego|aire|sin: prom est 1% tir °Cmáx s>43 W|con (3ª sesión): prom est 1% tir °Cmáx s>43 W|recorrido\n")
        var worse = 0
        for (air in listOf(22f, 28f, 34f)) for (g in games) {
            val free = Match.play(g, 30, 3, null, body = FakePhone(g, 3, air))
            var m = GameMemory(g.name); var ph = PhoneMemory(); var p = free
            for (i in 1..3) { p = Match.play(g, 30, i, AiSettings(), m, ph, body = FakePhone(g, i, air)); m = p.memory; ph = p.phone }
            val a = free.part(900); val b = p.part(900)
            fun row(s: Shot, x: Played) = "%.0f %.0f %.0f %.1f %.1f %d %.1f".format(s.avg, s.stable, s.low, s.hitches, x.hottest, x.above(43f), s.power)
            report.append("${g.name}|${air.toInt()}|${row(a, free)}|${row(b, p)}|${p.path()}\n")
            // frames are only given up when the phone was going to spend its time over the target
            val hot = free.above(43f) > 60
            // or when not even the lowest limit is enough
            val fair = if (hot) p.above(43f) < free.above(43f) / 2 || p.tunes.count { it.cap == 30 } > 600 else b.stable >= a.stable * 0.9f && p.above(43f) <= 60
            if (b.hitches > a.hitches + 2.5f || !fair || p.hottest > free.hottest + 0.4f) { worse++; report.append("   PEOR\n").append(p.say()).append('\n') }
        }
        println(report)
        assertEquals(report.toString(), 0, worse)
    }

    /** Three hours in a row: it has to settle, not to go up and down for ever. */
    @Test fun `it settles down in long sessions`() {
        val said = StringBuilder()
        for (g in games) {
            val p = Match.play(g, 180, 5, AiSettings(), GameMemory("x", visits = listOf(visit())), body = FakePhone(g, 5, 28f))
            fun changes(from: Int, to: Int) = (from + 1 until to).count { p.tunes[it] != p.tunes[it - 1] }
            val first = changes(0, 3600); val last = changes(7200, 10800)
            said.append("${g.name}: cambios en la primera hora $first, en la tercera $last; máxima ${p.hottest} °C, sobre 43: ${p.above(43f)} s\n")
            assertTrue("$said", last <= 6 && first <= 16)
        }
        println(said)
    }

    @Test fun `the first session only looks, unless it gets hot`() {
        val p = Match.play(uneven, 12, 1, AiSettings(), body = FakePhone(uneven, 1, 18f))
        assertTrue(p.say(), p.decisions.none { it.goal == Goal.SMOOTH })
        val hot = Match.play(heavyGpu, 12, 1, AiSettings(), body = FakePhone(heavyGpu, 1, 32f, start = 36f))
        assertTrue(hot.say(), hot.decisions.any { it.goal == Goal.COOL })
    }

    @Test fun `it acts before getting there`() {
        val p = Match.play(heavyGpu, 25, 2, AiSettings(), body = FakePhone(heavyGpu, 2, 28f))
        val first = p.decisions.first { it.goal == Goal.COOL }
        assertTrue(p.beats[first.second - 1].temp < 42.5f)
        assertTrue(p.say(), p.hottest <= 43.6f)
    }

    @Test fun `when everything that cools spoils something, the heat still comes first`() {
        var m = GameMemory("x"); var ph = PhoneMemory()
        repeat(2) { i -> val p = Match.play(uneven, 30, i + 1, AiSettings(), m, ph, body = FakePhone(uneven, i + 1, 34f)); m = p.memory; ph = p.phone }
        val p = Match.play(uneven, 30, 3, AiSettings(), m, ph, body = FakePhone(uneven, 3, 34f))
        val free = Match.play(uneven, 30, 3, null, body = FakePhone(uneven, 3, 34f))
        assertTrue(p.say(), p.above(43f) < free.above(43f) / 2)
    }

    @Test fun `a game that does not need anything is left alone`() {
        var m = GameMemory("x"); var ph = PhoneMemory()
        repeat(3) { i -> val p = Match.play(light, 20, i, AiSettings(), m, ph, body = FakePhone(light, i, 25f)); m = p.memory; ph = p.phone; assertTrue(p.say(), p.decisions.isEmpty()) }
    }

    @Test fun `a limit that the phone ignores is found out and not used again`() {
        val g = heavyGpu
        val p = Match.play(g, 20, 1, AiSettings(), body = FakePhone(g, 1, 30f, honest = false), able = setOf(Lever.LIMIT))
        assertTrue(p.say(), p.decisions.any { it.verdict == Verdict.IGNORED })
        assertEquals(false, p.phone.limitWorks)
        val q = Match.play(g, 20, 2, AiSettings(), p.memory, p.phone, body = FakePhone(g, 2, 30f, honest = false))
        assertTrue(q.say(), q.decisions.none { it.to.cap > 0 })
        assertTrue("queda la frecuencia de pantalla", q.decisions.any { it.to.hz in 1..90 })
        val both = Match.play(g, 20, 1, AiSettings(), body = FakePhone(g, 1, 30f, honest = false))
        assertTrue("si la pantalla bajó al mismo ritmo, el límite no queda como comprobado", both.phone.limitWorks != true)
    }

    @Test fun `it never asks for more than the profile`() {
        val base = Tune(cap = 60, hz = 120)
        for (g in games) { val p = Match.play(g, 20, 4, AiSettings(), GameMemory("x", visits = listOf(visit())), base = base, body = FakePhone(g, 4, 30f)); assertTrue(p.path(), p.tunes.all { it.cap in 1..60 }) }
    }

    @Test fun `the floor of the person is kept`() {
        val p = Match.play(heavyGpu, 25, 4, AiSettings(floor = 60), body = FakePhone(heavyGpu, 4, 34f))
        // under it only when the game was already not keeping it: then nothing is taken away
        assertTrue(p.say(), p.decisions.filter { it.to.cap in 1..59 && it.goal != Goal.GUARD }.all { it.to.cap >= it.before!!.stable * 0.95f })
    }

    @Test fun `severe heat does not wait for any test`() {
        val g = light
        val body = FakePhone(g, 1, 25f)
        val pilot = Pilot(AiSettings(), GameMemory("x"), PhoneMemory(), Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0 }
        repeat(60) { pilot.beat(body.second())?.let { pilot.done(true) } }
        val b = body.second()
        val o = pilot.beat(Beat(b.frames, b.fps, 45f, status = 3))
        assertEquals(Goal.GUARD, o!!.goal); assertEquals(30, o.tune.cap)
        pilot.done(true)
        assertEquals(Phase.GUARDING, pilot.view().phase)
        repeat(100) { assertNull(pilot.beat(Beat(b.frames, b.fps, 44f, status = 2))) }
        repeat(130) { pilot.beat(Beat(b.frames, b.fps, 38f, status = 0)) }
        assertEquals("se levanta sola cuando pasó", Phase.HOLDING, pilot.view().phase)
    }

    @Test fun `manual control undoes everything and stays quiet`() {
        val g = heavyGpu; val body = FakePhone(g, 2, 32f)
        val pilot = Pilot(AiSettings(), GameMemory("x"), PhoneMemory(), Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0 }
        repeat(600) { pilot.beat(body.second())?.let { body.tune = it.tune; pilot.done(true) } }
        assertTrue(pilot.tune.cap > 0)
        val o = pilot.manual()
        assertEquals(Tune(), o!!.tune); body.tune = o.tune; pilot.done(true)
        repeat(600) { assertNull(pilot.beat(body.second())) }
        assertEquals(Phase.MANUAL, pilot.view().phase)
    }

    @Test fun `a pause in the middle of a test starts it again`() {
        val g = heavyGpu; val body = FakePhone(g, 2, 32f)
        val pilot = Pilot(AiSettings(), GameMemory("x"), PhoneMemory(), Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0 }
        var n = 0
        while (pilot.view().phase != Phase.TRYING && n++ < 900) pilot.beat(body.second())?.let { body.tune = it.tune; pilot.done(true) }
        assertEquals(Phase.TRYING, pilot.view().phase)
        repeat(100) { pilot.beat(body.second()) }
        pilot.broke()
        repeat(120) { pilot.beat(body.second()) }
        assertEquals("todavía no lo juzga: 100 + 120 s no son 180 seguidos", Verdict.RUNNING, pilot.view().decisions.last().verdict)
        repeat(120) { pilot.beat(body.second())?.let { body.tune = it.tune; pilot.done(true) } }
        assertTrue(pilot.view().decisions.first().verdict != Verdict.RUNNING)
    }

    @Test fun `if somebody else changes the limit, it gives way`() {
        val pilot = Pilot(AiSettings(), GameMemory("x"), PhoneMemory(), Tune(), listOf(60, 120), setOf(Lever.LIMIT), Source.SKIN) { 0 }
        val body = FakePhone(heavyGpu, 1, 34f)
        repeat(100) { pilot.beat(body.second())?.let { pilot.done(true) } }
        pilot.yield("Otra app cambió el límite.")
        repeat(400) { assertNull(pilot.beat(body.second())) }
        assertEquals(Phase.YIELDED, pilot.view().phase)
    }

    @Test fun `only suggesting never changes anything until it is accepted`() {
        val pilot = Pilot(AiSettings(Autonomy.ADVISE), GameMemory("x"), PhoneMemory(), Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0 }
        val body = FakePhone(heavyGpu, 1, 34f)
        repeat(400) { assertNull(pilot.beat(body.second())) }
        val a = pilot.view().advice
        assertNotNull(a)
        assertEquals(a, pilot.accept())
        pilot.done(true)
        assertEquals(a!!.tune, pilot.tune)
    }

    @Test fun `without the link it still follows the heat, and says what it could not see`() {
        val g = light
        val p = Match.play(g, 30, 1, AiSettings(), body = FakePhone(g, 1, 36f, worse = 3.4f), link = false)
        assertTrue(p.say(), p.decisions.isNotEmpty() && p.decisions.all { it.to.cap == 0 })
        assertTrue(p.say(), p.decisions.any { it.result.contains("No se pudieron medir los cuadros") || it.verdict != Verdict.HELPED })
        assertTrue(p.memory.visits.last().avg.isNaN())
    }

    @Test fun `with no temperature it does not invent one`() {
        val pilot = Pilot(AiSettings(), GameMemory("x", visits = listOf(visit())), PhoneMemory(), Tune(), listOf(60, 120), setOf(Lever.LIMIT, Lever.SCREEN), null) { 0 }
        val body = FakePhone(heavyGpu, 1, 34f)
        repeat(900) { val b = body.second(); pilot.beat(Beat(b.frames, b.fps, gpu = b.gpu, thread = b.thread))?.let { body.tune = it.tune; pilot.done(true) } }
        assertNull(pilot.view().forecast)
        assertTrue(pilot.view().decisions.none { it.goal == Goal.COOL })
    }

    @Test fun `losing frames with the heat becomes a pattern, and the target comes down`() {
        // a phone that brakes early, and a person who asks for 45
        val g = FakeGame("Se cansa", 7f, 15f, scenes = 0.02f, noise = 0.04f, own = 60)
        var m = GameMemory("x"); var ph = PhoneMemory()
        repeat(4) { i -> val p = Match.play(g, 30, i + 10, AiSettings(Autonomy.OFF), m, ph, body = FakePhone(g, i + 10, 29f)); m = p.memory; ph = p.phone }
        assertTrue(m.visits.toString(), m.visits.count { it.fadeHeat } >= 2)
        assertTrue(Study.patterns(m).toString(), Study.patterns(m).any { it.title.contains("calor") })
        val on = Study.onset(m, Source.SKIN)!!
        val pilot = Pilot(AiSettings(target = 45f), m, ph, Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0 }
        assertTrue("empezó a perder a $on", pilot.target < 45f)
    }

    @Test fun `the time the phone takes to heat up is learned`() {
        var ph = PhoneMemory(); var m = GameMemory("x")
        repeat(5) { i -> val p = Match.play(light, 25, i, AiSettings(Autonomy.OFF), m, ph, body = FakePhone(light, i, 28f, slow = 200f)); ph = p.phone; m = p.memory }
        assertTrue("$ph", ph.tau!! in 110f..380f)
    }

    private fun visit() = Visit(1, 900, 0, 60f, 50f, 40f, 2f, Source.SKIN, 32f, 40f, Limit.GPU, 0.8f)
}
