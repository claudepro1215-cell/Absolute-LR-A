package dev.absolutelr.adaptive

/**
 * One thing that a profile wants in a certain way. [value]: as the history keeps it; [TOP] is the most that this phone gives. [why]: what it is for, said to the
 * person. [most]: it is a ceiling: whoever already had less than that keeps it, because a profile that hurries must not make anything slower.
 */
class Wish(val setting: String, val value: String, val why: String, val most: Boolean = false) { companion object { const val TOP = "@max" } }

/**
 * A way of having the phone. A profile only names what it moves: whatever it does not name goes back to how the person had it. [room]: from what point of
 * memory the engine may close apps that are doing nothing, if the person turned that on.
 */
class Profile(val id: String, val title: String, val about: String, val wishes: List<Wish>, val room: Room)

object Profiles {
    private const val SHORT = "Abrir y cerrar ventanas tarda la mitad que de fábrica"
    private const val STEPS = "Pasar de una pantalla a otra tarda la mitad que de fábrica"
    private const val SCAN = "El teléfono deja de buscar redes con el Wi‑Fi apagado"
    private const val BEACON = "El teléfono deja de buscar dispositivos con el Bluetooth apagado"
    private const val CELL = "Con Wi‑Fi, la antena descansa. Al salir de casa, los datos tardan uno o dos segundos más"
    private const val LEARN = "Android aprende qué apps usás poco y las deja trabajar menos"
    private const val WAIT = "Las apps que no usás esperan su turno para trabajar de fondo"

    // MAX does not touch flow.animator: at 0,75× the apps took longer to open (17 shuffled rounds on Android 15: Calendar 630 → 740 ms, Settings 685 → 724), and at
    // the same time shorter changes of screen made them open sooner (630 → 515 ms). docs/OPTIMIZER.md
    val MAX = Profile("max", "MAX", "Respuesta rápida, memoria para lo que usás y nada trabajando de más.", listOf(
        Wish("flow.window", "0.5", SHORT, true), Wish("flow.transition", "0.5", STEPS, true),
        Wish("flow.hold", "350", "Mantener apretado responde antes", true), Wish("flow.rate", Wish.TOP, "La pantalla puede llegar a su máximo cuando hay movimiento"),
        Wish("power.saver", "0", "El ahorro baja la frecuencia y frena al procesador"), Wish("power.adaptive", "1", LEARN), Wish("power.standby", "1", WAIT),
        Wish("radio.wifi", "0", SCAN), Wish("radio.ble", "0", BEACON), Wish("radio.data", "0", CELL),
    ), Room.TIGHT)

    val BALANCED = Profile("balanced", "Equilibrado", "Un poco más ágil que de fábrica, sin apurar nada.", listOf(
        Wish("flow.window", "0.75", "Ventanas un cuarto más cortas que de fábrica"), Wish("flow.transition", "0.75", "Cambios de pantalla un cuarto más cortos que de fábrica"), Wish("flow.animator", "1.0", "Las apps se mueven como fueron pensadas"),
        Wish("power.saver", "0", "Sin límites de ahorro"), Wish("power.adaptive", "1", LEARN), Wish("power.standby", "1", WAIT),
    ), Room.LOW)

    val SAVER = Profile("saver", "Ahorro", "Que la batería dure. Se nota en la pantalla y en lo que trabaja de fondo.", listOf(
        Wish("flow.window", "0.5", SHORT, true), Wish("flow.transition", "0.5", STEPS, true), Wish("flow.rate", "60", "La pantalla es de lo que más gasta: a 60 Hz gasta menos"),
        Wish("flow.blur", "0", "Desenfocar lo de atrás es trabajo para la placa de video"), Wish("power.saver", "1", "El ahorro del teléfono: frena el fondo y al procesador"),
        Wish("power.adaptive", "1", LEARN), Wish("power.standby", "1", WAIT), Wish("radio.wifi", "0", SCAN), Wish("radio.ble", "0", BEACON), Wish("radio.data", "0", CELL),
        Wish("screen.timeout", "30000", "La pantalla se apaga a los 30 segundos", true), Wish("screen.auto", "1", "El brillo sigue a la luz que hay"),
    ), Room.TIGHT)

    val GAMING = Profile("gaming", "Gaming", "Menos interferencias mientras jugás. Los FPS y el juego en sí los maneja LR Gaming.", listOf(
        Wish("flow.window", "0.5", SHORT, true), Wish("flow.transition", "0.5", STEPS, true), Wish("flow.animator", "1.0", "Los juegos se mueven como fueron pensados"),
        Wish("flow.rate", Wish.TOP, "La pantalla puede llegar a su máximo"), Wish("power.saver", "0", "El ahorro limita al procesador"),
        Wish("power.fast", "1", "El modo rendimiento de HyperOS. Calienta y gasta más: por eso solo está acá"),
        Wish("power.adaptive", "1", LEARN), Wish("power.standby", "1", WAIT),
    ), Room.TIGHT)

    const val CUSTOM = "custom"
    val made = listOf(MAX, BALANCED, SAVER, GAMING)

    /** Everything that a profile can move, in the order in which it is shown, with what each thing is for when nobody says it better. */
    val levers: List<String> = listOf("flow.window", "flow.transition", "flow.animator", "flow.hold", "flow.rate", "flow.blur", "power.saver", "power.fast", "power.adaptive", "power.standby", "radio.wifi", "radio.ble", "radio.data", "screen.timeout", "screen.auto")

    fun custom(values: Map<String, String>, room: Room) = Profile(CUSTOM, "Personalizado", "Lo que vos elijas, pieza por pieza.", levers.mapNotNull { l -> values[l]?.let { Wish(l, it, "Lo elegiste vos") } }, room)
    fun of(id: String?, custom: () -> Profile): Profile? = if (id == CUSTOM) custom() else made.firstOrNull { it.id == id }
}

/** Three ways of moving, for whoever wants to choose how it feels and not three numbers. The first two are the ones of MAX and of Equilibrado. */
enum class Motion(val title: String, val about: String, val window: String, val transition: String, val animator: String) {
    FAST("Rápida", "Abrir, cerrar y pasar de pantalla tarda la mitad. Dentro de las apps, como vienen.", "0.5", "0.5", "1.0"),
    EVEN("Equilibrada", "Se espera un cuarto menos, y el movimiento se sigue viendo.", "0.75", "0.75", "1.0"),
    SMOOTH("Fluida", "Las animaciones enteras, como fueron pensadas.", "1.0", "1.0", "1.0");

    val scales: Map<String, String> get() = linkedMapOf("flow.window" to window, "flow.transition" to transition, "flow.animator" to animator)
    companion object {
        /** Which one the phone has now. Null: it is a mix of the person's own. */
        fun of(window: Float?, transition: Float?, animator: Float?): Motion? = entries.firstOrNull { m -> listOf(m.window to window, m.transition to transition, m.animator to animator).all { (a, b) -> b != null && kotlin.math.abs(a.toFloat() - b) < 0.01f } }
    }
}

/**
 * How things were before LR moved them ([base]), and what the person moved by hand afterwards ([own]): that is respected, and nothing touches it again until
 * another profile is chosen.
 */
data class Board(val base: Map<String, String> = emptyMap(), val own: Set<String> = emptySet()) {
    fun write(): String = (base.map { "=${it.key}\t${it.value}" } + own.map { "!$it" }).joinToString("\n")
    companion object {
        fun read(t: String?): Board {
            val l = t.orEmpty().split('\n')
            return Board(l.filter { it.startsWith("=") && '\t' in it }.associate { it.drop(1).substringBefore('\t') to it.substringAfter('\t') }, l.filter { it.startsWith("!") }.map { it.drop(1) }.toSet())
        }
    }
}

/** A move that is missing. [back]: it returns to how it was. */
class Step(val setting: String, val value: String, val why: String, val back: Boolean)

/** How one setting should be. [who] asks for it. [most]: as in [Wish]. */
class Want(val value: String, val who: String, val most: Boolean = false)

object Plan {
    /** What the phone should be like: the profile, and over it what the moment asks for, the most urgent thing last. */
    fun target(p: Profile?, moods: Collection<Mood>): Map<String, Want> {
        val out = LinkedHashMap<String, Want>()
        p?.wishes?.forEach { out[it.setting] = Want(it.value, p.title, it.most) }
        moods.forEach { m -> m.frees.forEach { s -> if (out[s]?.value == "0") out.remove(s) } }
        moods.sortedByDescending { it.ordinal }.forEach { m -> m.asks.forEach { (s, v) -> out[s] = Want(v, m.title) } }
        return out
    }
    /**
     * What is asked for in another way when the phone goes from [a] to [b]. The saver is never there: it has a life of its own, HyperOS turns it on when there is
     * little left and off with the cable, and so does the person. A profile moves it when it is chosen, and the engine does not.
     */
    fun between(a: Map<String, Want>, b: Map<String, Want>): Set<String> = (a.keys + b.keys).filter { it != "power.saver" && a[it]?.value != b[it]?.value }.toSet()
    private fun least(a: String, b: String): String { val x = a.toFloatOrNull(); val y = b.toFloatOrNull(); return if (x != null && y != null && x < y) a else b }

    /**
     * From how it is ([now]) to how it should be. Nothing is moved that is already in its place, nor what the person moved by hand. [only]: the rest is not even
     * looked at. The engine comes and goes all day, and what somebody changed from the settings of the phone is not its business.
     */
    fun steps(p: Profile?, moods: Collection<Mood>, board: Board, now: (String) -> String?, resolve: (String, String) -> String? = { _, v -> v }, same: (String, String, String) -> Boolean = { _, a, b -> a == b }, only: Set<String>? = null): List<Step> {
        val target = target(p, moods)
        val go = target.mapNotNull { (s, v) ->
            val ask = resolve(s, v.value) ?: return@mapNotNull null; val is_ = now(s) ?: return@mapNotNull null
            val want = if (v.most) least(board.base[s] ?: is_, ask) else ask
            if (s in board.own || same(s, is_, want)) null else Step(s, want, v.who, false)
        }
        val back = board.base.filter { (s, _) -> s !in target && s !in board.own }.map { (s, v) -> Step(s, v, "Como estaba", true) }
        return (go + back).filter { only == null || it.setting in only }
    }

    /** What is left written down after moving [s]. [before]: how it was. */
    fun moved(b: Board, s: Step, before: String?): Board = if (s.back) b.copy(base = b.base - s.setting) else if (s.setting in b.base || before == null) b else b.copy(base = b.base + (s.setting to before))
    /** The person moved it by hand: from now on it is theirs. */
    fun byHand(b: Board, setting: String): Board = if (setting !in Profiles.levers) b else Board(b.base - setting, b.own + setting)
}
