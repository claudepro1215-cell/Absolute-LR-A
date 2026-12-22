package dev.absolutelr.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import dev.absolutelr.camera.diag.Perf
import dev.absolutelr.camera.phone.BarLog
import dev.absolutelr.camera.phone.BarService
import dev.absolutelr.camera.phone.PhonePhoto
import dev.absolutelr.camera.process.DevelopQueue
import dev.absolutelr.camera.process.FusionNative
import dev.absolutelr.camera.store.CameraSettingsStore
import dev.absolutelr.camera.store.PhotoEngine
import dev.absolutelr.camera.ui.CameraApp
import dev.absolutelr.camera.ui.HoleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class CameraActivity : ComponentActivity(), SensorEventListener {
    lateinit var controller: CameraController
        private set

    /** Volume keys take the photo. The value is the time of the key press. */
    val shutterKeys = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    /** Degrees that icons have to turn to stay upright. The layout itself never moves. */
    val lean = MutableStateFlow(0f)
    /** How far from level the phone is held, in degrees. Null when it points up or down. */
    @Volatile var roll: Float? = null
        private set
    private var held = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) Perf.notACold()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        // the interface moves at the highest rate of the screen; the camera has its own rate
        runCatching {
            val d = display ?: return@runCatching
            val now = d.mode
            d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate }?.let { m -> window.attributes = window.attributes.apply { preferredDisplayModeId = m.modeId } }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply { hide(WindowInsetsCompat.Type.statusBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        // loading the native library takes some ms: it starts together with the camera, not before
        lifecycleScope.launch(Dispatchers.Default) { runCatching { FusionNative.cores() } }
        controller = CameraController(this, this, CameraSettingsStore(applicationContext))
        attend(intent)
        // the camera starts opening before the first frame of the interface is drawn
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) controller.show()
        setContent { HoleTheme { CameraApp(this) } }
        // photos that a crash left half way are finished now, once the viewfinder is running: until then every core belongs to opening the camera
        lifecycleScope.launch(Dispatchers.IO) {
            withTimeoutOrNull(20_000) { controller.ui.first { it.ready } }
            delay(2500)
            val n = DevelopQueue.get(applicationContext).recover()
            if (n > 0) controller.say(if (n == 1) "Terminando de revelar una foto que quedó pendiente" else "Terminando de revelar $n fotos que quedaron pendientes")
        }
    }

    /** What the bar over the phone's camera asks for: a photo next to one just taken there, or this app with an engine chosen. */
    private fun attend(i: Intent?) {
        val e = PhotoEngine.of(i?.getStringExtra(OPEN_ENGINE)) ?: return
        val photo = i?.getStringExtra(ALONGSIDE)
        i?.removeExtra(OPEN_ENGINE); i?.removeExtra(ALONGSIDE)   // once: turning back to the app must not repeat it
        if (photo == null) {
            if (e != controller.settings.current.engine) { controller.settings.update { it.copy(engine = e) }; if (started) controller.settingsNeedReopen() }
            return
        }
        val uri = Uri.parse(photo)
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        controller.useEngine(e)
        lifecycleScope.launch {
            controller.say("${e.label}: quieto un segundo…")
            val t0 = SystemClock.elapsedRealtime()
            val p = withContext(Dispatchers.IO) { PhonePhoto.read(this@CameraActivity, uri) }
            val why = if (p == null) "no se pudo leer la foto" else withTimeoutOrNull(30_000) { controller.alongside(p, e) ?: "" } ?: "la cámara tardó demasiado"
            BarLog.add("${e.label}: ${why?.ifEmpty { "ráfaga tomada" }} en ${SystemClock.elapsedRealtime() - t0} ms · original ${p?.focalMm ?: "?"} mm, zoom ${p?.digitalZoom ?: "?"}, 35 mm ${p?.focal35 ?: "?"}, Live ${if (p?.live == true) "sí" else "no"} · flujos ${controller.engine.state.value.plan?.name}")
            BarService.say(if (!why.isNullOrEmpty()) "Quedó la original: $why" else if (p?.live == true) "${e.label} en camino, como foto fija. La Live original queda intacta" else "${e.label} en camino. La original ya está guardada")
            controller.useEngine(null)
            moveTaskToBack(true)
        }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); attend(i) }

    override fun onStart() {
        super.onStart()
        BarService.onScreen.value = true
        if (started && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED && covered.not()) controller.show()
        started = true
        controller.welcomeBack()
        val m = getSystemService(SensorManager::class.java)
        m.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    private var started = false
    /** Another page of the app is over the camera: coming back to the app must not start it. */
    var covered = false

    override fun onStop() {
        BarService.onScreen.value = false
        getSystemService(SensorManager::class.java).unregisterListener(this)
        controller.hide()
        super.onStop()
    }

    companion object {
        /** Engine to work with, by name. */
        const val OPEN_ENGINE = "dev.absolutelr.camera.ENGINE"
        /** Address of a photo that the phone's camera app has just taken: take ours of the same scene and go back. */
        const val ALONGSIDE = "dev.absolutelr.camera.ALONGSIDE"
    }

    override fun onDestroy() { controller.release(); super.onDestroy() }

    override fun onSensorChanged(e: SensorEvent) {
        val x = e.values[0]
        val y = e.values[1]
        if (hypot(x, y) < 3f) { roll = null; return }
        val a = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()  // 0 = upright, 90 = left side down
        val q = when { abs(a) < 35 -> 0; a in 55f..125f -> 90; a in -125f..-55f -> -90; abs(a) > 145 -> 180; else -> held }
        if (q != held) {
            held = q
            controller.setRotation(when (q) { 90 -> Surface.ROTATION_90; -90 -> Surface.ROTATION_270; 180 -> Surface.ROTATION_180; else -> Surface.ROTATION_0 })
            lean.value = q.toFloat()
        }
        roll = a - q
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) {
            if (e.repeatCount == 0) shutterKeys.tryEmit(SystemClock.elapsedRealtimeNanos() - (SystemClock.uptimeMillis() - e.eventTime) * 1_000_000L)
            return true
        }
        return super.onKeyDown(code, e)
    }
}
