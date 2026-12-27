package dev.absolutelr.adaptive

/**
 * Who is running, when the bridge is not there but LR was given permission to ask Android (DUMP): `dumpsys activity lru` tells who and with what
 * importance, and `dumpsys procstats` what each one has taken on average in the last hours. It is less than what /proc tells, and it is said so.
 */
object Alive {
    private val ROW = Regex("""^\s*#\s*\d+: ([a-z]+)\s*(?:\+\s*\d+)?\s+\S+\s+\S+\s+(\d+):(\S+)/(\S+)""")
    private val WEIGHTS = mapOf("ntv" to -1000, "sys" to -900, "pers" to -800, "psvc" to -700, "fg" to 0, "vis" to 100, "prcp" to 200, "prcm" to 225, "prcl" to 250, "bkup" to 300, "hvy" to 400, "svc" to 500, "home" to 600, "prev" to 700, "svcb" to 800, "cch" to 900)

    /** [usual]: from [usual]. A process of which nothing is known has 0. */
    fun parse(lru: String, usual: Map<String, Long>, at: Long): Census? {
        val all = lru.lineSequence().mapNotNull { l ->
            val m = ROW.find(l) ?: return@mapNotNull null
            val (weight, pid, name, uid) = m.destructured
            Proc(pid.toIntOrNull() ?: return@mapNotNull null, BatteryUse.uid(uid.substringBefore("i")) ?: return@mapNotNull null, WEIGHTS[weight] ?: return@mapNotNull null, usual[name] ?: 0, 0, 0, 0, name)
        }.toList()
        return if (all.isEmpty()) null else Census(at, 0, all)
    }

    private val HEAD = Regex("""^\s*\* (\S+) / (\S+) / v\d+:""")
    private val TOTAL = Regex("""TOTAL: [\d.]+% \(([^/)]*)/([^/)]*)/([^/)]*?)(?: over \d+)?\)""")

    /** By process, kB of its own on average. */
    fun usual(procstats: String): Map<String, Long> {
        val out = HashMap<String, Long>(); var name: String? = null
        for (l in procstats.lineSequence()) {
            HEAD.find(l)?.let { name = it.groupValues[1] }
            val m = TOTAL.find(l) ?: continue
            val kb = m.groupValues[2].split('-').getOrNull(1)?.let(::size) ?: 0
            name?.let { if (kb > 0) out[it] = kb }; name = null
        }
        return out
    }

    /** "7.8MB" in kB. */
    internal fun size(s: String): Long? {
        val m = Regex("""([\d.]+)\s*([KMG]?)B?""").matchEntire(s.trim()) ?: return null
        val v = m.groupValues[1].toDoubleOrNull() ?: return null
        return when (m.groupValues[2]) { "K" -> v; "M" -> v * 1024; "G" -> v * 1_048_576; else -> v / 1024 }.toLong()
    }
}
