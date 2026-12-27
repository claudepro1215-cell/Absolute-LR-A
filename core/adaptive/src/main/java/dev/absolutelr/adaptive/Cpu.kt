package dev.absolutelr.adaptive

/** How the load of the processor was known. Android closed /proc/stat to the apps, so there are three ways and each one says which it is. */
enum class CpuWay(val title: String) {
    STAT("Medido por el núcleo, con el acceso avanzado"),
    IDLE("Medido: lo que cada núcleo no estuvo en reposo"),
    SPEED("Estimado por la velocidad a la que trabajó cada grupo"),
}

class CpuLoad(val way: CpuWay, /** 0..100, all of the phone */ val total: Float, /** 0..100 for each core, if it is known */ val cores: List<Float>)

/** /proc/stat: only ADB may read it. */
class StatMeter {
    private var before: Map<String, LongArray> = emptyMap()

    fun push(text: String): CpuLoad? {
        val now = text.lineSequence().takeWhile { it.startsWith("cpu") }.mapNotNull { l ->
            val p = l.trim().split(Regex("\\s+")); val n = p.drop(1).mapNotNull { it.toLongOrNull() }
            if (n.size < 5) null else p[0] to longArrayOf(n.take(8).sum(), n[3] + n[4]) // all of it, and what was rest or waiting for the storage
        }.toMap()
        val old = before; before = now
        fun load(k: String): Float? {
            val a = old[k] ?: return null; val b = now[k] ?: return null
            val all = b[0] - a[0]
            return if (all <= 0) null else ((all - (b[1] - a[1])).toFloat() * 100 / all).coerceIn(0f, 100f)
        }
        val total = load("cpu") ?: return null
        return CpuLoad(CpuWay.STAT, total, now.keys.filter { it != "cpu" }.sortedBy { it.drop(3).toIntOrNull() ?: 0 }.mapNotNull { load(it) })
    }
}

/**
 * How long each core has rested, and how many times, since the phone started: /sys/devices/system/cpu/cpuN/cpuidle, which any app may read.
 *
 * The core only writes a rest down when it ends. One that has slept through the whole stretch says nothing at all, just as one that never stopped: they are
 * told apart by the speed of its group, because a core that never stops makes it go up. What was counted for a sleep that had not ended is not counted again
 * when it does.
 */
class IdleMeter {
    private var at = 0L
    private var before = LongArray(0)
    private var times = LongArray(0)
    private var given = LongArray(0)

    /** [rest]: µs of rest of each core. [count]: rests that ended. [now]: µs, of a clock that stops while the phone sleeps. [fast]: the group of that core is near its highest speed. */
    fun push(rest: LongArray, count: LongArray, now: Long, fast: (Int) -> Boolean = { false }): CpuLoad? {
        val old = before; val seen = times; val span = now - at
        before = rest; times = count; at = now
        if (given.size != rest.size) given = LongArray(rest.size)
        if (old.size != rest.size || rest.isEmpty() || span < 200_000) { given.fill(0); return null }
        // whoever is asking has just run on one of them: if not a single one has ended a rest, this phone has the table and does not fill it in
        if (count.contentEquals(seen)) return null
        val cores = rest.indices.map { i ->
            val counted = if (count[i] == seen[i]) { if (fast(i)) 0L else { given[i] += span; span } } else { val r = rest[i] - old[i] - given[i]; given[i] = 0; r.coerceIn(0, span) }
            (100f - counted.toFloat() * 100 / span).coerceIn(0f, 100f)
        }
        return CpuLoad(CpuWay.IDLE, cores.average().toFloat(), cores)
    }
}

/** How long a group of cores has been at each speed: cpufreq/policyN/stats/time_in_state. "300000 1234" is 300 MHz during 1234 hundredths of a second. */
class Speeds(val mhz: IntArray, val time: LongArray) {
    val total: Long get() = time.sum()
    /** Since [old]. Null if it is not the same table, or if nothing passed. */
    fun since(old: Speeds): Speeds? = if (!mhz.contentEquals(old.mhz)) null else Speeds(mhz, LongArray(time.size) { (time[it] - old.time[it]).coerceAtLeast(0) }).takeIf { it.total > 0 }
    /** Average speed over the highest one, 0..1. */
    val effort: Float get() { val t = total; val top = mhz.maxOrNull() ?: 0; return if (t == 0L || top == 0) 0f else (mhz.indices.sumOf { mhz[it].toDouble() * time[it] } / t / top).toFloat() }
    /** Share of the time in the lower, the middle and the upper third of its speeds. */
    fun thirds(): FloatArray {
        val out = FloatArray(3); val t = total.coerceAtLeast(1); val low = mhz.minOrNull() ?: 0; val top = mhz.maxOrNull() ?: 0
        for (i in mhz.indices) out[if (top == low) 2 else ((mhz[i] - low) * 3 / (top - low)).coerceIn(0, 2)] += time[i].toFloat() / t
        return out
    }

    companion object {
        fun parse(text: String): Speeds? {
            val rows = text.lineSequence().mapNotNull { l -> l.trim().split(Regex("\\s+")).takeIf { it.size == 2 }?.let { (f, t) -> (f.toLongOrNull() ?: return@let null) to (t.toLongOrNull() ?: return@let null) } }.toList()
            // some phones have the table and nothing in it, and the ones made of software say 1 and 2 kHz: no real core goes under 50 MHz
            return if (rows.none { it.first >= 50_000 }) null else Speeds(IntArray(rows.size) { (rows[it].first / 1000).toInt() }, LongArray(rows.size) { rows[it].second })
        }
    }
}
