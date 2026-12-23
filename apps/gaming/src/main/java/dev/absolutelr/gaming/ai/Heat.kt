package dev.absolutelr.gaming.ai

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Where the temperature is going if the game goes on like this. Everything here is an estimate, and says how good it is. */
data class Forecast(
    val now: Float,
    val perMinute: Float,
    /** In five minutes, and how far from that it could be. */ val soon: Float, val band: Float,
    /** Where it would stop rising. */ val settle: Float, val settleBand: Float,
    /** 0–1. */ val trust: Float,
    /** °C per minute in the last minute, measured, with no model: a load that has just begun does not look like any curve yet. */ val lately: Float,
    /** From now, one value every [STEP] seconds. */ val path: FloatArray, val spread: FloatArray,
) {
    /** Seconds until [target], or null if it would not get there in half an hour. 0 = it is already there. */
    fun reaches(target: Float): Int? = if (now >= target) 0 else path.indexOfFirst { it >= target }.takeIf { it >= 0 }?.let { it * STEP }
    fun at(seconds: Int): Float = path[(seconds / STEP).coerceIn(0, path.size - 1)]

    companion object { const val STEP = 15; const val STEPS = 121 }
}

/**
 * A phone that is heated goes towards a balance: fast at first, slower as it gets close. T(t) = balance − distance · e^(−t/τ).
 * How fast (τ) depends on the phone and is not known, so many values are tried at once and each one counts for as much as it
 * explains what was measured. Where they disagree, the forecast is wide; it narrows as the minutes go by.
 */
class Heat(/** Seconds. What earlier sessions taught about this phone, or null. */ private val tau: Float? = null) {
    private val time = ArrayList<Float>()
    private val temp = ArrayList<Float>()
    private var bucket = 0.0
    private var filled = 0
    private var from = 0

    fun push(second: Int, value: Float) {
        if (!value.isFinite()) return
        bucket += value; filled++
        if (filled == BUCKET) { time += second.toFloat(); temp += (bucket / BUCKET).toFloat(); bucket = 0.0; filled = 0 }
        if (time.size > 600) { val cut = 200; time.subList(0, cut).clear(); temp.subList(0, cut).clear(); from = (from - cut).coerceAtLeast(0) }
    }

    /** The load changed: what came before does not say where it goes now. */
    fun turn() { from = time.size; bucket = 0.0; filled = 0 }

    /** Another sensor: nothing of what was seen is worth anything. */
    fun restart() { time.clear(); temp.clear(); from = 0; bucket = 0.0; filled = 0 }

    val seconds: Int get() = (time.size - from) * BUCKET

    /** The τ that best explains the last fit, to teach it to the phone's memory. null while the curve does not bend enough. */
    var learned: Float? = null; private set
    private var learnedFrom = 0f

    fun forecast(): Forecast? {
        val a = maxOf(from, time.size - WINDOW / BUCKET)
        val n = time.size - a
        if (n < MIN / BUCKET) return null
        val end = time.last()
        val t0 = time[a]
        // the last minutes weigh more: a game is not one constant load
        val w = DoubleArray(n) { exp(-((end - time[a + it]) / 300.0)) }
        class Fit(val tau: Double, val a: Double, val b: Double, val sse: Double)
        val fits = TAUS.mapNotNull { tau ->
            var sw = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
            for (i in 0 until n) { val x = exp(-(time[a + i] - t0) / tau); val y = temp[a + i]; sw += w[i]; sx += w[i] * x; sy += w[i] * y; sxx += w[i] * x * x; sxy += w[i] * x * y }
            val mx = sx / sw; val my = sy / sw
            // a small pull towards "no change": with little data, a noise must not become a fire
            val vx = sxx / sw - mx * mx + 2e-5
            val b = (sxy / sw - mx * my) / vx
            val c = my - b * mx
            if (abs(c - temp.last()) > 25) return@mapNotNull null
            var sse = 0.0
            for (i in 0 until n) { val r = temp[a + i] - (c + b * exp(-(time[a + i] - t0) / tau)); sse += w[i] * r * r }
            Fit(tau, c, b, sse / sw)
        }
        if (fits.isEmpty()) return null
        val noise = maxOf(0.12 * 0.12, fits.minOf { it.sse })
        val centre = ln((tau ?: 300f).toDouble()); val wide = if (tau != null) 0.45 else 0.9
        val eff = w.sum() / 4 // measurements in a row repeat the same error
        val score = fits.map { f -> val p = (ln(f.tau) - centre) / wide; -f.sse / (2 * noise) * eff - p * p / 2 }
        val best = score.max()
        val weight = score.map { exp(it - best) }
        val all = weight.sum()
        fun mix(v: (Fit) -> Double): Pair<Double, Double> {
            var m = 0.0; for (i in fits.indices) m += weight[i] * v(fits[i]); m /= all
            var s = 0.0; for (i in fits.indices) { val d = v(fits[i]) - m; s += weight[i] * d * d }
            return m to sqrt(s / all)
        }
        // the noise of the slope, which every τ shares
        val len = (end - t0).toDouble().coerceAtLeast(1.0)
        val slopeNoise = sqrt(noise) * 3.46 / (len * sqrt(eff.coerceAtLeast(1.0)))
        val now = (temp.takeLast(3).average()).toFloat()
        val settle0 = mix { f -> f.a }.first; val tau0 = mix { f -> f.tau }.first
        val path = FloatArray(Forecast.STEPS); val spread = FloatArray(Forecast.STEPS)
        for (k in path.indices) {
            val h = k * Forecast.STEP
            val (m, s) = mix { f -> f.b * (exp(-(end + h - t0) / f.tau) - exp(-(end - t0) / f.tau)) }
            path[k] = now + m.toFloat()
            // an error in the slope grows with time, but no more than the time the phone takes to react
            val e = slopeNoise * minOf(h.toDouble(), 400.0)
            // and the game will not go on being exactly as heavy as until now: about a fifth more or less
            val g = 0.2 * (abs(settle0 - now) + 2) * (1 - exp(-h / tau0))
            spread[k] = (1.3 * sqrt(s * s + e * e + g * g + noise)).toFloat()
        }
        val (settle, ss) = mix { f -> f.a }
        val top = fits.indices.maxBy { weight[it] }
        val bend = 1 - exp(-len / fits[top].tau)
        // the stretch with the longest climb is the one that teaches; once it is flat there is nothing to learn from
        val climb = (a until time.size).let { r -> r.maxOf { temp[it] } - r.minOf { temp[it] } }
        if (len in 300.0..800.0 && bend in 0.55..0.98 && climb >= 3f && climb > learnedFrom && sqrt(fits[top].sse) < 0.35) { learned = fits[top].tau.toFloat(); learnedFrom = climb }
        val k5 = 300 / Forecast.STEP
        val trust = ((len / 180.0).coerceAtMost(1.0) * (1.0 - (spread[k5] - 0.6) / 4.0).coerceIn(0.15, 1.0)).toFloat()
        val slope = mix { f -> -f.b / f.tau * exp(-(end - t0) / f.tau) * 60 }.first.toFloat()
        return Forecast(now, slope, path[k5], spread[k5], settle.toFloat(), (1.3 * sqrt(ss * ss + noise)).toFloat(), trust.coerceIn(0f, 1f), lately(a), path, spread)
    }

    private fun lately(from: Int): Float {
        val a = maxOf(from, time.size - 60 / BUCKET); val n = time.size - a
        if (n < 6) return 0f
        val mx = (a until time.size).sumOf { time[it].toDouble() } / n; val my = (a until time.size).sumOf { temp[it].toDouble() } / n
        var up = 0.0; var down = 0.0
        for (i in a until time.size) { up += (time[i] - mx) * (temp[i] - my); down += (time[i] - mx) * (time[i] - mx) }
        return if (down > 0) (up / down * 60).toFloat() else 0f
    }

    companion object {
        const val BUCKET = 5
        /** Seconds needed before saying anything, and seconds that are looked at. */ const val MIN = 45; const val WINDOW = 900
        private val TAUS = DoubleArray(15) { 45.0 * Math.pow(1.3, it.toDouble()) }.toList() // 45 s to 30 min
    }
}
