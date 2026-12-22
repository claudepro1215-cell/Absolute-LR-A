package dev.absolutelr.camera

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.DngCreator
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.absolutelr.camera.ai.NeuralEngine
import dev.absolutelr.camera.capture.CameraEngine
import dev.absolutelr.camera.capture.CapturedShot
import dev.absolutelr.camera.capture.EngineState
import dev.absolutelr.camera.capture.FlashSetting
import dev.absolutelr.camera.capture.Lens
import dev.absolutelr.camera.capture.ProSettings
import dev.absolutelr.camera.capture.ShotKind
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.capture.ViewfinderGone
import dev.absolutelr.camera.capture.WbPreset
import dev.absolutelr.camera.diag.HighRes
import dev.absolutelr.camera.diag.Perf
import dev.absolutelr.camera.diag.SensorExplorer
import dev.absolutelr.camera.live.LiveEncoder
import dev.absolutelr.camera.phone.ExtensionShot
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.phone.PhonePhoto
import dev.absolutelr.camera.preview.PreviewMeter
import dev.absolutelr.camera.preview.SubjectTracker
import dev.absolutelr.camera.preview.ViewfinderView
import dev.absolutelr.camera.process.DevelopQueue
import dev.absolutelr.camera.process.EngineParams
import dev.absolutelr.camera.process.FusionNative
import dev.absolutelr.camera.process.ShotSpec
import dev.absolutelr.camera.store.AiMode
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.CameraSettingsStore
import dev.absolutelr.camera.store.Look
import dev.absolutelr.camera.store.MediaWriter
import dev.absolutelr.camera.store.PhotoAspect
import dev.absolutelr.camera.store.PhotoEngine
import dev.absolutelr.camera.store.ViewfinderPriority
import dev.absolutelr.camera.video.CameraXBackend
import dev.absolutelr.camera.video.VideoBackend
import dev.absolutelr.camera.video.VideoEngine
import dev.absolutelr.camera.video.VideoModes
import dev.absolutelr.camera.video.VideoState
import dev.absolutelr.media.ExifBlock
import dev.absolutelr.media.MotionPhoto
import dev.absolutelr.media.ShotExif
import dev.absolutelr.media.ShotHistory
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the mode carousel offers. Every entry captures or develops in a different way (see [ShotPlanner] and [CameraController.paramsFor]). */
enum class LrMode(val label: String, val hint: String, val kind: ShotKind?) {
    NIGHT("NOCHE", "Exposiciones tan largas como permita tu pulso, fusionadas", ShotKind.NIGHT),
    HDR("HDR", "Tomas cortas para las luces y sombras abiertas", ShotKind.HDR),
    DETAIL("DETALLE", "Más cuadros para la textura fina", ShotKind.DETAIL),
    PHOTO("FOTO", "Elige sola la estrategia según luz y movimiento", ShotKind.AUTO),
    LIVE("LIVE", "Foto con el movimiento de antes y después", ShotKind.LIVE),
    MP50("50 MP", "Más resolución", ShotKind.SUPER),
    MP200("200 MP", "Resolución completa del sensor", null),
    PRO("PRO", "Controles manuales y RAW", ShotKind.PRO),
    PORTRAIT("RETRATO", "Fondo desenfocado por Xiaomi", null),
    VIDEO("VIDEO", "Hasta 4K a 60 fps", null);

    /** A photo mode of this app's own engine: they all share one camera session. */
    val own: Boolean get() = this != VIDEO && this != PORTRAIT
}

data class FocusMark(val u: Float, val v: Float, val at: Long, val held: Boolean)
data class Notice(val text: String, val id: Long = SystemClock.elapsedRealtimeNanos(), val isError: Boolean = false)

data class CameraUi(
    val mode: LrMode = LrMode.PHOTO,
    val modes: List<LrMode> = LrMode.entries.filter { it != LrMode.PORTRAIT },
    val front: Boolean = false,
    val hasFront: Boolean = true,
    val wide: Lens? = null,
    val onWide: Boolean = false,
    val ready: Boolean = false,
    /** Last picture of the viewfinder, shown blurred while the camera changes. */
    val frozen: Bitmap? = null,
    val engine: EngineState = EngineState(),
    val video: VideoState = VideoState(),
    /** What can be recorded with the current camera, for the settings. */
    val videoModes: VideoModes? = null,
    /** The picture comes from CameraX and not from the app's own viewfinder. */
    val onCameraX: Boolean = false,
    val evStops: Float = 0f,
    val focus: FocusMark? = null,
    val flash: FlashSetting = FlashSetting.OFF,
    val pro: ProSettings = ProSettings(),
    val countdown: Int? = null,
    /** Exposing right now; [exposureMs] is how long it takes in total. */
    val shooting: Boolean = false,
    val exposureMs: Long = 0,
    val shots: Int = 0,
    /** The automatic mode decided to work like night mode. */
    val autoNight: Boolean = false,
    val native50: HighRes? = null,
    val native200: HighRes? = null,
    val explored: Boolean = false,
    val notice: Notice? = null,
    val thermal: Int = 0,
) {
    val zoom: Float get() = if (mode.own) engine.zoom else video.zoom
    val minZoom: Float get() = if (mode.own) (if (engine.plan?.raw == true) 1f else engine.lens?.zoom?.start ?: 1f) else video.minZoom
    val maxZoom: Float get() = if (mode.own) engine.lens?.zoom?.endInclusive ?: 1f else video.maxZoom
    val hasFlash: Boolean get() = if (mode.own) engine.lens?.flash == true else video.hasFlash
    /** The brightness can be adjusted: with ISO or time by hand there is nothing automatic to correct. */
    val lightFree: Boolean get() = !(mode == LrMode.PRO && pro.manualExposure)
    /** Megapixels of the photo that the shutter would take now. */
    val megapixels: Float?
        get() {
            if (mode == LrMode.MP200) return native200?.megapixels
            if (mode == LrMode.MP50 && native50 != null) return native50.megapixels
            val r = engine.raw ?: return engine.lens?.jpegSize?.let { it.width * it.height / 1e6f }
            val z = zoom.coerceAtLeast(1f)
            val base = r.megapixels / (z * z)
            return if (mode == LrMode.MP50 || (z >= 1.7f && mode != LrMode.PRO)) base * 4 else base
        }
}

/**
 * The link between the screen and the camera: turns taps into camera work and camera events into one state object.
 * It holds no image processing and no camera2 details.
 */
class CameraController(private val context: Context, private val owner: LifecycleOwner, val settings: CameraSettingsStore) : ComponentCallbacks2 {
    val viewfinder = ViewfinderView(context)
    val engine = CameraEngine(context)
    val queue = DevelopQueue.get(context)
    val explorer = SensorExplorer(context)
    /** Neither exists until its mode is opened. */
    private var recorder: VideoEngine? = null
    private var cameraX: CameraXBackend? = null
    private var video: VideoBackend? = null
    val cameraXView: android.view.View get() = x().view
    val videoLog: List<String> get() = recorder?.log.orEmpty()

    private val _ui = MutableStateFlow(CameraUi())
    val ui: StateFlow<CameraUi> = _ui.asStateFlow()
    /** Newest file saved, for the gallery button. */
    val lastSaved = MutableStateFlow<Uri?>(null)

    private val scope = owner.lifecycleScope
    private val change = Mutex()
    private var lenses: List<Lens> = emptyList()
    private var rotation = Surface.ROTATION_0
    private var ticker: Job? = null
    private var videoTicker: Job? = null
    private var countdown: Job? = null
    @Volatile private var visible = false
    /** Touches on the shutter that arrived while the camera was busy with another photo. */
    private val waiting = ArrayDeque<Long>()
    private val sound = MediaActionSound()
    private val writer = MediaWriter(context)
    private val power = context.getSystemService(PowerManager::class.java)
    private val meterBitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
    private val meterPixels = IntArray(120 * 160)

    private val thermalListener = PowerManager.OnThermalStatusChangedListener { s ->
        _ui.update { it.copy(thermal = s) }
        engine.allowRing(s < PowerManager.THERMAL_STATUS_SEVERE)
        // a recording is closed while the file can still be written properly, before the system starts killing apps
        if (s >= PowerManager.THERMAL_STATUS_CRITICAL && _ui.value.video.recording) video?.finish("El teléfono está demasiado caliente: el video se guardó hasta ahí.")
        else if (s >= PowerManager.THERMAL_STATUS_SEVERE) say("El teléfono está muy caliente: el revelado va más lento, con la misma calidad")
    }

    init {
        engine.onLost = { why -> scope.launch { lost(why) } }
        engine.onReopen = { scope.launch { if (visible) change { open() } } }
        power.addThermalStatusListener(ContextCompat.getMainExecutor(context), thermalListener)
        context.registerComponentCallbacks(this)
        scope.launch(Dispatchers.Default) { for (s in listOf(MediaActionSound.SHUTTER_CLICK, MediaActionSound.START_VIDEO_RECORDING, MediaActionSound.STOP_VIDEO_RECORDING)) sound.load(s) }
        scope.launch { queue.results.collect { r -> lastSaved.value = r.uri; r.stats?.let { Perf.developMs.add(it.msTotal.toFloat()) }; r.note?.let { say(it) } } }
        scope.launch { queue.errors.collect { say(it, true) } }
        _ui.update { it.copy(native50 = explorer.verified(50), native200 = explorer.verified(200), explored = explorer.explored) }
    }

    fun say(text: String, error: Boolean = false) = _ui.update { it.copy(notice = Notice(text, isError = error)) }
    fun clearNotice(id: Long) = _ui.update { if (it.notice?.id == id) it.copy(notice = null) else it }

    // ================================================================== lifecycle

    /** The viewfinder is on screen. Quick if the camera is still warm. */
    fun show() {
        visible = true
        queue.viewfinderActive = true
        scope.launch {
            change {
                if (!visible) return@change
                if (_ui.value.mode.own && engine.resume()) { _ui.update { it.copy(ready = true, frozen = null) }; startTicker() } else open()
            }
        }
    }

    /** Another screen of the app covers it: the camera stops streaming but stays ready. */
    fun cover() {
        visible = false
        queue.viewfinderActive = false
        ticker?.cancel()
        scope.launch {
            change { if (!visible) { if (_ui.value.mode.own) engine.pause() else closeVideo() } }
            delay(45_000)
            if (!visible) change { engine.close() }
        }
    }

    /** The app left the screen: the camera belongs to others now. */
    fun hide() {
        visible = false
        queue.viewfinderActive = false
        ticker?.cancel()
        countdown?.cancel()
        waiting.clear()
        _ui.update { it.copy(ready = false, countdown = null) }
        scope.launch(Dispatchers.Main.immediate) { engine.close(); closeVideo() }
    }

    fun release() {
        power.removeThermalStatusListener(thermalListener)
        context.unregisterComponentCallbacks(this)
        engine.release()
        recorder?.release()
        cameraX?.stop()
        sound.release()
    }

    private suspend fun change(work: suspend () -> Unit) = change.withLock { work() }

    private suspend fun lost(why: String) {
        _ui.update { it.copy(ready = false) }
        if (!visible) return
        say(why, true)
        delay(1200)
        if (visible && !_ui.value.ready) change { open() }
    }

    private suspend fun open(tries: Int = 3) {
        val s = _ui.value
        val t0 = SystemClock.elapsedRealtime()
        try {
            if (lenses.isEmpty()) lenses = withContext(Dispatchers.Default) { Lens.all(context) }
            if (!s.mode.own) {
                engine.close()
                videoTicker?.cancel()
                val v = if (s.mode == LrMode.VIDEO) openVideo(s) else openCameraX(s, CameraXBackend.Use.PORTRAIT)
                video = v
                v.setEv(s.evStops)
                videoTicker = scope.launch { v.state.collect { st -> _ui.update { it.copy(video = st, ready = st.ready) }; queue.recording = st.recording } }
            } else {
                videoTicker?.cancel()
                closeVideo()
                _ui.update { it.copy(onCameraX = false) }   // the app's own viewfinder goes back on screen: its surface only exists there
                engine.prefer16 = wants16(s.pro)
                val lens = pick(s) ?: throw IllegalStateException("no hay cámaras disponibles")
                engine.open(
                    lens, wantSmooth(), allowRaw = ownEngine(s.mode) && !(s.onWide && s.wide?.id == lens.id && lens.zoom.start < 0.95f),
                    both = engineNow.both && !besideOther, needLive = s.mode == LrMode.LIVE,
                ) { viewfinder.surface(lens.viewfinder) { visible } }
                if (s.onWide && s.wide?.id == lens.id) engine.setZoom(lens.zoom.start)
                engine.setEv(s.evStops)
                engine.setPro(s.pro.takeIf { s.mode == LrMode.PRO })
                if (s.mode == LrMode.LIVE && !engine.setLive(true)) say("Esta cámara no permite grabar el movimiento: la foto sale sin él")
                engine.publish()
                startTicker()
            }
            Perf.firstFrame()
            Perf.openMs.add((SystemClock.elapsedRealtime() - t0).toFloat())
            _ui.update { it.copy(ready = true, frozen = null, engine = engine.state.value) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // leaving the app while the camera opens is not an error: it opens again on return
            if (!visible) { Log.i(TAG, "open ${s.mode} interrupted: ${e.message}"); _ui.update { it.copy(ready = false) }; return }
            if (e is ViewfinderGone && tries > 1) { Log.i(TAG, "viewfinder replaced: opening again"); delay(60); return open(tries - 1) }
            Log.e(TAG, "open ${s.mode}", e)
            _ui.update { it.copy(ready = false, frozen = null) }
            say(e.message ?: "No se pudo abrir la cámara", true)
        }
    }

    private fun x() = cameraX ?: CameraXBackend(context, owner).also { c -> cameraX = c; c.onSaved = ::videoSaved }

    private suspend fun closeVideo() { recorder?.close(); cameraX?.stop(); video = null; queue.recording = false }

    /** The app's own recorder; CameraX only if the camera refuses everything it asks for. */
    private suspend fun openVideo(s: CameraUi): VideoBackend {
        val lens = pick(s)
        val modes = lens?.let { l -> withContext(Dispatchers.Default) { VideoModes.read(context, l.id) } }
        if (lens != null && modes != null) {
            cameraX?.stop()
            _ui.update { it.copy(onCameraX = false, videoModes = modes) }
            val r = recorder ?: VideoEngine(context).also { e -> recorder = e; e.onSaved = { u, why -> scope.launch { videoSaved(u, why) } }; e.onLost = { why -> scope.launch { lost(why) } }; e.onReopen = { scope.launch { if (visible && _ui.value.mode == LrMode.VIDEO && !_ui.value.video.recording) swap { it } } } }
            r.learning = videoTrial == null
            r.setRotation(rotation)
            try { r.start(lens, modes, videoTrial ?: settings.current) { viewfinder.surface(it) { visible } }; return r } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: ViewfinderGone) { throw e } catch (e: Exception) {
                if (!visible) throw e
                Log.e(TAG, "own recorder", e); r.close() }
        }
        return openCameraX(s, CameraXBackend.Use.VIDEO)
    }

    /** Set only by the test bench: how to open the recorder instead of the user's settings, which stay as they are. */
    private var videoTrial: CameraSettings? = null

    /** For the test bench: in video mode, opens the recorder as [set] says and waits for its first frame. Nothing is recorded. */
    suspend fun tryVideo(set: CameraSettings?): Boolean {
        val s = _ui.value
        if (s.mode != LrMode.VIDEO || s.video.recording) return false
        videoTrial = set
        if (set == null) return true
        change { open() }
        return _ui.value.ready && !_ui.value.onCameraX
    }

    private suspend fun openCameraX(s: CameraUi, use: CameraXBackend.Use): VideoBackend {
        recorder?.close()
        _ui.update { it.copy(onCameraX = true) }
        val c = x()
        c.setRotation(rotation)
        c.start(use, s.front, settings.current)
        return c
    }

    private fun wantSmooth(): Boolean? = when (settings.current.viewfinder) { ViewfinderPriority.AUTO -> null; ViewfinderPriority.SMOOTH -> true; ViewfinderPriority.INSTANT -> false }

    private fun pick(s: CameraUi): Lens? {
        val back = lenses.filter { !it.isFront }
        val front = lenses.filter { it.isFront }
        val main = back.firstOrNull { it.raws.isNotEmpty() } ?: back.firstOrNull()
        val f = main?.focal35 ?: 24
        // a separate ultra-wide camera, or the wide end of a combined one (then with the phone's own processing)
        val wide = back.filter { it !== main && (it.focal35 ?: 99) < f * 0.8f }.minByOrNull { it.focal35 ?: 99 } ?: main?.takeIf { it.zoom.start < 0.95f }
        _ui.update { it.copy(hasFront = front.isNotEmpty() && back.isNotEmpty(), wide = wide) }
        return when { s.front -> front.firstOrNull { it.raws.isNotEmpty() } ?: front.firstOrNull() ?: main; s.onWide -> wide ?: main; else -> main ?: front.firstOrNull() }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                engine.publish()
                val e = engine.state.value
                _ui.update { it.copy(engine = e, autoNight = it.mode == LrMode.PHOTO && e.raw != null && e.need > ShotPlanner.DARK && !it.front) }
                delay(200)
            }
        }
    }

    /** Runs [work] with the last picture of the viewfinder on screen, so a change never shows a black hole… of the wrong kind. */
    private fun swap(before: (CameraUi) -> CameraUi) {
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val still = freeze()
            _ui.update { before(it).copy(ready = false, frozen = still, focus = null) }
            change { open() }
            Perf.switchMs.add((SystemClock.elapsedRealtime() - t0).toFloat())
        }
    }

    private suspend fun freeze(): Bitmap? = if (!_ui.value.onCameraX) {
        val b = Bitmap.createBitmap(90, if (_ui.value.mode.own) 120 else 160, Bitmap.Config.ARGB_8888)
        if (viewfinder.copy(b)) b else null
    } else cameraX?.view?.bitmap?.let { Bitmap.createScaledBitmap(it, 90, 160, true) }

    // ================================================================== controls

    /** Our engine develops this mode. Pro and 50 MP always: the phone's processor has nothing equivalent to give. */
    private fun ownEngine(m: LrMode) = engineNow.ours || m == LrMode.PRO || m == LrMode.MP50 || m == LrMode.MP200
    /** Set by the comparison of engines and by the bar over the phone's camera, which do not touch the user's settings. */
    private var engineTrial: PhotoEngine? = null
    private val engineNow: PhotoEngine get() = engineTrial ?: settings.current.engine
    /** The user's settings as the chosen engine understands them. */
    private fun recipe(m: LrMode): CameraSettings = if (m == LrMode.PRO || m == LrMode.MP50) settings.current else engineNow.settle(settings.current)
    private var nameTag = ""

    /** One photo of [m] developed by [e], for the comparison. Returns it once it is saved, or null. */
    suspend fun trial(e: PhotoEngine, m: LrMode, tag: String): Uri? {
        engineTrial = e
        _ui.update { it.copy(mode = m, focus = null, autoNight = false) }
        change { open() }
        if (!_ui.value.ready) return null
        delay(1800)   // exposure, white balance and focus settle
        val s = _ui.value
        nameTag = "_$tag"
        try {
            if (s.engine.raw == null) { val before = lastSaved.value; system(s); return lastSaved.value.takeIf { it != before } }
            if (!e.ours) return null
            return kotlinx.coroutines.coroutineScope {
                val done = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(120_000) { queue.results.first { it.uri != null } } }
                raw(s, SystemClock.elapsedRealtimeNanos())
                done.await()?.uri
            }
        } finally { nameTag = "" }
    }

    /** The same with one of the manufacturer's extensions, which need the camera for themselves. */
    suspend fun trialExtension(x: ExtensionShot, l: Lens, extension: Int, tag: String): Pair<Uri?, ExtensionShot.Shot> {
        var uri: Uri? = null
        var shot = ExtensionShot.Shot(null, 0, "la cámara está ocupada")
        change {
            ticker?.cancel()
            engine.close()
            shot = x.take(l.id, extension, upright(l), settings.current.jpegQuality)
            shot.jpeg?.let { j ->
                uri = withContext(Dispatchers.IO) {
                    writer.image("LR_${stamp(System.currentTimeMillis())}_$tag.jpg", "image/jpeg", System.currentTimeMillis()) { o ->
                        o.write(ShotHistory.embed(j, ShotHistory(linkedMapOf(ShotHistory.ENGINE to "Extensión del fabricante: ${ExtensionShot.name(extension)}", ShotHistory.RESOLUTION to "la que entrega la extensión"))))
                    }
                }
            }
        }
        return uri to shot
    }

    suspend fun endTrial() { engineTrial = null; nameTag = ""; _ui.update { it.copy(mode = LrMode.PHOTO) }; if (visible) change { open() } else change { engine.close() } }

    // ------------------------------------------------------------------ the bar over the phone's camera app

    /** The next time the camera opens it is for the bar: with this engine, whatever the settings say. Null: back to the settings. */
    fun useEngine(e: PhotoEngine?) { engineTrial = e; besideOther = e != null }
    /** The phone's photo comes from its own app: the session needs no JPEG of its own. */
    private var besideOther = false

    /**
     * The user has just taken [photo] with the phone's own camera app and wants our version too: the same lens and zoom, a burst, and
     * away. The original is not touched. Returns why it could not be, or null if the photo is on its way.
     */
    suspend fun alongside(photo: PhonePhoto, e: PhotoEngine): String? {
        engineTrial = e
        if (lenses.isEmpty()) lenses = withContext(Dispatchers.Default) { Lens.all(context) }
        val l = photo.lensAmong(lenses) ?: return "la foto es de otra lente, sin RAW para esta app"
        _ui.update { it.copy(mode = LrMode.PHOTO, front = l.isFront, onWide = false, focus = null, autoNight = false) }
        visible = true
        queue.viewfinderActive = true
        change { if (!_ui.value.ready || engine.state.value.lens?.id != l.id || engine.state.value.raw == null) open() }
        // the camera app that was on screen takes a moment to let go of the camera
        for (i in 1..3) { if (_ui.value.ready) break; delay(500L * i); change { if (!_ui.value.ready) open() } }
        if (!_ui.value.ready || engine.state.value.raw == null) return "la cámara no quedó libre"
        engine.setZoom(photo.zoomOn(l))
        engine.converge()
        engine.publish()
        _ui.update { it.copy(engine = engine.state.value, shooting = true, shots = it.shots + 1) }
        return try { if (raw(_ui.value, SystemClock.elapsedRealtimeNanos(), photo.uri)) null else "la cámara no entregó la ráfaga" } finally { _ui.update { it.copy(shooting = false, exposureMs = 0) } }
    }

    /** The phone's camera app was opened from here and the user is back. */
    fun welcomeBack() {
        scope.launch {
            val n = withContext(Dispatchers.IO) { PhoneCamera.news(context) } ?: return@launch
            say("${if (n.count == 1) "Una foto nueva" else "${n.count} fotos nuevas"} de ${PhoneCamera.brand} Camera (${n.megapixels.roundToInt()} MP). La ves en la galería, en «${PhoneCamera.brand}»")
        }
    }

    fun setMode(m: LrMode) {
        val s = _ui.value
        if (m == s.mode || s.shooting || s.video.recording) return
        countdown?.cancel()
                // the streams of Live and those of both engines at once may not fit together: then each one opens its own
        val fits = !engineNow.both || s.engine.plan.let { it == null || (it.jpeg && it.live) || (m == LrMode.LIVE) == (s.mode == LrMode.LIVE) }
        if (s.mode.own && m.own && s.ready && ownEngine(s.mode) == ownEngine(m) && fits) {
            // same session, same stream: nothing to restart
            _ui.update { it.copy(mode = m, countdown = null, autoNight = false) }
            engine.setPro(s.pro.takeIf { m == LrMode.PRO })
            if (s.mode == LrMode.LIVE) engine.setLive(false)
            if (m == LrMode.LIVE && !engine.setLive(true)) say("Esta cámara no permite grabar el movimiento: la foto sale sin él")
        } else {
            swap { it.copy(mode = m, countdown = null, autoNight = false) }
        }
        if (m == LrMode.PORTRAIT || m == LrMode.VIDEO) checkPortrait()
    }

    private fun checkPortrait() = scope.launch {
        val ok = x().portraitAvailable(_ui.value.front)
        _ui.update { it.copy(modes = LrMode.entries.filter { m -> m != LrMode.PORTRAIT || ok }) }
    }

    fun switchCamera() { val s = _ui.value; if (!s.shooting && !s.video.recording) { engine.setZoom(1f); swap { it.copy(front = !it.front, onWide = false, pro = it.pro.copy(focusDiopters = null, iso = null, shutterNs = null)) } } }

    /** Jumps to a zoom chip; below 1× means the ultra-wide camera. */
    fun zoomTo(z: Float) {
        val s = _ui.value
        if (s.mode == LrMode.PORTRAIT || s.onCameraX || s.video.recording) { video?.setZoom(z); return }
        val w = s.wide
        if (!s.mode.own) {
            // the recorder zooms by itself down to where its camera goes; below that, the other camera takes over
            if (z < s.video.minZoom - 0.02f && w != null && !s.onWide) { swap { it.copy(onWide = true) }; return }
            if (z >= 0.95f && s.onWide) { swap { it.copy(onWide = false) }; return }
            video?.setZoom(z)
            return
        }
        if (z < 0.95f && w != null && !s.onWide) { if (!s.shooting) swap { it.copy(onWide = true) }; return }
        if (z >= 0.95f && s.onWide) { if (!s.shooting) { engine.setZoom(z); swap { it.copy(onWide = false) } }; return }
        setZoom(z)
    }

    fun setZoom(z: Float) {
        val s = _ui.value
        if (!s.mode.own) { video?.setZoom(z); return }
        val r = engine.zoomRange
        val c = z.coerceIn(r)
        engine.setZoom(c)
        _ui.update { it.copy(engine = it.engine.copy(zoom = c)) }
    }

    fun zoomBy(f: Float) = setZoom((if (_ui.value.mode.own) engine.currentZoom else _ui.value.video.zoom) * f)

    fun setEv(stops: Float) {
        val e = (stops.coerceIn(-3f, 3f) * 12f).roundToInt() / 12f
        _ui.update { it.copy(evStops = e) }
        if (_ui.value.mode.own) engine.setEv(e) else video?.setEv(e)
    }

    /** ([u], [v]): point of the picture, 0..1, upright. ([x], [y]): same point in pixels of the view, for CameraX. */
    fun focusAt(u: Float, v: Float, x: Float, y: Float, hold: Boolean) {
        val mark = FocusMark(u, v, SystemClock.elapsedRealtime(), hold)
        _ui.update { it.copy(focus = mark) }
        if (_ui.value.mode.own) engine.focusAt(u, v, hold, mark.at) else video?.focusAt(u, v, x, y, hold, mark.at)
        tracking?.cancel()
        _subject.value = null
        if (!hold && !_ui.value.onCameraX) tracking = scope.launch(Dispatchers.Default) { follow(mark) }
    }

    /** Where the touched subject is now, while focus follows it (0..1 of the picture). */
    val subject: StateFlow<Pair<Float, Float>?> get() = _subject
    private val _subject = MutableStateFlow<Pair<Float, Float>?>(null)
    private var tracking: Job? = null

    /**
     * Keeps focus and exposure on what was touched while it, or the phone, moves. It looks at small copies of the viewfinder ten
     * times per second. Ends when the subject is lost, when something else is touched, or after half a minute.
     */
    private suspend fun follow(mark: FocusMark) {
        val photo = _ui.value.mode.own
        val w = if (photo) 120 else 90  // 3:4 or 9:16, like the viewfinder
        val small = Bitmap.createBitmap(w, 160, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * 160)
        var tracker: SubjectTracker? = null
        var zoom = 0f
        try {
            while (SystemClock.elapsedRealtime() - mark.at < 30_000) {
                val s = _ui.value
                if (s.focus !== mark || !visible || s.mode.own != photo) return
                val z = if (photo) engine.currentZoom else s.video.zoom
                if (!s.shooting && s.ready && viewfinder.copy(small)) {
                    small.getPixels(px, 0, w, 0, 0, w, 160)
                    val t = tracker
                    if (t == null) {
                        val first = SubjectTracker(px, w, 160, mark.u, mark.v)
                        if (!first.textured) return  // a blank wall: there is nothing to follow
                        tracker = first
                    } else {
                        if (z != zoom) t.rescale(z / zoom)
                        if (!t.next(px)) return
                        if (if (photo) !engine.touching else video?.touching != true) return
                        if (photo) engine.follow(t.u, t.v, mark.at) else video?.follow(t.u, t.v, mark.at)
                        _subject.value = t.u to t.v
                    }
                    zoom = z
                }
                delay(if (_ui.value.video.recording) 160 else 80)   // while recording, the phone is for the video
            }
        } finally {
            // it was being followed and no longer is: back to focusing on its own
            if (_subject.value != null && _ui.value.focus === mark) { _subject.value = null; clearFocus() }
        }
    }

    fun clearFocus() { _ui.update { it.copy(focus = null) }; if (_ui.value.mode.own) engine.releaseFocus() else video?.releaseFocus() }

    fun pauseVideo() { video?.togglePause() }

    fun cycleFlash() {
        val s = _ui.value
        if (!s.mode.own) { val on = s.flash != FlashSetting.ON; video?.setTorch(on); _ui.update { it.copy(flash = if (on) FlashSetting.ON else FlashSetting.OFF) }; return }
        _ui.update { it.copy(flash = FlashSetting.entries[(it.flash.ordinal + 1) % 3]) }
    }

    fun updatePro(f: (ProSettings) -> ProSettings) {
        val old = _ui.value.pro
        val new = f(old)
        _ui.update { it.copy(pro = new) }
        engine.setPro(new.takeIf { _ui.value.mode == LrMode.PRO })
        if (new.dng != old.dng) {
            engine.prefer16 = wants16(new)
            // only reopen if the stream in use cannot give what was asked for
            if (new.dng && _ui.value.engine.raw?.bits == 10) swap { it }
        }
    }

    /** DNG needs the 16-bit stream. */
    private fun wants16(p: ProSettings) = p.dng || recipe(_ui.value.mode).let { it.look == Look.PRO && it.rawWithPro }

    fun setRotation(r: Int) { rotation = r; video?.setRotation(r) }

    /** Something that only applies when the camera opens has changed (video format, viewfinder priority). */
    fun settingsNeedReopen() { if (visible) swap { it } else scope.launch { change { engine.close() } } }

    // ================================================================== photo

    /** Touch on the shutter. [pressedNs]: elapsedRealtimeNanos of the touch itself, not of this call. */
    fun shutter(pressedNs: Long) {
        val s = _ui.value
        if (s.countdown != null) { countdown?.cancel(); _ui.update { it.copy(countdown = null) }; return }
        if (!s.ready) return
        if (s.mode == LrMode.VIDEO) {
            if (settings.current.shutterSound && !s.video.recording) sound.play(MediaActionSound.START_VIDEO_RECORDING)
            video?.toggleRecording("LR_${stamp(System.currentTimeMillis())}")
            return
        }
        if (s.shooting) {
            // fast taps: each one is a photo of its own instant, taken as soon as the previous burst is in memory
            if (s.mode.own && s.exposureMs < 900 && settings.current.timerSeconds == 0 && waiting.size < 4) waiting += pressedNs
            return
        }
        val wait = settings.current.timerSeconds
        if (wait == 0) { shoot(pressedNs); return }
        countdown = scope.launch {
            for (i in wait downTo 1) { _ui.update { it.copy(countdown = i) }; delay(1000) }
            _ui.update { it.copy(countdown = null) }
            shoot(SystemClock.elapsedRealtimeNanos())
        }
    }

    private fun shoot(pressedNs: Long) {
        val s = _ui.value
        if (!queue.canAccept) { say("Hay demasiadas fotos esperando el revelado. Un momento."); return }
        if (settings.current.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        _ui.update { it.copy(shooting = true, exposureMs = 0, shots = it.shots + 1) }
        scope.launch {
            try {
                when {
                    s.mode == LrMode.PORTRAIT -> portrait(s)
                    s.mode == LrMode.MP200 -> s.native200?.let { native(it) } ?: say("200 MP no está disponible en este sistema. Podés comprobarlo con el explorador del sensor.")
                    s.mode == LrMode.MP50 && s.native50 != null -> native(s.native50)
                    s.engine.raw != null -> raw(s, pressedNs)
                    else -> system(s)
                }
            } finally {
                _ui.update { it.copy(shooting = false, exposureMs = 0) }
            }
            val next = waiting.removeFirstOrNull() ?: return@launch
            if (_ui.value.ready && _ui.value.mode == s.mode) shoot(next) else waiting.clear()
        }
    }

    /** Brightness that was on screen at the moment of the touch. */
    private suspend fun screenKey(): Float {
        if (!viewfinder.copy(meterBitmap)) return 0f
        return withContext(Dispatchers.Default) { meterBitmap.getPixels(meterPixels, 0, 120, 0, 0, 120, 160); PreviewMeter.key(meterPixels, 120, 160) }
    }

    /** [phone]: a photo of the same scene that the phone's camera app has just taken. False if there was no photo. */
    private suspend fun raw(s: CameraUi, pressedNs: Long, phone: Uri? = null): Boolean {
        queue.expect()
        return try { burst(s, pressedNs, phone) } finally { queue.arrived() }
    }

    private suspend fun burst(s: CameraUi, pressedNs: Long, phone: Uri?): Boolean {
        val maker = if (s.mode == LrMode.PRO || s.mode == LrMode.MP50) PhotoEngine.LR else engineNow
        val set = recipe(s.mode)
        val stream = s.engine.raw ?: return false
        val kind = s.mode.kind ?: ShotKind.AUTO
        val key = scope.async { screenKey() }
        val flash = s.hasFlash && (s.flash == FlashSetting.ON || (s.flash == FlashSetting.AUTO && s.engine.need > ShotPlanner.DARK)) && kind != ShotKind.NIGHT && kind != ShotKind.LIVE
        engine.settle()
        var screen = key.await()
        if (flash) { engine.lightUp(); screen = 0f }
        try {
            val scene = engine.scene()
            val limits = engine.limits ?: return false
            val zoom = engine.currentZoom.coerceAtLeast(1f)
            val frameBytes = (stream.size.width * 2L * stream.size.height / (zoom * zoom)).toLong()
            val budget = queue.frameBudget(frameBytes, 16)
            val plan = ShotPlanner.plan(kind, scene, limits, if (flash) 0 else engine.ringReady, budget, set.hdrBrackets, set.nightMaxSeconds, zoom, best = maker == PhotoEngine.MAX)
            _ui.update { it.copy(exposureMs = plan.fresh.sumOf { e -> max(e.exposureNs, stream.frameNs) } / 1_000_000) }
            val name = "LR_${stamp(System.currentTimeMillis())}$nameTag"
            val dng = ((kind == ShotKind.PRO && s.pro.dng) || (set.look == Look.PRO && set.rawWithPro)) && stream.format == ImageFormat.RAW_SENSOR
            val shot = engine.shoot(plan, if (flash) SystemClock.elapsedRealtimeNanos() else pressedNs, if (!dng) null else { img, result, chars ->
                writer.image("${name}_RAW.dng", "image/x-adobe-dng", System.currentTimeMillis()) { o ->
                    DngCreator(chars, result).use { c -> c.setOrientation(exifOrientation(s.engine.lens)); c.writeImage(o, img) }
                }
            })
            if (shot == null) { say("La cámara no entregó la ráfaga. Probá de nuevo.", true); return false }
            Perf.lagMs.add(shot.lagMs)
            Perf.shotMs.add(shot.captureMs)
            val clip: Deferred<LiveEncoder.Clip?>? = if (kind != ShotKind.LIVE) null else scope.async(Dispatchers.IO) { engine.live?.capture(shot.sensorTimestampNs / 1000, set.liveSeconds, upright(shot.lens), context.cacheDir) }
            queue.wantBefore = set.keepBefore
            queue.wantSample = set.rawSample
            // The same instant from the phone's own processor, right after our frames. Not with flash, whose light is already going out,
            // nor for sizes that do not fit in memory twice.
            val size = shot.width.toLong() * shot.height * shot.plan.scale * shot.plan.scale
            val theirs = if (phone == null && maker.both && s.engine.plan?.jpeg == true && !flash && size <= DevelopQueue.FUSED_PIXELS) try {
                engine.shootSystemJpeg(97, upright(shot.lens), false, if (kind == ShotKind.NIGHT) CameraMetadata.CONTROL_SCENE_MODE_NIGHT else null)
            } catch (_: Exception) { null } else null   // whatever happens, our frames go on to the queue
            queue.submit(spec(name, s, kind, shot, screen, set, scene.need, maker, phone?.toString() ?: if (theirs != null) ShotSpec.IN_VAULT else ""), shot.handle, clip, set.keepRawCopy, theirs)
            return true
        } finally {
            if (flash) engine.setTorch(false)
        }
    }

    /** How each mode is developed. The capture side of the differences is in [ShotPlanner]. */
    private fun paramsFor(kind: ShotKind, set: CameraSettings, screen: Float, shot: CapturedShot): EngineParams {
        val base = EngineParams(
            scale = shot.plan.scale, exposureGain = shot.gain, previewKey = screen, hdr = set.hdr, denoise = set.denoise, sharpen = set.sharpen, clarity = set.clarity,
            look = set.look, saturation = set.saturation, contrast = set.contrast, temperature = set.temperature, tint = set.tint, regions = set.regions,
            jpegQuality = set.jpegQuality, ultraHdr = set.ultraHdr,
        )
        val own = when (kind) {
            // night should show more than the eye sees, without turning into day
            ShotKind.NIGHT -> if (set.look == Look.REAL) base.copy(hdr = max(set.hdr, 0.45f)) else base.copy(previewKey = if (screen > 0) max(screen * 1.2f, min(0.11f, screen * 2f)) else 0f, hdr = max(set.hdr, 0.75f), sharpen = set.sharpen * 0.9f)
            ShotKind.HDR -> if (set.look == Look.REAL) base.copy(hdr = 0.65f) else base.copy(hdr = 1f, clarity = set.clarity + 0.03f)
            ShotKind.DETAIL -> if (set.look == Look.REAL) base else base.copy(denoise = set.denoise * 0.8f, sharpen = set.sharpen * 1.15f, clarity = set.clarity + 0.04f)
            ShotKind.PRO -> base.copy(hdr = set.hdr * 0.5f, regions = false)
            ShotKind.LIVE -> base.copy(ultraHdr = false)
            else -> base
        }
        val look = when (set.look) {
            // what the light of the scene was: shadows stay shadows, and texture is not polished away
            Look.NATURAL -> own.copy(hdr = own.hdr * 0.85f, denoise = own.denoise * 0.95f)
            Look.PRO -> own.copy(hdr = own.hdr * 0.45f, denoise = own.denoise * 0.75f, sharpen = own.sharpen * 0.85f, clarity = 0f, regions = false)
            else -> own
        }
        if (!shot.lens.isFront) return look
        // A small sensor with a wide fixed lens, a face at arm's length: noise is higher, faces move more than the hand, skin shows every
        // excess of sharpness, and what matters is often against the light.
        return look.copy(denoise = look.denoise * 1.1f, sharpen = look.sharpen * 0.8f, ghost = 1.25f, clarity = 0f, faceLight = if (set.look == Look.PRO || set.look == Look.REAL) 0f else 0.6f)
    }

    private fun spec(name: String, s: CameraUi, kind: ShotKind, shot: CapturedShot, screen: Float, set: CameraSettings, need: Double, maker: PhotoEngine, phone: String): ShotSpec {
        val now = System.currentTimeMillis()
        val rot = upright(shot.lens)
        val k = shot.plan.scale
        val w = (if (rot % 180 == 0) shot.width else shot.height) * k
        val h = (if (rot % 180 == 0) shot.height else shot.width) * k
        val (cw, ch) = crop(w, h, set.aspect)
        val params = paramsFor(kind, set, screen, shot).copy(rotation = rot, cropW = cw, cropH = ch, mirror = shot.lens.isFront && set.mirrorFront)
        val ai = when (set.ai) { AiMode.OFF -> false; AiMode.ALWAYS -> k == 1; AiMode.AUTO -> k == 1 && need > ShotPlanner.DARK * 0.7 && kind != ShotKind.PRO && (NeuralEngine.estimate(context, cw * ch / 1e6f) ?: 0f) < AI_PATIENCE_S * (if (maker == PhotoEngine.MAX) 2 else 1) }
        fun resolution(k: Int, cw: Int, ch: Int) = if (k == 2) "multicuadro x2 (${"%.1f".format(Locale.ROOT, cw * ch / 1e6)} MP a partir de ${shot.frames} cuadros de ${"%.1f".format(Locale.ROOT, shot.width * shot.height / 1e6)} MP; no es una captura nativa)"
            else "nativa del modo RAW del sensor (${shot.width}×${shot.height})"
        fun history(k: Int, cw: Int, ch: Int) = ShotHistory(linkedMapOf(
            ShotHistory.ENGINE to "LR Fusion 2 · ${maker.label}" + if (phone.isNotEmpty() && k == 1) ", con la foto del teléfono como segunda fuente donde ambas coinciden" else "", ShotHistory.MODE to s.mode.label + if (s.autoNight) " (noche automática)" else "",
            ShotHistory.FRAMES to "${shot.frames}", ShotHistory.STRATEGY to shot.plan.strategy,
            ShotHistory.EXPOSURE to "${ShotPlanner.label(shot.exposureNs)}, ISO ${shot.iso}",
            ShotHistory.RESOLUTION to resolution(k, cw, ch), ShotHistory.LOOK to set.look.label,
            ShotHistory.PROCESSING to "ruido ${pct(params.denoise)}, nitidez ${pct(params.sharpen)}, HDR ${pct(params.hdr)}, contraste local ${pct(params.clarity)}",
            ShotHistory.AI to if (ai && k == 1) "LRNet: reduce ruido y desenfoque de lente en el teléfono; no agrega contenido" else "",
        ))
        return ShotSpec(
            id = name, name = name, title = (if (maker == PhotoEngine.LR) "" else "${maker.label} · ") + s.mode.label.lowercase().replaceFirstChar { it.uppercase() }, takenMs = now, sensor = shot.sensor, params = params, faces = shot.faces,
            exif = exif(shot, set, cw, ch, now, kind), xmp = if (kind == ShotKind.LIVE) "" else history(k, cw, ch).attributes(), live = kind == ShotKind.LIVE, ai = ai,
            strategy = shot.plan.strategy, extra = mapOf("espera del disparo ms" to "${shot.lagMs.roundToInt()}", "quemado en RAW %" to "%.2f".format(Locale.ROOT, shot.clipped * 100), "formato" to if (shot.bits == 10) "RAW10" else "RAW16", "motor" to maker.label),
            phone = phone,
            // ×2 is decided later, by what this burst proves; Live and night stay at their size
            better = if (maker == PhotoEngine.MAX && k == 1 && (kind == ShotKind.AUTO || kind == ShotKind.DETAIL) && need < ShotPlanner.DIM && shot.frames >= 8)
                ShotSpec.Better(exif(shot, set, 2 * cw, 2 * ch, now, kind), history(2, 2 * cw, 2 * ch).attributes()) else null,
        )
    }

    private fun pct(v: Float) = "${(v * 100).roundToInt()} %"

    private fun crop(w: Int, h: Int, a: PhotoAspect): Pair<Int, Int> {
        val long = max(w, h)
        val short = min(w, h)
        val (l, s) = when (a) {
            PhotoAspect.R4_3 -> long to short
            PhotoAspect.R16_9 -> long to min(short, long * 9 / 16 and 1.inv())
            PhotoAspect.R1_1 -> short to short
        }
        return if (w >= h) l to s else s to l
    }

    private fun exif(shot: CapturedShot, set: CameraSettings, w: Int, h: Int, now: Long, kind: ShotKind): ByteArray {
        val d = Date(now)
        val tz = TimeZone.getDefault().getOffset(now) / 60_000
        return ExifBlock.build(ShotExif(
            make = Build.MANUFACTURER, model = Build.MODEL, software = "LR Camera ${BuildConfig.VERSION_NAME} (LR Fusion 2)",
            dateTime = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(d), subSec = SimpleDateFormat("SSS", Locale.US).format(d),
            offset = String.format(Locale.US, "%s%02d:%02d", if (tz < 0) "-" else "+", abs(tz) / 60, abs(tz) % 60), width = w, height = h,
            exposureS = shot.exposureNs / 1e9, iso = shot.iso, aperture = shot.aperture, focalMm = shot.focalMm, focal35 = shot.lens.focal35?.let { (it * shot.zoom.coerceAtLeast(1f)).roundToInt() },
            evBias = _ui.value.evStops, digitalZoom = shot.zoom, subjectDistanceM = shot.focusDiopters?.takeIf { it > 0.05f }?.let { 1f / it }, flash = shot.flash,
            manualExposure = _ui.value.pro.manualExposure && kind == ShotKind.PRO, manualWhiteBalance = kind == ShotKind.PRO && _ui.value.pro.wb != WbPreset.AUTO, night = kind == ShotKind.NIGHT,
            lens = "${if (shot.lens.isFront) "Frontal" else "Trasera"} ${shot.lens.focal35 ?: "?"} mm f/${shot.aperture ?: "?"}",
        ))
    }

    /** Clockwise degrees that make the sensor's picture upright for how the phone is held. */
    private fun upright(l: Lens): Int {
        val d = when (rotation) { Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0 }
        return if (l.isFront) (l.orientation + d) % 360 else (l.orientation - d + 360) % 360
    }

    private fun exifOrientation(l: Lens?): Int = when (l?.let { upright(it) }) { 90 -> 6; 180 -> 3; 270 -> 8; else -> 1 }

    /** Cameras without RAW: the phone's own processing, clearly marked as such. */
    private suspend fun system(s: CameraUi) {
        val l = s.engine.lens ?: return
        val flash = s.flash == FlashSetting.ON || (s.flash == FlashSetting.AUTO && s.engine.need > ShotPlanner.DARK)
        val touch = SystemClock.elapsedRealtimeNanos()
        val rot = upright(l)
        val clip = if (s.mode != LrMode.LIVE) null else scope.async(Dispatchers.IO) { engine.live?.capture((if (l.realtimeClock) touch else System.nanoTime()) / 1000, settings.current.liveSeconds, rot, context.cacheDir) }
        val scene = when (s.mode) { LrMode.NIGHT -> CameraMetadata.CONTROL_SCENE_MODE_NIGHT; LrMode.HDR -> CameraMetadata.CONTROL_SCENE_MODE_HDR; else -> null }
        val jpeg = engine.shootSystemJpeg(settings.current.jpegQuality, rot, flash, scene) ?: run { say("La cámara no entregó la foto.", true); return }
        save(jpeg, "LR_${stamp(System.currentTimeMillis())}$nameTag", clip?.await(), ShotHistory(linkedMapOf(ShotHistory.ENGINE to "Procesador del teléfono", ShotHistory.MODE to s.mode.label, ShotHistory.RESOLUTION to "la del modo normal del sistema")))
    }

    private suspend fun save(jpeg: ByteArray, base: String, clip: LiveEncoder.Clip?, h: ShotHistory) = withContext(Dispatchers.IO) {
        val name = if (clip != null) MotionPhoto.fileName(base) else "$base.jpg"
        val uri = writer.image(name, "image/jpeg", System.currentTimeMillis()) { o -> if (clip != null) MotionPhoto.write(jpeg, clip.mp4, o, clip.presentationUs) else o.write(ShotHistory.embed(jpeg, h)) }
        if (uri != null) lastSaved.value = uri else say("No se pudo guardar la foto.", true)
    }

    private suspend fun portrait(s: CameraUi) {
        val uri = x().takePortrait("LR_${stamp(System.currentTimeMillis())}", s.front && settings.current.mirrorFront)
        if (uri != null) lastSaved.value = uri else say("No se pudo guardar el retrato.", true)
    }

    /** 50 or 200 MP through a mode verified on this phone. The normal session has to make room for it. */
    private suspend fun native(h: HighRes) {
        val rot = lenses.firstOrNull { it.id == h.cameraId }?.let { upright(it) } ?: 90
        val still = freeze()
        change {
            engine.close()
            _ui.update { it.copy(ready = false, frozen = still) }
            var file: File? = null
            val why = withContext(Dispatchers.Default) { explorer.capture(h, 98, rot) { img, _ -> file = explorer.spill(img) } }
            val f = file
            if (why != null || f == null) say("La captura de ${h.megapixels.roundToInt()} MP falló: ${why ?: "sin datos"}", true)
            else withContext(Dispatchers.IO) {
                // the name and the history say what is in the file, not what was asked for
                val real = explorer.sizeOf(f)
                val full = h.isDelivered(real.width, real.height)
                val mp = if (full) h.megapixels.roundToInt() else (real.width.toLong() * real.height / 1e6).roundToInt()
                if (!full) say("La cámara entregó $mp MP en lugar de ${h.megapixels.roundToInt()}. La foto se guarda con su resolución real.", true)
                val history = ShotHistory(linkedMapOf(ShotHistory.ENGINE to "Procesador del teléfono", ShotHistory.MODE to "${h.megapixels.roundToInt()} MP",
                    ShotHistory.RESOLUTION to if (full) "nativa ${real.width}×${real.height}, comprobada en este teléfono" else "${real.width}×${real.height}: la cámara no entregó la que se pidió"))
                val name = "LR_${stamp(System.currentTimeMillis())}_${mp}MP.jpg"
                val uri = writer.image(name, "image/jpeg", System.currentTimeMillis()) { o -> f.inputStream().use { ShotHistory.embed(it, o, history) } }
                f.delete()
                if (uri != null) lastSaved.value = uri else say("No se pudo guardar la foto.", true)
            }
            open()
        }
    }

    private fun videoSaved(uri: Uri?, error: String?) {
        if (uri != null) { lastSaved.value = uri; if (settings.current.shutterSound) sound.play(MediaActionSound.STOP_VIDEO_RECORDING) }  // after closing the file: it is not heard in the video
        error?.let { say(it, true) }
    }

    // ================================================================== sensor explorer

    /** Closes the camera, explores, and opens it again. */
    suspend fun explore(deep: Boolean, line: (String) -> Unit): SensorExplorer.Report {
        change { engine.close(); closeVideo() }
        _ui.update { it.copy(ready = false) }
        val r = withContext(Dispatchers.Default) { explorer.explore(deep, line) }
        _ui.update { it.copy(native50 = explorer.verified(50), native200 = explorer.verified(200), explored = true) }
        if (visible) change { open() }
        return r
    }

    // ================================================================== memory

    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) { engine.allowRing(false); scope.launch { delay(20_000); engine.allowRing(true) } }
        if (queue.pending == 0) scope.launch(Dispatchers.Default) { NeuralEngine.release() }
    }
    override fun onConfigurationChanged(c: android.content.res.Configuration) = Unit
    @Deprecated("system callback") override fun onLowMemory() = Unit

    private fun stamp(ms: Long) = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(ms))

    private companion object {
        const val TAG = "LrController"
        /** If this phone was measured to need more than this for a photo, the automatic mode leaves the network out. */
        const val AI_PATIENCE_S = 25f
    }
}
