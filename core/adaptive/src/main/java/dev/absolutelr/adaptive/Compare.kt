package dev.absolutelr.adaptive

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

enum class Verdict(val title: String) { BETTER("Mejor"), WORSE("Peor"), SAME("Sin diferencia clara"), SHORT("Faltan datos") }

/** One thing, before and after. [want]: whether more of it is better. */
class Judged(val id: String, val title: String, val unit: String, val before: Float?, val after: Float?, val n: Pair<Int, Int>, val verdict: Verdict, val want: Boolean)

/**
 * Compares two stretches of the life of the phone. It says "better" only when chance is a bad explanation (Mann–Whitney, one in fifty) and the difference is
 * big enough to be noticed. Two days that were used differently are not the same day: that is why it also needs many samples of each one.
 */
object Judge {
    const val FEW = 12

    fun median(v: List<Float>): Float? = if (v.isEmpty()) null else v.sorted().let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }

    /** How likely it is that two groups like these come out of the same thing. */
    fun chance(a: List<Float>, b: List<Float>): Double {
        if (a.isEmpty() || b.isEmpty()) return 1.0
        val all = (a.map { it to 0 } + b.map { it to 1 }).sortedBy { it.first }
        val rank = DoubleArray(all.size); var ties = 0.0; var i = 0
        while (i < all.size) {
            var j = i; while (j + 1 < all.size && all[j + 1].first == all[i].first) j++
            for (k in i..j) rank[k] = (i + j) / 2.0 + 1
            val t = (j - i + 1).toDouble(); ties += t * t * t - t; i = j + 1
        }
        val n = a.size.toDouble(); val m = b.size.toDouble(); val all2 = n + m
        val u = all.indices.sumOf { if (all[it].second == 0) rank[it] else 0.0 } - n * (n + 1) / 2
        val spread = sqrt(n * m / 12 * (all2 + 1 - ties / (all2 * (all2 - 1)).coerceAtLeast(1.0)))
        if (spread <= 0) return 1.0
        return 2 * tail((abs(u - n * m / 2) - 0.5).coerceAtLeast(0.0) / spread)
    }

    /** Area of the normal curve from [z] on (Abramowitz and Stegun, 26.2.17). */
    private fun tail(z: Double): Double {
        val t = 1 / (1 + 0.2316419 * z)
        return (exp(-z * z / 2) / 2.506628274631) * t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
    }

    /** [least]: the smallest difference that is worth mentioning, in the same unit. */
    fun of(id: String, title: String, unit: String, before: List<Float>, after: List<Float>, want: Boolean, least: Float, few: Int = FEW): Judged {
        val a = median(before); val b = median(after)
        val v = when {
            before.size < few || after.size < few || a == null || b == null -> Verdict.SHORT
            abs(b - a) < least || chance(before, after) > 0.02 -> Verdict.SAME
            (b > a) == want -> Verdict.BETTER
            else -> Verdict.WORSE
        }
        return Judged(id, title, unit, a, b, before.size to after.size, v, want)
    }

    fun all(before: Sum, after: Sum): List<Judged> = listOf(
        of("room", "Memoria disponible", "%", before.room, after.room, true, 2f),
        of("on", "Batería con la pantalla encendida", "% por hora", before.on, after.on, false, 0.8f, 6),
        of("off", "Batería con la pantalla apagada", "% por hora", before.off, after.off, false, 0.15f, 6),
        of("celsius", "Temperatura de la batería", "°C", before.celsius, after.celsius, false, 0.8f),
        // it is a count for a whole day: it is shown, and only a big difference over several days is called one
        before.lost.let { a -> after.lost.let { b -> Judged("lost", "Apps que se perdieron por falta de memoria", "por día", a, b, before.hours.toInt() to after.hours.toInt(),
            if (a == null || b == null || before.hours < 48 || after.hours < 48) Verdict.SHORT else if (abs(a - b) < maxOf(3f, a * 0.3f)) Verdict.SAME else if (b < a) Verdict.BETTER else Verdict.WORSE, false) } },
    )
}

/**
 * What is not usual in this phone. There is no table of what is normal: each phone is measured against its own last days, so what counts as strange is
 * different in each one and changes with the life of whoever carries it.
 */
object Odd {
    private const val DAY = 86_400_000L
    /** How far from the usual something has to be, on top of not being chance. */
    private val FAR = mapOf("room" to 8f, "on" to 3f, "off" to 0.6f, "celsius" to 3f, "idle" to 8f)

    /** The last day against the ones before it, up to two weeks. Null: there are not enough days to know what is usual. */
    fun look(all: List<Sample>, capacity: Long?, now: Long): List<Judged>? {
        val last = all.filter { it.at > now - DAY }; val before = all.filter { it.at in now - 15 * DAY..now - DAY }
        if (before.isEmpty() || before.last().at - before.first().at < 2 * DAY || last.size < Judge.FEW) return null
        val idle = Judge.of("idle", "Procesador con la pantalla apagada", "%", idle(before), idle(last), false, 0f, 8)
        return (Judge.all(Sum(before, capacity), Sum(last, capacity)) + idle).filter { j -> j.verdict == Verdict.WORSE && FAR[j.id]?.let { abs(j.after!! - j.before!!) >= it } == true }
    }
    private fun idle(l: List<Sample>) = l.filter { (it.screen ?: 100) <= 5 && !it.charging }.mapNotNull { it.cpu?.toFloat() }
}
