package dev.absolutelr.adaptive

/**
 * What is going on with the phone, apart from everyday use. The first ones are the most urgent. [asks]: what changes while it lasts; when it ends, it goes
 * back by itself. Few things, and none that can be seen going up and down. [frees]: what a profile may want off, and while this lasts it no longer does.
 */
enum class Mood(val title: String, val about: String, val asks: Map<String, String>, val frees: Set<String> = emptySet()) {
    HOT("Temperatura elevada", "El teléfono está caliente: la pantalla baja a 60 Hz y se apaga el desenfoque hasta que se enfríe. Los límites de Xiaomi no se tocan.", mapOf("flow.rate" to "60", "flow.blur" to "0", "power.fast" to "0")),
    BATTERY("Batería baja", "Queda poca carga: 60 Hz, sin búsquedas de redes y sin modo rendimiento hasta que lo enchufes. Si el ahorro está encendido, queda encendido.", mapOf("flow.rate" to "60", "power.fast" to "0", "radio.wifi" to "0", "radio.ble" to "0", "radio.data" to "0"), setOf("power.saver")),
    GAME("Jugando", "Hay un juego en pantalla: el motor se aparta y no cambia nada.", emptyMap()),
    HEAVY("Carga elevada", "El procesador lleva un rato muy ocupado. Se vigila la memoria más seguido.", emptyMap()),
    MULTI("Multitarea", "Vas y venís entre apps: no se cierra ninguna, para que vuelvan al instante.", emptyMap()),
    LONG("Uso prolongado", "La pantalla lleva mucho tiempo encendida. Se vigila la temperatura.", emptyMap()),
}

/** The phone at one moment, for the engine. What is not known is null and decides nothing. */
class Pulse(
    /** ms, of a clock that never goes back. */ val at: Long,
    val screen: Boolean, val level: Int, val charging: Boolean,
    /** 0 to 6, as Android says it. */ val thermal: Int? = null, /** 1 is where Android cuts down hard. */ val headroom: Float? = null, val celsius: Float? = null,
    val room: Room = Room.NORMAL, val cpu: Float? = null,
    /** Changes of app in the last ten minutes. */ val hops: Int? = null, val game: Boolean = false,
)

/** What came out of one look. [room]: this is the moment to make some room, if the person allows it. */
class Turn(val moods: Set<Mood>, val entered: Set<Mood>, val left: Set<Mood>, val room: Boolean, val why: String?)

/** Where each thing starts and ends. They are far apart on purpose: a phone that is on the edge must not go up and down. */
class Limits(val battery: Int = 20, val batteryOut: Int = 30, val hot: Float = 43f, val hotOut: Float = 40.5f)

/**
 * LR Adaptive. It looks, and it nearly never does anything: a mood has to last to begin, and has to be well over to end. It keeps no secrets: each change
 * says what caused it.
 */
class Mind(private val limits: Limits = Limits(), /** What was going on when it was last looked at: the process may have ended in between. */ start: Set<Mood> = emptySet()) {
    private class Clock(var asking: Long? = null, var easing: Long? = null, var on: Boolean = false)
    private val clocks = Mood.entries.associateWith { Clock(on = it in start) }
    private var last: Pulse? = null
    private var awake: Long? = null
    private var dark: Long? = null
    private var room = Long.MIN_VALUE / 2

    val moods: Set<Mood> get() = clocks.filterValues { it.on }.keys

    fun step(p: Pulse, eager: Room = Room.LOW): Turn {
        last = p
        if (p.screen) { dark = null; if (awake == null) awake = p.at } else { if (dark == null) dark = p.at; if (p.at - dark!! >= 5 * MIN) awake = null }
        val before = moods
        look(Mood.HOT, p, 30 * SEC, 3 * MIN, (p.thermal ?: 0) >= 2 || (p.celsius ?: 0f) >= limits.hot || (p.headroom ?: 0f) >= 0.95f, (p.thermal ?: 0) <= 1 && (p.celsius ?: 0f) <= limits.hotOut && (p.headroom ?: 0f) < 0.8f)
        // plugging it in is a clear answer: it does not have to wait
        look(Mood.BATTERY, p, 0, if (p.charging) 0 else MIN, !p.charging && p.level <= limits.battery, p.charging || p.level >= limits.batteryOut)
        look(Mood.GAME, p, 0, 20 * SEC, p.screen && p.game, !p.screen || !p.game)
        look(Mood.HEAVY, p, 2 * MIN, 3 * MIN, p.screen && (p.cpu ?: 0f) >= 70f, !p.screen || (p.cpu ?: 0f) < 45f)
        look(Mood.MULTI, p, MIN, 3 * MIN, p.screen && (p.hops ?: 0) >= 12, !p.screen || (p.hops ?: 0) <= 5)
        look(Mood.LONG, p, 0, 0, awake.let { it != null && p.at - it >= 90 * MIN }, awake == null)
        val now = moods
        // somebody who goes from one app to another needs them all alive, and in a game nothing is touched
        val make = p.room >= eager && Mood.MULTI !in now && Mood.GAME !in now && p.at - room >= 10 * MIN
        if (make) room = p.at
        val entered = now - before; val left = before - now
        return Turn(now, entered, left, make, when { entered.isNotEmpty() -> entered.minBy { it.ordinal }.title; left.isNotEmpty() -> "Terminó: ${left.minBy { it.ordinal }.title.lowercase()}"; make -> "Memoria ${p.room.title.lowercase()}"; else -> null })
    }

    private fun look(m: Mood, p: Pulse, enter: Long, exit: Long, yes: Boolean, no: Boolean) {
        val c = clocks.getValue(m)
        if (!c.on) { c.asking = if (yes) c.asking ?: p.at else null; if (c.asking?.let { p.at - it >= enter } == true) { c.on = true; c.easing = null; c.asking = null } }
        else { c.easing = if (no) c.easing ?: p.at else null; if (c.easing?.let { p.at - it >= exit } == true) { c.on = false; c.easing = null } }
    }

    private companion object { const val SEC = 1_000L; const val MIN = 60_000L }
}

/**
 * Closing apps over and over when that gives no memory back is noise, and it costs more than it gives. Each time in a row that it was no use, the next one
 * waits three times longer: 10 minutes, 30, 90, and never more than three hours. [vain]: how many in a row; [at]: when it was last tried, by the clock of the phone.
 */
class Patience(val vain: Int = 0, val at: Long = 0) {
    /** ms. */
    val pause: Long get() = (0 until vain.coerceIn(0, 4)).fold(10 * 60_000L) { a, _ -> a * 3 }.coerceAtMost(180 * 60_000L)
    val words: String get() { val m = pause / 60_000; return listOfNotNull("${m / 60} h".takeIf { m >= 60 }, "${m % 60} min".takeIf { m % 60 > 0 }).joinToString(" ") }
    /** A clock that was set back does not make it wait for ever. */
    fun ready(now: Long): Boolean = now !in at until at + pause
    fun tried(now: Long, useful: Boolean) = Patience(if (useful) 0 else vain + 1, now)
}
