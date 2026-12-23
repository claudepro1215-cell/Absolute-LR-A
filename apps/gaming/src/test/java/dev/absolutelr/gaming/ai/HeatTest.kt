package dev.absolutelr.gaming.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

class HeatTest {
    /** A clean curve, with the noise and the steps of a tenth of a real sensor. */
    private fun curve(tau: Float, from: Float, to: Float, seconds: Int, seed: Int): Heat {
        val r = Random(seed); val h = Heat()
        for (t in 0 until seconds) h.push(t, Math.round((to + (from - to) * exp(-t / tau) + (r.nextFloat() - 0.5f) * 0.2f) * 10) / 10f)
        return h
    }

    @Test fun `it says nothing until it has seen enough`() { assertNull(curve(300f, 32f, 44f, 30, 1).forecast()) }

    @Test fun `five minutes ahead, on curves it has never seen`() {
        val errors = ArrayList<Float>(); var inside = 0
        for (tau in listOf(150f, 300f, 600f)) for (to in listOf(38f, 42f, 47f)) for (seen in listOf(120, 180, 300)) for (seed in 1..6) {
            val f = curve(tau, 31f, to, seen, seed).forecast()!!
            val real = to + (31f - to) * exp(-(seen + 300) / tau)
            errors += abs(f.soon - real); if (abs(f.soon - real) <= f.band * 1.25f) inside++
        }
        val s = errors.sorted()
        println("pronóstico a 5 min: error mediano %.2f °C, 90 %% de los casos bajo %.2f °C, dentro de su margen %d %%".format(s[s.size / 2], s[s.size * 9 / 10], inside * 100 / errors.size))
        assertTrue("mediana ${s[s.size / 2]}", s[s.size / 2] < 0.6f)
        assertTrue("p90 ${s[s.size * 9 / 10]}", s[s.size * 9 / 10] < 2f)
        assertTrue("margen ${inside * 100 / errors.size}", inside >= errors.size * 0.75f)
    }

    /** With scenes that change, as in a game: worse than on a clean curve, and it has to say so. */
    @Test fun `five minutes ahead, playing`() {
        val errors = ArrayList<Float>(); var inside = 0
        for (g in listOf(FakeGame("a", 6f, 11.5f), FakeGame("b", 13f, 6f), FakeGame("c", 4f, 4.5f))) for (seed in 1..6) {
            val p = FakePhone(g, seed, 28f); val h = Heat(); val t = ArrayList<Float>(); val asked = HashMap<Int, Forecast>()
            repeat(1000) { s -> val b = p.second(); t += b.temp; h.push(s, b.temp); if (s == 120 || s == 240 || s == 480) asked[s] = h.forecast()!! }
            for ((s, f) in asked) { val e = abs(f.soon - t.subList(s + 297, s + 303).average().toFloat()); errors += e; if (e <= f.band * 1.25f) inside++ }
        }
        val s = errors.sorted()
        println("pronóstico a 5 min jugando: error mediano %.2f °C, 90 %% bajo %.2f °C, dentro de su margen %d %%".format(s[s.size / 2], s[s.size * 9 / 10], inside * 100 / errors.size))
        assertTrue("mediana ${s[s.size / 2]}", s[s.size / 2] < 1.2f)
    }

    @Test fun `a flat temperature is not a fire`() {
        val h = Heat(); val r = Random(4)
        for (t in 0 until 200) h.push(t, 36f + Math.round((r.nextFloat() - 0.5f) * 3) / 10f)
        val f = h.forecast()!!
        assertTrue("${f.soon}", abs(f.soon - 36f) < 0.8f)
        assertNull(f.reaches(43f))
    }

    @Test fun `a sudden climb is seen at once`() {
        val h = Heat()
        for (t in 0 until 60) h.push(t, 35f)
        for (t in 0 until 50) h.push(60 + t, 35f + t * 2.4f / 60)
        assertEquals(2.4f, h.forecast()!!.lately, 0.5f)
    }

    @Test fun `it cools down too`() { val f = curve(300f, 44f, 34f, 200, 2).forecast()!!; assertTrue(f.perMinute < -0.3f); assertTrue(f.soon < f.now - 1f) }

    @Test fun `statistics of the frames`() {
        // 59 frames at 60 per second and one of 100 ms, every second
        val beats = List(20) { Beat(FloatArray(54) { i -> if (i == 30) 100f else 16.67f }, 54f) }
        val s = Frames.shot(beats)!!
        assertEquals(60f, s.hitches, 2f)
        assertEquals("el 10 % del tiempo está en los cuadros lentos", 10f, s.stable, 0.1f)
        val even = Frames.shot(List(20) { Beat(FloatArray(60) { 16.67f }, 60f) })!!
        assertEquals(60f, even.stable, 0.1f); assertEquals(0f, even.hitches, 0f); assertEquals(0f, even.jitter, 0.001f)
        assertEquals(60, Frames.sustainable(FloatArray(1000) { 16.67f }, listOf(120, 60, 40, 30)))
    }

    @Test fun `only limits that the screen can divide`() {
        assertEquals(listOf(120, 60, 40, 30), Ladder.of(listOf(120)))
        assertEquals(listOf(120, 90, 60, 45, 40, 30), Ladder.of(listOf(60, 90, 120)))
        assertEquals(60, Ladder.screen(60, listOf(60, 90, 120), cool = true)); assertEquals(120, Ladder.screen(60, listOf(60, 90, 120), cool = false)); assertEquals(90, Ladder.screen(45, listOf(60, 90, 120), cool = true))
    }

    @Test fun `luck is not an improvement`() {
        val r = Random(9); var fooled = 0
        repeat(400) { val a = List(12) { r.nextFloat() }; val b = List(12) { r.nextFloat() }; if (Odds.compare(a, b).sure >= 0.8f) fooled++ }
        assertTrue("$fooled de 400", fooled < 400 * 0.12)
        assertTrue(Odds.compare(List(12) { it / 12f }, List(12) { 2 + it / 12f }).sure > 0.95f)
    }
}
