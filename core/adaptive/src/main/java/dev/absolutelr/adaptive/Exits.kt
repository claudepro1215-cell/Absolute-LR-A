package dev.absolutelr.adaptive

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Who ended a process. */
enum class Ender(val title: String) {
    /** There was no room left, and it has to start from nothing the next time. */ MEMORY("Falta de memoria"),
    /** Android keeps a number of apps waiting; the oldest one goes. */ QUOTA("Demasiadas en espera"),
    /** The cleaners of Xiaomi that the person starts, by hand or by swiping the card away. */ CLEANER("Limpiador de HyperOS"),
    /** Xiaomi, by itself, because of what the app was spending or heating. */ XIAOMI("HyperOS, por consumo o calor"),
    PERSON("Vos o Ajustes"), LR("LR Optimizer"), FAULT("Error de la app"), STUCK("No respondía"), ITSELF("Terminó sola"), UPDATE("Actualización o cambio"), OTHER("Otro motivo"),
}

/** One end, as Android wrote it down. [said]: its own words, which on HyperOS are the ones that tell. */
class Exit(val pkg: String, val process: String, val at: Long, val reason: Int, val sub: Int, val importance: Int, val said: String) {
    val by: Ender = who(reason, sub, said)
    /** It was not in sight: the person only finds out when the app starts again from nothing. */
    val behind: Boolean get() = importance >= 200

    companion object {
        /** What the cleaners of Xiaomi write (dev.mi.com, «MIUI进程管理适配说明»): the first ones are started by the person; the last ones, by the system. */
        private val CLEANERS = listOf("OneKeyClean", "ForceClean", "GarbageClean", "LockScreenClean", "GameClean", "OptimizationClean", "SwipeUpClean", "AutoLockOffClean", "AutoSleepClean", "PressureClean")
        private val XIAOMI = listOf("AutoPowerKill", "AutoThermalKill", "AutoIdleKill", "AutoSystemAbnormalClean")

        fun who(reason: Int, sub: Int, said: String): Ender = when {
            CLEANERS.any { it in said } -> Ender.CLEANER
            XIAOMI.any { it in said } -> Ender.XIAOMI
            reason == 3 || sub == 6 || sub == 30 -> Ender.MEMORY
            sub in 2..5 || sub == 16 || sub == 18 -> Ender.QUOTA
            sub == 24 -> Ender.LR
            reason == 10 || reason == 11 -> Ender.PERSON
            reason == 4 || reason == 5 || reason == 7 -> Ender.FAULT
            reason == 6 -> Ender.STUCK
            reason == 1 -> Ender.ITSELF
            reason == 15 || reason == 16 || reason == 8 -> Ender.UPDATE
            else -> Ender.OTHER
        }

        private val WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        private val HEAD = Regex("""timestamp=(\S+ \S+) pid=""")
        private val MIDDLE = Regex("""process=(.+?) reason=(\d+) \(.*?\) subreason=(\d+)""")
        private val TAIL = Regex("""importance=(\d+) .*?description=(.*?) state=\S.*""")

        /** From `dumpsys activity exit-info`, the newest first. */
        fun parse(text: String, zone: ZoneId): List<Exit> {
            val out = mutableListOf<Exit>()
            var pkg = ""; var at = 0L; var process = ""; var reason = -1; var sub = 0
            for (l in text.lineSequence()) {
                val t = l.trim()
                when {
                    t.startsWith("package: ") -> pkg = t.removePrefix("package: ")
                    t.startsWith("timestamp=") -> at = HEAD.find(t)?.let { try { LocalDateTime.parse(it.groupValues[1], WHEN).atZone(zone).toInstant().toEpochMilli() } catch (_: Exception) { 0L } } ?: 0L
                    t.startsWith("process=") -> MIDDLE.find(t)?.let { process = it.groupValues[1]; reason = it.groupValues[2].toInt(); sub = it.groupValues[3].toInt() }
                    t.startsWith("importance=") -> {
                        val m = TAIL.find(t)
                        if (m != null && at > 0 && reason >= 0) out += Exit(pkg, process, at, reason, sub, m.groupValues[1].toInt(), m.groupValues[2].takeIf { it != "null" }.orEmpty())
                        at = 0; reason = -1
                    }
                }
            }
            return out.sortedByDescending { it.at }
        }
    }
}

/**
 * How many apps the phone had to let go of while they waited: each one will open from nothing. It is the honest measure of whether memory is short, much
 * more than how much is free.
 */
class Reloads(exits: List<Exit>, since: Long) {
    private val lost = exits.filter { it.at >= since && it.behind }
    /** One app is one, however many processes it had, if they went at the same time. */
    private fun count(vararg by: Ender) = lost.filter { it.by in by }.distinctBy { it.pkg to it.at / 5_000 }
    val memory: List<Exit> = count(Ender.MEMORY)
    val quota: List<Exit> = count(Ender.QUOTA)
    val cleaner: List<Exit> = count(Ender.CLEANER)
    val xiaomi: List<Exit> = count(Ender.XIAOMI)
    /** The ones that were lost the most because there was no room. */
    val most: List<Pair<String, Int>> = memory.groupingBy { it.pkg }.eachCount().toList().sortedByDescending { it.second }
}
