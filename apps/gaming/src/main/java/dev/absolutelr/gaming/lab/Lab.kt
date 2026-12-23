package dev.absolutelr.gaming.lab

import android.content.Context
import android.os.PowerManager
import dev.absolutelr.gaming.hole.HoleRenderer
import dev.absolutelr.sysinfo.BatteryReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLongArray

enum class LabKind(val title: String, val unit: String) { GPU("GPU", "trazados por segundo"), CPU("CPU", "millones de operaciones por segundo") }

/** Result of a test. [kept] = how much of the initial performance was left at the end, 0–1. */
data class LabResult(val kind: LabKind, val at: Long, val seconds: Int, val first: Float, val last: Float, val fromC: Float?, val toC: Float?, val stopped: Boolean = false) { val kept: Float get() = if (first > 0) last / first else 0f }

data class LabState(val running: LabKind? = null, val total: Int = 0, val series: FloatArray = FloatArray(0), val temp: Float? = null, val heat: Int = 0, val result: LabResult? = null, val history: List<LabResult> = emptyList(), val problem: String? = null)

/**
 * Works the phone hard on purpose and watches how long it holds. It does not try to say which phone is faster: the number only
 * makes sense against itself, before and after getting hot, or against another day on the same phone.
 *
 * The GPU traces the light around the hole, the same calculation that draws it. The CPU repeats a mix of integer and floating
 * point arithmetic on every core.
 */
class Lab(private val c: Context, private val scope: CoroutineScope) {
    private val prefs = c.getSharedPreferences("lr-lab", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(LabState(history = load()))
    val state: StateFlow<LabState> = _state
    private var job: Job? = null

    fun start(kind: LabKind, minutes: Int) {
        if (job?.isActive == true) return
        val total = minutes * 60
        _state.value = LabState(kind, total, history = _state.value.history)
        val one = Executors.newSingleThreadExecutor()
        job = scope.launch(one.asCoroutineDispatcher()) {
            val battery = BatteryReader(c)
            val power = c.getSystemService(PowerManager::class.java)
            fun temp() = battery.read().temperatureC.value
            val from = temp()
            val gpu = if (kind == LabKind.GPU) HoleRenderer(c) else null
            val cpu = if (kind == LabKind.CPU) CpuLoadMaker() else null
            var series = FloatArray(0)
            var hot = false
            try {
                if (gpu != null && !gpu.startLoad()) { _state.value = _state.value.copy(running = null, problem = "Este teléfono no permite la prueba de GPU"); return@launch }
                gpu?.load(400) // the first passes include compiling the program
                cpu?.start()
                while (isActive && series.size < total) {
                    val t = System.nanoTime()
                    val done = if (gpu != null) gpu.load(1000).toFloat() else cpu!!.second()
                    series += done / ((System.nanoTime() - t) / 1e9f)
                    val heat = power.currentThermalStatus
                    _state.value = _state.value.copy(series = series, temp = temp(), heat = heat)
                    if (heat >= PowerManager.THERMAL_STATUS_SEVERE) { hot = true; break } // enough: this is already an answer
                }
            } finally {
                cpu?.stop(); gpu?.stop(); one.shutdown()
                val r = if (series.size >= 20) LabResult(kind, System.currentTimeMillis(), series.size, series.take(10).average().toFloat(), series.takeLast(10).average().toFloat(), from, temp(), hot) else null
                val all = (listOfNotNull(r) + _state.value.history).take(12)
                if (r != null) save(all)
                _state.value = _state.value.copy(running = null, result = r, history = all, problem = _state.value.problem ?: if (r == null) "Hacen falta al menos 20 segundos" else null)
            }
        }
    }

    fun stop() { job?.cancel() }

    private fun save(l: List<LabResult>) = prefs.edit().putString("results", JSONArray(l.map { JSONObject().put("k", it.kind.name).put("at", it.at).put("s", it.seconds).put("a", it.first.toDouble()).put("b", it.last.toDouble()).put("t0", it.fromC?.toDouble() ?: JSONObject.NULL).put("t1", it.toC?.toDouble() ?: JSONObject.NULL).put("hot", it.stopped) }).toString()).apply()

    private fun load(): List<LabResult> = try {
        val a = JSONArray(prefs.getString("results", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { o -> LabResult(LabKind.valueOf(o.getString("k")), o.getLong("at"), o.getInt("s"), o.getDouble("a").toFloat(), o.getDouble("b").toFloat(), if (o.isNull("t0")) null else o.getDouble("t0").toFloat(), if (o.isNull("t1")) null else o.getDouble("t1").toFloat(), o.optBoolean("hot")) }
    } catch (_: Exception) { emptyList() }
}

/** One thread per core, each one counting its rounds. */
internal class CpuLoadMaker(private val threads: Int = Runtime.getRuntime().availableProcessors()) {
    private val on = AtomicBoolean(true)
    private val rounds = AtomicLongArray(threads)
    private var before = 0L
    @Volatile var sink = 0f

    fun start() = repeat(threads) { id ->
        Thread({
            var x = 88172645463325252L + id
            var f = 1f + id
            while (on.get()) {
                for (i in 0 until ROUND) { x = x xor (x shl 13); x = x xor (x ushr 7); x = x xor (x shl 17); f = f * 0.999f + (x and 1023).toFloat() * 0.001f }
                rounds.incrementAndGet(id)
            }
            sink = f // so that the compiler does not remove the work
        }, "lr-load-$id").apply { priority = Thread.NORM_PRIORITY; isDaemon = true }.start()
    }

    /** Millions of operations in the next second. */
    fun second(): Float { Thread.sleep(1000); var n = 0L; for (i in 0 until threads) n += rounds.get(i); val d = n - before; before = n; return d * ROUND * 9 / 1e6f }

    fun stop() { on.set(false) }

    private companion object { const val ROUND = 20_000 }
}
