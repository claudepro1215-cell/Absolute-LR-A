package dev.absolutelr.gaming.perf

/** One column per thing measured, one value per second. NaN = that second could not be measured: never filled in. */
enum class Metric(val label: String, val unit: String, val scale: Float) {
    FPS("FPS", "", 10f),
    CPU("CPU", "%", 10f),
    CPU_PEAK("Núcleo más cargado", "%", 10f),
    CPU_MHZ("Frecuencia CPU", "MHz", 1f),
    GPU("GPU", "%", 10f),
    GPU_MHZ("Frecuencia GPU", "MHz", 1f),
    T_CPU("Temp. CPU", "°C", 10f),
    T_GPU("Temp. GPU", "°C", 10f),
    T_SKIN("Temp. carcasa", "°C", 10f),
    T_BATTERY("Temp. batería", "°C", 10f),
    RAM_USED("RAM usada", "MB", 1f),
    RAM_FREE("RAM disponible", "MB", 1f),
    POWER("Consumo", "W", 100f),
    LEVEL("Batería", "%", 1f),
    THERMAL("Estado térmico", "", 1f),
    HZ("Pantalla", "Hz", 10f),
    // the sessions already kept store some of these by position: new ones only at the end
    THREAD("Hilo principal", "%", 10f),
    GAME_RAM("RAM del juego", "MB", 1f),
    MARGIN("Margen térmico", "", 100f),
    TAIL("Cola de la GPU", "ms", 10f),
    CAP("Límite de LR AI", "FPS", 1f),
}

class Track(capacity: Int = 600) {
    private var cols = Array(Metric.entries.size) { FloatArray(capacity) }
    var size = 0
        private set

    fun add(values: Map<Metric, Float>) {
        if (size == cols[0].size) cols = Array(cols.size) { cols[it].copyOf(size * 2) }
        for (m in Metric.entries) cols[m.ordinal][size] = values[m] ?: Float.NaN
        size++
    }

    operator fun get(m: Metric, i: Int): Float = cols[m.ordinal][i]

    fun column(m: Metric): FloatArray = cols[m.ordinal].copyOf(size)

    fun has(m: Metric): Boolean = (0 until size).any { cols[m.ordinal][it].isFinite() }

    fun mean(m: Metric, from: Int = 0, to: Int = size): Float? {
        var s = 0.0
        var n = 0
        for (i in maxOf(0, from) until minOf(size, to)) { val v = cols[m.ordinal][i]; if (v.isFinite()) { s += v; n++ } }
        return if (n == 0) null else (s / n).toFloat()
    }

    fun max(m: Metric, from: Int = 0, to: Int = size): Float? = (maxOf(0, from) until minOf(size, to)).map { cols[m.ordinal][it] }.filter { it.isFinite() }.maxOrNull()

    /** Seconds with the game drawing: pauses and loading screens do not count as bad performance. */
    fun active(): List<Int> = (0 until size).filter { cols[0][it].isFinite() && cols[0][it] >= 1f }
}

internal fun median(v: List<Float>): Float? {
    val s = v.filter { it.isFinite() }.sorted()
    return if (s.isEmpty()) null else if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
}

/** Numbers of a whole session. null = it could not be measured. */
data class Summary(
    val avgFps: Float?, val minFps: Float?, val maxFps: Float?, val lowFps: Float?, val steadiness: Float?,
    val frameMedianMs: Float?, val frameP99Ms: Float?, val drops: Int,
    val maxTemp: Float?, val maxTempFrom: Metric?, val batteryUsed: Int?, val avgPowerW: Float?,
) {
    companion object {
        fun of(track: Track, frames: FrameHistogram, drops: Int): Summary {
            val fps = track.active().map { track[Metric.FPS, it] }
            val hottest = listOf(Metric.T_SKIN, Metric.T_BATTERY).firstOrNull { track.has(it) }
            val level = track.column(Metric.LEVEL).filter { it.isFinite() }
            return Summary(
                avgFps = if (fps.isEmpty()) null else fps.average().toFloat(), minFps = fps.minOrNull(), maxFps = fps.maxOrNull(),
                lowFps = frames.low(), steadiness = frames.steadiness(), frameMedianMs = frames.quantile(0.5f), frameP99Ms = frames.quantile(0.99f),
                drops = drops, maxTemp = hottest?.let { track.max(it) }, maxTempFrom = hottest,
                batteryUsed = if (level.size < 2) null else (level.first() - level.last()).toInt().takeIf { it >= 0 },
                avgPowerW = track.mean(Metric.POWER)?.takeIf { it > 0f },
            )
        }
    }
}
