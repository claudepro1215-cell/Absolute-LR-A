package dev.absolutelr.gaming.ai

import kotlin.math.abs
import kotlin.math.roundToInt

enum class Verdict(val title: String) {
    HELPED("Sirvió"), COST("Sirvió, con un costo"), NOTHING("No cambió nada"), HURT("Empeoró"), UNCLEAR("No alcanza para saberlo"), IGNORED("El teléfono lo ignoró"), RUNNING("En prueba"),
}

data class Ruling(val verdict: Verdict, val trust: Float, val text: String)

/** Before and after. What was wanted is not enough: a change that cools the phone and spoils the frames was not a good change. */
object Judge {
    private const val SURE = 0.80f

    private fun f(v: Float) = v.roundToInt().toString()
    private fun d(v: Float) = String.format(java.util.Locale.getDefault(), "%.1f", v)

    /** The slowest 1 % got considerably worse, beyond what a limit lowers by definition. An average does not pay for that. */
    private fun spoiled(a: Shot, b: Shot, before: List<Shot>, after: List<Shot>, cap: Int): Boolean {
        fun own(v: Float) = if (cap > 0) minOf(v, cap * 0.95f) else v
        val slow = Odds.compare(before.map { own(it.low) }, after.map { it.low })
        return b.low < own(a.low) * 0.82f && slow.better < 0.5f && slow.sure >= 0.7f
    }

    private fun Shot.hitchier(than: Shot): Boolean = hitches > maxOf(than.hitches * 1.5f, than.hitches + 3f)

    /** Was it worth limiting the game to make it even? */
    fun smooth(a: Shot, b: Shot, before: List<Shot>, after: List<Shot>, cap: Int): Ruling {
        val stable = Odds.compare(before.map { it.stable }, after.map { it.stable })
        val even = Odds.compare(before.map { -it.jitter }, after.map { -it.jitter })
        val said = "FPS estables: ${f(a.stable)} → ${f(b.stable)}. 1 % más lento: ${f(a.low)} → ${f(b.low)}. Microtirones por minuto: ${f(a.hitches)} → ${f(b.hitches)}."
        val sure = maxOf(stable.sure, even.sure)
        return when {
            b.stable < a.stable * 0.88f && stable.better < 0.5f && stable.sure >= SURE -> Ruling(Verdict.HURT, stable.sure, "$said Rindió menos que antes.")
            b.hitchier(a) -> Ruling(Verdict.HURT, 0.7f, "$said Aparecieron más tirones.")
            spoiled(a, b, before, after, cap) -> Ruling(Verdict.HURT, 0.7f, "$said Más parejo en promedio, pero los peores cuadros empeoraron: no vale la pena.")
            b.stable >= a.stable * 1.05f && stable.better > 0.5f && stable.sure >= 0.65f -> Ruling(Verdict.HELPED, stable.sure, said)
            // it was fast most of the time and fell now and then: what counts is the rate that no longer falls
            b.stable >= a.stable * 1.1f && b.evenness >= a.evenness + 0.2f && b.low >= a.low * 0.8f -> Ruling(Verdict.HELPED, 0.65f, "$said Menos promedio, pero ya no sube y baja.")
            b.stable >= a.stable * 0.95f && (b.jitter <= a.jitter * 0.8f && even.sure >= SURE || b.hitches <= a.hitches * 0.6f - 1f) -> Ruling(Verdict.HELPED, maxOf(even.sure, 0.6f), "$said Los cuadros salen más parejos.")
            a.hitches >= 8f && b.hitches <= a.hitches * 0.4f && b.stable >= a.stable * 0.85f -> Ruling(Verdict.HELPED, 0.7f, "$said Un poco menos de ritmo y muchos menos tirones.")
            sure < 0.6f -> Ruling(Verdict.UNCLEAR, sure, "$said La diferencia entra en lo que el juego varía solo.")
            else -> Ruling(Verdict.NOTHING, sure, "$said No se nota una mejora que lo justifique.")
        }
    }

    /** Did it slow the heat down, and what did it cost in frames? */
    fun cool(a: Shot?, b: Shot?, before: List<Shot>, after: List<Shot>, was: Forecast?, now: Forecast?, cap: Int): Ruling {
        val power = if (a != null && b != null && a.power.isFinite() && b.power.isFinite() && a.power > 0) b.power / a.power else null
        val fall = if (was != null && now != null) was.settle - now.settle else null
        val slope = if (was != null && now != null) was.perMinute - now.perMinute else null
        val relief = (fall != null && fall >= 0.7f) || (power != null && power <= 0.92f) || (slope != null && slope >= 0.15f)
        val heat = listOfNotNull(
            if (was != null && now != null) "Iba a estabilizarse en ${d(was.settle)} °C y ahora en ${d(now.settle)} °C (estimado)." else null,
            power?.let { "Consumo: ${d(a!!.power)} → ${d(b!!.power)} W." },
        ).joinToString(" ")
        val trust = when { power != null && now != null -> (0.5f + now.trust / 2); now != null && was != null -> (was.trust + now.trust) / 2; else -> 0.3f }
        if (a == null || b == null) return if (relief) Ruling(Verdict.HELPED, trust * 0.8f, "$heat No se pudieron medir los cuadros.") else if (now == null) Ruling(Verdict.UNCLEAR, 0f, "Faltan datos de temperatura.") else Ruling(Verdict.NOTHING, trust, "$heat El calor siguió igual.")
        val frames = "FPS estables: ${f(a.stable)} → ${f(b.stable)}. 1 % más lento: ${f(a.low)} → ${f(b.low)}."
        return when {
            spoiled(a, b, before, after, cap) || b.hitchier(a) -> Ruling(Verdict.HURT, 0.75f, "$heat $frames " + if (relief) "Enfrió, pero a costa de tirones que antes no estaban: no vale la pena." else "No enfrió y trajo tirones.")
            relief && b.stable >= a.stable * 0.95f -> Ruling(Verdict.HELPED, trust, "$heat $frames Frenó el calor sin perder ritmo.")
            relief -> Ruling(Verdict.COST, trust, "$heat $frames Menos cuadros a cambio de poder sostenerlos.")
            now == null || was == null || trust < 0.35f -> Ruling(Verdict.UNCLEAR, trust, "$heat $frames Todavía no se ve el efecto en la temperatura.")
            else -> Ruling(Verdict.NOTHING, trust, "$heat $frames El calor siguió igual.")
        }
    }

    /** Loosening a limit is also a change that has to prove itself. */
    fun raise(a: Shot, b: Shot, before: List<Shot>, after: List<Shot>, now: Forecast?, target: Float): Ruling {
        val stable = Odds.compare(before.map { it.stable }, after.map { it.stable })
        val said = "FPS estables: ${f(a.stable)} → ${f(b.stable)}. 1 % más lento: ${f(a.low)} → ${f(b.low)}."
        return when {
            now != null && now.trust >= 0.35f && now.soon > target -> Ruling(Verdict.HURT, now.trust, "$said En 5 minutos llegaría a ${d(now.soon)} °C: todavía es pronto.")
            b.hitchier(a) || (b.stable < a.stable * 0.93f && stable.better < 0.5f && stable.sure >= SURE) -> Ruling(Verdict.HURT, maxOf(0.7f, stable.sure), "$said Más arriba no se sostiene.")
            b.stable >= a.stable * 1.05f -> Ruling(Verdict.HELPED, maxOf(0.6f, stable.sure), "$said Recuperó rendimiento sin calentarse de más.")
            abs(b.stable - a.stable) < a.stable * 0.05f && b.avg <= a.avg * 1.05f -> Ruling(Verdict.HELPED, 0.6f, "$said El límite ya no hacía falta: el juego va al mismo ritmo sin él.")
            else -> Ruling(Verdict.NOTHING, maxOf(0.5f, stable.sure), "$said Subió el promedio, pero no lo que se sostiene.")
        }
    }
}
