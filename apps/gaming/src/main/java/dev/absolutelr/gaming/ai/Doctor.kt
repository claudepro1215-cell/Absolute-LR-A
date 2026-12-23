package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.perf.Limit
import kotlin.math.abs
import kotlin.math.roundToInt

/** What is holding the game back, how sure that is, and what would have to be measured to be surer. */
data class Diagnosis(val limit: Limit, val trust: Float, val evidence: String, val missing: List<String> = emptyList()) {
    companion object { val NONE = Diagnosis(Limit.UNKNOWN, 0f, "Juntando los primeros datos del juego.") }
}

/** How fast this phone's processors run when nothing holds them back: without it, a low clock says nothing. */
class Usual { var gpuMhz = 0f; var cpuMhz = 0f
    fun see(b: Beat) { if (b.status == 0) { if (b.gpu > 60f && b.gpuMhz > gpuMhz) gpuMhz = b.gpuMhz; if (b.cpuMhz > cpuMhz) cpuMhz = b.cpuMhz } }
}

/** Looks for the bottleneck before anything is changed. Several clues are weighed; none of them decides alone. */
object Doctor {
    fun look(beats: List<Beat>, usual: Usual, cap: Int): Diagnosis {
        val on = beats.filter { it.active }
        if (on.size < 20) return if (beats.none { it.fps.isFinite() } && beats.size >= 20) Diagnosis(Limit.UNKNOWN, 0f, "Sin el enlace avanzado, Android no deja ver los cuadros ni la carga del juego.", listOf("cuadros", "GPU", "CPU")) else Diagnosis.NONE
        fun mean(get: (Beat) -> Float): Float? = on.map(get).filter { it.isFinite() }.takeIf { it.size >= on.size / 2 }?.average()?.toFloat()
        val shot = Frames.shot(on) ?: return Diagnosis.NONE
        val gpu = mean { it.gpu }; val thread = mean { it.thread }; val core = mean { it.core }; val gm = mean { it.gpuMhz }; val cm = mean { it.cpuMhz }; val free = mean { it.free }; val temp = mean { it.temp }
        val tail = mean { it.tail }; val frame = 1000f / shot.avg
        val missing = buildList { if (gpu == null) add("uso de GPU"); if (thread == null) add("hilos del juego"); if (temp == null) add("temperatura") }
        val steady = (on.size / 60f).coerceIn(0.4f, 1f) // twenty seconds are worth less than a minute
        fun found(l: Limit, trust: Float, why: String) = Diagnosis(l, trust * steady, why, missing)
        fun pc(v: Float) = "${v.roundToInt()} %"

        val hot = on.count { it.status >= 2 }.toFloat() / on.size
        if (hot >= 0.25f) return found(Limit.HEAT, 0.95f, "Android declaró estado térmico moderado o peor durante el ${pc(hot * 100)} del último minuto.")
        val busyGpu = gpu ?: if (tail != null) (tail / frame * 100f).coerceIn(0f, 100f) else null
        // it keeps a round number: whatever the load says, that is what stops it (with a limit the clocks go down, and the load goes up)
        val stop = (listOf(cap) + listOf(24, 30, 40, 45, 48, 60, 72, 90, 120)).filter { it > 0 }.firstOrNull { abs(shot.avg - it) <= it * 0.03f && shot.stable >= it * 0.9f }
        if (stop != null) {
            val full = gpu != null && gpu >= 93f && !(gm != null && gm < usual.gpuMhz * 0.9f)
            return found(Limit.CAP, if (busyGpu != null || thread != null) 0.9f else 0.7f, (if (stop == cap) "Se mantiene en el límite de $cap FPS" else "Se mantiene en $stop FPS: el límite lo pone el juego o la pantalla") + (if (full) ", aunque la GPU ya está al ${pc(gpu!!)}." else if (stop == cap) ", con lugar de sobra." else "."))
        }
        if (gm != null && gpu != null && usual.gpuMhz > 0 && gm < usual.gpuMhz * 0.85f && gpu >= 80f && (temp ?: 0f) >= 38f)
            return found(Limit.HEAT, 0.8f, "La GPU bajó de ${usual.gpuMhz.roundToInt()} a ${gm.roundToInt()} MHz con el ${pc(gpu)} de carga: el sistema la está frenando.")
        if (cm != null && usual.cpuMhz > 0 && cm < usual.cpuMhz * 0.8f && (thread ?: core ?: 0f) >= 85f && (temp ?: 0f) >= 38f)
            return found(Limit.HEAT, 0.65f, "La CPU bajó de ${usual.cpuMhz.roundToInt()} a ${cm.roundToInt()} MHz con un núcleo lleno: el sistema la está frenando.")

        if (gpu != null && gpu >= 90f && gpu >= (thread ?: 0f) - 5f) return found(Limit.GPU, 0.92f, "La GPU está al ${pc(gpu)}" + (thread?.let { ", y el hilo más ocupado del juego al ${pc(it)}." } ?: "."))
        if (thread != null && thread >= 86f) return found(Limit.CPU, if (gpu != null) 0.92f else if (tail != null && tail < frame * 0.6f) 0.85f else 0.7f, "Un solo hilo del juego ocupa el ${pc(thread)} de un núcleo" + (gpu?.let { ", con la GPU al ${pc(it)}: espera a la CPU." } ?: ". No se pudo leer el uso de la GPU."))
        if (gpu == null && tail != null && tail >= frame * 0.8f) return found(Limit.GPU, 0.6f, "Cada cuadro espera unos ${tail.roundToInt()} ms a que la GPU termine, casi todo lo que dura (${frame.roundToInt()} ms). Es una estimación: no se pudo leer su uso.")
        if (thread == null && core != null && core >= 92f && (gpu == null || gpu < 85f)) return found(Limit.CPU, 0.5f, "Un núcleo de la CPU está al ${pc(core)}. Sin ver los hilos, puede no ser del juego.")
        if (free != null && free < 0.08f && shot.hitches > 4f) return found(Limit.MEMORY, 0.5f, "Queda el ${pc(free * 100)} de la memoria libre y hay ${shot.hitches.roundToInt()} microtirones por minuto.")
        if (gpu == null && thread == null && core == null && tail == null) return Diagnosis(Limit.UNKNOWN, 0f, "Sin datos de CPU ni de GPU no se puede saber.", missing)
        val seen = listOfNotNull(busyGpu?.let { "GPU ${pc(it)}" }, thread?.let { "hilo principal ${pc(it)}" })
        return found(Limit.MIXED, 0.45f, "Nada está lleno de forma sostenida" + (if (seen.isEmpty()) "." else " (${seen.joinToString(", ")})."))
    }
}
