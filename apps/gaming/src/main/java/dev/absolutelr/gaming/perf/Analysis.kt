package dev.absolutelr.gaming.perf

import kotlin.math.abs
import kotlin.math.roundToInt

enum class Cause(val title: String) {
    HEAT("Calor"), GPU("GPU al límite"), CPU("CPU al límite"), MEMORY("Poca memoria"), UNKNOWN("Sin causa clara"),
}

/** Seconds [start, end) in which the game fell well under its own pace. */
data class Drop(val start: Int, val end: Int, val worst: Float, val usual: Float, val cause: Cause, val evidence: String)

enum class Limit(val title: String) { GPU("La GPU"), CPU("La CPU"), CAP("Un límite de FPS"), HEAT("El calor"), MEMORY("La memoria"), MIXED("Nada en particular"), UNKNOWN("No se puede saber") }

data class Bottleneck(val limit: Limit, val detail: String, val share: Float?)

/** Something that can be done about it. [scale] and [cap] become a real change of the profile if the person accepts. */
data class Advice(val title: String, val detail: String, val scale: Float? = null, val cap: Int? = null)

data class Report(val drops: List<Drop>, val bottleneck: Bottleneck, val advice: List<Advice>)

/**
 * Reads a session and says only what the measurements support. Each verdict carries its evidence, and with no GPU or
 * temperature data the answer is "it cannot be known", not a guess.
 */
object Analysis {
    private const val FELL = 0.80f          // under 80 % of the usual pace
    private const val WINDOW = 30           // seconds at each side to know what is usual
    private const val BUSY = 92f

    fun drops(t: Track): List<Drop> {
        if (t.size < 10) return emptyList()
        val fps = t.column(Metric.FPS)
        fun usual(i: Int) = median((maxOf(0, i - WINDOW)..minOf(t.size - 1, i + WINDOW)).map { fps[it] }.filter { it >= 1f })
        val low = BooleanArray(t.size) { i -> val u = usual(i); u != null && u >= 10f && fps[i] >= 1f && fps[i] < u * FELL }
        val out = ArrayList<Drop>()
        var i = 0
        while (i < t.size) {
            if (!low[i]) { i++; continue }
            var end = i + 1
            // two good seconds in between are still the same drop
            while (end < t.size && (low[end] || (end + 1 < t.size && low[end + 1]) || (end + 2 < t.size && low[end + 2]))) end++
            if ((i until end).count { low[it] } >= 2) {
                val (cause, why) = blame(t, i, end)
                out += Drop(i, end, (i until end).map { fps[it] }.filter { it >= 1f }.min(), usual(i)!!, cause, why)
            }
            i = end
        }
        return out
    }

    private fun blame(t: Track, start: Int, end: Int): Pair<Cause, String> {
        val from = start - 2 // the notice of heat may come a moment before
        val status = t.max(Metric.THERMAL, from, end)
        if (status != null && status >= 2f) return Cause.HEAT to "Android declaró estado térmico ${thermal(status.toInt())}."
        val gpu = t.mean(Metric.GPU, start, end)
        for ((m, name) in listOf(Metric.GPU_MHZ to "GPU", Metric.CPU_MHZ to "CPU")) {
            val now = t.mean(m, start, end) ?: continue
            val before = median((maxOf(0, start - WINDOW) until start).map { t[m, it] }) ?: continue
            val temp = t.mean(if (m == Metric.GPU_MHZ) Metric.T_GPU else Metric.T_CPU, from, end) ?: t.mean(Metric.T_SKIN, from, end)
            // slower clock with the work still there: the system is braking, not resting
            if (before > 0 && now < before * 0.85f && (gpu ?: 0f) >= 80f && temp != null && temp >= if (m == Metric.GPU_MHZ) 65f else 70f)
                return Cause.HEAT to "La $name bajó de ${before.roundToInt()} a ${now.roundToInt()} MHz con ${temp.roundToInt()} °C y la GPU al ${gpu!!.roundToInt()} %."
        }
        if (gpu != null && gpu >= BUSY) return Cause.GPU to "La GPU estuvo al ${gpu.roundToInt()} %."
        val core = t.mean(Metric.CPU_PEAK, start, end)
        if (core != null && core >= BUSY && (gpu == null || gpu < 85f)) return Cause.CPU to "Un núcleo de la CPU estuvo al ${core.roundToInt()} %" + (gpu?.let { " con la GPU al ${it.roundToInt()} %." } ?: ".")
        val free = t.mean(Metric.RAM_FREE, start, end)
        val used = t.mean(Metric.RAM_USED, start, end)
        if (free != null && used != null && free < (free + used) * 0.08f) return Cause.MEMORY to "Quedaban ${free.roundToInt()} MB de RAM."
        if (gpu == null && core == null) return Cause.UNKNOWN to "Sin datos de CPU ni GPU en esta sesión."
        val seen = listOfNotNull(gpu?.let { "GPU ${it.roundToInt()} %" }, core?.let { "núcleo más cargado ${it.roundToInt()} %" })
        return Cause.UNKNOWN to "${seen.joinToString(", ").replaceFirstChar { it.uppercase() }}: puede ser una carga del propio juego o de la red."
    }

    fun thermal(level: Int) = listOf("normal", "leve", "moderado", "severo", "crítico", "de emergencia", "de apagado").getOrElse(level) { "desconocido" }

    fun bottleneck(t: Track): Bottleneck {
        val on = t.active()
        if (on.size < 30) return Bottleneck(Limit.UNKNOWN, "Hacen falta al menos 30 segundos de juego con FPS medidos.", null)
        val hot = on.count { t[Metric.THERMAL, it] >= 2f }.toFloat() / on.size
        if (hot >= 0.25f) return Bottleneck(Limit.HEAT, "Android redujo el rendimiento por temperatura durante el ${pct(hot)} del juego.", hot)
        val withGpu = on.filter { t[Metric.GPU, it].isFinite() }
        val gpu = if (withGpu.size < on.size / 2) null else withGpu.count { t[Metric.GPU, it] >= BUSY }.toFloat() / withGpu.size
        if (gpu != null && gpu >= 0.4f) return Bottleneck(Limit.GPU, "La GPU estuvo por encima del 92 % durante el ${pct(gpu)} del juego.", gpu)
        cap(t)?.let { (fps, share) -> return Bottleneck(Limit.CAP, "Se mantuvo en $fps FPS el ${pct(share)} del tiempo, sin exigir la GPU al máximo.", share) }
        val withCore = on.filter { t[Metric.CPU_PEAK, it].isFinite() }
        val cpu = if (withCore.size < on.size / 2) null else withCore.count { t[Metric.CPU_PEAK, it] >= BUSY && !(t[Metric.GPU, it] >= 85f) }.toFloat() / withCore.size
        if (cpu != null && cpu >= 0.3f) return Bottleneck(Limit.CPU, "Un núcleo de la CPU estuvo lleno durante el ${pct(cpu)} del juego" + (if (gpu != null) ", con la GPU esperando." else ". Sin datos de la GPU, puede no ser lo único."), cpu)
        if (gpu == null && cpu == null) return Bottleneck(Limit.UNKNOWN, "Esta sesión no tiene datos de CPU ni de GPU.", null)
        return Bottleneck(Limit.MIXED, "Ni la CPU ni la GPU estuvieron al máximo de forma sostenida.", null)
    }

    /** A usual limit (30, 40, 45, 60, 90, 120…) that the game touches almost all the time. */
    private fun cap(t: Track): Pair<Int, Float>? {
        val fps = t.active().map { t[Metric.FPS, it] }
        return listOf(24, 30, 40, 45, 48, 60, 72, 90, 120).map { c -> c to fps.count { abs(it - c) <= maxOf(1f, c * 0.02f) }.toFloat() / fps.size }.maxBy { it.second }.takeIf { it.second >= 0.6f }
    }

    fun advice(t: Track, frames: FrameHistogram, drops: List<Drop>, b: Bottleneck): List<Advice> {
        val out = ArrayList<Advice>()
        val avg = t.active().map { t[Metric.FPS, it] }.average().toFloat()
        val steady = frames.steadiness()
        val heat = drops.count { it.cause == Cause.HEAT }
        if (b.limit == Limit.GPU || drops.count { it.cause == Cause.GPU } >= 3)
            out += Advice("Bajar la resolución interna al 85 %", "La GPU es lo que frena. Dibujar un 28 % menos de píxeles le da aire; la imagen queda algo más blanda.", scale = 0.85f)
        if (b.limit == Limit.HEAT || heat >= 2) {
            val c = listOf(90, 60, 45, 40, 30).firstOrNull { it <= avg * 0.95f }
            if (c != null) out += Advice("Limitar a $c FPS", "Hubo recortes por temperatura. Un ritmo menor genera menos calor y se puede sostener más tiempo.", cap = c)
        } else if (steady != null && steady < 0.85f && b.limit != Limit.CAP) {
            val low = frames.low() ?: avg
            val c = listOf(90, 60, 45, 40, 30).firstOrNull { it <= maxOf(low * 1.35f, 30f) && it <= avg * 0.95f }
            if (c != null) out += Advice("Limitar a $c FPS", "El ritmo varió mucho: promedio de ${avg.roundToInt()} FPS, pero el 1 % más lento fue de ${low.roundToInt()}. Un límite que siempre se cumpla se ve más fluido que un máximo que sube y baja.", cap = c)
        }
        if (b.limit == Limit.CPU) out += Advice("Bajar distancia de dibujado o cantidad de objetos en el juego", "Frena la CPU: reducir la resolución no ayudaría. Esa opción la tiene el propio juego.")
        if (drops.any { it.cause == Cause.MEMORY }) out += Advice("Cerrar apps en caché antes de jugar", "Hubo caídas con muy poca memoria libre. El perfil puede cerrarlas al iniciar, con el enlace avanzado.")
        return out
    }

    fun report(t: Track, frames: FrameHistogram): Report {
        val d = drops(t)
        val b = bottleneck(t)
        return Report(d, b, if (t.active().size < 30) emptyList() else advice(t, frames, d, b))
    }

    private fun pct(v: Float) = "${(v * 100).roundToInt()} %"
}

/** Two sessions side by side. A difference inside the usual variation is called what it is: not conclusive. */
object Compare {
    enum class Verdict { BETTER, WORSE, EVEN, NO_DATA }
    data class Row(val label: String, val a: Float?, val b: Float?, val unit: String, val verdict: Verdict, val decimals: Int = 0)

    private const val NOISE = 0.03f

    fun rows(a: Summary, b: Summary): List<Row> {
        fun row(label: String, x: Float?, y: Float?, unit: String, moreIsBetter: Boolean, dec: Int = 0): Row {
            val v = when {
                x == null || y == null -> Verdict.NO_DATA
                abs(y - x) <= maxOf(abs(x), abs(y)) * NOISE -> Verdict.EVEN
                (y > x) == moreIsBetter -> Verdict.BETTER
                else -> Verdict.WORSE
            }
            return Row(label, x, y, unit, v, dec)
        }
        return listOf(
            row("FPS promedio", a.avgFps, b.avgFps, "", true),
            row("1 % más lento", a.lowFps, b.lowFps, "", true),
            row("Estabilidad", a.steadiness?.times(100), b.steadiness?.times(100), "%", true),
            row("Cuadro del 1 % peor", a.frameP99Ms, b.frameP99Ms, "ms", false, 1),
            row("Caídas", a.drops.toFloat().takeIf { a.avgFps != null }, b.drops.toFloat().takeIf { b.avgFps != null }, "", false),
            row(if (a.maxTempFrom == b.maxTempFrom) "Temperatura máxima" else "Temperatura (sensores distintos)", a.maxTemp, b.maxTemp.takeIf { a.maxTempFrom == b.maxTempFrom }, "°C", false, 1),
            row("Consumo medio", a.avgPowerW, b.avgPowerW, "W", false, 1),
        )
    }
}
