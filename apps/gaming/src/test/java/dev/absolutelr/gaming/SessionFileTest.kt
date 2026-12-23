package dev.absolutelr.gaming

import dev.absolutelr.gaming.perf.*
import dev.absolutelr.gaming.session.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SessionFileTest {
    @Test fun whatIsWrittenIsWhatIsRead() {
        val t = Track(2)
        repeat(3600) { i -> t.add(buildMap { put(Metric.FPS, 60f - (i % 7) * 0.1f); if (i % 2 == 0) put(Metric.T_SKIN, 38.5f); put(Metric.CPU_MHZ, 2841f) }) }
        val h = FrameHistogram().apply { repeat(5000) { add(16.6f) }; add(80f) }
        val head = SessionHead("123", "com.mojang.minecraftpe", "Minecraft", 123L, 3600, "steady", "Máxima estabilidad", Summary.of(t, h, 0))
        val f = File.createTempFile("lrg", ".lrs")
        val g = File(f.parentFile, "123.lrs")
        SessionFile.write(g, SessionData(head, t, h))
        assertTrue("an hour fits in little: ${g.length()}", g.length() < 60_000)
        assertEquals(head, SessionFile.head(g))
        val d = SessionFile.read(g)!!
        assertEquals(3600, d.track.size)
        assertEquals(59.4f, d.track[Metric.FPS, 6], 0.051f)
        assertTrue("a missing second stays missing", d.track[Metric.T_SKIN, 1].isNaN())
        assertFalse(d.track.has(Metric.GPU))
        assertArrayEquals(h.toArray(), d.frames.toArray())
        g.writeText("broken"); assertNull(SessionFile.head(g)); assertNull(SessionFile.read(g))
        f.delete(); g.delete()
    }
}
