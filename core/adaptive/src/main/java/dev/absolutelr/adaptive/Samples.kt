package dev.absolutelr.adaptive

import kotlin.math.roundToInt

/**
 * How the phone was at one moment. One of these is written down now and then, and everything that LR says about "before and after" comes out of them.
 * What could not be read is null, never a zero.
 */
data class Sample(
    val at: Long,
    /** ms since the phone started: if it goes back, it restarted. */
    val up: Long,
    /** MB */ val available: Int, val total: Int, val free: Int? = null, val swap: Int? = null,
    /** % */ val level: Int, val charging: Boolean,
    /** µAh left, as the phone counts them. */ val charge: Long? = null,
    val celsius: Float? = null, val thermal: Int? = null,
    /** MB */ val storage: Int? = null,
    /** 0..100 since the one before. */ val cpu: Int? = null,
    /** Of the time since the one before, how much the screen was on, 0..100. */ val screen: Int? = null,
    /** Apps that were lost for lack of memory since the one before. */ val lost: Int? = null,
    /** Times that the person went from one app to another since the one before. */ val hops: Int? = null,
    /** The profile that was on. */ val profile: String = "",
) {
    fun write(): String = listOf(at, up, available, total, free, swap, level, if (charging) 1 else 0, charge, celsius?.let { (it * 10).roundToInt() }, thermal, storage, cpu, screen, lost, hops, profile).joinToString("\t") { it?.toString().orEmpty() }

    companion object {
        fun read(line: String): Sample? {
            val p = line.split('\t'); if (p.size < 17) return null
            fun i(n: Int) = p[n].toIntOrNull()
            return Sample(
                p[0].toLongOrNull() ?: return null, p[1].toLongOrNull() ?: return null, i(2) ?: return null, i(3) ?: return null, i(4), i(5), i(6) ?: return null, p[7] == "1",
                p[8].toLongOrNull(), i(9)?.let { it / 10f }, i(10), i(11), i(12), i(13), i(14), i(15), p[16],
            )
        }
        fun readAll(text: String?): List<Sample> = text?.split('\n')?.mapNotNull(::read).orEmpty()
    }
}

/** What was spent for a while without the cable, with the screen on nearly all the time, or off nearly all of it. What is in between says nothing about either. */
class Spell(/** % of the battery per hour */ val rate: Float, val hours: Float, val on: Boolean) {
    companion object {
        /**
         * [capacity]: µAh that fit in the battery, to use the counter of the phone, which is much finer than the percentage. Without it, stretches of the
         * same kind are put together until there is an hour of them: a percentage that goes down one step says nothing about twenty minutes.
         */
        fun of(all: List<Sample>, capacity: Long?): List<Spell> {
            val out = mutableListOf<Spell>()
            var hours = 0f; var down = 0; var kind: Boolean? = null
            fun close() { kind?.let { if (hours >= 1f) out += Spell(down / hours, hours, it) }; hours = 0f; down = 0; kind = null }
            for ((a, b) in all.zipWithNext()) {
                val h = (b.at - a.at) / 3_600_000f
                val on = b.screen?.let { if (it >= 70) true else if (it <= 5) false else null }
                if (b.up < a.up || a.charging || b.charging || h < 0.05f || h > 6f || on == null) { close(); continue }
                if (capacity != null && capacity > 0 && a.charge != null && b.charge != null) { if (a.charge >= b.charge) out += Spell((a.charge - b.charge) * 100f / capacity / h, h, on); continue }
                if (kind != on) close()
                kind = on; hours += h; down += (a.level - b.level).coerceAtLeast(0)
            }
            close()
            return out
        }
    }
}

/** What the samples of a stretch say, with how many there are behind each number. */
class Sum(all: List<Sample>, capacity: Long?) {
    val count: Int = all.size
    val hours: Float = all.zipWithNext { a, b -> if (b.up >= a.up && b.at - a.at < 6 * 3_600_000L) (b.at - a.at) / 3_600_000f else 0f }.sum()
    /** Share of the memory that could be handed over, 0..100. */
    val room: List<Float> = all.filter { it.total > 0 }.map { it.available * 100f / it.total }
    val celsius: List<Float> = all.filter { !it.charging }.mapNotNull { it.celsius }
    private val spells = Spell.of(all, capacity)
    val on: List<Float> = spells.filter { it.on }.map { it.rate }
    val off: List<Float> = spells.filter { !it.on }.map { it.rate }
    /** Apps lost for lack of memory in a day of 24 h. Null if nobody counted them. */
    val lost: Float? = all.mapNotNull { it.lost }.takeIf { it.isNotEmpty() && hours >= 6 }?.let { it.sum() * 24f / hours }
}
