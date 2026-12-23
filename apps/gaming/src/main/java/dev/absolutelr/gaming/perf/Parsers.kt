package dev.absolutelr.gaming.perf

/** /proc/stat, which only ADB, root or the system may read. Two readings give the load between them. */
class CpuLoad {
    class Load(val total: Float, val cores: FloatArray) { val peak: Float get() = cores.maxOrNull() ?: total }

    private var before: Map<String, Pair<Long, Long>> = emptyMap()

    fun push(stat: String): Load? {
        val now = stat.lineSequence().takeWhile { it.startsWith("cpu") }.mapNotNull { line ->
            val p = line.trim().split(Regex("\\s+"))
            val n = p.drop(1).mapNotNull { it.toLongOrNull() }
            if (n.size < 5) null else p[0] to (n.take(8).sum() to n[3] + n[4]) // all, idle + iowait
        }.toMap()
        val old = before
        before = now
        fun load(k: String): Float? {
            val a = old[k] ?: return null
            val b = now[k] ?: return null
            val all = b.first - a.first
            return if (all <= 0) null else ((all - (b.second - a.second)).toFloat() / all * 100f).coerceIn(0f, 100f)
        }
        val total = load("cpu") ?: return null
        return Load(total, now.keys.filter { it != "cpu" }.sortedBy { it.drop(3).toIntOrNull() ?: 0 }.mapNotNull { load(it) }.toFloatArray())
    }
}

/** `dumpsys thermalservice`: the temperatures that the vendor publishes, by kind. Shell access is required. */
object ThermalDump {
    class Temps(val cpu: Float?, val gpu: Float?, val skin: Float?, val battery: Float?)

    private val entry = Regex("Temperature\\{mValue=(-?[0-9.]+(?:E-?[0-9]+)?), mType=(-?\\d+), mName=([^,]*), mStatus=(\\d+)\\}")

    fun parse(text: String): Temps? {
        // the HAL section is this instant; the cached one is only what was last notified
        val live = text.substringAfter("Current temperatures from HAL", "").substringBefore("Current cooling devices")
        val rows = entry.findAll(live).toList().ifEmpty { entry.findAll(text).toList() }
        val byType = rows.mapNotNull { m ->
            val v = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null
            // sensors that are off report 0 or absurd values
            if (v < 5f || v > 130f) null else m.groupValues[2].toInt() to v
        }.groupBy({ it.first }, { it.second })
        if (byType.isEmpty()) return null
        return Temps(byType[0]?.max(), byType[1]?.max(), byType[3]?.max(), byType[2]?.max())
    }
}

object Adreno {
    /** gpu_busy_percentage prints "61 %"; gpubusy prints "busy total" since the last read. */
    fun percent(text: String): Float? = text.trim().removeSuffix("%").trim().toFloatOrNull()?.takeIf { it in 0f..100f }
    fun ratio(text: String): Float? {
        val p = text.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        return if (p.size == 2 && p[1] > 0) (p[0] * 100f / p[1]).coerceIn(0f, 100f) else null
    }
}

/** `cmd game list-modes`: "… current mode: standard, available game modes: [standard,performance,battery,custom]". */
object GameModes {
    class State(val current: String?, val available: Set<String>)

    fun parse(text: String): State {
        val cur = Regex("current mode:\\s*([a-z]+)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.lowercase()
        val all = Regex("available (?:game )?modes:\\s*\\[([^]]*)]", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
            ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
        return State(cur, all)
    }
}
