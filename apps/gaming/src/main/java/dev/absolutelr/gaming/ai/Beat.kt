package dev.absolutelr.gaming.ai

import kotlin.math.abs

/** Where the temperature that is being followed comes from. They are different places of the phone, and never mixed. */
enum class Source(val title: String, val about: String) {
    SKIN("Carcasa", "Sensor de carcasa que publica el fabricante. En general lo calcula con varios termistores internos: es lo más parecido a lo que siente la mano, no una medición de la superficie."),
    BATTERY("Batería", "Sensor de la batería. Sigue al calor del teléfono con varios minutos de atraso, y sube también al cargar."),
}

/** One second of the game, as the engine sees it. NaN = it could not be measured, and the engine does not guess it. */
class Beat(
    /** Frame times (ms) of this second. */ val frames: FloatArray = FloatArray(0),
    val fps: Float = Float.NaN,
    /** Of [Source]. */ val temp: Float = Float.NaN,
    /** Android's thermal status, 0 (none) to 6 (shutdown). */ val status: Int = 0,
    /** Android's thermal headroom now and in a minute: 1 = severe throttling. */ val margin: Float = Float.NaN, val marginSoon: Float = Float.NaN,
    val gpu: Float = Float.NaN, val gpuMhz: Float = Float.NaN,
    /** Busiest core, and busiest thread of the game: % of one core. */ val core: Float = Float.NaN, val cpuMhz: Float = Float.NaN, val thread: Float = Float.NaN,
    /** ms that the GPU still needed after the game had handed over each frame (estimate). */ val tail: Float = Float.NaN,
    /** Share of the memory that is free, 0–1. */ val free: Float = Float.NaN,
    val power: Float = Float.NaN,
    val charging: Boolean = false,
) {
    /** The game was drawing: menus that do not move and loading screens say nothing about performance. */
    val active: Boolean get() = frames.isNotEmpty() && !(fps < 5f)

    /** Frames of this second that took twice what is usual in it, by a margin that can be seen. Worked out once. */
    val hitches: Int by lazy(LazyThreadSafetyMode.NONE) {
        if (frames.size < 5) return@lazy 0
        val m = frames.sortedArray()[frames.size / 2]
        frames.count { it >= m * 1.9f && it - m >= 12f }
    }
}

/** The numbers of a stretch of the game. All of them come from the time of each frame, not from the average of the FPS. */
data class Shot(
    val seconds: Int,
    val avg: Float,
    /** The rate that the game kept during 95 % of the time: the one that can be counted on. */ val stable: Float,
    /** FPS of the slowest 1 % of the frames. */ val low: Float,
    /** Frames that took twice the usual, per minute. */ val hitches: Float,
    /** Mean difference between one frame and the next, over the usual frame. 0 = a metronome. */ val jitter: Float,
    val temp: Float = Float.NaN,
    /** Where the temperature was heading if nothing changed. */ val settle: Float = Float.NaN,
    val power: Float = Float.NaN,
) {
    val evenness: Float get() = if (avg > 0) (stable / avg).coerceAtMost(1f) else 0f
}

object Frames {
    /** Over a second it is a pause. */ private const val PAUSE = 1000f

    fun shot(beats: List<Beat>, settle: Float = Float.NaN): Shot? {
        val on = beats.filter { it.active }
        val f = join(on)
        if (on.size < 5 || f.size < 60) return null
        val s = f.sortedArray()
        val total = s.sumOf { it.toDouble() }
        val temps = beats.map { it.temp }.filter { it.isFinite() }
        val watts = on.map { it.power }.filter { it.isFinite() }
        return Shot(
            on.size, (f.size * 1000.0 / total).toFloat(), 1000f / within(s, total, 0.95), low(s), on.sumOf { it.hitches } * 60f / (total / 1000.0).toFloat(), jitter(f),
            if (temps.isEmpty()) Float.NaN else temps.takeLast(5).average().toFloat(), settle, if (watts.isEmpty()) Float.NaN else watts.average().toFloat(),
        )
    }

    fun join(beats: List<Beat>): FloatArray {
        val out = FloatArray(beats.sumOf { it.frames.size })
        var n = 0
        for (b in beats) for (x in b.frames) if (x > 0f && x < PAUSE) out[n++] = x
        return out.copyOf(n)
    }

    /** Frame time that holds [share] of the time, going from the fastest frame to the slowest. */
    private fun within(sorted: FloatArray, total: Double, share: Double): Float {
        var t = 0.0
        for (x in sorted) { t += x; if (t >= total * share) return x }
        return sorted.last()
    }

    private fun low(sorted: FloatArray): Float { val n = (sorted.size / 100).coerceAtLeast(1); var t = 0.0; for (i in sorted.size - n until sorted.size) t += sorted[i]; return (1000.0 * n / t).toFloat() }

    private fun jitter(f: FloatArray): Float {
        var d = 0.0; var t = f[0].toDouble()
        for (i in 1 until f.size) { d += abs(f[i] - f[i - 1]); t += f[i] }
        return (d / t).toFloat()
    }

    /** Share of the time in which the game would have kept a limit of [fps]. */
    fun holds(f: FloatArray, fps: Int): Float {
        val most = 1000f / fps * 1.12f
        var all = 0.0; var good = 0.0
        for (x in f) { all += x; if (x <= most) good += x }
        return if (all > 0) (good / all).toFloat() else 0f
    }

    /** The highest of [ladder] that the game would have kept [share] of the time. */
    fun sustainable(f: FloatArray, ladder: List<Int>, share: Float = 0.95f): Int? = ladder.sortedDescending().firstOrNull { holds(f, it) >= share }
}

/** Comparing two groups of short measurements without assuming anything about their shape (Mann–Whitney). */
object Odds {
    /** [better]: chance that a measurement of [b] is higher than one of [a]. [sure]: how far that is from luck, 0–1. */
    class Result(val better: Float, val sure: Float)

    fun compare(a: List<Float>, b: List<Float>): Result {
        if (a.size < 3 || b.size < 3) return Result(0.5f, 0f)
        var u = 0.0
        for (x in b) for (y in a) u += if (x > y) 1.0 else if (x == y) 0.5 else 0.0
        val n = a.size.toDouble(); val m = b.size.toDouble()
        // blocks that follow one another resemble each other: they are worth about half of what independent ones would be
        val sd = kotlin.math.sqrt(n * m * (n + m + 1) / 12.0) * 1.4
        val z = abs(u - n * m / 2) / sd
        return Result((u / (n * m)).toFloat(), (2 * phi(z) - 1).toFloat().coerceIn(0f, 1f))
    }

    private fun phi(z: Double): Double { // Abramowitz and Stegun 26.2.17
        val t = 1 / (1 + 0.2316419 * z)
        val d = 0.3989422804 * kotlin.math.exp(-z * z / 2)
        return 1 - d * t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
    }
}
