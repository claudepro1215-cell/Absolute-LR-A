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

/** One temperature that the maker publishes. [type] as in android.os.Temperature; [limits]: °C of each thermal status, NaN = none. */
data class Sensor(val name: String, val type: Int, val value: Float, val status: Int, val limits: FloatArray = FloatArray(0)) {
    val severe: Float? get() = limits.getOrNull(3)?.takeIf { it.isFinite() && it in 30f..120f }
    /** What it measures, in words. */
    val what: String get() = when (type) { 0 -> "CPU"; 1 -> "GPU"; 2 -> "Batería"; 3 -> "Carcasa"; 4 -> "Puerto USB"; 5 -> "Antena"; 6 -> "Tensión de la batería"; 7 -> "Corriente de la batería"; 8 -> "Carga de la batería"; 9 -> "Procesador neuronal"; 10, 11, 12 -> "Celdas"; 13 -> "Módem"; 14 -> "Chip"; 15 -> "Pantalla"; else -> "Sin identificar" }
}

object ThermalSensors {
    private val now = Regex("Temperature\\{mValue=(-?[0-9.]+(?:E-?[0-9]+)?|NaN), mType=(-?\\d+), mName=([^,]*), mStatus=(\\d+)\\}")
    private val top = Regex("TemperatureThreshold\\{mType=(-?\\d+), mName=([^,]*), mHotThrottlingThresholds=\\[([^]]*)]")

    fun parse(text: String): List<Sensor> {
        val limits = top.findAll(text).associate { m -> (m.groupValues[1].toInt() to m.groupValues[2]) to m.groupValues[3].split(',').map { it.trim().toFloatOrNull() ?: Float.NaN }.toFloatArray() }
        val live = text.substringAfter("Current temperatures from HAL", "").substringBefore("Current cooling devices")
        return now.findAll(live).toList().ifEmpty { now.findAll(text).toList() }.mapNotNull { m ->
            val v = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null
            val type = m.groupValues[2].toInt()
            Sensor(m.groupValues[3], type, v, m.groupValues[4].toInt(), limits[type to m.groupValues[3]] ?: FloatArray(0))
        }.distinctBy { it.type to it.name }
    }
}

/**
 * Work of each thread of the game, from /proc. The load of a core says little, because a thread jumps from one to another; the
 * thread that never rests is what tells that the processor is the limit.
 */
class ThreadLoad {
    class Load(/** busiest thread: % of one core */ val peak: Float, val name: String, /** whole game: % of one core */ val total: Float, /** bytes in memory */ val ram: Long)
    private var before: Map<Int, Long> = emptyMap()
    private var at = 0L

    /** [text]: first line, pages of memory; the rest, "thread⇥ticks⇥name". [now] in ns. */
    fun push(text: String, now: Long, page: Long = 4096, hertz: Int = 100): Load? {
        val lines = text.split('\n')
        val pages = lines.firstOrNull()?.trim()?.toLongOrNull() ?: return null
        val names = HashMap<Int, String>(); val ticks = HashMap<Int, Long>()
        for (l in lines.drop(1)) { val p = l.split('\t', limit = 3); if (p.size == 3) { val id = p[0].toIntOrNull() ?: continue; ticks[id] = p[1].toLongOrNull() ?: continue; names[id] = p[2] } }
        val old = before; val span = (now - at) / 1e9f
        before = ticks; at = now
        if (old.isEmpty() || span !in 0.2f..30f) return null
        val used = ticks.mapNotNull { (id, t) -> old[id]?.let { id to (t - it).coerceAtLeast(0) * 100f / hertz / span } }
        val top = used.maxByOrNull { it.second } ?: return null
        return Load(top.second.coerceAtMost(100f), names[top.first].orEmpty(), used.sumOf { it.second.toDouble() }.toFloat(), pages * page)
    }
}

/** How big the game really draws, and who joins its picture with the rest: the screen's own circuit (free) or the GPU. */
data class Picture(val width: Int, val height: Int, val direct: Boolean?) {
    companion object {
        private val crop = Regex("sourceCrop=\\[[-0-9.]+ [-0-9.]+ ([0-9.]+) ([0-9.]+)]")
        private val how = Regex("composition=([A-Z_]+)")

        /** From the whole `dumpsys SurfaceFlinger`; [layer] is the one whose frames are counted. */
        fun parse(dump: String, layer: String): Picture? {
            val part = dump.split("- Output Layer ").drop(1).firstOrNull { it.lineSequence().first().contains("($layer)") } ?: return null
            val (a, b) = crop.find(part)?.destructured ?: return null
            val w = a.toFloatOrNull()?.toInt() ?: return null; val h = b.toFloatOrNull()?.toInt() ?: return null
            return if (w < 16 || h < 16) null else Picture(maxOf(w, h), minOf(w, h), how.find(part)?.groupValues?.get(1)?.let { it != "CLIENT" })
        }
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
    /** Limit of FPS that Android has written down for a game in its custom mode: "… {4=[Game Mode:4,…,Fps:60,…]}". */
    fun fps(configs: String): Int? = Regex("4=\\[[^]]*Fps:(\\d+)").find(configs)?.groupValues?.get(1)?.toIntOrNull()

    /** What a game already had in its custom mode, to give it back: "0.9|60". "1" = nothing of its own. */
    fun custom(configs: String): String {
        val s = Regex("4=\\[[^]]*Scaling:(-?[0-9.]+)").find(configs)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it in 0.3f..0.95f }
        val f = fps(configs)?.takeIf { it > 0 }
        return if (s == null && f == null) "1" else "${s ?: "disable"}|${f ?: 0}"
    }

    class State(val current: String?, val available: Set<String>)

    fun parse(text: String): State {
        val cur = Regex("current mode:\\s*([a-z]+)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.lowercase()
        val all = Regex("available (?:game )?modes:\\s*\\[([^]]*)]", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
            ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
        return State(cur, all)
    }
}
