package dev.absolutelr.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class JudgingTest {
    private val hour = 3_600_000L

    /** What LR itself did because of the moment, or HyperOS because there is little left, is not a problem. */
    @Test fun whatTheMomentAsksFor_isNotAProblem() {
        fun ids(f: Facts) = Doctor.look(f).findings.map { it.id }
        assertTrue("flow.hz" in ids(Facts(0, scales = listOf(1f, 1f, 1f), hz = 60, top = 120))); assertTrue("flow.hz" !in ids(Facts(0, scales = listOf(1f, 1f, 1f), hz = 60, top = 120, eased = true))); assertTrue("flow.hz" !in ids(Facts(0, scales = listOf(1f, 1f, 1f), hz = 60, top = 120, profile = "saver")))
        assertTrue("conf.saver" in ids(Facts(0, saver = true, profile = "max"))); assertTrue("conf.saver" !in ids(Facts(0, saver = true, profile = "max", low = true)))
    }

    @Test fun samples_comeBackAsTheyWere() {
        val a = Sample(1_700_000_000_000, 5_000, 2500, 7400, 300, 1200, 80, false, 3_900_000, 31.4f, 0, 90_000, 12, 40, 2, 15, "max"); val b = Sample(2, 3, 4, 5, level = 6, charging = true)
        assertEquals(listOf(a, b), Sample.readAll(a.write() + "\n" + b.write() + "\nhalf\ta line")); assertNull(b.charge)
    }

    private fun day(n: Int, profile: String, on: Float, off: Float, dice: Random, from: Long = 0, room: Float = 35f): List<Sample> {
        var charge = 5_000_000f
        return (0 until n).map { i ->
            val lit = i / 4 % 2 == 0
            charge -= 50_000f * (if (lit) on else off) / 4 * (1 + 0.2f * dice.nextGaussian().toFloat())
            if (charge < 500_000) charge = 5_000_000f
            Sample(from + i * hour / 4, from + i * hour / 4 + 1, (7400 * (room + 4 * dice.nextGaussian()) / 100).toInt(), 7400, level = (charge / 50_000).toInt(), charging = false, charge = charge.toLong(), celsius = 31 + dice.nextGaussian().toFloat(), screen = if (lit) 100 else 0, profile = profile)
        }
    }

    @Test fun spells_tellTheScreenApart() {
        val s = Sum(day(200, "a", 12f, 0.8f, Random(1)), 5_000_000); assertEquals(12f, Judge.median(s.on)!!, 1f); assertEquals(0.8f, Judge.median(s.off)!!, 0.15f)
        // with only the percentage it also works, with fewer and longer stretches
        val c = Sum(day(200, "a", 12f, 0.8f, Random(1)).map { it.copy(charge = null) }, null); assertEquals(12f, Judge.median(c.on)!!, 2.5f); assertTrue(c.on.size < s.on.size)
    }

    @Test fun spells_notWhileCharging_norAcrossARestart() {
        val a = Sample(0, 1000, 1, 2, level = 80, charging = false, charge = 4_000_000, screen = 100); val b = a.copy(at = hour, up = hour, charge = 3_500_000)
        assertEquals(10f, Spell.of(listOf(a, b), 5_000_000).single().rate, 0.01f); assertTrue(Spell.of(listOf(a, b.copy(charging = true)), 5_000_000).isEmpty()); assertTrue(Spell.of(listOf(a, b.copy(up = 10)), 5_000_000).isEmpty())
    }

    @Test fun judge_seesARealChange() {
        val all = Judge.all(Sum(day(200, "a", 14f, 1.4f, Random(2)), 5_000_000), Sum(day(200, "b", 10f, 0.7f, Random(3), room = 42f), 5_000_000)).associateBy { it.id }
        assertEquals(Verdict.BETTER, all.getValue("on").verdict); assertEquals(Verdict.BETTER, all.getValue("off").verdict); assertEquals(Verdict.BETTER, all.getValue("room").verdict); assertEquals(Verdict.SAME, all.getValue("celsius").verdict); assertEquals(Verdict.SHORT, all.getValue("lost").verdict)
    }

    @Test fun judge_doesNotInventOne() {
        // the same phone, used the same way, a thousand times: whoever says "better" here is lying
        var wrong = 0; var n = 0
        for (i in 0 until 1000) for (j in Judge.all(Sum(day(96, "a", 12f, 0.8f, Random(i * 2L)), 5_000_000), Sum(day(96, "b", 12f, 0.8f, Random(i * 2L + 1)), 5_000_000))) if (j.verdict != Verdict.SHORT) { n++; if (j.verdict != Verdict.SAME) wrong++ }
        assertTrue("$wrong de $n", n > 3000 && wrong < n / 50)
    }

    @Test fun judge_saysWhenItIsNotEnough() = assertEquals(Verdict.SHORT, Judge.of("x", "x", "", List(5) { 1f }, List(50) { 9f }, true, 1f).verdict)

    @Test fun leak_onlyWhatKeepsGrowing() {
        val dice = Random(5); fun marks(f: (Int) -> Long, born: (Int) -> Long = { 1 }) = (0 until 20).map { Mark(it * hour / 2, born(it), f(it)) }
        val l = Trend.leak("com.foo", marks({ 150_000L + it * 20_000 + dice.nextInt(9_000) }))!!; assertEquals(40_000.0, l.perHour.toDouble(), 4_000.0); assertTrue(l.to - l.from > 300_000)
        assertNull("sube y baja", Trend.leak("a", marks({ if (it % 4 < 2) 300_000L else 180_000L })))
        assertNull("crece y se queda", Trend.leak("b", marks({ minOf(150_000L + it * 60_000, 260_000L) + dice.nextInt(20_000) })))
        assertNull("volvió a empezar", Trend.leak("c", marks({ 150_000L + it * 20_000 }, { (it / 5).toLong() })))
        assertNull("poco tiempo", Trend.leak("d", marks({ 150_000L + it * 20_000 }).take(5)))
    }

    @Test fun marks_keepTheBigOnes() {
        val m = Marks(); for (h in 0..9) m.add(Census(h.toLong(), 100, listOf(Proc(1, 10_100, 900, 200_000L + h * 60_000, 0, 0, 7, "com.leaky"), Proc(2, 10_101, 900, 90_000, 0, 0, 8, "com.calm"), Proc(3, 1000, -900, 900_000, 0, 0, 1, "system"))), h * hour)
        assertEquals(listOf("com.leaky"), Marks.read(m.write()).leaks().map { it.name }); assertTrue("system" !in m.byName)
        m.add(Census(99, 100, listOf(Proc(5, 10_105, 900, 5, 0, 0, 9, "com.new"))), 30 * hour); assertEquals(setOf("com.new"), m.byName.keys)
    }

    @Test fun closing_isTheLastThing() {
        fun app(p: String, adj: Int, own: Long) = AppLoad(p, listOf(Proc(1, 10_100, adj, own, 0, 0, 0, p)), null)
        val all = listOf(app("big.idle", 930, 400_000), app("phone.part", 940, 400_000), app("mine", 950, 400_000), app("music", 200, 400_000), app("just.now", 700, 400_000), app("lately", 920, 400_000), app("tiny", 960, 20_000), app("returns", 970, 400_000), app("launcher", 600, 400_000))
        val c = Closing.choose(all, { it == "phone.part" }, { if (it == "mine") Rule.PROTECTED else Rule.NORMAL }, { if (it == "lately") 0.5f else null }, { if (it == "returns") Return(3, 2) else Return() }).associate { it.app.pkg to it.spare }
        assertEquals(mapOf("big.idle" to null, "phone.part" to Spare.VITAL, "mine" to Spare.PROTECTED, "music" to Spare.BUSY, "just.now" to Spare.RECENT, "lately" to Spare.RECENT, "tiny" to Spare.SMALL, "returns" to Spare.STUBBORN, "launcher" to Spare.VITAL), c)
        assertTrue(Return(4, 1).stubborn.not() && Return(2, 2).stubborn && Return(10, 3).stubborn.not())
    }

    private fun titles(f: Facts) = Doctor.look(f).findings.map { it.id }

    @Test fun starters_onlyTheForgottenOnes_thatThePhoneLetsStart() {
        val day = Starter.DAY; val now = 100 * day
        fun s(pkg: String, installed: Int, seen: Int?, switch: Boolean? = true) = Starter(pkg, now - installed * day, seen?.let { now - it * day } ?: 0, switch)
        val l = listOf(s("vieja", 90, 30), s("nunca", 40, null), s("usada", 90, 2), s("nueva", 5, null), s("apagada", 90, 60, false), s("protegida", 90, 60), s("restringida", 90, 60), s("otra", 90, 20, null), Starter("sin.fecha", 0, 0))
        val f = Facts(now, behind = emptyList(), starters = l, rules = mapOf("protegida" to Rule.PROTECTED), limited = setOf("restringida")); val r = Doctor.look(f)
        assertEquals(listOf("boot.nunca", "boot.vieja", "boot.otra"), r.findings.map { it.id }); assertEquals("Todo en orden", r.headline)
        assertEquals("La instalaste hace 40 días y nunca la abriste.", r.findings[0].evidence); assertEquals("No la abrís hace 30 días.", r.findings[1].evidence)
        assertEquals("app:nunca:auto", (r.findings[0].fix as Fix.Set).setting); assertEquals("donde no hay ese interruptor, se restringe", "otra", (r.findings[2].fix as Fix.Limit).pkg)
        // the one that also works a lot is told once
        assertEquals(listOf("back.vieja"), titles(Facts(now, behind = listOf(Behind("vieja", 14f, 0f, null, null)), starters = l.take(1))))
        fun why(x: Facts) = Doctor.look(x).checks.single { it.title == "Apps que arrancan solas" }.missing
        assertEquals("Necesita el acceso a datos de uso", why(Facts(0))); assertEquals("Hacen falta 14 días de uso", why(Facts(0, behind = emptyList()))); assertNull(why(f))
    }

    @Test fun compatibility_saysWhatDidNotObey_andNothingIfNothingWasTried() {
        assertEquals("Todavía no se probó ninguno", Doctor.look(Facts(0)).checks.single { it.title == "Ajustes que este teléfono obedece" }.missing); assertTrue(Doctor.look(Facts(0, tried = 9)).findings.isEmpty())
        val one = Doctor.look(Facts(0, tried = 9, refused = listOf("Desenfoque de fondo"))).findings.single(); assertEquals("«Desenfoque de fondo» no funciona en este teléfono", one.title)
        assertEquals("La última vez que LR lo cambió, Android siguió diciendo lo de antes. De 9 probados, 8 funcionan.", one.evidence); assertFalse(one.auto)
        val two = Doctor.look(Facts(0, xiaomi = true, tried = 3, refused = listOf("A", "B"))).findings.single(); assertEquals("La última vez que LR los cambió, Android siguió diciendo lo de antes: A, B. De 3 probados, 1 funciona.", two.evidence)
        assertEquals("HyperOS no deja cambiarlos desde afuera, o los maneja de otra manera.", two.cause)
    }

    @Test fun doctor_saysNothingOfWhatItDoesNotKnow() {
        val r = Doctor.look(Facts(0)); assertTrue(r.findings.isEmpty()); assertTrue(r.checks.count { it.missing != null } >= 12); assertEquals("Todo en orden", r.headline)
    }

    @Test fun doctor_findsWithEvidence() {
        val r = Doctor.look(Facts(0, linked = true, finish = true, storage = 6_000L to 240_000L, thermal = 2, celsius = 44.2f, scales = listOf(1.5f, 1f, 1f), hz = 60, top = 120, saver = false, debug = listOf("Límites de diseño"),
            behind = listOf(Behind("com.foo", 14f, 2f, 420f, null), Behind("com.music", 8f, 90f, 10f, null)), prepared = List(5) { Prepared("app$it", "verify", "install") }, rules = mapOf("com.bar" to Rule.PROTECTED), limited = setOf("com.bar"), profile = "max"))
        val ids = r.findings.map { it.id }
        assertTrue(ids.toString(), ids.containsAll(listOf("mem.finish", "store.low", "heat.now", "flow.slow", "flow.hz", "flow.debug", "back.com.foo", "apps.raw", "conf.rule"))); assertTrue("back.com.music" !in ids)
        assertEquals(Grade.URGENT, r.worst); assertEquals(Grade.URGENT, r.findings.first().grade)
        r.findings.forEach { assertTrue(it.id, it.evidence.length > 8 && it.cause.isNotEmpty() && it.advice.isNotEmpty() && !it.evidence.contains("null")) }
    }

    @Test fun doctor_respectsWhatThePersonDecided() {
        val busy = listOf(Behind("com.foo", 14f, 2f, 420f, 20f))
        assertEquals(emptyList<String>(), titles(Facts(0, behind = busy, rules = mapOf("com.foo" to Rule.PROTECTED)))); assertEquals(emptyList<String>(), titles(Facts(0, behind = busy, limited = setOf("com.foo"))))
        assertEquals(emptyList<String>(), titles(Facts(0, hz = 60, top = 120, saver = true, scales = listOf(1f, 1f, 1f)))) // the saver is what lowers it: it is not a fault
    }

    @Test fun doctor_reloads() {
        val lost = List(30) { Exit("com.app${it % 3}", "p", 1_000_000L + it * 60_000, 3, 0, 400, "") }
        val f = Doctor.look(Facts(0, linked = true, reloads = Reloads(lost, 0), hours = 24f)).findings.single(); assertEquals("mem.reloads", f.id); assertEquals(Grade.STRONG, f.grade); assertTrue(f.evidence.startsWith("30 en 24 h"))
        assertTrue(titles(Facts(0, reloads = Reloads(lost.take(4), 0))).isEmpty()); assertNotNull(f.fix)
    }
}
