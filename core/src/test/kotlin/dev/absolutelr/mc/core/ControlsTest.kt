package dev.absolutelr.mc.core

import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Aim
import dev.absolutelr.mc.core.controls.Bindings
import dev.absolutelr.mc.core.controls.GameInput
import dev.absolutelr.mc.core.controls.GameKey
import dev.absolutelr.mc.core.controls.LatencyMeter
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Placer
import dev.absolutelr.mc.core.controls.Preset
import dev.absolutelr.mc.core.controls.Presets
import dev.absolutelr.mc.core.controls.Screen
import dev.absolutelr.mc.core.controls.TouchEngine
import dev.absolutelr.mc.core.controls.TouchHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A phone with one finger after another, a clock moved by hand and a game that writes down what it receives. */
private class Phone(layout: Layout = Presets.of(Preset.CUSTOM), val screen: Screen = Screen(2712, 1220, 2.75f), playing: Boolean = true) : GameInput, TouchHost {
    var time = 1000L
    val log = ArrayList<String>()
    val down = HashSet<Int>()
    var lookX = 0f; var lookY = 0f
    var scrolled = 0f
    private val timers = HashMap<Int, Long>()
    val specials = ArrayList<Act>()
    val engine = TouchEngine(this, this).apply { setup(layout, screen); setPlaying(playing); setHotbarUnit(5f) }

    override fun key(code: Int, down: Boolean) = event(code, down)
    override fun mouse(button: Int, down: Boolean) = event(Bindings.mouse(button), down)
    private fun event(code: Int, d: Boolean) {
        assertTrue("$code repetida", if (d) down.add(code) else down.remove(code))
        log += (if (d) "+" else "-") + code
    }
    override fun look(dx: Float, dy: Float) { lookX += dx; lookY += dy }
    override fun cursor(x: Float, y: Float) { log += "cursor" }
    override fun scroll(steps: Float) { scrolled += steps }
    override fun after(timer: Int, ms: Long) { timers[timer] = time + ms }
    override fun cancel(timer: Int) { timers.remove(timer) }
    override fun redraw() = Unit
    override fun knob() = Unit
    override fun haptic(strong: Boolean) = Unit
    override fun special(act: Act) { specials += act }

    fun pass(ms: Long) {
        val end = time + ms
        while (true) {
            val (t, at) = timers.minByOrNull { it.value }?.toPair() ?: break
            if (at > end) break
            timers.remove(t); time = at; engine.timer(t, time)
        }
        time = end
    }

    private fun index(a: Act) = (0 until engine.count).first { engine.act(it) == a }
    fun x(a: Act) = engine.x(index(a)); fun y(a: Act) = engine.y(index(a)); fun r(a: Act) = engine.r(index(a))
    fun touch(id: Int, a: Act, dx: Float = 0f, dy: Float = 0f) = engine.down(id, x(a) + dx * r(a), y(a) + dy * r(a), time)
    fun move(id: Int, a: Act, dx: Float, dy: Float) = engine.move(id, x(a) + dx * r(a), y(a) + dy * r(a), time)
    fun up(id: Int) = engine.up(id, time)
    fun has(k: GameKey) = Bindings.defaults[k] in down
}

class ControlsTest {
    private val s23 = Screen(2712, 1220, 2.75f)

    // ---- Entrada ----

    @Test fun `walks, looks, jumps and attacks at the same time`() {
        val p = Phone()
        p.touch(1, Act.MOVE); p.move(1, Act.MOVE, 0f, -0.7f)
        p.engine.down(2, 1500f, 500f, p.time); p.engine.move(2, 1600f, 470f, p.time)
        p.touch(3, Act.JUMP); p.touch(4, Act.ATTACK)
        assertTrue(p.has(GameKey.FORWARD) && p.has(GameKey.JUMP) && p.has(GameKey.ATTACK))
        assertEquals(100f, p.lookX, 0.01f); assertEquals(-30f, p.lookY, 0.01f)
        p.engine.move(2, 1700f, 470f, p.time) // la vista sigue con todo lo demás apretado
        assertEquals(200f, p.lookX, 0.01f)
        p.pass(100)
        for (id in 1..4) p.up(id)
        assertEquals(0, p.engine.heldCount()); assertTrue(p.down.isEmpty())
    }

    @Test fun `every direction of the stick and of the arrows`() {
        val all = mapOf(
            (0f to -0.8f) to setOf(GameKey.FORWARD), (0f to 0.8f) to setOf(GameKey.BACK), (-0.8f to 0f) to setOf(GameKey.LEFT), (0.8f to 0f) to setOf(GameKey.RIGHT),
            (0.6f to -0.6f) to setOf(GameKey.FORWARD, GameKey.RIGHT), (-0.6f to 0.6f) to setOf(GameKey.BACK, GameKey.LEFT),
        )
        for (preset in listOf(Preset.CUSTOM, Preset.CLASSIC)) for ((d, keys) in all) {
            val p = Phone(Presets.of(preset).copy(sprintByPushing = false))
            p.touch(1, Act.MOVE, 0f, -0.8f); p.move(1, Act.MOVE, d.first, d.second); p.pass(60)
            assertEquals("$preset $d", keys.map { Bindings.defaults[it] }.toSet(), p.down)
            p.up(1); p.pass(60); assertTrue(p.down.isEmpty())
        }
    }

    @Test fun `pushing all the way runs and does not flicker`() {
        val p = Phone()
        p.touch(1, Act.MOVE)
        p.move(1, Act.MOVE, 0f, -0.9f); assertFalse(p.has(GameKey.SPRINT))
        p.move(1, Act.MOVE, 0f, -1.0f); assertTrue(p.has(GameKey.SPRINT))
        p.move(1, Act.MOVE, 0f, -0.9f); assertTrue(p.has(GameKey.SPRINT))
        p.move(1, Act.MOVE, 0f, -1.4f); assertTrue(p.has(GameKey.FORWARD)) // el dedo se fue lejos y sigue caminando
        p.pass(80); p.move(1, Act.MOVE, 0f, -0.5f); assertFalse(p.has(GameKey.SPRINT))
    }

    @Test fun `the centre of the arrows crouches and stays`() {
        val p = Phone(Presets.of(Preset.CLASSIC))
        p.touch(1, Act.MOVE); p.up(1); p.pass(100)
        assertEquals(setOf(Bindings.defaults[GameKey.SNEAK]), p.down)
        p.touch(1, Act.MOVE, 0f, -0.7f); p.move(1, Act.MOVE, 0f, 0f) // pasar por el centro no lo cambia
        assertTrue(p.has(GameKey.SNEAK))
        p.up(1); p.touch(1, Act.MOVE); p.up(1); p.pass(100)
        assertTrue(p.down.isEmpty())
    }

    @Test fun `a tap uses, holding breaks and sliding only looks`() {
        val p = Phone(Presets.of(Preset.CLASSIC))
        p.engine.down(1, 1500f, 500f, p.time); p.pass(90); p.up(1); p.pass(100)
        assertEquals(listOf("+-2", "--2"), p.log); p.log.clear()
        p.engine.down(1, 1500f, 500f, p.time); p.pass(300)
        assertTrue(p.has(GameKey.ATTACK))
        p.engine.move(1, 1560f, 500f, p.time); assertTrue("romper sigue al mover la vista", p.has(GameKey.ATTACK))
        p.up(1); p.pass(60); assertTrue(p.down.isEmpty()); p.log.clear()
        p.engine.down(1, 1500f, 500f, p.time); p.engine.move(1, 1600f, 500f, p.time); p.pass(400); p.up(1); p.pass(100)
        assertTrue(p.log.isEmpty())
    }

    @Test fun `with the crosshair only the buttons act`() {
        val p = Phone()
        p.engine.down(1, 1500f, 500f, p.time); p.pass(500); p.up(1); p.pass(100)
        assertTrue(p.log.isEmpty())
        p.touch(1, Act.USE); p.pass(2000); assertTrue(p.has(GameKey.USE)) // comer, tensar el arco
        p.up(1); assertFalse(p.has(GameKey.USE))
    }

    @Test fun `sliding from Attack looks without letting go`() {
        val p = Phone()
        p.touch(1, Act.ATTACK); p.move(1, Act.ATTACK, 0.2f, 0f); assertEquals(0f, p.lookX, 0f)
        p.move(1, Act.ATTACK, 1.5f, 0f); p.move(1, Act.ATTACK, 2.5f, 0f)
        assertTrue(p.lookX > 0 && p.has(GameKey.ATTACK))
    }

    @Test fun `a tap shorter than a tick still reaches the game`() {
        val p = Phone()
        p.touch(1, Act.JUMP); p.pass(8); p.up(1)
        assertTrue("sigue abajo hasta que el juego la vea", p.has(GameKey.JUMP))
        p.pass(60); assertFalse(p.has(GameKey.JUMP))
    }

    @Test fun `two quick taps are two presses`() {
        val p = Phone()
        repeat(2) { p.touch(1, Act.JUMP); p.pass(10); p.up(1); p.pass(5) }
        p.pass(100)
        assertEquals(listOf("+57", "-57", "+57", "-57"), p.log)
    }

    @Test fun `two controls on one key do not let go for each other`() {
        val same = Bindings.read(sequenceOf("key_key.drop:key.keyboard.space"))
        val p = Phone(); p.engine.bind(same)
        p.touch(1, Act.JUMP); p.touch(2, Act.DROP); p.pass(100); p.up(2)
        assertEquals(setOf(57), p.down)
        p.up(1); assertTrue(p.down.isEmpty())
    }

    @Test fun `nothing stays pressed when a menu opens, the call comes in or the profile changes`() {
        val ways = listOf<(Phone) -> Unit>({ it.engine.setPlaying(false) }, { it.engine.releaseAll() }, { it.engine.setup(Presets.of(Preset.COMPACT), it.screen) }, { it.engine.bind(Bindings.read(sequenceOf("key_key.jump:key.keyboard.x"))) })
        for (leave in ways) {
            val p = Phone(Presets.of(Preset.CUSTOM).with(Presets.of(Preset.CUSTOM).item(Act.SWAP)!!.copy(visible = true)))
            p.touch(1, Act.MOVE); p.move(1, Act.MOVE, 0f, -1.2f); p.touch(2, Act.SNEAK); p.touch(3, Act.ATTACK); p.touch(4, Act.SPRINT); p.touch(5, Act.JUMP); p.up(5)
            assertTrue(p.down.size >= 5)
            leave(p)
            assertTrue(p.down.isEmpty()); assertEquals(0, p.engine.heldCount())
            val before = p.log.size
            for (id in 1..5) { p.engine.move(id, 1400f, 400f, p.time); p.up(id) } // los dedos seguían apoyados
            p.pass(2000)
            assertEquals(before, p.log.size)
        }
    }

    @Test fun `the hotbar selects, slides and throws the stack`() {
        val p = Phone()
        fun slot(n: Int) = 1356f - 455f + 50f + n * 101f
        p.engine.down(1, slot(2), 1180f, p.time); p.pass(80); assertEquals(listOf("+4", "-4"), p.log); p.log.clear()
        p.engine.move(1, slot(3), 1180f, p.time); p.pass(80); assertEquals(listOf("+5", "-5"), p.log); p.log.clear()
        p.pass(1300); assertEquals(listOf("+29", "+16"), p.log.take(2)); assertTrue(p.down.isEmpty())
        p.up(1)
    }

    @Test fun `in a menu the finger is the mouse`() {
        val p = Phone(playing = false)
        p.engine.down(1, 1000f, 600f, p.time); assertEquals(listOf("cursor"), p.log)
        p.pass(40); assertTrue(Bindings.mouse(0) in p.down); p.pass(60); p.up(1); assertTrue(p.down.isEmpty())
        p.log.clear(); p.engine.down(1, 1000f, 600f, p.time); p.pass(5); p.up(1); p.pass(80) // toque cortísimo
        assertEquals(listOf("cursor", "+-1", "--1"), p.log)
    }

    @Test fun `two fingers click right, drag right or scroll`() {
        val tap = Phone(playing = false)
        tap.engine.down(1, 1000f, 600f, tap.time); tap.engine.down(2, 1200f, 600f, tap.time); tap.pass(60); tap.up(2); tap.up(1); tap.pass(100)
        assertEquals(listOf("+-2", "--2"), tap.log.filter { it != "cursor" })
        val hold = Phone(playing = false)
        hold.engine.down(1, 1000f, 600f, hold.time); hold.engine.down(2, 1200f, 600f, hold.time); hold.pass(260)
        assertEquals(setOf(Bindings.mouse(1)), hold.down)
        hold.up(2); assertTrue(hold.down.isEmpty())
        val roll = Phone(playing = false)
        roll.engine.down(1, 1000f, 600f, roll.time); roll.engine.down(2, 1200f, 600f, roll.time)
        for (i in 1..10) roll.engine.move(2, 1200f, 600f + i * 20, roll.time)
        roll.up(2); roll.up(1); roll.pass(200)
        assertTrue(roll.scrolled > 1f); assertTrue(roll.log.none { it.startsWith("+") })
    }

    @Test fun `each control shows only where it is useful`() {
        val play = Phone(); val menu = Phone(playing = false)
        fun shown(p: Phone) = (0 until p.engine.count).filter { p.engine.shown(it) }.map { p.engine.act(it) }.toSet()
        assertTrue(Act.JUMP in shown(play) && Act.QUICK_MOVE !in shown(play))
        assertTrue(Act.QUICK_MOVE in shown(menu) && Act.JUMP !in shown(menu) && Act.PAUSE in shown(menu))
        menu.touch(1, Act.PROFILE); assertEquals(listOf(Act.PROFILE), menu.specials); menu.up(1); assertTrue(menu.down.isEmpty())
    }

    @Test fun `ten thousand random fingers leave nothing pressed`() {
        val random = java.util.Random(7)
        for (preset in Preset.entries) {
            val p = Phone(Presets.of(preset)); val on = HashSet<Int>()
            repeat(10_000) {
                val id = random.nextInt(6); val x = random.nextFloat() * 2712; val y = random.nextFloat() * 1220
                when (random.nextInt(8)) {
                    0, 1, 2 -> if (on.add(id)) p.engine.down(id, x, y, p.time)
                    3, 4 -> if (id in on) p.engine.move(id, x, y, p.time)
                    5, 6 -> if (on.remove(id)) p.engine.up(id, p.time)
                    else -> if (random.nextInt(40) == 0) p.engine.setPlaying(!p.engine.playing)
                }
                p.pass(random.nextInt(40).toLong())
            }
            on.forEach { p.engine.up(it, p.time) }
            p.pass(3000)
            // Lo único que puede seguir abajo es lo que el jugador dejó trabado a propósito: agacharse, correr, mover rápido.
            val kept = (0 until p.engine.count).count { p.engine.locked(it) } + if (p.engine.padCentre) 1 else 0
            assertTrue("$preset ${p.down}", p.down.size <= kept)
            p.engine.setPlaying(!p.engine.playing)
            assertTrue(p.down.isEmpty()); assertEquals(0, p.engine.heldCount())
        }
    }

    // ---- Teclas del jugador ----

    @Test fun `follows the keys changed inside the game, new and old`() {
        val b = Bindings.read(sequenceOf("version:4440", "key_key.forward:key.keyboard.up", "key_key.sneak:key.keyboard.left.control", "key_key.use:key.keyboard.r", "key_key.attack:key.mouse.4", "key_key.jump:key.keyboard.unknown", "key_key.chat:algo.raro"))
        assertEquals(103, b[GameKey.FORWARD]); assertEquals(29, b[GameKey.SNEAK]); assertEquals(19, b[GameKey.USE]); assertEquals(Bindings.mouse(3), b[GameKey.ATTACK])
        assertEquals(Bindings.NONE, b[GameKey.JUMP]); assertEquals(20, b[GameKey.CHAT])
        val old = Bindings.read(sequenceOf("key_key.attack:-100", "key_key.use:-99", "key_key.pickItem:-98", "key_key.forward:200", "key_key.inventory:18"))
        assertEquals(Bindings.mouse(0), old[GameKey.ATTACK]); assertEquals(Bindings.mouse(1), old[GameKey.USE]); assertEquals(Bindings.mouse(2), old[GameKey.PICK]); assertEquals(103, old[GameKey.FORWARD])
        val p = Phone(); p.engine.bind(b); p.touch(1, Act.JUMP); assertTrue("sin tecla no se manda nada", p.down.isEmpty())
    }

    // ---- Lugar en la pantalla ----

    private val screens = mapOf(
        "Xiaomi 12T Pro" to Screen(2712, 1220, 2.75f, left = 100), "16:9 chico" to Screen(1280, 720, 2f), "Moto G20" to Screen(1600, 720, 1.75f, left = 60),
        "tablet 4:3" to Screen(2048, 1536, 2f), "20:9 QHD" to Screen(3200, 1440, 3.5f), "plegable" to Screen(2208, 1840, 2.625f), "muy chica" to Screen(854, 480, 1.5f),
    )

    @Test fun `every preset fits and does not pile up on any screen`() {
        for ((name, s) in screens) for (l in Presets.all) {
            for (i in l.items) {
                val r = Placer.radius(i, l, s); val x = Placer.x(i, l, s); val y = Placer.y(i, l, s)
                assertTrue("$name ${l.id} ${i.act}", x - r >= s.left - 0.5f && x + r <= s.width - s.right + 0.5f && y - r >= -0.5f && y + r <= s.height + 0.5f)
            }
            assertEquals("$name ${l.id}", emptyList<Any>(), Placer.overlaps(l, s))
        }
    }

    @Test fun `what is dragged stays where it was dropped, also on another screen`() {
        val l = Presets.of(Preset.CUSTOM); val i = l.item(Act.JUMP)!!
        for (pt in listOf(300f to 300f, 2500f to 1000f, 1356f to 610f, 2600f to 100f)) {
            val m = Placer.at(i, pt.first, pt.second, l, s23)
            assertEquals(pt.first, Placer.x(m, l, s23), 0.6f); assertEquals(pt.second, Placer.y(m, l, s23), 0.6f)
        }
        val corner = Placer.at(i, 2500f, 1050f, l, s23) // a 212 y 170 px del borde, o sea 77 y 62 dp
        val other = Screen(1920, 1080, 2.75f)
        assertEquals(1920 - 212f, Placer.x(corner, l, other), 1f); assertEquals(1080 - 170f, Placer.y(corner, l, other), 1f)
        val out = Placer.at(i, 9000f, -50f, l, s23); assertTrue(Placer.x(out, l, s23) <= 2712)
    }

    @Test fun `latency numbers come from what was counted`() {
        val m = LatencyMeter(); assertEquals(null, m.stats())
        repeat(95) { m.add(2_000_000, 10_000) }; repeat(5) { m.add(20_000_000, 10_000) }
        val s = m.stats()!!
        assertEquals(100L, s.events); assertEquals(2.1, s.medianMs, 0.13); assertEquals(20.0, s.worstMs, 0.01); assertEquals(10.0, s.handlerUs, 0.01)
    }
}
