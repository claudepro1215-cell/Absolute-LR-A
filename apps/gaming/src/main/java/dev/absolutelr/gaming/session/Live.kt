package dev.absolutelr.gaming.session

import dev.absolutelr.gaming.ai.PilotView
import dev.absolutelr.gaming.ai.Source
import dev.absolutelr.gaming.perf.Analysis
import dev.absolutelr.gaming.perf.FrameHistogram
import dev.absolutelr.gaming.perf.Metric
import dev.absolutelr.gaming.perf.Summary
import dev.absolutelr.gaming.perf.Track
import dev.absolutelr.gaming.perf.median
import dev.absolutelr.gaming.profile.Outcome
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.sysinfo.Reading

/** The session that is running, as the HUD, the panel and the app see it. */
data class Live(
    val pkg: String,
    val label: String,
    val start: Long,
    val profile: Profile,
    /** Seconds in the game: pauses with the screen off or in another app do not count. */ val seconds: Int = 0,
    val inGame: Boolean = true,
    /** null while the profile is still being applied. */ val outcomes: List<Outcome>? = null,
    val vitals: Vitals = Vitals(),
    val avg: Float? = null, val min: Float? = null, val max: Float? = null, val low: Float? = null, val steadiness: Float? = null,
    /** Usual frame time (ms). */ val pace: Float? = null,
    /** Last frame times (ms). */ val frames: FloatArray = FloatArray(0),
    /** FPS of the last seconds. */ val trend: FloatArray = FloatArray(0),
    val drops: Int = 0,
    /** Right now, well under its own pace. */ val falling: Boolean = false,
    /** What the adaptive engine is doing. */ val pilot: PilotView? = null,
    /** Why LR chose this mode, if it did. */ val why: String? = null,
    /** Turn of the comparison: seconds that it lasts. 0 = an ordinary session. */ val turn: Int = 0,
    /** What the last look at the memory did. */ val room: String? = null,
    /** Leaving: everything is being put back, and nothing else may be applied. */ val over: Boolean = false,
)

/** The temperature to show: the same one that the engine follows, if it is working. */
val Live.temperature: Pair<Reading<Float>, String> get() = when (pilot?.source) { Source.BATTERY -> vitals.tBattery to "batería"; Source.SKIN -> vitals.tSkin to "carcasa"; null -> vitals.temperature }

/** Turns readings into a session: one row per second, and the running numbers. No Android here. */
class Recorder(private val pkg: String, private val label: String, private val start: Long, private val profile: Profile) {
    val track = Track()
    val histogram = FrameHistogram()
    private val recent = ArrayDeque<Float>()
    private var sum = 0.0
    private var n = 0
    private var min = Float.NaN
    private var max = Float.NaN
    private var lowRun = 0
    private var drops = 0
    var falling = false; private set

    fun frames(ms: FloatArray) {
        for (f in ms) { histogram.add(f); if (f < FrameHistogram.PAUSE_MS) { recent += f; if (recent.size > 150) recent.removeFirst() } }
    }

    /** [cap]: limit of FPS that the engine has on, 0 = none. */
    fun second(v: Vitals, cap: Int = 0) {
        val row = HashMap<Metric, Float>()
        fun put(m: Metric, x: Number?) { if (x != null) row[m] = x.toFloat() }
        put(Metric.FPS, v.fps.value); put(Metric.CPU, v.cpu.value); put(Metric.CPU_PEAK, v.core.value); put(Metric.CPU_MHZ, v.cpuMhz.value); put(Metric.GPU, v.gpu.value); put(Metric.GPU_MHZ, v.gpuMhz.value)
        put(Metric.T_CPU, v.tCpu.value); put(Metric.T_GPU, v.tGpu.value); put(Metric.T_SKIN, v.tSkin.value); put(Metric.T_BATTERY, v.tBattery.value)
        put(Metric.RAM_USED, v.ramUsed.value?.div(1_048_576)); put(Metric.RAM_FREE, v.ramFree.value?.div(1_048_576)); put(Metric.POWER, v.power.value); put(Metric.LEVEL, v.level.value); put(Metric.THERMAL, v.thermal.value?.ordinal); put(Metric.HZ, v.hz.value)
        put(Metric.THREAD, v.thread.value); put(Metric.GAME_RAM, v.gameRam.value?.div(1_048_576)); put(Metric.MARGIN, v.margin.value); put(Metric.TAIL, v.tail.value); if (cap > 0) put(Metric.CAP, cap)
        track.add(row)
        val fps = v.fps.value ?: return
        if (fps < 1f) { lowRun = 0; falling = false; return }
        sum += fps; n++
        if (!(min <= fps)) min = fps
        if (!(max >= fps)) max = fps
        val i = track.size - 1
        val usual = median((maxOf(0, i - 20) until i).map { track[Metric.FPS, it] }.filter { it >= 1f })
        val low = usual != null && usual >= 10f && fps < usual * 0.8f
        lowRun = if (low) lowRun + 1 else 0
        if (lowRun == 2) drops++
        falling = lowRun >= 2
    }

    fun live(old: Live, v: Vitals): Live = old.copy(
        vitals = v, seconds = track.size, avg = if (n == 0) null else (sum / n).toFloat(), min = min.takeIf { it.isFinite() }, max = max.takeIf { it.isFinite() }, low = histogram.low(), steadiness = histogram.steadiness(), pace = histogram.quantile(0.5f),
        frames = recent.toFloatArray(), trend = FloatArray(minOf(track.size, 90)) { track[Metric.FPS, track.size - minOf(track.size, 90) + it] }, drops = drops, falling = falling,
    )

    fun data(): SessionData {
        val found = Analysis.drops(track).size
        return SessionData(SessionHead(start.toString(), pkg, label, start, track.size, profile.id, profile.name, Summary.of(track, histogram, found)), track, histogram)
    }
}
