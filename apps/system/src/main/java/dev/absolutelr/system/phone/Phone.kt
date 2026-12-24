package dev.absolutelr.system.phone

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.res.Resources
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import dev.absolutelr.system.data.Curve
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.Order
import dev.absolutelr.system.link.Orders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What touching a button does today, with the permissions there are. It is shown on the button: nothing pretends to do more. */
enum class How {
    /** The thing itself. */ DIRECT,
    /** Opens the place of Android where it is done. */ OPENS,
    /** Needs a permission that the person can give; touching it goes to give it. */ ASKS,
}

@Immutable
data class Face(val on: Boolean = false, val how: How = How.DIRECT, val detail: String = "")

/** The phone right now. */
@Immutable
data class Now(
    val wifi: Face = Face(), val data: Face = Face(),
    val tiles: Map<Tile, Face> = emptyMap(),
    val brightness: Float = 0f, val auto: Boolean = false, val canBrightness: Boolean = false,
    val volume: Float = 0f,
    val battery: Int = -1, val charging: Boolean = false,
)

/**
 * Reads the phone and changes it, with the interfaces that Android gives to any app and, for what those do not allow, with the
 * bridge ([Link]). It only watches while the panel is open: closed, nothing of this is registered.
 */
class Phone(private val c: Context, private val scope: CoroutineScope, val modes: Modes) {
    private val wifi = c.getSystemService(WifiManager::class.java)
    private val net = c.getSystemService(ConnectivityManager::class.java)
    private val calls = c.getSystemService(TelephonyManager::class.java)
    private val places = c.getSystemService(LocationManager::class.java)
    private val audio = c.getSystemService(AudioManager::class.java)
    private val notes = c.getSystemService(NotificationManager::class.java)
    private val cameras = c.getSystemService(CameraManager::class.java)
    private val bluetooth: BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter
    private val nfc: NfcAdapter? = try { NfcAdapter.getDefaultAdapter(c) } catch (_: Throwable) { null }
    private val main = Handler(Looper.getMainLooper())

    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** What is waiting for Android to answer. */
    val busy: StateFlow<Set<String>> = _busy
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    private var hush: Job? = null

    // ------------------------------------------------------------ watching

    private val asks = Channel<Unit>(Channel.CONFLATED)
    private var reading: Job? = null
    private var caps: NetworkCapabilities? = null
    @Volatile private var lamp: String? = null
    /** Asked away from the main thread: when the phone has just started, the cameras take their time to answer, and the service is starting too. */
    private val lampFound = scope.launch(Dispatchers.IO) {
        lamp = try {
            cameras.cameraIdList.firstOrNull {
                val k = cameras.getCameraCharacteristics(it)
                k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && k.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (_: Exception) { null }
    }
    @Volatile private var lit = false

    private val news = object : BroadcastReceiver() {
        override fun onReceive(context: Context, i: Intent) {
            if (i.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                _now.update { it.copy(battery = level, charging = plugged) }
            } else ask()
            // HyperOS says that the mode changed before it finishes changing it
            if (i.action == Modes.NEWS || i.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) { later?.cancel(); later = scope.launch { delay(1000); ask(); delay(2000); ask() } }
        }
    }
    private var later: Job? = null
    private val eyes = object : ContentObserver(main) { override fun onChange(self: Boolean) = ask() }
    private val links = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, k: NetworkCapabilities) { caps = k; ask() }
        override fun onLost(n: Network) { caps = null; ask() }
    }
    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) { if (id == lamp) { lit = on; ask() } }
    }

    /** The panel and its preview inside the app watch at the same time: the last one that goes turns it off. */
    private var watching = 0

    fun watch() {
        watching++
        if (reading != null) return
        Link.refresh()
        reading = scope.launch(Dispatchers.Default) { for (x in asks) { val n = read(); _now.update { n.copy(battery = it.battery, charging = it.charging) } } }
        ask()
        ContextCompat.registerReceiver(c, news, IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Modes.NEWS)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
        (modes.watched + listOf(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), Settings.Global.getUriFor("mobile_data")))
            .forEach { c.contentResolver.registerContentObserver(it, false, eyes) }
        try { net.registerDefaultNetworkCallback(links, main) } catch (_: Exception) { }
        scope.launch { lampFound.join(); if (reading != null && lamp != null) { try { cameras.registerTorchCallback(torch, main) } catch (_: Exception) { }; ask() } }
        scope.launch { if (modes.tidy()) { say("Apagué un ahorro de Android que la versión 0.1 había dejado prendido por su cuenta."); ask() } }
    }

    fun unwatch() {
        if (watching > 0) watching--
        if (watching > 0) return
        val r = reading ?: return
        r.cancel(); reading = null; later?.cancel()
        caps = null // the network may be another one, or none, the next time; Android only speaks if there is one
        try { c.unregisterReceiver(news) } catch (_: Exception) { }
        c.contentResolver.unregisterContentObserver(eyes)
        try { net.unregisterNetworkCallback(links) } catch (_: Exception) { }
        cameras.unregisterTorchCallback(torch)
        hush?.cancel(); _message.value = null
    }

    private fun ask() { asks.trySend(Unit) }

    fun say(text: String, ms: Long = 4200) {
        _message.value = text
        hush?.cancel()
        hush = scope.launch { delay(ms); _message.value = null }
    }

    // ------------------------------------------------------------ reading

    val canWrite: Boolean get() = Settings.System.canWrite(c)
    val canQuiet: Boolean get() = notes.isNotificationPolicyAccessGranted
    private fun bridged() = if (Link.usable) How.DIRECT else How.OPENS

    fun wifiOn() = wifi.isWifiEnabled
    fun dataOn() = try { calls.isDataEnabled } catch (_: Exception) { Settings.Global.getInt(c.contentResolver, "mobile_data", 0) == 1 }
    @SuppressLint("MissingPermission") fun bluetoothOn() = try { bluetooth?.isEnabled == true } catch (_: Exception) { false }
    fun locationOn() = places.isLocationEnabled
    fun nfcOn() = try { nfc?.isEnabled == true } catch (_: Throwable) { false }
    fun planeOn() = Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    fun darkOn() = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    fun quietOn() = notes.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
    fun turns() = Settings.System.getInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    private fun systemInt(name: String, or: Int): Int = try { Resources.getSystem().run { getInteger(getIdentifier(name, "integer", "android")) } } catch (_: Exception) { or }
    /**
     * As low as Android lets it be written. What each phone declares as its minimum (config_screenBrightnessSettingMinimum) is not the
     * least that its screen gives, and on HyperOS the slider of the system goes below it. 1 is safe: the screen itself has a floor, and
     * Android never goes under it. 0 is not used, because for Android it means off.
     */
    private val darkest = 1
    private val declared = systemInt("config_screenBrightnessSettingMinimum", -1)
    private val brightest = systemInt("config_screenBrightnessSettingMaximum", 255)
    /** Some phones keep more steps than Android declares: if there is a higher value, that is the range. */
    @Volatile private var top = brightest
    fun brightnessRaw() = Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, darkest)
    val brightnessRange: String get() = "$darkest a $top" + if (declared > 1) "; el teléfono declara un mínimo de $declared" else ""

    private fun read(): Now {
        val k = caps
        val overWifi = k?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val direct = bridged()
        val raw = brightnessRaw().also { if (it > top) top = it }
        val loud = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val ring = audio.ringerMode
        val wifiOn = wifiOn()
        val dataOn = dataOn()
        val write = if (canWrite) How.DIRECT else How.ASKS
        val quiet = if (canQuiet) How.DIRECT else How.ASKS
        fun face(on: Boolean, how: How, yes: String = "Activado", no: String = "Desactivado") = Face(on, how, if (on) yes else no)
        return Now(
            wifi = Face(wifiOn, direct, if (!wifiOn) "Desactivado" else if (overWifi) wifiKind(k?.transportInfo as? WifiInfo) else "Sin conexión"),
            data = Face(dataOn, direct, if (planeOn()) "Modo avión" else if (dataOn) calls.networkOperatorName?.takeIf { it.isNotBlank() } ?: "Activado" else "Desactivado"),
            tiles = buildMap {
                put(Tile.BLUETOOTH, face(bluetoothOn(), direct))
                put(Tile.TORCH, face(lit, How.DIRECT, "Encendida", "Apagada"))
                put(Tile.LOCATION, face(locationOn(), direct))
                put(Tile.ROTATION, face(turns(), write, "Automático", "Fijo"))
                put(Tile.QUIET, face(quietOn(), quiet))
                put(Tile.SOUND, Face(ring != AudioManager.RINGER_MODE_NORMAL, quiet, when (ring) { AudioManager.RINGER_MODE_SILENT -> "Silencio"; AudioManager.RINGER_MODE_VIBRATE -> "Vibrar"; else -> "Sonido" }))
                put(Tile.SAVER, if (modes.extreme) Face(true, How.OPENS, "Ahorro extremo") else face(modes.saver, direct))
                if (modes.native) put(Tile.PERFORMANCE, face(modes.performance, direct))
                put(Tile.PLANE, face(planeOn(), direct))
                if (nfc != null) put(Tile.NFC, face(nfcOn(), direct))
                put(Tile.DARK, face(darkOn(), direct))
                put(Tile.HOTSPOT, Face(false, How.OPENS, "Abre sus ajustes"))
                put(Tile.SHOT, Face(false, How.DIRECT, "Sacar una captura"))
                put(Tile.LOCK, Face(false, How.DIRECT, "Bloquear la pantalla"))
                recorder?.let { put(Tile.RECORD, Face(false, if (it.button != null) direct else How.OPENS, "El de Xiaomi")) }
                if (installed(GAMING)) put(Tile.GAMING, Face(false, How.DIRECT, "Abrir"))
                if (installed(CENTER)) put(Tile.CENTER, Face(false, How.DIRECT, "Abrir"))
                if (lamp == null) remove(Tile.TORCH)
            },
            brightness = Curve.toSlider(raw, darkest, top),
            auto = Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            canBrightness = canWrite,
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / loud,
        )
    }

    /** Android only tells the name of the network to apps with the location permission. This does not ask for it, and says what it can know. */
    private fun wifiKind(i: WifiInfo?): String {
        if (i == null) return "Conectado"
        val gen = when (i.wifiStandard) { 4 -> "Wi‑Fi 4"; 5 -> "Wi‑Fi 5"; 6 -> "Wi‑Fi 6"; 8 -> "Wi‑Fi 7"; else -> null }
        val band = when (i.frequency) { in 2400..2500 -> "2,4 GHz"; in 5150..5895 -> "5 GHz"; in 5925..7125 -> "6 GHz"; else -> null }
        return listOfNotNull(gen, band).joinToString(" · ").ifEmpty { "Conectado" }
    }

    /** The recorder that the phone brings, as the phone itself declares it: [button] is the one of its panel, [screens] what can be opened. */
    class Recorder(val button: String?, val screens: List<Intent>)

    private val recorder: Recorder? by lazy {
        val m = c.packageManager
        val from = Intent("android.service.quicksettings.action.QS_TILE").setPackage(Orders.RECORDER)
        try {
            m.getPackageInfo(Orders.RECORDER, 0)
            val button = m.queryIntentServices(from, 0).firstOrNull()?.serviceInfo?.name
            // its settings, that any button of the panel may declare, and its own screen if it has one
            val screens = listOfNotNull(
                m.queryIntentActivities(Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").setPackage(Orders.RECORDER), 0).firstOrNull { it.activityInfo.exported }
                    ?.let { Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").setClassName(Orders.RECORDER, it.activityInfo.name) },
                m.getLaunchIntentForPackage(Orders.RECORDER),
            )
            Recorder(button, screens)
        } catch (_: Exception) { null }
    }
    val recorderScreens: List<Intent> get() = recorder?.screens.orEmpty()
    /** For the report of the phone: what was found, without deciding anything. */
    val recorderFound: String get() = recorder?.let { "botón ${it.button ?: "no declarado"}, ${it.screens.size} pantallas" } ?: "no está"

    /** Touches the button of Xiaomi. Whether it is recording is only known by its own notice: here it is said only if the order was refused. */
    fun record(otherwise: () -> Unit) {
        val order = recorder?.button?.let(Orders::recorder)
        if (order == null || !Link.usable) { otherwise(); return }
        scope.launch {
            delay(450) // the panel leaves first: it must not be in the video
            if (!Link.run(order)) otherwise()
        }
    }

    fun installed(pkg: String) = c.packageManager.getLaunchIntentForPackage(pkg) != null

    // ------------------------------------------------------------ changing

    private val wanted = Channel<Int>(Channel.CONFLATED)
    init { scope.launch(Dispatchers.IO) { for (v in wanted) try { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, v) } catch (_: Exception) { } } }

    fun brightness(slider: Float) { if (canWrite) wanted.trySend(Curve.toSetting(slider, darkest, top)) }

    fun auto(on: Boolean) { try { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, if (on) 1 else 0) } catch (_: Exception) { } }

    fun volume(v: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val step = (v * max + 0.5f).toInt().coerceIn(0, max)
        if (step != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) } catch (_: SecurityException) { }
    }

    fun torch() {
        val id = lamp ?: return
        try { cameras.setTorchMode(id, !lit) } catch (_: Exception) { say("La cámara está usando la linterna.") }
    }

    fun turn() { try { Settings.System.putInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (turns()) 0 else 1) } catch (_: Exception) { } }

    // a refusal here must not close the app: the service would go with it
    fun quiet() { try { notes.setInterruptionFilter(if (quietOn()) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY) } catch (_: SecurityException) { refused() } }
    private fun refused() = say("HyperOS no aceptó el cambio. Mantené apretado el botón para hacerlo en su pantalla.")

    /** Sound, vibration, silence, and round again. */
    fun ring() {
        val next = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        try { audio.ringerMode = next } catch (_: SecurityException) { refused() }
    }

    /** Through the bridge. It is only taken as done when Android itself says that it changed. */
    fun order(id: String, order: Order, isOn: () -> Boolean) {
        if (id in _busy.value) return
        val want = !isOn()
        _busy.update { it + id }
        scope.launch {
            val done = try {
                withContext(Dispatchers.Default) { order.of(want).any { Link.run(it) && settled(want, isOn) } }
            } finally { _busy.update { it - id } }
            ask()
            if (!done) say(if (Link.usable) "HyperOS no aceptó el cambio. Mantené apretado el botón para hacerlo en su pantalla." else "Shizuku se detuvo. Mantené apretado el botón para hacerlo en su pantalla.")
        }
    }

    /**
     * One of the battery modes. The button waits lit around its edge until HyperOS itself says that it changed; if it does not, it
     * says why and [otherwise] opens the screen of Xiaomi: it never shows as done something that is not.
     */
    fun mode(t: Tile, otherwise: () -> Unit) {
        if (t.id in _busy.value) return
        val fast = t == Tile.PERFORMANCE
        val want = !(if (fast) modes.performance else modes.saver)
        _busy.update { it + t.id }
        scope.launch {
            val o = try { withContext(Dispatchers.Default) { if (fast) modes.performance(want) else modes.saver(want) } } finally { _busy.update { it - t.id } }
            ask()
            if (o.done) { _changed.value++; return@launch }
            val name = if (fast) "el modo rendimiento" else "el ahorro de batería"
            when {
                !Link.usable -> say("Shizuku se detuvo. Abro la pantalla de Xiaomi.")
                o.denied -> say("HyperOS no deja que Shizuku cambie $name. Activá «Depuración USB (ajustes de seguridad)» en Opciones de desarrollador.", 7000)
                o.way != null -> say("HyperOS volvió atrás $name: lo hace con batería baja, calor u otro modo activo.", 6000)
                else -> say("HyperOS no aceptó cambiar $name desde afuera. Abro su pantalla.")
            }
            if (!o.denied && o.way == null) { delay(1400); otherwise() }
        }
    }

    private val _changed = MutableStateFlow(0)
    /** Goes up each time that a battery mode really changed from here. */
    val changed: StateFlow<Int> = _changed

    private suspend fun settled(want: Boolean, isOn: () -> Boolean): Boolean {
        repeat(20) { if (isOn() == want) return true; delay(150) }
        return false
    }

    companion object {
        const val GAMING = "dev.absolutelr.gaming"
        const val CENTER = "dev.absolutelr.center"
    }
}
