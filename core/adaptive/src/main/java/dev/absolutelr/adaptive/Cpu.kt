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

/** How long each core has rested since the phone started, in µs: /sys/devices/system/cpu/cpuN/cpuidle, which the phones of Qualcomm show to any app. */
class IdleMeter {
    private var at = 0L
    private var before = LongArray(0)

    /** [rest]: µs of rest of each core. [now] in µs, of a clock that does not stop while the phone sleeps. */
    fun push(rest: LongArray, now: Long): CpuLoad? {
        val old = before; val span = now - at
        before = rest; at = now
        if (old.size != rest.size || rest.isEmpty() || span < 200_000) return null
        val cores = rest.indices.map { i -> (100f - (rest[i] - old[i]).toFloat() * 100 / span).coerceIn(0f, 100f) }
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
            return if (rows.isEmpty()) null else Speeds(IntArray(rows.size) { (rows[it].first / 1000).toInt() }, LongArray(rows.size) { rows[it].second })
        }
    }
}
