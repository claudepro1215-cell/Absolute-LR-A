package dev.absolutelr.gaming.session

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.PowerManager
import android.view.Display
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.perf.Adreno
import dev.absolutelr.gaming.perf.CpuLoad
import dev.absolutelr.gaming.perf.FrameMeter
import dev.absolutelr.gaming.perf.Latency
import dev.absolutelr.gaming.perf.Picture
import dev.absolutelr.gaming.perf.Sensor
import dev.absolutelr.gaming.perf.ThermalSensors
import dev.absolutelr.gaming.perf.ThreadLoad
import dev.absolutelr.gaming.perf.ThermalDump
import dev.absolutelr.sysinfo.BatteryReader
import dev.absolutelr.sysinfo.CpuReader
import dev.absolutelr.sysinfo.MemoryReader
import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.ThermalLevel
import java.io.File
import kotlin.math.abs

/**
 * Asks the phone how it is. What any app may read is read directly; the rest goes through the advanced link when it is there.
 * It keeps the state between readings (loads are differences), so each user has its own. Always from a background thread.
 */
class Telemetry(context: Context) {
    private val app = context.applicationContext
    private val battery = BatteryReader(app)
    private val memory = MemoryReader(app)
    private val cpus = CpuReader()
    private val manager = app.getSystemService(BatteryManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val displays = app.getSystemService(DisplayManager::class.java)
    private val load = CpuLoad()
    private val meter = FrameMeter()
    private var layer: String? = null
    private var searchedAt = 0L
    private var gpuPath: Int = -1 // -1 not tried, 0 direct, 1 through the link, 2 not possible
    private var gpuTriedWithLink = false

    private val linked get() = Link.state.value == LinkState.CONNECTED

    /** In the modes that go for everything, LR Gaming itself does less: what changes slowly is asked for every five seconds. */ var lean = false
    private var heat = ""
    private var tail: Float? = null
    private val threads = ThreadLoad()
    private var pid = 0
    private var lastThreads: ThreadLoad.Load? = null
    private var looks = 0
    private var margin = Float.NaN
    private var marginSoon = Float.NaN
    private var marginAsked = false

    /** What the maker's sensors said in the last reading. */
    var sensors: List<Sensor> = emptyList(); private set

    fun forgetGame() { layer = null; searchedAt = 0L; meter.reset(); pid = 0; lastThreads = null }

    /** How big the game draws. It asks for a long text: once in a while, not every second. */
    fun picture(): Picture? = layer?.let { Picture.parse(Link.dump("SurfaceFlinger"), it) }

    /** What the threads of [pkg] do. Reading hundreds of small files is not free: every three seconds. */
    private fun game(pkg: String) {
        if (looks % (if (lean) 6 else 3) != 0) return
        if (pid == 0) pid = Link.run("pidof", pkg).text.trim().split(' ').firstOrNull()?.toIntOrNull() ?: 0
        if (pid == 0) { lastThreads = null; return }
        val text = Link.threads(pid)
        if (text.isEmpty()) { pid = 0; lastThreads = null; return } // it was closed, or opened again
        threads.push(text, System.nanoTime())?.let { lastThreads = it }
    }

    /** Android's own forecast. It asks not to be called often, and answers "not a number" if it is: once every five seconds, one question each time. */
    private fun margins() {
        if (looks % 5 != 0) return
        val soon = looks % 10 != 0
        val v = try { power?.getThermalHeadroom(if (soon) 60 else 0) ?: Float.NaN } catch (_: Exception) { Float.NaN }
        marginAsked = true
        if (v.isFinite() && v >= 0f) { if (soon) marginSoon = v else margin = v }
    }

    /** Frames of [pkg]. Call it twice per second: Android only remembers the last 128. */
    fun frames(pkg: String): Pair<Reading<Float>, FloatArray> {
        if (!linked) return Reading.unavailable<Float>(Vitals.LINK) to FloatArray(0)
        val now = System.nanoTime()
        var dump = layer?.let { Latency.parse(Link.dump("SurfaceFlinger", "--latency", it)) }
        // look for the layer at the start, and again when the one we had stops moving (the game made another one)
        val stale = dump == null || dump.presents.isEmpty() || now - dump.presents.last() > 1_500_000_000L
        if (stale && now - searchedAt > 2_000_000_000L) {
            searchedAt = now
            val names = Latency.candidates(Link.dump("SurfaceFlinger", "--list"), pkg).take(6)
            val found = names.mapNotNull { n -> Latency.parse(Link.dump("SurfaceFlinger", "--latency", n))?.let { n to it } }.toMap()
            val best = Latency.liveliest(found)
            if (best != null && best != layer) { layer = best; meter.reset(); dump = found[best] }
        }
        tail = dump?.tail
        val pulse = meter.push(dump?.presents ?: LongArray(0), System.nanoTime())
        val fps = pulse.fps?.let { Reading.measured(it, "Cuadros que llegaron a la pantalla, según el compositor de Android") } ?: Reading.unavailable("Buscando la imagen del juego")
        return fps to pulse.frames
    }

    /** [pkg]: the game that is being played, to look at its threads too. */
    fun read(pkg: String? = null): Vitals {
        margins()
        if (pkg != null && linked) game(pkg)
        looks++
        val b = battery.read()
        val m = memory.read()
        val charging = b.source.value != null && b.source.value != "Batería"
        val volts = b.voltageMv.value
        val raw = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.takeIf { it != Int.MIN_VALUE && it != 0 }
        val watts = when {
            charging -> Reading.unavailable("Se calcula con la batería descargando")
            raw == null || volts == null -> Reading.unavailable<Float>("La batería no informa su corriente")
            // the convention is microamperes, but some drivers give milliamperes: with the screen on, 15 mA is not possible
            else -> { val amps = abs(raw) / if (abs(raw) < 15_000) 1_000f else 1_000_000f; Reading.estimated(volts / 1000f * amps, "Tensión × corriente de todo el teléfono, no solo del juego") }
        }
        val mhz = cpus.read().clusters.value?.mapNotNull { it.curMhz }?.maxOrNull()?.takeIf { it > 0 }
        val status = power?.currentThermalStatus?.let { ThermalLevel.entries.getOrNull(it) }
        val hz = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
        val gpu = gpu()
        val base = Vitals(
            cpuMhz = mhz?.let { Reading.measured(it, "Núcleo más rápido en este momento") } ?: Reading.unavailable("No legible en este sistema"),
            gpu = gpu.first, gpuMhz = gpu.second, tBattery = b.temperatureC, ramTotal = m.totalBytes, ramFree = m.availableBytes, level = b.levelPercent, charging = charging, power = watts,
            thermal = status?.let { Reading.measured(it, "Estado térmico que declara Android") } ?: Reading.unavailable("Sin datos térmicos"),
            hz = hz?.let { Reading.measured(it, "Frecuencia de la pantalla, no del juego") } ?: Reading.unavailable("Sin datos de la pantalla"),
            margin = if (margin.isFinite()) Reading.estimated(margin, "Lo calcula Android con el sensor de carcasa: 1 es el borde de un recorte severo") else Reading.unavailable(if (marginAsked) "El fabricante no publicó lo que Android necesita para calcularlo" else "Midiendo"),
            marginSoon = if (marginSoon.isFinite()) Reading.estimated(marginSoon, "Pronóstico de Android a 60 segundos") else Reading.unavailable("Sin pronóstico de Android"),
        )
        if (!linked) return base
        val l = load.push(Link.read("/proc/stat"))
        if (heat.isEmpty() || !lean || looks % 5 == 0) heat = Link.dump("thermalservice")
        val t = ThermalDump.parse(heat)
        sensors = ThermalSensors.parse(heat)
        val th = lastThreads.takeIf { pkg != null }
        fun temp(v: Float?, what: String) = v?.let { Reading.measured(it, "Sensor de $what publicado por el fabricante") } ?: Reading.unavailable("El fabricante no publica este sensor")
        return base.copy(
            cpu = l?.let { Reading.measured(it.total, "Promedio de todos los núcleos") } ?: Reading.unavailable("Midiendo"),
            core = l?.let { Reading.measured(it.peak, "Núcleo con más trabajo") } ?: Reading.unavailable("Midiendo"),
            tCpu = temp(t?.cpu, "la CPU"), tGpu = temp(t?.gpu, "la GPU"), tSkin = temp(t?.skin, "la carcasa"),
            thread = th?.let { Reading.measured(it.peak, "«${it.name}», el hilo del juego con más trabajo: porcentaje de un núcleo") } ?: Reading.unavailable("Midiendo"), threadName = th?.name,
            gameRam = th?.let { Reading.measured(it.ram, "Memoria que ocupa el proceso del juego") } ?: Reading.unavailable("Midiendo"),
            tail = tail?.let { Reading.estimated(it, "Desde que el juego entrega un cuadro hasta que la GPU lo termina") } ?: Reading.unavailable("Este juego o este sistema no marcan cuándo termina la GPU"),
        )
    }

    private val kgsl = "/sys/class/kgsl/kgsl-3d0"

    /** The Adreno driver publishes its load. Whether an app, or even ADB, may read it depends on each version of HyperOS: it is tried. */
    private fun gpu(): Pair<Reading<Float>, Reading<Int>> {
        fun direct(p: String) = try { File(p).readText() } catch (_: Exception) { "" }
        fun busy(read: (String) -> String) = Adreno.percent(read("$kgsl/gpu_busy_percentage")) ?: Adreno.ratio(read("$kgsl/gpubusy"))
        if (gpuPath == 2 && linked && !gpuTriedWithLink) gpuPath = -1
        if (gpuPath == -1) {
            gpuPath = if (busy(::direct) != null) 0 else if (linked && busy(Link::read) != null) 1 else 2
            gpuTriedWithLink = linked
        }
        if (gpuPath == 1 && !linked) { gpuPath = 2; gpuTriedWithLink = false }
        if (gpuPath == 2) {
            val why = if (gpuTriedWithLink) "HyperOS no deja leer la GPU ni con el enlace por ADB: haría falta root" else Vitals.LINK
            return Reading.unavailable<Float>(why) to Reading.unavailable(why)
        }
        val read: (String) -> String = if (gpuPath == 0) ::direct else Link::read
        val hz = read("$kgsl/gpuclk").trim().toLongOrNull()
        return (busy(read)?.let { Reading.measured(it, "Controlador Adreno") } ?: Reading.unavailable("Sin respuesta del controlador")) to
            (hz?.let { Reading.measured((it / 1_000_000).toInt(), "Controlador Adreno") } ?: Reading.unavailable("Sin respuesta del controlador"))
    }
}
