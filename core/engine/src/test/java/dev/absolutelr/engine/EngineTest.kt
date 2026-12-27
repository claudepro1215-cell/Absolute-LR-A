package dev.absolutelr.engine

import dev.absolutelr.capabilities.Grants
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.Proof
import dev.absolutelr.capabilities.Proofs
import dev.absolutelr.settingsdata.Disk
import dev.absolutelr.settingsdata.Journal
import dev.absolutelr.settingsdata.Origins
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/** The engine with a phone that does what the test wants: obey, obey late, say yes and do nothing, go back, refuse. */
class EngineTest {
    private class Memory : Disk { @Volatile var text: String? = null; override fun read() = text; override fun write(text: String) { this.text = text } }

    @Volatile private var bright = 40
    @Volatile private var turns = false
    /** What is on now is only for a while. */
    @Volatile private var passing = false
    @Volatile private var mode = 2
    private val written: MutableList<Int> = Collections.synchronizedList(mutableListOf())
    @Volatile private var obeys: (Int) -> Unit = { bright = it }
    private val given: MutableSet<Permit> = Collections.synchronizedSet(mutableSetOf(Permit.WRITE, Permit.QUIET))

    private val slide = Setting(
        "b", "Brillo", Place.SCREEN, listOf("luz"), Control.Slide({ 1..255 }, false, Curve::toPlace, Curve::toValue), setOf(Signal.BRIGHTNESS), Code.WHOLE,
        read = { bright }, write = { written += it; obeys(it) }, text = { "$it" }, always = Permit.WRITE, beside = { it + 1 }, official = listOf(Route("pantalla")),
    )
    private val switch = Setting(
        "t", "Girar", Place.SCREEN, listOf("rotación"), Control.Switch, setOf(Signal.ROTATION), Code.FLAG,
        read = { turns }, write = { turns = it }, text = { if (it) "Sí" else "No" }, lasting = { it && !passing }, official = listOf(Route("nada")),
    )
    private val pick = Setting(
        "m", "Modo", Place.SOUND, emptyList(), Control.Pick(false) { listOf(Option(0, "Silencio"), Option(1, "Vibrar"), Option(2, "Sonido")) }, setOf(Signal.MODE), Code.WHOLE,
        read = { mode }, write = { mode = it }, text = { "$it" }, asks = { _, want -> if (want == 0) Permit.QUIET else null }, official = emptyList(),
    )
    private val door = Door("d", "Modo oscuro", Place.SCREEN, emptyList(), listOf(Route("nada"), Route("pantalla")), setOf(Signal.DISPLAY)) { "Activado" }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val memory = Memory()
    private val journal = Journal(memory)
    private val proofs = Proofs("v1", { null }, { })
    private val firsts = Memory()
    private val origins = Origins(firsts)
    @Volatile private var fast = true
    private val gone = Setting("x", "No está", Place.SCREEN, emptyList(), Control.Switch, setOf(Signal.POWER), Code.FLAG, read = { true }, write = { }, text = { "" }, here = { false }, official = emptyList())
    private val made = Setting("app:com.foo:bg", "Foo", Place.APPS, emptyList(), Control.Switch, setOf(Signal.APPS), Code.FLAG, read = { fast }, write = { fast = it }, text = { if (it) "Sí" else "No" }, official = emptyList())
    private val hand: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val engine = Engine(listOf(slide, switch, pick, door, gone), Grants { it in given }, proofs, journal, scope, Dispatchers.IO, { all -> all.firstOrNull { it.action == "pantalla" } }, origins = origins, dynamic = { if (it == made.id) made else null }, onHand = { hand += it })

    @After fun end() = scope.cancel()

    private fun until(what: String, ms: Long = 4000, yes: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!yes()) { if (System.currentTimeMillis() > end) throw AssertionError("nunca pasó: $what"); Thread.sleep(5) }
    }
    private fun changes() = journal.all.value.orEmpty()

    @Test fun it_reads_the_phone_and_the_screens_that_there_are() {
        assertNull(engine.live(slide).value.text)
        engine.refresh()
        until("leer") { engine.live(slide).value.text == "40" && engine.said(door).value == "Activado" }
        until("pantallas") { engine.routes.value != null }
        assertEquals(mapOf("b" to Route("pantalla"), "d" to Route("pantalla")), engine.routes.value)
    }

    @Test fun a_change_is_confirmed_and_written_down() {
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        assertNull(engine.change(slide, 120))
        assertEquals("se ve en el momento", 120, engine.live(slide).value.value)
        until("anotar") { changes().size == 1 && engine.live(slide).value.phase == Phase.STILL }
        val c = changes()[0]
        assertEquals(listOf("b", "40", "120", "40", "120"), listOf(c.setting, c.before, c.after, c.was, c.now))
        assertTrue(c.ok); assertNull(c.why)
        assertEquals(Proof.WORKS, engine.answer("b").proof)
    }

    @Test fun undo_leaves_it_as_it_was_and_can_be_undone_too() {
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 120); until("cambiar") { changes().size == 1 }
        assertNull(engine.undo(changes()[0]))
        until("deshacer") { changes().size == 2 && changes()[1].undone }
        assertEquals(40, bright)
        assertEquals(1L, changes()[0].undoes)
        engine.undo(changes()[0])
        until("rehacer") { bright == 120 && changes().size == 3 }
    }

    @Test fun a_phone_that_says_yes_and_does_nothing_is_not_believed() {
        obeys = { }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 120)
        until("rechazo") { engine.live(slide).value.trouble != null }
        assertEquals(40, engine.live(slide).value.value)
        assertFalse(changes()[0].ok); assertNotNull(changes()[0].why)
        assertEquals(Proof.REFUSED, engine.answer("b").proof)
    }

    @Test fun a_phone_that_takes_its_time_is_waited_for() {
        obeys = { v -> Thread { Thread.sleep(400); bright = v }.start() }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 90)
        until("anotar") { changes().size == 1 }
        assertTrue(changes()[0].ok)
    }

    @Test fun a_phone_that_goes_back_is_found_out() {
        obeys = { v -> bright = v; Thread { Thread.sleep(250); bright = 40 }.start() }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 200)
        until("volvió atrás") { changes().firstOrNull()?.ok == false }
        assertEquals("El teléfono volvió atrás el cambio.", engine.live(slide).value.trouble)
        assertEquals(Proof.REFUSED, engine.answer("b").proof)
    }

    @Test fun a_refusal_of_android_does_not_close_the_app() {
        obeys = { throw SecurityException("no") }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 200)
        until("rechazo") { engine.live(slide).value.trouble == "Android no permitió este cambio." }
        assertEquals(40, engine.live(slide).value.value)
    }

    @Test fun without_the_permission_nothing_is_touched() {
        given.clear()
        engine.refresh(); until("leer") { engine.live(slide).value.missing == Permit.WRITE }
        assertEquals(Permit.WRITE, engine.change(slide, 200))
        assertEquals(Permit.WRITE, engine.slide(slide, 200))
        assertEquals("solo Silencio lo necesita", null, engine.change(pick, 1))
        assertEquals(Permit.QUIET, engine.change(pick, 0))
        Thread.sleep(80)
        assertTrue(written.isEmpty()); assertEquals(1, mode)
    }

    @Test fun a_whole_drag_is_one_change() {
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        for (v in 41..140) { engine.slide(slide, v); if (v % 10 == 0) Thread.sleep(2) }
        assertEquals("lo que se lee mientras tanto no mueve el control", 140, engine.live(slide).value.value)
        engine.settle(slide, 150)
        until("soltar") { changes().size == 1 && engine.live(slide).value.phase == Phase.STILL }
        assertEquals("40" to "150", changes()[0].let { it.before to it.after })
        assertEquals(150, bright)
        assertTrue("se saltea lo que no llega a hacer", written.size <= 101)
        assertEquals(150, written.last())
    }

    @Test fun touching_quickly_ends_in_the_last_one() = repeat(40) { round ->
        journal.clear(); turns = false
        engine.refresh(); until("leer") { engine.live(switch).value.let { it.value == false && it.phase == Phase.STILL } }
        for (i in 1..7) engine.change(switch, i % 2 == 1)
        until("terminar ($round)") { engine.live(switch).value.phase == Phase.STILL && changes().size == 7 }
        assertTrue(turns); assertEquals(true, engine.live(switch).value.value)
        assertEquals("en el orden en que se tocó", listOf("1", "0", "1", "0", "1", "0", "1"), changes().asReversed().map { it.after })
    }

    @Test fun an_old_change_that_ends_does_not_move_the_control() {
        val seen = Collections.synchronizedList(mutableListOf<Int?>())
        obeys = { v -> Thread.sleep(60); bright = v }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        val job = scope.launch(Dispatchers.Unconfined) { engine.live(slide).collect { seen += it.value } }
        engine.change(slide, 100); engine.change(slide, 200)
        until("terminar") { changes().size == 2 && engine.live(slide).value.phase == Phase.STILL }
        job.cancel()
        assertEquals("de 40 a 100, a 200, y nunca para atrás", listOf<Int?>(40, 100, 200), seen.toList().fold(emptyList<Int?>()) { l, v -> if (l.lastOrNull() == v) l else l + v })
    }

    @Test fun choosing_what_there_was_is_not_a_change() {
        engine.refresh(); until("leer") { engine.live(pick).value.value == 2 }
        engine.change(pick, 2)
        until("terminar") { engine.live(pick).value.phase == Phase.STILL && engine.answer("m").proof == Proof.WORKS }
        assertTrue(changes().isEmpty())
    }

    @Test fun trying_leaves_everything_as_it_was() {
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        var done = false
        engine.tryAll { done = true }
        until("probar") { done }
        assertEquals(listOf("b"), engine.triable.map { it.id })
        assertEquals(listOf(41, 40), written.toList()); assertEquals(40, bright)
        assertEquals(Proof.WORKS, engine.answer("b").proof)
        assertEquals("lo que no se probó no se da por bueno", Proof.UNTRIED, engine.answer("t").proof)
        assertTrue(changes().isEmpty())
    }

    @Test fun trying_a_deaf_phone_says_so() {
        obeys = { }
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        var done = false
        engine.tryAll { done = true }
        until("probar") { done }
        assertEquals(Proof.REFUSED, engine.answer("b").proof)
    }

    // ------------------------------------------------------------ what a profile, the engine or a repair ask for

    @Test fun a_group_is_made_and_undone_as_one() = runBlocking {
        val g = journal.group()
        assertEquals(listOf(Got.DONE, Got.DONE, Got.SAME, Got.ABSENT, Got.ABSENT, Got.DONE), listOf(engine.put("b", "120", "Perfil MAX", g), engine.put("t", "1", "Perfil MAX", g), engine.put("m", "2", "Perfil MAX", g), engine.put("x", "0", "Perfil MAX", g), engine.put("nadie", "1", "Perfil MAX", g), engine.put(made.id, "0", "Perfil MAX", g)).map { it.got })
        assertEquals(listOf(120, true, false), listOf<Any>(bright, turns, fast))
        assertEquals(3, changes().size); assertTrue(changes().all { it.by == "Perfil MAX" && it.group == g })
        assertTrue(engine.undoGroup(g, "Vuelta atrás").isEmpty())
        assertEquals(listOf(40, false, true), listOf<Any>(bright, turns, fast)); assertTrue(changes().filter { it.group == g }.all { it.undone })
        assertTrue("nadie lo movió con la mano", hand.isEmpty())
        Journal(memory).let { assertEquals(changes(), it.load()) }
    }

    @Test fun what_cannot_be_done_says_why() = runBlocking {
        given -= Permit.WRITE; val m = engine.put("b", "120", "Motor"); assertEquals(Got.MISSING, m.got); assertEquals(Permit.WRITE, m.permit); assertEquals(40, bright)
        given += Permit.WRITE; obeys = { }; val r = engine.put("b", "120", "Motor"); assertEquals(Got.REFUSED, r.got); assertNotNull(r.why); assertTrue(changes().single().let { !it.ok && it.by == "Motor" }); assertTrue(origins.all().isEmpty())
    }

    @Test fun when_it_is_known_why_it_is_said() = runBlocking {
        obeys = { throw Refused("Falta activar algo.") }; assertEquals("Falta activar algo.", engine.put("b", "120", "Motor").why); assertEquals("Falta activar algo.", changes().single().why)
    }

    @Test fun everything_can_go_back_to_before_LR() = runBlocking {
        engine.put("b", "120", "MAX"); engine.put("b", "90", "Ahorro"); engine.put("t", "1", "Ahorro"); assertEquals(mapOf("b" to "40", "t" to "0"), engine.moved())
        assertEquals(engine.moved(), Origins(firsts).all())
        assertTrue(engine.restore("Restauración").isEmpty()); assertEquals(40, bright); assertFalse(turns); assertTrue(engine.moved().isEmpty())
        engine.put("b", "120", "MAX"); engine.put("b", "40", "MAX"); assertTrue("volvió solo: no queda nada que recordar", engine.moved().isEmpty())
    }

    @Test fun if_the_process_ends_halfway_what_there_was_is_not_lost() = runBlocking {
        // what is on the disk at the very moment in which the phone is touched: nothing that comes after it can be counted on
        var there: Map<String, String>? = null; obeys = { there = Origins(firsts).all(); bright = it }
        engine.put("b", "120", "Perfil MAX"); assertEquals(mapOf("b" to "40"), there)
        engine.put("b", "90", "Perfil MAX"); assertEquals("el primero es el que cuenta", mapOf("b" to "40"), there)
        obeys = { }; val m = engine.put("b", "77", "Perfil MAX"); assertEquals(Got.REFUSED, m.got); assertEquals("sigue sin estar como al principio", mapOf("b" to "40"), Origins(firsts).all())
    }

    /** Like the saver that came on because there was little left: the history says what happened, and what is put back some day is how the phone usually is. */
    @Test fun what_is_only_for_a_while_is_not_how_the_phone_was() = runBlocking {
        turns = true; passing = true; assertEquals("1", engine.packed("t")); assertEquals("0", engine.lasting("t"))
        assertEquals(Got.DONE, engine.put("t", "0", "Perfil MAX").got); assertEquals("1", journal.load().first().before); assertEquals(emptyMap<String, String>(), engine.moved())
        assertTrue(engine.restore("Restauración").isEmpty()); assertFalse(turns)
        turns = true; passing = false; engine.put("t", "0", "Perfil MAX"); assertEquals(mapOf("t" to "1"), engine.moved()); assertTrue(engine.restore("Restauración").isEmpty()); assertTrue(turns)
    }

    @Test fun the_hand_of_the_person_is_told_apart() {
        engine.refresh(); until("leer") { engine.live(slide).value.value == 40 }
        engine.change(slide, 77); until("mano") { hand == listOf("b") }
        runBlocking { engine.put("b", "50", "Motor") }; assertEquals(1, hand.size)
        engine.undo(changes()[0]); until("deshacer también es la mano") { hand.size == 2 }
    }

    @Test fun what_this_phone_does_not_have_is_not_shown() { engine.refresh(); until("leer") { !engine.live(gone).value.here }; assertNull(engine.packed("x")); assertEquals("40", engine.packed("b")); assertEquals("No", engine.words("t", "0")); assertTrue(engine.same("b", "40", "40")); assertFalse(engine.same("b", "40", "41")) }
}
