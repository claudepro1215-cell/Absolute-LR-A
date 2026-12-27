package dev.absolutelr.adaptive

/** Something that LR did or noticed and that is not a setting: what the engine decided, what it closed, what the diagnosis found. */
class Note(val at: Long, val kind: Kind, val text: String) {
    enum class Kind(val title: String) { ENGINE("Motor"), MEMORY("Memoria"), CHECK("Diagnóstico"), APPS("Apps"), FILES("Archivos"), FAULT("Error") }

    fun write(): String = "$at\t$kind\t" + text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", " ")
    companion object {
        fun read(l: String): Note? { val p = l.split('\t', limit = 3); return Note(p[0].toLongOrNull() ?: return null, Kind.entries.firstOrNull { it.name == p.getOrNull(1) } ?: return null, p.getOrNull(2)?.let { PLAIN.replace(it) { m -> if (m.value == "\\n") "\n" else "\\" } } ?: return null) }
        private val PLAIN = Regex("""\\\\|\\n""")
    }
}

/** What the person decided about each app and what came of closing it, one line each. */
object Ledger {
    fun returns(t: String?): Map<String, Return> = t.orEmpty().split('\n').mapNotNull { l -> l.split('\t').takeIf { it.size == 3 }?.let { (p, c, b) -> p to Return(c.toIntOrNull() ?: 0, b.toIntOrNull() ?: 0) } }.toMap()
    fun write(m: Map<String, Return>): String = m.entries.joinToString("\n") { "${it.key}\t${it.value.closed}\t${it.value.back}" }
}

/** How fast the room of the storage goes away. MB per day; less than 0, it fills up. Null: there are not enough days. */
object Filling {
    fun perDay(all: List<Sample>): Float? {
        val m = all.filter { it.storage != null }.let { l -> val step = (l.size / 60).coerceAtLeast(1); l.filterIndexed { i, _ -> i % step == 0 } }
        if (m.size < 12 || m.last().at - m.first().at < 4 * 86_400_000L) return null
        return Trend.slope(m.map { Mark(it.at, 0, it.storage!!.toLong()) }) * 24
    }
}
