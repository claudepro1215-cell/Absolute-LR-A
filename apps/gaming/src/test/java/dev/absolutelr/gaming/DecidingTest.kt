package dev.absolutelr.gaming

import dev.absolutelr.gaming.ai.*
import dev.absolutelr.gaming.auto.*
import dev.absolutelr.gaming.bench.*
import dev.absolutelr.gaming.check.*
import dev.absolutelr.gaming.data.*
import dev.absolutelr.gaming.memory.*
import dev.absolutelr.gaming.perf.*
import dev.absolutelr.gaming.profile.*
import dev.absolutelr.gaming.vivid.Expert
import org.junit.Assert.*
import org.junit.Test

class DecidingTest {
    private fun visit(avg: Float, stable: Float, limit: Limit = Limit.GPU, heat: Boolean = false, cap: Int = 0) = Visit(1, 900, cap, avg, stable, stable * 0.8f, 2f, Source.SKIN, 32f, 40f, limit, 0.8f, if (heat) 400 else null, 41f, heat)
    private fun know(vararg v: Visit) = GameMemory("g", visits = v.toList())
    private val well = Ground(80, false, 33f, 120)

    @Test fun lrPicksWithReasons() {
        fun id(m: GameMemory?, g: Ground = well) = Chooser.pick(m, g).also { assertTrue(it.why.length > 10) }.profile.id
        assertEquals("primero se mide", "balanced", id(null)); assertEquals("balanced", id(GameMemory("g")))
        assertEquals("con calor pierde", "steady", id(know(visit(80f, 60f, heat = true), visit(78f, 61f, heat = true))))
        assertEquals("disparejo", "steady", id(know(visit(100f, 60f))))
        assertEquals("hay lugar", "max", id(know(visit(75f, 70f))))
        assertEquals("ya llega", "balanced", id(know(visit(119f, 116f))))
        assertEquals("poca batería", "saving", id(know(visit(75f, 70f)), well.copy(level = 12))); assertEquals("max", id(know(visit(75f, 70f)), well.copy(level = 12, charging = true)))
        assertEquals("ya está caliente", "steady", id(know(visit(75f, 70f)), well.copy(temp = 42f)))
        for (a in listOf(30f, 60f, 119f)) for (h in listOf(true, false)) for (t in listOf(25f, 45f)) assertNotEquals("Extreme es una decisión de la persona", "extreme", id(know(visit(a, a * 0.9f, heat = h)), well.copy(temp = t)))
    }

    @Test fun whoDecides() {
        val all = Profile.DEFAULTS
        val pick = { Pick(Profile.MAX, "porque sí") }
        assertEquals(Profile.MAX to "porque sí", Deciding.mode(Command.AUTO, null, "balanced", all, pick))
        assertEquals("lo fijado gana", Profile.EXTREME to null, Deciding.mode(Command.AUTO, "extreme", "balanced", all, pick))
        assertEquals("a mano no elige LR", Profile.STEADY to null, Deciding.mode(Command.MANUAL, null, "steady", all, pick))
        assertEquals("un perfil borrado", Profile.BALANCED to null, Deciding.mode(Command.MANUAL, "own-9", "tampoco", all, pick))
    }

    @Test fun vividGoesWithTheGame() {
        val on = VividConfig(true, 60)
        assertEquals(60, Deciding.full(Profile.MAX, Tweaks(), on).vivid); assertNull(Deciding.full(Profile.MAX, Tweaks(), on.copy(on = false)).vivid)
        assertEquals("el juego dice que no", 0, Deciding.full(Profile.MAX, Tweaks(vivid = 0), on).vivid)
        assertNull("si está siempre, la sesión no lo toca", Deciding.full(Profile.MAX, Tweaks(), on.copy(reach = Reach.ALWAYS)).vivid)
        assertNull("sin LR Gaming tampoco", Deciding.full(Profile.NONE, Tweaks(), on).vivid)
    }

    @Test fun slidersOfHyperOs() {
        val was = """{"color_gamut":2,"color_r":235,"color_g":246,"color_b":255,"color_hue":0,"color_saturation":-8,"color_value":7,"contrast_ratio":0,"gamma":220}"""
        assertTrue(Expert.knows(was)); assertFalse(Expert.knows(null)); assertFalse(Expert.knows("null")); assertFalse(Expert.knows("{}"))
        val o = org.json.JSONObject(Expert.with(was, 50)!!)
        assertEquals(21, o.optInt("color_saturation")); assertTrue(o.optInt("contrast_ratio") in 1..12)
        for (k in listOf("color_gamut" to 2, "color_r" to 235, "color_g" to 246, "color_b" to 255, "color_hue" to 0, "color_value" to 7, "gamma" to 220)) assertEquals(k.first, k.second, o.optInt(k.first))
        assertEquals(50, org.json.JSONObject(Expert.with(was, 100)!!).optInt("color_saturation")); assertEquals(-8, org.json.JSONObject(Expert.with(was, 0)!!).optInt("color_saturation"))
        assertNull(Expert.with("roto", 50))
        assertTrue("el enlace lo acepta", dev.absolutelr.gaming.link.Orders.accepts(listOf("settings", "put", "system", "expert_data", Expert.with(was, 70)!!)))
    }

    private fun turn(fps: Float, noise: Float = 1.5f, n: Int = 300): Pair<Summary, Track> {
        val t = Track(); val f = FrameHistogram(); val r = java.util.Random(7 + fps.toLong())
        repeat(n) { val v = fps + r.nextGaussian().toFloat() * noise; t.add(mapOf(Metric.FPS to v, Metric.RAM_FREE to 2000f)); repeat(v.toInt() / 4) { f.add(1000f / v) } }
        return Summary.of(t, f, 0) to t
    }

    @Test fun comparesWithoutInventing() {
        val data = mapOf("0" to turn(60f), "1" to turn(60.6f), "2" to turn(66f), "3" to turn(52f), "4" to turn(70f, n = 20))
        var b = Bench("g", 5)
        assertEquals("primero la referencia", "none", b.next!!.id)
        b = b.with(Run("none", "0", 1000, 32f, 80)); assertEquals("balanced", b.next!!.id)
        assertEquals(2.5f, b.cooling(36f), 0.01f); assertEquals(0f, b.cooling(33f), 0f); assertEquals(0f, b.cooling(Float.NaN), 0f)
        for ((i, m) in Profile.MODES.withIndex()) b = b.with(Run(m.id, "${i + 1}", 2000, if (m.id == "max") 38f else 32.5f, 70))
        assertNull(b.next)
        val rows = Ranking.rows(b) { data[it] }
        assertEquals(listOf(Mark.BASE, Mark.SAME, Mark.BETTER, Mark.WORSE, Mark.SHORT), rows.map { it.verdict })
        assertEquals(10f, rows[2].gain!!, 1.2f)
        assertTrue("avisa que no empezaron igual", rows[3].doubts.single().contains("más caliente"))
        assertEquals(b, Bench.read(Bench.write(listOf(b))).getValue("g")); assertTrue(Bench.read("roto").isEmpty())
        assertTrue("sin referencia no hay veredicto", Ranking.rows(b.copy(runs = b.runs.drop(1))) { data[it] }.all { it.verdict == Mark.SHORT })
    }

    /** Stable FPS holds the game at 60 on purpose: judged by the mean it would always lose, which is not what it is for. */
    @Test fun stableIsJudgedByTheSlowestFrames() {
        val (s0, t0) = turn(90f); val (s1, t1) = turn(60f)
        val data = mapOf("0" to (s0.copy(lowFps = 38f) to t0), "1" to (s1.copy(lowFps = 52f) to t1), "2" to (s1.copy(lowFps = 39f) to t1), "3" to (s1.copy(lowFps = 52f) to t1))
        fun row(mode: String, id: String, missed: List<String> = emptyList()) = Ranking.rows(Bench("g", 5, listOf(Run("none", "0", 1000, 32f, 80), Run(mode, id, 2000, 32f, 80, missed = missed)))) { data[it] }.last()
        row("steady", "1").let { assertEquals(Mark.BETTER, it.verdict); assertTrue(it.byLow); assertEquals(36.8f, it.judged!!, 0.5f); assertEquals(100f, it.held!!, 3f) }
        assertEquals("3 % en un solo número puede ser suerte", Mark.SAME, row("steady", "2").verdict)
        assertEquals("los demás, por el promedio", Mark.WORSE, row("max", "3").verdict)
        assertTrue("lo que no se aplicó, se dice", row("extreme", "3", listOf("Resolución al 80 %")).doubts.single().contains("resolución al 80 %"))
        val b = Bench("g", 3, listOf(Run("max", "3", 5, 30f, 50, true, listOf("Tope", "Otra")))); assertEquals(b, Bench.read(Bench.write(listOf(b))).getValue("g"))
    }

    @Test fun whatAGameAlreadyHadComesBack() {
        fun line(scale: String, fps: Int) = "com.g interventions:  [Name:com.g Modes: {4=[Game Mode:4,Scaling:$scale,Use Angle:false,Fps:$fps,Loading Boost Duration:-1]}]"
        assertEquals("1", GameModes.custom("No intervention found for package com.g")); assertEquals("1", GameModes.custom(line("-1.0", 0)))
        assertEquals("0.9|60", GameModes.custom(line("0.9", 60))); assertEquals("disable|45", GameModes.custom(line("-1.0", 45))); assertEquals("0.7|0", GameModes.custom(line("0.7", 0)))
    }

    @Test fun theSameSlidersWrittenInAnotherOrder() {
        assertTrue(Expert.same("""{"color_saturation":30,"gamma":220}""", """{"gamma":220,"color_saturation":30}""")); assertFalse(Expert.same("""{"color_saturation":30}""", """{"color_saturation":29}""")); assertFalse(Expert.same(null, "{}")); assertFalse(Expert.same("""{"color_saturation":30}""", """{"color_saturation":30,"gamma":1}"""))
    }

    @Test fun saysWhatHurtsAndWhatCanBeDone() {
        fun ids(s: Scene) = Checkup.of(s) { it }.map { it.id }
        assertEquals("todo bien, nada que decir", emptyList<String>(), ids(Scene(linked = true, freeShare = 0.5f, status = 0, temp = 33f, level = 80, hz = 120, topHz = 120)))
        val busy = AppLoad("com.sync", listOf(Proc(1, 10200, 500, 200_000, 0, 0, 1, "com.sync")), 45f)
        val bad = Checkup.of(Scene(true, saver = true, freeShare = 0.08f, status = 2, load = listOf(busy), hz = 60, topHz = 120, wantsTop = true, playing = true, steadiness = 0.7f, gpu = 98f), { "Sync" })
        assertEquals(setOf("heat", "saver", "ram", "cpu:com.sync", "hz", "even"), bad.map { it.id }.toSet())
        assertEquals("lo grave primero", bad.map { it.weight.ordinal }.sorted(), bad.map { it.weight.ordinal })
        assertEquals(Fix.Close("com.sync"), bad.first { it.id == "cpu:com.sync" }.fix)
        assertNull("si la protegió, no se ofrece cerrarla", Checkup.of(Scene(true, load = listOf(busy), protected = setOf("com.sync")), { "Sync" }).single().fix)
        assertEquals(listOf("link"), ids(Scene(linked = false)))
    }

    /** In Extreme the engine does not lower anything for heat, until Android itself says that it is serious. */
    @Test fun saysThatSomethingIsStillToBePutBack() {
        assertEquals("owed", Checkup.of(Scene(false, owed = true), { it }).first().id)
        assertTrue("con el enlace vuelve solo: no hay nada que avisar", Checkup.of(Scene(true, owed = true), { it }).none { it.id == "owed" })
    }

    @Test fun extremeOnlyBrakesInAnEmergency() {
        fun first(stance: Stance, status: (Int) -> Int): Int? {
            val p = Pilot(AiSettings(stance = stance), GameMemory("g"), PhoneMemory(), Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { 0L }
            for (i in 1..900) p.beat(Beat(FloatArray(100) { 10f }, 100f, 34f + i * 0.0135f, status(i)))?.let { return i }
            return null
        }
        assertNull(first(Stance.LAST) { 0 }); assertTrue(first(Stance.CARE) { 0 }!! < 800)
        val at = first(Stance.LAST) { if (it >= 500) 3 else 1 }!!
        assertTrue("reacciona enseguida: $at", at in 500..502)
    }
}
