package dev.absolutelr.adaptive

/** What a process took, now and then. [born] tells whether it is still the same one. */
class Mark(val at: Long, val born: Long, val kb: Long)

/** A process that only grows. [perHour] in kB. */
class Leak(val name: String, val from: Long, val to: Long, val hours: Float, val perHour: Long, val marks: Int)

/**
 * Looks for a process that asks for memory and does not give it back. An app that is being used also grows: that is why it has to be the same process, for
 * hours, almost without ever going down, and by an amount that matters. Even so it is a suspicion, and it is said as one.
 */
object Trend {
    const val MARKS = 6
    private const val HOURS = 3f
    private const val LEAST = 100_000L

    fun leak(name: String, all: List<Mark>): Leak? {
        val born = all.lastOrNull()?.born ?: return null
        val m = all.takeLastWhile { it.born == born }
        if (m.size < MARKS) return null
        val hours = (m.last().at - m.first().at) / 3_600_000f
        if (hours < HOURS) return null
        val slope = slope(m)
        val from = m.take(3).minOf { it.kb }; val to = m.takeLast(3).minOf { it.kb }
        return if (to - from >= LEAST && to >= from * 1.5 && slope * hours >= LEAST * 0.7 && order(m) >= 0.7f) Leak(name, from, to, hours, slope.toLong(), m.size) else null
    }

    /** kB per hour: the middle one of the slopes between each two marks, so that one odd reading moves nothing (Theil–Sen). */
    fun slope(m: List<Mark>): Float {
        val all = ArrayList<Float>(m.size * m.size / 2)
        for (i in m.indices) for (j in i + 1 until m.size) { val h = (m[j].at - m[i].at) / 3_600_000f; if (h > 0) all += (m[j].kb - m[i].kb) / h }
        return Judge.median(all) ?: 0f
    }

    /** 1: it never went down. 0: it comes and goes (Kendall). */
    fun order(m: List<Mark>): Float {
        var up = 0; var n = 0
        for (i in m.indices) for (j in i + 1 until m.size) { n++; up += (m[j].kb - m[i].kb).compareTo(0) }
        return if (n == 0) 0f else up.toFloat() / n
    }
}

/** The marks of the processes that take the most, by name. One line each: name, then "at,born,kb" for each mark. */
class Marks(private val all: LinkedHashMap<String, List<Mark>> = LinkedHashMap()) {
    val byName: Map<String, List<Mark>> get() = all

    fun add(c: Census, at: Long, most: Int = 40) {
        for (p in c.all.filter { it.uid >= 10_000 && it.adj > -1000 }.sortedByDescending { it.own }.take(most)) all[p.name] = (all[p.name].orEmpty() + Mark(at, p.born, p.own)).takeLast(KEEP)
        all.entries.removeAll { (_, m) -> at - m.last().at > 12 * 3_600_000L }
    }

    fun leaks(): List<Leak> = all.mapNotNull { (n, m) -> Trend.leak(n, m) }.sortedByDescending { it.to - it.from }
    fun write(): String = all.entries.joinToString("\n") { (n, m) -> n + m.joinToString("") { "\t${it.at},${it.born},${it.kb}" } }

    companion object {
        private const val KEEP = 48
        fun read(text: String?): Marks = Marks(LinkedHashMap(text?.split('\n')?.mapNotNull { l ->
            val p = l.split('\t'); val m = p.drop(1).mapNotNull { x -> x.split(',').takeIf { it.size == 3 }?.let { Mark(it[0].toLongOrNull() ?: return@let null, it[1].toLongOrNull() ?: return@let null, it[2].toLongOrNull() ?: return@let null) } }
            if (p[0].isEmpty() || m.isEmpty()) null else p[0] to m
        }?.toMap().orEmpty()))
    }
}
