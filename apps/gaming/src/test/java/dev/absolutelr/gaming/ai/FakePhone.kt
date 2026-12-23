package dev.absolutelr.gaming.ai

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** A game: how much each frame asks of the processors (ms with the clocks at their maximum), and how that changes. */
class FakeGame(
    val name: String, val cpu: Float, val gpu: Float,
    /** Frame to frame, share of the work. */ val noise: Float = 0.08f,
    /** From one scene to the next, share of the work. */ val scenes: Float = 0.15f,
    /** Chance per frame of a sudden heavy one (loading, an explosion). */ val spikes: Float = 0.0008f,
    /** What the game itself allows. */ val own: Int = 120,
)

/**
 * A phone that does not exist, to be able to play for hours in a second. Heat goes from the chip to the body and from there to
 * the air; when the body is hot, the maker lowers the clocks, as phones do. The numbers are chosen to resemble a phone of 2022
 * with a hot chip, NOT measured on one: with this it is checked that the engine decides well, never how much a phone gains.
 */
class FakePhone(private val game: FakeGame, seed: Int, private val air: Float = 27f, private val rates: List<Int> = listOf(60, 90, 120), start: Float = 31f, /** °C per watt */ private val worse: Float = 2.75f, /** s */ private val slow: Float = 280f, private val honest: Boolean = true) {
    private val r = Random(seed)
    var tune = Tune()
    var body = start; private set
    private var chip = start + 4
    private var scene = 1f; private var next = 0
    private var brake = 1f
    private var t = 0
    private var clock = 0.0 // ms, of the picture
    private var free = 0.0
    var watts = 0f; private set
    val status get() = when { body < 41f -> 0; body < 43.5f -> 1; body < 47f -> 2; else -> 3 }

    private fun gauss(): Float { var s = 0f; repeat(6) { s += r.nextFloat() }; return (s - 3f) / 0.7071f }

    fun second(link: Boolean = true): Beat {
        t++
        if (t >= next) { next = t + 20 + r.nextInt(50); scene = 1f + game.scenes * gauss() * 0.7f }
        // from 41 °C the maker lowers the ceiling, and does not give it back at once
        val want = if (body < 41f) 1f else (1f - (body - 41f) * 0.085f).coerceAtLeast(0.55f)
        brake += (want - brake) * if (want < brake) 0.25f else 0.03f
        val hz = if (tune.hz > 0) tune.hz else rates.max()
        val tick = 1000.0 / hz
        val cap = listOf(game.own, if (honest && tune.cap > 0) tune.cap else 999, hz).min()
        val need = 1000f / cap
        // the governor gives the clock that is needed for that rhythm, with some room, up to the ceiling
        val g = (game.gpu * scene / (need * 0.82f)).coerceIn(0.25f, brake); val c = (game.cpu * scene / (need * 0.82f)).coerceIn(0.3f, brake)
        val out = ArrayList<Float>(); val end = t * 1000.0
        var busyG = 0.0; var busyC = 0.0
        while (clock < end) {
            val hard = if (r.nextFloat() < game.spikes) 2f + r.nextFloat() * 3f else 1f
            val mg = game.gpu * scene * (1 + game.noise * gauss()).coerceAtLeast(0.4f) / g
            val mc = game.cpu * scene * (1 + game.noise * gauss()).coerceAtLeast(0.4f) * hard / c
            busyG += mg; busyC += mc
            free += max(mg, mc).toDouble()
            var shown = ceil(free / tick - 0.15) * tick
            shown = max(shown, clock + need - 0.02 * tick)
            shown = ceil(shown / tick - 0.05) * tick
            if (shown <= clock) shown = clock + tick
            out += (shown - clock + gauss() * 0.15).toFloat()
            clock = shown; free = max(free, clock - tick)
        }
        val span = 1000.0
        val ug = min(1.0, busyG / span).toFloat(); val uc = min(1.0, busyC / span).toFloat()
        watts = 0.9f + 0.35f * hz / 60f + 4.6f * ug * g.pow(2.4f) + 3.4f * uc * c.pow(2.2f)
        chip += ((body + watts * 4.2f) - chip) / 12f
        body += ((air + watts * worse) - body) / slow
        val shownTemp = Math.round((body + gauss() * 0.06f) * 10) / 10f
        val fps = out.size * 1000f / out.sum()
        if (!link) return Beat(temp = shownTemp, status = status, power = watts)
        return Beat(out.toFloatArray(), fps, shownTemp, status, gpu = ug * 100, gpuMhz = 900 * g, core = uc * 100, cpuMhz = 3190 * c, thread = uc * 97, free = 0.3f, power = watts)
    }
}

/** What a whole session gave. */
class Played(val beats: List<Beat>, val decisions: List<Decision>, val memory: GameMemory, val phone: PhoneMemory, val tunes: List<Tune>) {
    fun part(from: Int, to: Int = beats.size) = Frames.shot(beats.subList(from, to))!!
    val hottest get() = beats.maxOf { it.temp }
    fun above(t: Float) = beats.count { it.temp >= t }
}

object Match {
    /** Plays [minutes] with the engine, or without it. */
    fun play(g: FakeGame, minutes: Int, seed: Int, ai: AiSettings?, memory: GameMemory = GameMemory(g.name), phone: PhoneMemory = PhoneMemory(), base: Tune = Tune(), body: FakePhone = FakePhone(g, seed), link: Boolean = true, able: Set<Lever> = setOf(Lever.LIMIT, Lever.SCREEN), at: Long = seed * 10_000_000L, during: (Int, Pilot) -> Unit = { _, _ -> }): Played {
        val pilot = Pilot(ai ?: AiSettings(Autonomy.OFF), memory, phone, base, listOf(60, 90, 120), if (link) able else able - Lever.LIMIT, Source.SKIN) { at }
        body.tune = base
        val beats = ArrayList<Beat>(); val tunes = ArrayList<Tune>()
        repeat(minutes * 60) { s ->
            val b = body.second(link)
            beats += b
            during(s, pilot)
            pilot.beat(b)?.let { o -> body.tune = o.tune; pilot.done(true) }
            tunes += body.tune
        }
        val (m, p) = pilot.leave(at, 1, "RenderThread", null, 0)
        return Played(beats, m.decisions.drop(memory.decisions.size.coerceAtMost(m.decisions.size)), m, p, tunes)
    }
}
