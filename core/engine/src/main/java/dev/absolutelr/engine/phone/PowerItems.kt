package dev.absolutelr.engine.phone

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal

/** What works while nobody looks, and how much. */
class PowerItems(private val app: Context, private val hands: Hands) {
    private val r = app.contentResolver
    private val power = app.getSystemService(PowerManager::class.java)
    private val developer = listOf(Route(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Route(Settings.ACTION_SETTINGS))
    private val battery = listOf(Route(Settings.ACTION_BATTERY_SAVER_SETTINGS), Route(Settings.ACTION_SETTINGS))
    /** HyperOS keeps its modes in the settings of the system, and its own panel looks there (LR System, phone/Modes.kt). Null: this phone does not have them. */
    private fun mode(key: String): Boolean? = try { Settings.System.getString(r, key)?.toIntOrNull()?.let { it == 1 } } catch (_: Exception) { null }
    private val native: Boolean get() = Build.MANUFACTURER.equals("Xiaomi", true) && mode(SAVE) != null
    private fun wait(ms: Long, done: () -> Boolean): Boolean { val end = SystemClock.uptimeMillis() + ms; while (!done()) { if (SystemClock.uptimeMillis() > end) return false; Thread.sleep(60) }; return true }

    private fun flag(id: String, title: String, place: Place, note: String, words: List<String>, signal: Signal, permit: Permit, official: List<Route>, here: () -> Boolean = { true }, patience: Long = 1500, lasting: (Boolean) -> Boolean = { it }, read: () -> Boolean?, write: (Boolean) -> Unit) =
        Setting(id = id, title = title, place = place, words = words, control = Control.Switch, signals = setOf(signal), code = Code.FLAG, read = read, write = write, text = { if (it) "Activado" else "Desactivado" }, always = permit, note = note, here = here, patience = patience, lasting = lasting, official = official)
    private fun global(id: String, title: String, place: Place, note: String, words: List<String>, signal: Signal, key: String, usual: Boolean) =
        flag(id, title, place, note, words, signal, Permit.DEEP, developer, read = { Settings.Global.getString(r, key)?.let { it == "1" } ?: usual }, write = { hands.put(Hands.Table.GLOBAL, key, if (it) "1" else "0") })

    // ------------------------------------------------------------ modes

    private fun little(): Boolean = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { b -> b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0 && b.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) <= 30 } == true
    private val saver = flag(
        "power.saver", "Ahorro de batería", Place.BATTERY, "Frena el fondo, el procesador y algunos efectos", listOf("economizar", "bajo consumo"), Signal.POWER, if (Build.MANUFACTURER.equals("Xiaomi", true)) Permit.LINK else Permit.DEEP, battery, patience = 3000,
        // on with little charge left: HyperOS or the person did it because of that, and it goes off with the cable. Months later nobody wants it back
        lasting = { on -> on && !little() },
        // with the cable in, Android keeps the switch on and does not save: what is written counts too, or it would come back when it is unplugged
        read = { if (native) mode(SAVE) else power.isPowerSaveMode || Settings.Global.getString(r, "low_power") == "1" },
        write = { want ->
            if (native) {
                hands.put(Hands.Table.SYSTEM, SAVE, if (want) "1" else "0")
                // HyperOS takes the saver of Android with it; if it does not, one is never left without the other
                if (!wait(1500) { power.isPowerSaveMode == want }) hands.run("cmd", "power", "set-mode", if (want) "1" else "0")
            } else hands.put(Hands.Table.GLOBAL, "low_power", if (want) "1" else "0")
        },
    )
    private val fast = flag(
        "power.fast", "Modo rendimiento de HyperOS", Place.BATTERY, "Más velocidad, más calor y más consumo. Lo decide Xiaomi: LR no toca frecuencias", listOf("velocidad", "potencia", "juegos"), Signal.POWER, Permit.LINK, battery, here = { native && mode(FAST) != null }, patience = 3000,
        read = { mode(FAST) },
        write = { want ->
            if (want && mode(SAVE) == true) hands.put(Hands.Table.SYSTEM, SAVE, "0") // one excludes the other, also in the panel of Xiaomi
            hands.put(Hands.Table.SYSTEM, FAST, if (want) "1" else "0")
            if (mode(BALANCED) != null) { Thread.sleep(300); if (mode(FAST) == want && mode(BALANCED) == want) hands.put(Hands.Table.SYSTEM, BALANCED, if (want) "0" else "1") }
        },
    )

    // ------------------------------------------------------------ what works behind

    private val adaptive = global("power.adaptive", "Batería adaptable", Place.BATTERY, "Android aprende qué apps usás poco y las frena", listOf("adaptativa", "aprende"), Signal.POWER, "adaptive_battery_management_enabled", true)
    private val standby = global("power.standby", "Espera de apps", Place.BATTERY, "Las que no usás trabajan de fondo cada tanto, y no cuando quieren", listOf("standby", "reposo", "segundo plano"), Signal.POWER, "app_standby_enabled", true)
    private val data = global("radio.data", "Datos móviles siempre listos", Place.NETWORK, "Con Wi‑Fi, mantiene la antena despierta para cambiar más rápido", listOf("siempre activos", "antena", "4g", "5g"), Signal.RADIO, "mobile_data_always_on", true)
    private val ble = global("radio.ble", "Buscar Bluetooth estando apagado", Place.NETWORK, "Ayuda a la ubicación, y gasta", listOf("escaneo", "búsqueda", "ubicación"), Signal.RADIO, "ble_scan_always_enabled", false)
    private val wifi = flag(
        "radio.wifi", "Buscar Wi‑Fi estando apagado", Place.NETWORK, "Ayuda a la ubicación, y gasta", listOf("escaneo", "búsqueda", "ubicación"), Signal.RADIO, Permit.LINK, listOf(Route(Settings.ACTION_LOCATION_SOURCE_SETTINGS)),
        // Android itself answers here: the setting with this name is no longer where it is kept
        read = { @Suppress("DEPRECATION") app.getSystemService(WifiManager::class.java)?.isScanAlwaysAvailable }, write = { hands.run("cmd", "wifi", "set-scan-always-available", if (it) "enabled" else "disabled") },
    )

    val all: List<Item> = listOf(saver, fast, adaptive, standby, wifi, ble, data)

    companion object {
        const val SAVE = "POWER_SAVE_MODE_OPEN"
        const val FAST = "POWER_PERFORMANCE_MODE_OPEN"
        private const val BALANCED = "POWER_BALANCED_MODE_OPEN"
        val watched = listOf(SAVE, FAST, BALANCED, "POWER_SUPERSAVE_MODE_OPEN")
    }
}
