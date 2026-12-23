package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.data.Codec
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.perf.Limit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VaultTest {
    private fun played(): Played { val g = FakeGame("com.juego", 9f, 9f, noise = 0.25f, scenes = 0.3f); val p = Match.play(g, 20, 1, AiSettings(), body = FakePhone(g, 1, 30f)); return Match.play(g, 20, 2, AiSettings(), p.memory, p.phone, body = FakePhone(g, 2, 30f)) }

    @Test fun `what was learned survives being written and read`() {
        val p = played()
        val back = AiCodec.game(AiCodec.write(p.memory.copy(thread = "UnityMain", picture = "2400 × 1080", ram = 1200)).toString())!!
        assertEquals(p.memory.visits.size, back.visits.size); assertEquals(p.memory.decisions.size, back.decisions.size); assertEquals(p.memory.rungs.size, back.rungs.size)
        assertEquals("UnityMain", back.thread); assertEquals(1200, back.ram)
        p.memory.decisions.zip(back.decisions).forEach { (a, b) -> assertEquals(a.goal, b.goal); assertEquals(a.to, b.to); assertEquals(a.verdict, b.verdict); assertEquals(a.result, b.result); assertEquals(a.before?.stable ?: 0f, b.before?.stable ?: 0f, 0.01f) }
        p.memory.visits.zip(back.visits).forEach { (a, b) -> assertEquals(a.limit, b.limit); assertEquals(a.fadeAt, b.fadeAt); assertEquals(a.stable, b.stable, 0.01f); assertEquals(a.source, b.source) }
        val ph = AiCodec.phone(AiCodec.write(PhoneMemory(312f, 3, 0.62f, 2, false)).toString())
        assertEquals(312f, ph.tau!!, 0.5f); assertEquals(false, ph.limitWorks); assertEquals(2, ph.shareTimes)
    }

    @Test fun `a session with no FPS is not written as zero`() {
        val v = Visit(1, 600, 0, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Source.BATTERY, 30f, 38f, Limit.UNKNOWN, 0f)
        val b = AiCodec.game(AiCodec.write(GameMemory("x", visits = listOf(v))).toString())!!.visits.single()
        assertTrue(b.stable.isNaN()); assertNull(b.fadeAt)
    }

    @Test fun `damaged files do not take the rest with them`() {
        assertNull(AiCodec.game("{")); assertEquals(PhoneMemory(), AiCodec.phone("nada")); assertNull(AiCodec.phone("""{"tau":-4,"share":9}""").tau)
        val m = AiCodec.game("""{"pkg":"x","visits":[{"start":1,"seconds":300,"limit":"RARO"},{"sin":"inicio"}],"decisions":[{"at":1,"goal":"NADA"}]}""")!!
        assertEquals(1, m.visits.size); assertEquals(Limit.UNKNOWN, m.visits[0].limit); assertEquals(0, m.decisions.size)
    }

    @Test fun `it is kept in the phone, game by game`() = runBlocking {
        val dir: File = Files.createTempDirectory("vault").toFile()
        val p = played()
        Vault(dir).apply { load(); save(p.memory, p.phone); save(GameMemory("otro"), p.phone) }
        val v = Vault(dir); v.load()
        assertEquals(setOf("com.juego", "otro"), v.games.value.keys)
        v.forget("com.juego")
        assertEquals(0, v.of("com.juego").visits.size)
        val w = Vault(dir); w.load(); assertEquals(setOf("otro"), w.games.value.keys)
    }

    @Test fun `the settings of the engine come back, and old ones get the default`() {
        val s = Settings(ai = AiSettings(Autonomy.ADVISE, 41.5f, Source.BATTERY, 60, setOf(Lever.LIMIT, Lever.SCALE)))
        assertEquals(s.ai, Codec.settings(Codec.write(s)).ai)
        assertEquals(AiSettings(), Codec.settings("""{"handle":true}""").ai)
        assertEquals("nunca más de 45 °C", 45f, Codec.settings("""{"ai":{"target":70}}""").ai.target, 0f)
    }

    @Test fun `fewer pixels are tried only with permission, in whole sessions, and leave if they do not help`() {
        fun v(i: Int, stable: Float, scale: Int = 100, limit: Limit = Limit.GPU) = Visit(i.toLong(), 900, 0, stable + 5, stable, stable - 10, 2f, Source.SKIN, 32f, 41f, limit, 0.9f, scale = scale)
        val two = GameMemory("x", visits = listOf(v(1, 45f), v(2, 46f)))
        assertEquals(100, Study.sharpness(two, 100, allowed = false).first)
        assertEquals(100, Study.sharpness(GameMemory("x", visits = listOf(v(1, 45f, limit = Limit.CPU), v(2, 46f, limit = Limit.CPU))), 100, true).first)
        assertEquals(85, Study.sharpness(two, 100, true).first)
        fun after(stable: Float) = Study.learn(two, v(3, stable, 85), emptyList(), emptyMap(), emptyList(), 1, null, null, 0)
        assertEquals(Verdict.HELPED, after(56f).decisions.last().verdict); assertEquals(85, Study.sharpness(after(56f), 100, true).first)
        assertEquals(Verdict.NOTHING, after(45f).decisions.last().verdict); assertEquals(100, Study.sharpness(after(45f), 100, true).first)
    }
}
