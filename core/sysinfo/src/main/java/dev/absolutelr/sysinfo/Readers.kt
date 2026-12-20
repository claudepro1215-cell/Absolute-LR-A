package dev.absolutelr.sysinfo

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.view.Display
import java.io.File

/**
 * Readers for what an ordinary (non-root, non-system) app may read on Android 15–17.
 * Every reader is cheap (no binder storms, no shell), safe to call every 1–2 s from
 * a background thread, and never throws: failures become [Quality.UNAVAILABLE].
 */
internal object SysFs {
    fun read(path: String): String? = try {
        File(path).readText().trim().ifEmpty { null }
    } catch (_: Exception) { // IOException, SecurityException (SELinux denial surfaces as EACCES)
        null
    }
}

// ------------------------------------------------------------------ battery

data class BatterySnapshot(
    val levelPercent: Reading<Int>,
    val status: Reading<String>,
    val source: Reading<String>,
    val temperatureC: Reading<Float>,
    val voltageMv: Reading<Int>,
    val currentMa: Reading<Int>,
    val powerW: Reading<Float>,
    val chargeMah: Reading<Int>,
    val cycleCount: Reading<Int>,
    val health: Reading<String>,
)

class BatteryReader(context: Context) {
    private val app = context.applicationContext
    private val bm = app.getSystemService(BatteryManager::class.java)

    fun read(): BatterySnapshot {
        // Sticky broadcast: passing a null receiver just returns the last value, registers nothing.
        val i: Intent? = try {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val none = "Sin datos del servicio de batería"

        val level = i?.let {
            val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (l >= 0 && s > 0) Reading.measured(l * 100 / s) else null
        } ?: Reading.unavailable(none)

        val status = i?.let {
            when (it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Cargando"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "Descargando"
                BatteryManager.BATTERY_STATUS_FULL -> "Completa"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Conectada, sin cargar"
                else -> null
            }
        }?.let { Reading.measured(it) } ?: Reading.unavailable(none)

        val source = i?.let {
            when (it.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)) {
                0 -> "Batería"
                BatteryManager.BATTERY_PLUGGED_AC -> "Cargador"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Inalámbrica"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "Base"
                else -> null
            }
        }?.let { Reading.measured(it) } ?: Reading.unavailable(none)

        val temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }
            ?.let { Reading.measured(it / 10f) } ?: Reading.unavailable(none)

        val voltage = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
            ?.takeIf { it > 0 }
            ?.let { if (it < 100) it * 1000 else it } // a few drivers report volts
            ?.let { Reading.measured(it) } ?: Reading.unavailable(none)

        val currentUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val current = if (currentUa == null || currentUa == Int.MIN_VALUE) {
            Reading.unavailable("El fuel gauge no expone corriente")
        } else {
            Reading.measured(
                currentUa / 1000,
                "Positivo = entra a la batería (convención de Android). Signo y unidad dependen del driver: validar en diting.",
            )
        }

        val power = if (current.isAvailable && voltage.isAvailable) {
            Reading.estimated(voltage.value!! / 1000f * current.value!! / 1000f, "V × I")
        } else {
            Reading.unavailable("Requiere tensión y corriente")
        }

        val counter = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val charge = if (counter == null || counter == Int.MIN_VALUE || counter <= 0) {
            Reading.unavailable("Contador de carga no expuesto")
        } else {
            Reading.measured(counter / 1000, "Carga restante según el fuel gauge")
        }

        // BatteryManager.EXTRA_CYCLE_COUNT (API 34); literal keeps minSdk 33 lint-clean.
        val cycles = i?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)
            ?.takeIf { it >= 0 }
            ?.let { Reading.measured(it) } ?: Reading.unavailable("No expuesto por el HAL de salud")

        val health = i?.let {
            when (it.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Buena"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentada"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Agotada"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensión"
                BatteryManager.BATTERY_HEALTH_COLD -> "Fría"
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falla no especificada"
                else -> null
            }
        }?.let { Reading.measured(it, "Estado general del HAL, no porcentaje de capacidad") }
            ?: Reading.unavailable("Desconocido")

        return BatterySnapshot(level, status, source, temp, voltage, current, power, charge, cycles, health)
    }
}

// ------------------------------------------------------------------ thermal

enum class ThermalLevel(val label: String) {
    NONE("Normal"), LIGHT("Leve"), MODERATE("Moderado"), SEVERE("Severo"),
    CRITICAL("Crítico"), EMERGENCY("Emergencia"), SHUTDOWN("Apagado inminente"),
}

data class ThermalZone(val name: String, val tempC: Float)

data class ThermalSnapshot(
    val level: Reading<ThermalLevel>,
    val headroom: Reading<Float>,
    val zones: Reading<List<ThermalZone>>,
)

class ThermalReader(context: Context) {
    private val pm = context.applicationContext.getSystemService(PowerManager::class.java)
    private var lastHeadroomAt = 0L
    private var lastHeadroom = Float.NaN

    fun read(): ThermalSnapshot {
        val level = pm?.let {
            ThermalLevel.entries.getOrNull(it.currentThermalStatus)
        }?.let { Reading.measured(it, "Estado del Thermal HAL") } ?: Reading.unavailable("PowerManager no disponible")

        // getThermalHeadroom returns NaN if called more than ~once per second; cache it.
        val now = SystemClock.elapsedRealtime()
        if (pm != null && now - lastHeadroomAt >= 1_100L) {
            lastHeadroom = pm.getThermalHeadroom(10)
            lastHeadroomAt = now
        }
        val headroom = if (lastHeadroom.isNaN()) {
            Reading.unavailable("El HAL térmico no da pronóstico (o se consultó muy seguido)")
        } else {
            Reading.estimated(lastHeadroom, "Pronóstico a 10 s. 1,0 = umbral de throttling severo")
        }

        return ThermalSnapshot(level, headroom, readZones())
    }

    private fun readZones(): Reading<List<ThermalZone>> {
        val dirs = File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }
        if (dirs.isNullOrEmpty()) return Reading.unavailable("Zonas térmicas bloqueadas para apps sin root")
        val zones = dirs.mapNotNull { d ->
            val type = SysFs.read("${d.path}/type") ?: return@mapNotNull null
            val t = SysFs.read("${d.path}/temp")?.let(Parsers::parseZoneTempC) ?: return@mapNotNull null
            if (t < -40f || t > 150f) null else ThermalZone(type, t)
        }
        if (zones.isEmpty()) return Reading.unavailable("Zonas térmicas bloqueadas por SELinux para apps sin root")
        val interesting = zones.filter { z ->
            listOf("cpu", "gpu", "batt", "skin", "xo", "quiet", "conn", "pa", "camera").any { z.name.contains(it, ignoreCase = true) }
        }.ifEmpty { zones }
        return Reading.measured(interesting.sortedBy { it.name }.take(16))
    }
}

// ------------------------------------------------------------------ memory & storage

data class MemorySnapshot(
    val totalBytes: Reading<Long>,
    val availableBytes: Reading<Long>,
    val lowMemory: Reading<Boolean>,
    val swapTotalBytes: Reading<Long>,
    val swapFreeBytes: Reading<Long>,
)

class MemoryReader(context: Context) {
    private val am = context.applicationContext.getSystemService(ActivityManager::class.java)

    fun read(): MemorySnapshot {
        val mi = ActivityManager.MemoryInfo()
        val ok = try {
            am?.getMemoryInfo(mi); am != null
        } catch (_: Exception) {
            false
        }
        val meminfo = SysFs.read("/proc/meminfo")?.let(Parsers::parseMeminfo).orEmpty()
        val swapTotal = meminfo["SwapTotal"]
        val swapFree = meminfo["SwapFree"]
        val swapNote = "ZRAM en Android"
        return MemorySnapshot(
            totalBytes = if (ok) Reading.measured(mi.totalMem) else Reading.unavailable("ActivityManager no respondió"),
            availableBytes = if (ok) Reading.measured(mi.availMem, "Incluye caché recuperable") else Reading.unavailable("ActivityManager no respondió"),
            lowMemory = if (ok) Reading.measured(mi.lowMemory) else Reading.unavailable("ActivityManager no respondió"),
            swapTotalBytes = swapTotal?.let { Reading.measured(it * 1024, swapNote) } ?: Reading.unavailable("/proc/meminfo no legible"),
            swapFreeBytes = swapFree?.let { Reading.measured(it * 1024, swapNote) } ?: Reading.unavailable("/proc/meminfo no legible"),
        )
    }
}

data class StorageSnapshot(val totalBytes: Reading<Long>, val availableBytes: Reading<Long>)

class StorageReader {
    fun read(): StorageSnapshot = try {
        val fs = StatFs(Environment.getDataDirectory().path)
        StorageSnapshot(Reading.measured(fs.totalBytes), Reading.measured(fs.availableBytes))
    } catch (e: Exception) {
        StorageSnapshot(Reading.unavailable(e.message ?: "StatFs falló"), Reading.unavailable("StatFs falló"))
    }
}

// ------------------------------------------------------------------ CPU / GPU

data class CpuCluster(
    val cpus: List<Int>,
    val curMhz: Int?,
    val minMhz: Int?,
    val maxMhz: Int?,
    val governor: String?,
)

data class CpuSnapshot(
    val soc: String,
    val clusters: Reading<List<CpuCluster>>,
    val usagePercent: Reading<Float>,
)

class CpuReader {
    private val soc = "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim()

    fun read(): CpuSnapshot {
        val policies = File("/sys/devices/system/cpu/cpufreq")
            .listFiles { f -> f.name.startsWith("policy") }
            ?.sortedBy { it.name.removePrefix("policy").toIntOrNull() ?: Int.MAX_VALUE }
            .orEmpty()
        val clusters = policies.map { p ->
            fun mhz(name: String) = SysFs.read("${p.path}/$name")?.toLongOrNull()?.let(Parsers::khzToMhz)
            CpuCluster(
                cpus = SysFs.read("${p.path}/related_cpus")?.let(Parsers::parseCpuList).orEmpty(),
                curMhz = mhz("scaling_cur_freq"),
                minMhz = mhz("cpuinfo_min_freq"),
                maxMhz = mhz("cpuinfo_max_freq"),
                governor = SysFs.read("${p.path}/scaling_governor"),
            )
        }
        val readable = clusters.any { it.curMhz != null }
        return CpuSnapshot(
            soc = soc,
            clusters = if (readable) Reading.measured(clusters, "cpufreq sysfs") else Reading.unavailable("cpufreq no legible en este build"),
            usagePercent = Reading.unavailable("/proc/stat está restringido a apps desde Android 8"),
        )
    }
}

data class GpuSnapshot(val model: Reading<String>, val curMhz: Reading<Int>, val busyPercent: Reading<Int>)

class GpuReader {
    private val base = "/sys/class/kgsl/kgsl-3d0"

    fun read(): GpuSnapshot {
        val denied = "Bloqueado para apps sin root (kgsl). Previsto: helper con root opcional"
        val model = SysFs.read("$base/gpu_model")?.let { Reading.measured(it) } ?: Reading.unavailable(denied)
        val mhz = SysFs.read("$base/gpuclk")?.toLongOrNull()?.let { Reading.measured((it / 1_000_000L).toInt()) }
            ?: Reading.unavailable(denied)
        val busy = SysFs.read("$base/gpu_busy_percentage")?.filter { it.isDigit() }?.toIntOrNull()
            ?.let { Reading.measured(it) } ?: Reading.unavailable(denied)
        return GpuSnapshot(model, mhz, busy)
    }
}

// ------------------------------------------------------------------ display & device

data class DisplaySnapshot(
    val currentHz: Reading<Float>,
    val supportedHz: Reading<List<Float>>,
    val resolution: Reading<String>,
)

class DisplayReader(context: Context) {
    private val dm = context.applicationContext.getSystemService(DisplayManager::class.java)

    fun read(): DisplaySnapshot {
        val d: Display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return DisplaySnapshot(Reading.unavailable("Sin display"), Reading.unavailable("Sin display"), Reading.unavailable("Sin display"))
        val mode = d.mode
        val rates = d.supportedModes
            .filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
            .map { it.refreshRate }
            .distinct()
            .sorted()
        return DisplaySnapshot(
            currentHz = Reading.measured(d.refreshRate, "Tasa que el sistema eligió ahora (cambia con el contenido)"),
            supportedHz = Reading.measured(rates),
            resolution = Reading.measured("${mode.physicalWidth} × ${mode.physicalHeight}"),
        )
    }
}

data class DeviceSnapshot(
    val model: String,
    val codename: String,
    val soc: String,
    val android: String,
    val securityPatch: String,
    val build: String,
    val kernel: String,
)

object DeviceInfo {
    fun read() = DeviceSnapshot(
        model = "${Build.MANUFACTURER} ${Build.MODEL}",
        codename = Build.DEVICE,
        soc = "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}",
        android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        securityPatch = Build.VERSION.SECURITY_PATCH,
        build = Build.DISPLAY,
        kernel = System.getProperty("os.version") ?: "?",
    )
}

// ------------------------------------------------------------------ aggregate

data class SystemSnapshot(
    val atMillis: Long,
    val battery: BatterySnapshot,
    val thermal: ThermalSnapshot,
    val memory: MemorySnapshot,
    val storage: StorageSnapshot,
    val cpu: CpuSnapshot,
    val gpu: GpuSnapshot,
    val display: DisplaySnapshot,
)

/** One object per consumer; keeps reader state (e.g. the headroom cache). Call from a background thread. */
class SystemReader(context: Context) {
    private val battery = BatteryReader(context)
    private val thermal = ThermalReader(context)
    private val memory = MemoryReader(context)
    private val storage = StorageReader()
    private val cpu = CpuReader()
    private val gpu = GpuReader()
    private val display = DisplayReader(context)

    fun snapshot() = SystemSnapshot(
        atMillis = System.currentTimeMillis(),
        battery = battery.read(),
        thermal = thermal.read(),
        memory = memory.read(),
        storage = storage.read(),
        cpu = cpu.read(),
        gpu = gpu.read(),
        display = display.read(),
    )
}
