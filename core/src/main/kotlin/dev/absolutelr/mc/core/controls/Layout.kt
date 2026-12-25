package dev.absolutelr.mc.core.controls

import kotlinx.serialization.Serializable

enum class Scope { PLAY, MENU, BOTH }

/** A control on the screen. [hint] is what it does, in the words the editor shows. */
enum class Act(val label: String, val hint: String, val scope: Scope = Scope.PLAY) {
    MOVE("Movimiento", "Caminar"),
    JUMP("Saltar", "Mantené para nadar o subir volando"),
    SNEAK("Agacharse", "También baja volando y desmonta"),
    SPRINT("Correr", "Queda encendido hasta tocarlo otra vez"),
    ATTACK("Atacar", "Mantené para romper"),
    USE("Usar", "Colocar, abrir, comer, cubrirse o tensar el arco"),
    INVENTORY("Inventario", "Abrir y cerrar", Scope.BOTH),
    DROP("Soltar", "Un objeto por toque"),
    SWAP("Otra mano", "Pasar el objeto a la mano secundaria"),
    PICK("Elegir bloque", "Toma el bloque que mirás"),
    PERSPECTIVE("Perspectiva", "Primera o tercera persona"),
    CHAT("Chat", "Abrir el chat"),
    PAUSE("Pausa", "Menú del juego o volver", Scope.BOTH),
    KEYBOARD("Teclado", "Escribir", Scope.BOTH),
    HUD("Ocultar interfaz", "Para capturas de pantalla"),
    DEBUG("Datos F3", "Pantalla de depuración"),
    QUICK_MOVE("Mover rápido", "Con esto encendido, un toque pasa la pila entera", Scope.MENU),
    PROFILE("Perfil", "Cambiar de controles sin salir", Scope.MENU);

    fun shows(playing: Boolean) = scope == Scope.BOTH || (scope == Scope.PLAY) == playing
}

enum class Side { START, MIDDLE, END }

/**
 * Where a control goes: its centre, measured in dp from the closest edges. Fractions of the screen would pull the buttons
 * apart on long screens and pile them up on short ones; the thumb reaches the same distance on all of them.
 * With [Side.MIDDLE] the distance is signed, from the centre line.
 */
@Serializable
data class Item(
    val act: Act,
    val h: Side,
    val v: Side,
    val dx: Float,
    val dy: Float,
    val size: Float = 56f,
    val opacity: Float = 1f,
    val visible: Boolean = true,
)

enum class MoveStyle { STICK, FREE_STICK, DPAD }

enum class Aim {
    /** The world is touched: a tap uses, holding breaks. */
    TAP,

    /** Only the buttons act on the world; the rest of the screen just looks around. */
    CROSSHAIR,
}

enum class Preset(val id: String, val title: String, val about: String, val fixed: Boolean) {
    CLASSIC("bedrock", "Bedrock clásico", "Flechas a la izquierda; tocar el mundo usa y mantener rompe", true),
    COMPACT("compacto", "Compacto", "Joystick y botones chicos, para pantallas de poca altura", true),
    CUSTOM("personalizado", "Personalizado", "El tuyo: empieza con joystick, atacar y usar", false),
    EXPERIMENTAL("experimental", "Experimental", "Para probar sin tocar los demás", false),
}

/** One profile. Everything about how the controls look and answer is here, so changing profile changes all of it at once. */
@Serializable
data class Layout(
    val id: String,
    val name: String,
    val base: Preset,
    val move: MoveStyle,
    val aim: Aim,
    val items: List<Item>,
    val opacity: Float = 0.6f,
    val scale: Float = 1f,
    val sensitivity: Float = 1f,
    val invertY: Boolean = false,
    /** Pushing the stick all the way forward runs. */
    val sprintByPushing: Boolean = true,
    /** Crouching stays on until the button is touched again. */
    val sneakLocks: Boolean = true,
    /** Sliding the finger from Attack, Use, Jump or Crouch also looks around. */
    val lookFromButtons: Boolean = true,
    /** Holding a hotbar slot throws the whole stack. */
    val dropByHolding: Boolean = true,
    val holdMs: Int = 280,
    val haptics: Boolean = true,
) {
    val fixed get() = Preset.entries.any { it.fixed && it.id == id }
    fun item(act: Act) = items.firstOrNull { it.act == act }
    fun with(item: Item) = copy(items = items.map { if (it.act == item.act) item else it })

    /** Within what can be drawn and touched, whatever a file says. */
    fun checked(): Layout {
        fun Float.within(a: Float, b: Float) = if (isNaN()) a else coerceIn(a, b)
        val known = Presets.of(base)
        val clean = items.distinctBy { it.act }.map {
            it.copy(dx = it.dx.within(-2000f, 2000f), dy = it.dy.within(-2000f, 2000f), size = it.size.within(MIN_SIZE, MAX_SIZE), opacity = it.opacity.within(0.1f, 1f))
        }
        val have = clean.map { it.act }.toSet()
        return copy(
            name = name.trim().take(40).ifEmpty { base.title },
            // A control added by a later version starts hidden in a profile that never had it.
            items = clean + known.items.filter { it.act !in have }.map { it.copy(visible = it.act in essential) },
            opacity = opacity.within(0.1f, 1f), scale = scale.within(0.6f, 1.6f), sensitivity = sensitivity.within(0.2f, 4f), holdMs = holdMs.coerceIn(150, 800),
        )
    }

    companion object {
        const val MIN_SIZE = 32f
        const val MAX_SIZE = 240f

        /** Without these there is no way out of the game or of the editor. */
        val essential = setOf(Act.PAUSE)
    }
}

object Presets {
    private fun l(act: Act, dx: Float, dy: Float, size: Float, visible: Boolean = true) = Item(act, Side.START, Side.END, dx, dy, size, 1f, visible)
    private fun r(act: Act, dx: Float, dy: Float, size: Float, visible: Boolean = true) = Item(act, Side.END, Side.END, dx, dy, size, 1f, visible)
    private fun top(act: Act, dx: Float, size: Float = 40f, visible: Boolean = true) = Item(act, Side.MIDDLE, Side.START, dx, 26f, size, 1f, visible)
    private fun corner(act: Act, dx: Float, size: Float = 40f, visible: Boolean = true) = Item(act, Side.START, Side.START, dx, 26f, size, 1f, visible)

    /** The small ones, centred at the top as Bedrock has them, out of the way of both thumbs. */
    private fun bar(size: Float = 40f) = listOf(
        top(Act.CHAT, -78f, size), top(Act.PAUSE, -26f, size), top(Act.KEYBOARD, 26f, size), top(Act.PERSPECTIVE, 78f, size),
        corner(Act.QUICK_MOVE, 34f, size), corner(Act.PROFILE, 86f, size),
        corner(Act.HUD, 138f, size, false), corner(Act.DEBUG, 190f, size, false),
    )

    private val classic = Layout(
        Preset.CLASSIC.id, Preset.CLASSIC.title, Preset.CLASSIC, MoveStyle.DPAD, Aim.TAP,
        bar() + listOf(
            l(Act.MOVE, 108f, 108f, 168f),
            r(Act.JUMP, 62f, 126f, 68f), r(Act.SNEAK, 62f, 48f, 56f, false),
            r(Act.ATTACK, 146f, 168f, 56f), r(Act.USE, 146f, 96f, 56f),
            r(Act.INVENTORY, 132f, 30f, 44f), r(Act.SPRINT, 62f, 204f, 48f, false),
            r(Act.DROP, 40f, 262f, 40f, false), r(Act.SWAP, 92f, 262f, 40f, false), r(Act.PICK, 144f, 240f, 40f, false),
        ),
    )

    private val compact = Layout(
        Preset.COMPACT.id, Preset.COMPACT.title, Preset.COMPACT, MoveStyle.STICK, Aim.TAP,
        bar(34f).map { if (it.h == Side.MIDDLE) it.copy(dx = it.dx * 0.84f, dy = 22f) else it.copy(dx = 28f + (it.dx - 34f) * 0.84f, dy = 22f) } + listOf(
            l(Act.MOVE, 78f, 78f, 104f),
            r(Act.JUMP, 44f, 92f, 50f), r(Act.SNEAK, 44f, 34f, 44f),
            r(Act.ATTACK, 102f, 118f, 44f), r(Act.USE, 102f, 64f, 44f),
            r(Act.INVENTORY, 98f, 22f, 34f), r(Act.SPRINT, 44f, 148f, 38f, false),
            r(Act.DROP, 156f, 92f, 34f, false), r(Act.SWAP, 156f, 48f, 34f, false), r(Act.PICK, 44f, 194f, 34f, false),
        ),
    )

    private val custom = Layout(
        Preset.CUSTOM.id, Preset.CUSTOM.title, Preset.CUSTOM, MoveStyle.STICK, Aim.CROSSHAIR,
        bar() + listOf(
            l(Act.MOVE, 104f, 104f, 136f), l(Act.SPRINT, 196f, 60f, 48f),
            r(Act.JUMP, 58f, 74f, 68f), r(Act.SNEAK, 58f, 210f, 50f),
            r(Act.ATTACK, 74f, 146f, 64f), r(Act.USE, 142f, 104f, 60f),
            r(Act.INVENTORY, 132f, 36f, 44f), r(Act.DROP, 146f, 176f, 42f),
            r(Act.SWAP, 124f, 230f, 42f, false), r(Act.PICK, 202f, 140f, 42f, false),
        ),
    )

    private val experimental = custom.copy(
        id = Preset.EXPERIMENTAL.id, name = Preset.EXPERIMENTAL.title, base = Preset.EXPERIMENTAL, move = MoveStyle.FREE_STICK,
        items = bar() + listOf(
            l(Act.MOVE, 120f, 110f, 128f), l(Act.SPRINT, 40f, 214f, 44f), l(Act.SNEAK, 52f, 262f, 48f),
            r(Act.JUMP, 58f, 64f, 64f), r(Act.ATTACK, 58f, 146f, 72f), r(Act.USE, 136f, 84f, 60f),
            r(Act.INVENTORY, 126f, 28f, 40f), r(Act.DROP, 204f, 60f, 40f), r(Act.SWAP, 204f, 108f, 40f), r(Act.PICK, 142f, 154f, 44f),
        ),
    )

    fun of(p: Preset): Layout = when (p) { Preset.CLASSIC -> classic; Preset.COMPACT -> compact; Preset.CUSTOM -> custom; Preset.EXPERIMENTAL -> experimental }
    val all: List<Layout> get() = Preset.entries.map(::of)
}

/** The usable part of a screen, in pixels: camera holes and rounded corners are already out. */
data class Screen(val width: Int, val height: Int, val density: Float, val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    val heightDp get() = (height - top - bottom) / density
    val widthDp get() = (width - left - right) / density
}

/** Turns dp from an edge into pixels of a screen, and back for the editor. */
object Placer {
    /** Smaller screens than this shrink everything alike, so that nothing leaves the reach or ends up on top of something else. */
    private const val TALL = 340f
    private const val WIDE = 620f

    fun fit(layout: Layout, s: Screen): Float = layout.scale * minOf(1f, s.heightDp / TALL, s.widthDp / WIDE)

    fun radius(i: Item, layout: Layout, s: Screen): Float = i.size * fit(layout, s) * s.density / 2f

    fun x(i: Item, layout: Layout, s: Screen): Float {
        val d = i.dx * fit(layout, s) * s.density
        val raw = when (i.h) { Side.START -> s.left + d; Side.MIDDLE -> (s.left + s.width - s.right) / 2f + d; Side.END -> s.width - s.right - d }
        return inside(raw, radius(i, layout, s), s.left.toFloat(), (s.width - s.right).toFloat())
    }

    fun y(i: Item, layout: Layout, s: Screen): Float {
        val d = i.dy * fit(layout, s) * s.density
        val raw = when (i.v) { Side.START -> s.top + d; Side.MIDDLE -> (s.top + s.height - s.bottom) / 2f + d; Side.END -> s.height - s.bottom - d }
        return inside(raw, radius(i, layout, s), s.top.toFloat(), (s.height - s.bottom).toFloat())
    }

    private fun inside(v: Float, r: Float, a: Float, b: Float) = if (b - a <= 2 * r) (a + b) / 2f else v.coerceIn(a + r, b - r)

    /** The item with its centre at a point of the screen, tied to the edges it is closest to. */
    fun at(i: Item, px: Float, py: Float, layout: Layout, s: Screen): Item {
        val k = fit(layout, s) * s.density
        val r = radius(i, layout, s)
        val x = inside(px, r, s.left.toFloat(), (s.width - s.right).toFloat())
        val y = inside(py, r, s.top.toFloat(), (s.height - s.bottom).toFloat())
        val w = s.width - s.left - s.right; val h = s.height - s.top - s.bottom
        val fx = (x - s.left) / w; val fy = (y - s.top) / h
        val hs = if (fx < 0.4f) Side.START else if (fx > 0.6f) Side.END else Side.MIDDLE
        val vs = if (fy < 0.4f) Side.START else if (fy > 0.6f) Side.END else Side.MIDDLE
        return i.copy(
            h = hs, v = vs,
            dx = when (hs) { Side.START -> x - s.left; Side.MIDDLE -> x - (s.left + s.width - s.right) / 2f; Side.END -> s.width - s.right - x } / k,
            dy = when (vs) { Side.START -> y - s.top; Side.MIDDLE -> y - (s.top + s.height - s.bottom) / 2f; Side.END -> s.height - s.bottom - y } / k,
        )
    }

    /** Pairs that are visible at the same time and share enough surface for a finger to press the wrong one. */
    fun overlaps(layout: Layout, s: Screen): List<Pair<Act, Act>> = buildList {
        val shown = layout.items.filter { it.visible }
        for (a in shown.indices) for (b in a + 1 until shown.size) {
            val p = shown[a]; val q = shown[b]
            if (!((p.act.shows(true) && q.act.shows(true)) || (p.act.shows(false) && q.act.shows(false)))) continue
            val rp = radius(p, layout, s); val rq = radius(q, layout, s)
            val d = kotlin.math.hypot(x(p, layout, s) - x(q, layout, s), y(p, layout, s) - y(q, layout, s))
            if (d < (rp + rq) - minOf(rp, rq) * 0.35f) add(p.act to q.act)
        }
    }
}
