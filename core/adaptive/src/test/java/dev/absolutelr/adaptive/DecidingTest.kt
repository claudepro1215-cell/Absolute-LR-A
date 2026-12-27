package dev.absolutelr.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The decisions, lived on an invented phone. It says whether they make sense, and not how much a real one gains. */
class DecidingTest {
    private val sec = 1_000L; private val min = 60_000L

    /** A phone that obeys: what is asked is what there is. */
    private class Phone(val now: MutableMap<String, String>) {
        var board = Board(); var moves = 0
        fun go(p: Profile?, moods: Collection<Mood> = emptyList(), only: Set<String>? = null) {
            for (s in Plan.steps(p, moods, board, { now[it] }, { _, v -> if (v == Wish.TOP) "120" else v }, only = only)) { val was = now[s.setting]; now[s.setting] = s.value; board = Plan.moved(board, s, was); moves++ }
        }
        /** What the engine does by itself: from one state to the other. */
        fun turn(p: Profile?, from: Collection<Mood>, to: Collection<Mood>) = go(p, to, Plan.between(Plan.target(p, from), Plan.target(p, to)))
    }
    private val factory = mapOf("flow.window" to "1.0", "flow.transition" to "1.0", "flow.animator" to "1.0", "flow.hold" to "400", "flow.rate" to "0", "flow.blur" to "1", "power.saver" to "0", "power.fast" to "0", "power.adaptive" to "1", "power.standby" to "1", "radio.wifi" to "1", "radio.ble" to "0", "radio.data" to "1", "screen.timeout" to "60000", "screen.auto" to "0")

    @Test fun profiles_comeAndGoWithoutATrace() {
        val p = Phone(factory.toMutableMap())
        for (x in listOf(Profiles.MAX, Profiles.SAVER, Profiles.GAMING, Profiles.BALANCED, Profiles.MAX)) { p.go(x); x.wishes.forEach { assertEquals("${x.id} ${it.setting}", if (it.value == Wish.TOP) "120" else it.value, p.now[it.setting]) } }
        p.go(null); assertEquals(factory, p.now); assertTrue(p.board.base.isEmpty())
    }

    @Test fun profiles_doNotMoveWhatIsAlreadyThere() { val p = Phone(factory.toMutableMap()); p.go(Profiles.MAX); val n = p.moves; repeat(5) { p.go(Profiles.MAX) }; assertEquals(n, p.moves); assertTrue("power.saver" !in p.board.base) }

    /** Somebody who had the phone faster than MAX: it does not slow it down, not even coming from a profile that did move it. */
    @Test fun aProfileThatHurries_neverSlowsDown() {
        val own = factory + mapOf("flow.window" to "0.25", "flow.hold" to "300", "screen.timeout" to "15000"); val p = Phone(own.toMutableMap())
        p.go(Profiles.MAX); assertEquals("0.25", p.now["flow.window"]); assertEquals("300", p.now["flow.hold"]); assertEquals("0.5", p.now["flow.transition"]); assertTrue("flow.hold" !in p.board.base)
        p.go(Profiles.BALANCED); assertEquals("0.75", p.now["flow.window"]); p.go(Profiles.MAX); assertEquals("0.25", p.now["flow.window"])
        p.go(Profiles.SAVER); assertEquals("15000", p.now["screen.timeout"]); p.go(null); assertEquals(own, p.now)
    }

    @Test fun profiles_leaveAloneWhatThisPhoneDoesNotHave() { val p = Phone(factory.toMutableMap().apply { remove("flow.rate"); remove("power.fast") }); p.go(Profiles.GAMING); assertFalse("flow.rate" in p.now || "power.fast" in p.now) }

    @Test fun byHand_isRespected() {
        val p = Phone(factory.toMutableMap()); p.go(Profiles.MAX)
        p.now["flow.window"] = "0.8"; p.board = Plan.byHand(p.board, "flow.window"); p.go(Profiles.MAX, listOf(Mood.HOT)); assertEquals("0.8", p.now["flow.window"])
        p.now["flow.rate"] = "90"; p.board = Plan.byHand(p.board, "flow.rate"); p.go(Profiles.MAX, listOf(Mood.HOT)); assertEquals("90", p.now["flow.rate"])
        assertEquals(p.board, Board.read(p.board.write())); assertEquals(Board(), Board.read(null)); assertEquals(p.board, Plan.byHand(p.board, "sound.media"))
    }

    @Test fun moods_goOverTheProfile_andLeave() {
        val p = Phone(factory.toMutableMap()); p.go(Profiles.MAX); val quiet = p.now.toMap()
        p.go(Profiles.MAX, listOf(Mood.HOT)); assertEquals("60", p.now["flow.rate"]); assertEquals("0", p.now["flow.blur"]); p.go(Profiles.MAX); assertEquals(quiet, p.now)
        p.go(Profiles.GAMING, listOf(Mood.BATTERY, Mood.HOT)); assertEquals("0", p.now["power.fast"]); p.go(Profiles.GAMING); assertEquals("1", p.now["power.fast"])
        p.go(null, listOf(Mood.BATTERY)); p.go(null); assertEquals(factory, p.now)
    }

    /** HyperOS turns its saver on by itself when there is little left, and the person also moves things from the settings of the phone. The engine does not argue. */
    @Test fun theEngine_onlyMovesWhatTheMomentChanges() {
        val p = Phone(factory.toMutableMap()); p.go(Profiles.MAX); p.now["power.saver"] = "1"; p.now["flow.window"] = "1.0"
        p.turn(Profiles.MAX, emptyList(), listOf(Mood.BATTERY)); assertEquals("60", p.now["flow.rate"]); assertEquals("1", p.now["power.saver"]); assertEquals("1.0", p.now["flow.window"])
        p.turn(Profiles.MAX, listOf(Mood.BATTERY), listOf(Mood.HOT, Mood.BATTERY)); assertEquals("0", p.now["flow.blur"]); assertEquals("1", p.now["power.saver"])
        p.turn(Profiles.MAX, listOf(Mood.HOT, Mood.BATTERY), listOf(Mood.BATTERY)); assertEquals("1", p.now["flow.blur"]); assertEquals("60", p.now["flow.rate"])
        p.turn(Profiles.MAX, listOf(Mood.BATTERY), emptyList()); assertEquals("120", p.now["flow.rate"]); assertEquals("1", p.now["power.saver"]); assertEquals("1.0", p.now["flow.window"])
    }

    /** Going whole to a profile with little charge left (after a restart, for example) does not turn the saver off either, and Ahorro does not lose its own. */
    @Test fun lowBattery_neverTurnsTheSaverOff() {
        val own = factory + ("power.saver" to "1"); val p = Phone(own.toMutableMap()); p.go(Profiles.MAX); assertEquals("0", p.now["power.saver"])
        p.go(Profiles.MAX, listOf(Mood.BATTERY)); assertEquals("1", p.now["power.saver"]); p.go(Profiles.MAX); assertEquals("0", p.now["power.saver"]); p.go(null); assertEquals(own, p.now)
        val q = Phone(factory.toMutableMap()); q.go(Profiles.SAVER); q.go(Profiles.SAVER, listOf(Mood.BATTERY)); assertEquals("1", q.now["power.saver"]); q.go(null); assertEquals(factory, q.now)
    }

    private fun pulse(at: Long, screen: Boolean = true, level: Int = 70, charging: Boolean = false, thermal: Int = 0, celsius: Float = 32f, room: Room = Room.NORMAL, cpu: Float = 15f, hops: Int = 1, game: Boolean = false) = Pulse(at, screen, level, charging, thermal, 0.4f, celsius, room, cpu, hops, game)

    @Test fun heat_hasToLast_andToBeOver() {
        val m = Mind(); assertTrue(m.step(pulse(0, thermal = 2)).moods.isEmpty()); assertTrue(m.step(pulse(20 * sec, thermal = 0)).moods.isEmpty())
        m.step(pulse(40 * sec, thermal = 2)); assertEquals(setOf(Mood.HOT), m.step(pulse(75 * sec, thermal = 2)).entered)
        m.step(pulse(80 * sec)); assertTrue(m.step(pulse(200 * sec)).left.isEmpty()); assertEquals(setOf(Mood.HOT), m.step(pulse(80 * sec + 3 * min)).left)
    }

    @Test fun battery_atOnce_andEndsWithTheCable() {
        val m = Mind(); assertEquals(setOf(Mood.BATTERY), m.step(pulse(0, level = 20)).entered); assertTrue(m.step(pulse(5 * min, level = 24)).left.isEmpty()); assertEquals(setOf(Mood.BATTERY), m.step(pulse(6 * min, level = 24, charging = true)).left)
    }

    @Test fun aPhoneOnTheEdge_doesNotGoUpAndDown() {
        val dice = Random(4); val m = Mind(); var changes = 0
        for (i in 0 until 6 * 60) { val t = m.step(pulse(i * min, level = 20 + dice.nextInt(3) - 1, celsius = 42.6f + dice.nextGaussian().toFloat() * 0.6f, thermal = if (dice.nextInt(3) == 0) 2 else 1, cpu = 55f + 25 * dice.nextGaussian().toFloat(), hops = 8 + dice.nextInt(8))); changes += t.entered.size + t.left.size }
        assertTrue("$changes cambios en 6 h", changes <= 10)
    }

    @Test fun room_isMadeSeldom_andNeverInTheMiddleOfSomething() {
        val m = Mind(); var n = 0; for (i in 0 until 120) if (m.step(pulse(i * min, room = Room.LOW)).room) n++; assertEquals(12, n)
        val g = Mind(); assertTrue((0 until 60).none { g.step(pulse(it * min, room = Room.LOW, game = true)).room })
        val h = Mind(); h.step(pulse(0, hops = 20)); assertTrue((2 until 60).none { h.step(pulse(it * min, room = Room.LOW, hops = 20)).room })
        assertFalse(Mind().step(pulse(0, room = Room.TIGHT)).room); assertTrue(Mind().step(pulse(0, room = Room.TIGHT), Room.TIGHT).room)
    }

    @Test fun room_thatWasNoUse_waitsLongerEachTime() {
        val now = 1_700_000_000_000L; var p = Patience(); assertTrue("nunca se probó", p.ready(now)); val waits = (0 until 6).map { p = p.tried(now, false); p.words }
        assertEquals(listOf("30 min", "1 h 30 min", "3 h", "3 h", "3 h", "3 h"), waits)
        val q = Patience().tried(now, false)
        assertFalse(q.ready(now + 29 * min)); assertTrue(q.ready(now + 30 * min)); assertTrue("el reloj volvió atrás", q.ready(now - min))
        assertEquals("sirvió: vuelve a los diez minutos", "10 min", q.tried(now + 30 * min, true).words)
    }

    @Test fun long_startsAgainAfterARest() {
        val m = Mind(); for (i in 0..95) m.step(pulse(i * min)); assertTrue(Mood.LONG in m.moods)
        m.step(pulse(96 * min, screen = false)); m.step(pulse(97 * min)); assertTrue("un vistazo no alcanza", Mood.LONG in m.moods)
        for (i in 98..105) m.step(pulse(i * min, screen = false)); assertFalse(Mood.LONG in m.moods)
    }

    @Test fun aWeek_ofAnybody() {
        // a week with its nights, its charges and its hot afternoons: the engine has to be nearly invisible, and to leave everything in its place
        val dice = Random(9); val p = Phone(factory.toMutableMap()); val m = Mind(); p.go(Profiles.MAX); p.moves = 0; var level = 100f; var heat = 30f
        for (i in 0 until 7 * 24 * 60) {
            val h = i / 60 % 24; val on = h in 8..23 && dice.nextInt(100) < 35; val plug = h in 1..4; val play = on && h == 21
            level = (level + if (plug) 0.7f else if (play) -0.35f else if (on) -0.18f else -0.012f).coerceIn(1f, 100f); heat += ((if (play) 45f else if (on) 35f else 29f) - heat) * 0.04f + dice.nextGaussian().toFloat() * 0.15f
            m.step(pulse(i * min, on, level.toInt(), plug, if (heat > 43) 2 else if (heat > 40) 1 else 0, heat, if (dice.nextInt(200) == 0) Room.TIGHT else Room.NORMAL, if (play) 60f else 20f, if (on) dice.nextInt(9) else 0, play)); p.go(Profiles.MAX, m.moods)
        }
        assertTrue("${p.moves} movimientos en una semana", p.moves in 1..140); p.go(null); assertEquals(factory, p.now)
    }

    @Test fun everyWish_isAThingThatExists() { for (x in Profiles.made) for (w in x.wishes) assertTrue(w.setting, w.setting in Profiles.levers && w.why.isNotBlank()); for (x in Mood.entries) assertTrue(x.asks.keys.all { it in Profiles.levers }) }
    @Test fun custom_onlyWhatWasChosen() { val c = Profiles.custom(mapOf("flow.window" to "0.5", "nothing" to "1"), Room.LOW); assertEquals(listOf("flow.window"), c.wishes.map { it.setting }); assertEquals("custom", Profiles.of("custom") { c }!!.id); assertEquals(null, Profiles.of("nada") { c }) }
}
