package dev.absolutelr.camera.capture

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.view.Surface
import dev.absolutelr.camera.BuildConfig
import dev.absolutelr.camera.live.LiveEncoder
import dev.absolutelr.camera.process.FusionNative
import dev.absolutelr.camera.process.SensorInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Combinations of streams, best first. The first one the camera accepts and really delivers is kept. */
enum class StreamPlan(val label: String, val raw: Boolean, val live: Boolean, val ten: Boolean, val jpeg: Boolean = false) {
    // both engines at once: only asked for when the photo is made with both
    BOTH_LIVE("Visor + RAW10 + JPEG del sistema + Live", true, true, true, true),
    BOTH16_LIVE("Visor + RAW16 + JPEG del sistema + Live", true, true, false, true),
    BOTH("Visor + RAW10 + JPEG del sistema", true, false, true, true),
    BOTH16("Visor + RAW16 + JPEG del sistema", true, false, false, true),
    RAW_LIVE("Visor + RAW10 + Live", true, true, true),
    RAW16_LIVE("Visor + RAW16 + Live", true, true, false),
    RAW16("Visor + RAW16", true, false, false),
    JPEG_LIVE("Visor + JPEG del sistema + Live", false, true, false, true),
    JPEG("Visor + JPEG del sistema", false, false, false, true),
}

enum class FocusState { IDLE, SCANNING, LOCKED, FAILED }

data class EngineState(
    val open: Boolean = false,
    val lens: Lens? = null,
    val plan: StreamPlan? = null,
    val raw: RawStream? = null,
    val ringOn: Boolean = false,
    val ringReady: Int = 0,
    val zoom: Float = 1f,
    val iso: Int? = null,
    val exposureNs: Long? = null,
    val boost: Float = 1f,
    val focusDiopters: Float? = null,
    val focus: FocusState = FocusState.IDLE,
    val afLabel: String = "",
    val fps: FrameClock.Report? = null,
    val fpsTarget: Range<Int>? = null,
    val faces: Int = 0,
    /** The encoder of the Live clip, as the system describes it. */
    val liveCodec: String? = null,
    val error: String? = null,
) {
    /** ISO·s the scene asks for; grows with darkness. */
    val need: Double get() = (iso ?: 100) * ((exposureNs ?: 10_000_000L) / 1e9) * boost
}

/** The place to draw disappeared while the camera was opening (the app was left, the screen changed). Not the camera's fault: try again. */
class ViewfinderGone : IllegalStateException("el visor se cerró mientras se abría la cámara")

/** A burst copied to native memory, with everything needed to develop it. The holder must destroy [handle]. */
class CapturedShot(
    val handle: Long,
    val lens: Lens,
    val plan: ShotPlan,
    val sensor: SensorInfo,
    val frames: Int,
    val width: Int,
    val height: Int,
    /** x0,y0,x1,y1 per face, in pixels of the burst. */
    val faces: IntArray,
    val iso: Int,
    val exposureNs: Long,
    val aperture: Float?,
    val focalMm: Float?,
    val focusDiopters: Float?,
    val flash: Boolean,
    val zoom: Float,
    /** Brightness gain between the nominal exposure and what the screen showed. */
    val gain: Float,
    /** Middle of the reference exposure minus the touch, in ms. Negative: the photo is from before the touch. */
    val lagMs: Float,
    /** Time until the last frame arrived, in ms after the touch. */
    val captureMs: Float,
    val sensorTimestampNs: Long,
    val clipped: Float,
    val bits: Int,
)

/**
 * The camera itself (Camera2): one session that serves every photo mode, a ring with the last RAW frames so that a photo
 * is the instant of the touch, and the exposure, focus and flash logic. Knows nothing about developing or about the UI.
 *
 * Threads: camera callbacks run on "lr-camera"; frames are copied to native memory on "lr-copy".
 */
class CameraEngine(private val context: Context) {
    private val thread = HandlerThread("lr-camera", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { r -> if (Thread.currentThread() === thread) r.run() else handler.post(r) }
    private val copyThread = HandlerThread("lr-copy", Process.THREAD_PRIORITY_FOREGROUND).apply { start() }
    private val copyDispatcher = Handler(copyThread.looper).asCoroutineDispatcher("lr-copy")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager = context.getSystemService(CameraManager::class.java)
    private val learned = Learned(object : Learned.Store {
        private val prefs = context.getSharedPreferences("lr_learned", Context.MODE_PRIVATE)
        override fun get(key: String) = prefs.getString(key, null)
        override fun set(key: String, value: String?) = prefs.edit().putString(key, value).apply()
        override fun clear() = prefs.edit().clear().apply()
    }, "${Build.FINGERPRINT} ${BuildConfig.VERSION_CODE}", SystemClock::elapsedRealtime)
    val motion = MotionMeter(context, handler)

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    val clock = FrameClock()
    val focusMs = Samples()
    /** Why each stream combination was rejected, for the diagnostics screen. */
    val planLog = ArrayList<String>()

    private val gate = Mutex()        // open / close / pause
    private val shots = Mutex()       // one burst at a time

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var rawReader: ImageReader? = null
    private var jpegReader: ImageReader? = null
    var live: LiveEncoder? = null
        private set
    private var viewSurface: Surface? = null
    @Volatile private var lens: Lens? = null
    @Volatile private var plan: StreamPlan? = null
    @Volatile private var raw: RawStream? = null
    @Volatile private var latest: TotalCaptureResult? = null
    @Volatile private var firstFrame: CompletableDeferred<Long>? = null
    private val ring = RawRing<Image, TotalCaptureResult>(RING) { runCatching { it.close() } }

    // what the repeating request says (only touched on the camera thread)
    private var zoom = 1f
    private var ev = 0
    private var pro: ProSettings? = null
    @Volatile private var touch: Array<MeteringRectangle>? = null
    private var touchAt = 0L
    private var touchTravel = 0f
    private var held = false
    /** The touched subject moved and [follow] goes after it: continuous focus, but inside its region. */
    private var following = false
    private var touchId = 0L
    private var torch = false
    private var liveOn = false
    @Volatile private var ringWanted = true
    @Volatile private var ringAllowed = true
    @Volatile private var fpsRange: Range<Int>? = null
    @Volatile private var smooth = false
    private var paused = false
    private var focusStart = 0L
    @Volatile private var focus = FocusState.IDLE
    private var unfocusedSince = 0L
    private var lastRescue = 0L

    /** Called when the camera is taken away (another app, an error). */
    var onLost: (String) -> Unit = {}
    /** DNG files need the 16-bit format. Applies the next time the camera opens. */
    @Volatile var prefer16 = false
    /** The current combination of streams does not deliver what it promised: open again (the next one is tried). */
    var onReopen: () -> Unit = {}

    // ================================================================== open and close

    /**
     * Opens [l] with the best combination of streams. [surface] suspends until the viewfinder surface exists: it runs
     * at the same time as the camera opens, so neither waits for the other. [wantSmooth]: true = 60 fps even if recent RAW
     * frames cannot be kept, false = always keep them, null = decide by measuring. [allowRaw] false: the phone's own
     * processing (ultra-wide end of a combined camera, where RAW would come from another lens). [both]: the phone's photo next to
     * the RAW frames. [needLive]: the movement comes first; if everything does not fit, the phone's photo is what stays out.
     */
    suspend fun open(l: Lens, wantSmooth: Boolean?, allowRaw: Boolean, both: Boolean, needLive: Boolean, surface: suspend () -> Surface) = gate.withLock {
        closeLocked()
        lens = l
        zoom = if (allowRaw) zoom.coerceIn(max(1f, l.zoom.start), max(1f, l.zoom.endInclusive)) else zoom.coerceIn(l.zoom)
        val opening = CompletableDeferred<CameraDevice>()
        scope.launch {
            // the encoder for Live is prepared while the camera opens
            if (l.liveSize != null && live?.size != l.liveSize) {
                live?.release()
                live = LiveEncoder(l.liveSize).takeIf { it.prepare() }
            }
            try { opening.complete(openDevice(l.id)) } catch (e: Exception) { opening.completeExceptionally(e) }
        }
        val s = surface()
        val d = opening.await()
        device = d
        if (!s.isValid) { closeLocked(); throw ViewfinderGone() }
        viewSurface = s
        // the best one first, except what this phone already showed that it cannot do; the last one always stays
        val order = StreamPlan.entries.filter { p ->
            (!p.raw || (allowRaw && l.raw(p.ten)?.bits == (if (p.ten) 10 else 16))) && (!p.live || live != null) && !(prefer16 && p.ten) && (both || !p.raw || !p.jpeg)
        }.filter { !it.raw || learned.worthTrying(key(l, it)) }
            .sortedByDescending { needLive && it.raw && it.live }   // stable: the rest keeps its order
        var error: Exception? = null
        for (p in order) {
            try {
                configure(d, l, p, s, wantSmooth)
                publish()
                return@withLock
            } catch (e: Exception) {
                if (!s.isValid) { closeLocked(); throw ViewfinderGone() }
                Log.w(TAG, "plan ${p.name} rejected", e)
                planLog += "${p.label}: ${e.message ?: e.javaClass.simpleName}"
                error = e
                releaseSession()
                if (device == null) break  // the camera was taken away: it says nothing about this combination
                if (e is Refused) learned.refused(key(l, p)) else learned.failed(key(l, p))
            }
        }
        closeLocked()
        throw IllegalStateException("La cámara no aceptó ninguna combinación (${error?.message ?: "sin detalle"})", error)
    }

    /** The system does not accept a combination of streams. Different from accepting it and then not delivering. */
    private class Refused(why: String) : IllegalStateException(why)
    private fun key(l: Lens, p: StreamPlan) = "${l.id}/${p.name}"
    private fun smoothKey(l: Lens) = "${l.id}/60fps"

    @SuppressLint("MissingPermission")
    private suspend fun openDevice(id: String): CameraDevice = suspendCancellableCoroutine { cont ->
        manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) { if (cont.isActive) cont.resume(d) else d.close() }
            override fun onDisconnected(d: CameraDevice) = lost(d, "Otra app tomó la cámara")
            override fun onError(d: CameraDevice, error: Int) = lost(d, "La cámara informó un error ($error)")
            private fun lost(d: CameraDevice, why: String) {
                d.close()
                if (cont.isActive) cont.resumeWithException(IllegalStateException(why))
                else if (device === d) { device = null; session = null; _state.value = _state.value.copy(open = false, error = why); onLost(why) }
            }
        })
    }

    private suspend fun configure(d: CameraDevice, l: Lens, p: StreamPlan, view: Surface, wantSmooth: Boolean?) {
        raw = if (p.raw) l.raw(p.ten) else null
        plan = p
        jpegMisses = 0
        ring.capacity = if (context.getSystemService(ActivityManager::class.java).isLowRamDevice) 3 else RING
        raw?.let { r ->
            rawReader = ImageReader.newInstance(r.size.width, r.size.height, r.format, ring.capacity + SPARE).apply {
                setOnImageAvailableListener({ onRaw(it) }, handler)
            }
        }
        if (p.jpeg) {
            val j = l.jpegSize ?: throw IllegalStateException("sin JPEG")
            jpegReader = ImageReader.newInstance(j.width, j.height, ImageFormat.JPEG, 3)
        }
        // smoothness: ask for 60 when the camera lists it; whether it can keep it with RAW is measured afterwards
        val can60 = l.fpsRanges.any { it.upper == 60 }
        smooth = can60 && (wantSmooth ?: learned.worthTrying(smoothKey(l)))
        ringWanted = p.raw && wantSmooth != true
        fpsRange = pickFps(l, if (smooth) 60 else 30)
        val outputs = ArrayList<OutputConfiguration>()
        outputs += OutputConfiguration(view)
        rawReader?.let { outputs += OutputConfiguration(it.surface) }
        jpegReader?.let { outputs += OutputConfiguration(it.surface) }
        if (p.live) live?.let { outputs += OutputConfiguration(it.surface).apply { timestampBase = OutputConfiguration.TIMESTAMP_BASE_SENSOR } }
        val s = withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<CameraCaptureSession> { cont ->
                val cfg = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor, object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(cs: CameraCaptureSession) { if (cont.isActive) cont.resume(cs) else cs.close() }
                    override fun onConfigureFailed(cs: CameraCaptureSession) { if (cont.isActive) cont.resumeWithException(Refused("la cámara rechazó la combinación")) }
                })
                cfg.sessionParameters = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    fpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                }.build()
                if (runCatching { d.isSessionConfigurationSupported(cfg) }.getOrDefault(true)) d.createCaptureSession(cfg)
                else if (cont.isActive) cont.resumeWithException(Refused("combinación no admitida"))
            }
        } ?: throw IllegalStateException("la cámara no respondió")
        session = s
        paused = false
        clock.reset()
        val first = CompletableDeferred<Long>()
        firstFrame = first
        val received = ring.received
        onCamera { repeat() }
        if (withTimeoutOrNull(3500) { first.await() } == null) throw IllegalStateException("el visor no entregó imágenes")
        motion.start()
        watch(l, p, received, wantSmooth)
    }

    /** Checks what the camera really delivers during the first seconds, without delaying the viewfinder. */
    private fun watch(l: Lens, p: StreamPlan, received: Long, wantSmooth: Boolean?) {
        scope.launch {
            if (p.raw && ringWanted) {
                delay(1500)
                if (session != null && plan == p && !paused && ringOn() && ring.received == received) {
                    planLog += "${p.label}: aceptada, pero no llegó ningún RAW"
                    learned.failed(key(l, p))
                    onReopen()
                    return@launch
                }
                learned.worked(key(l, p))
            }
            if (wantSmooth != null || !smooth) return@launch
            delay(1800)
            val exposure = latest?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return@launch
            val median = clock.medianNs() ?: return@launch
            if (session == null || paused || exposure > 14_000_000L) return@launch  // too dark to judge
            val sixty = median < 20_000_000L
            if (sixty) learned.worked(smoothKey(l)) else learned.failed(smoothKey(l))
            if (!sixty) onCamera { smooth = false; fpsRange = pickFps(l, 30); repeat() }
        }
    }

    private fun pickFps(l: Lens, target: Int): Range<Int>? {
        val r = l.fpsRanges
        // variable range with the lowest floor: the viewfinder can expose longer in the dark
        return r.filter { it.upper == target }.minByOrNull { it.lower } ?: r.filter { it.upper <= target }.maxWithOrNull(compareBy({ it.upper }, { -it.lower }))
    }

    suspend fun close() = gate.withLock { closeLocked() }

    private fun releaseSession() {
        runCatching { session?.close() }
        session = null
        latest = null
        firstFrame = null
        ring.clear()
        runCatching { rawReader?.close() }
        runCatching { jpegReader?.close() }
        rawReader = null
        jpegReader = null
        live?.stop()
        liveOn = false
    }

    private fun closeLocked() {
        scope.coroutineContext.cancelChildren()
        motion.stop()
        releaseSession()
        runCatching { device?.close() }
        device = null
        viewSurface = null
        plan = null
        touch = null
        following = false
        held = false
        torch = false
        focus = FocusState.IDLE
        _state.value = EngineState(zoom = zoom, lens = lens)
    }

    /** Stops streaming but keeps the camera ready: coming back from the gallery takes one frame. */
    suspend fun pause() = gate.withLock {
        val s = session ?: return@withLock
        paused = true
        runCatching { s.stopRepeating() }
        ring.clear()
        motion.stop()
    }

    /** False when the session is gone and the camera must be opened again. */
    suspend fun resume(): Boolean = gate.withLock {
        if (session == null) return@withLock false
        if (!paused) return@withLock true
        paused = false
        clock.reset()
        motion.start()
        onCamera { repeat() }
        true
    }

    fun release() {
        scope.launch { close(); live?.release(); live = null; motion.stop(); thread.quitSafely(); copyThread.quitSafely() }
    }

    // ================================================================== repeating request

    private fun onCamera(f: () -> Unit) { if (Thread.currentThread() === thread) f() else handler.post { runCatching(f).onFailure { Log.w(TAG, "camera task", it) } } }
    private fun ringOn() = ringWanted && ringAllowed && raw != null

    private fun CaptureRequest.Builder.common(l: Lens) {
        set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        if (l.zoom.endInclusive > l.zoom.start) set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        if (l.stabilized) set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        if (l.shadingMap && raw != null) set(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_ON)
        set(CaptureRequest.CONTROL_AWB_MODE, pro?.wb?.awb ?: CameraMetadata.CONTROL_AWB_MODE_AUTO)
    }

    /** (Re)sends the repeating request with the current state. Camera thread only. */
    private fun repeat(trigger: Int? = null) {
        val s = session ?: return
        val d = device ?: return
        val l = lens ?: return
        val view = viewSurface ?: return
        if (paused) return
        val b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
        b.addTarget(view)
        if (ringOn()) rawReader?.let { b.addTarget(it.surface) }
        if (liveOn) live?.let { b.addTarget(it.surface) }
        b.common(l)
        fpsRange?.let { b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        if (l.faceMode != 0) b.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, l.faceMode)
        val p = pro
        if (p != null && p.manualExposure && l.manualSensor) {
            val iso = (p.iso ?: latest?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 400).coerceIn(l.isoRange)
            val t = (p.shutterNs ?: latest?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 16_666_666L).coerceIn(l.exposureRange)
            b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            b.set(CaptureRequest.SENSOR_SENSITIVITY, iso)
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, t)
            b.set(CaptureRequest.SENSOR_FRAME_DURATION, max(t, 33_333_333L))
        } else {
            b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev.coerceIn(l.evRange))
            if (held) b.set(CaptureRequest.CONTROL_AE_LOCK, true)
        }
        if (torch && l.flash) b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
        val manualFocus = p?.focusDiopters
        when {
            manualFocus != null && CameraMetadata.CONTROL_AF_MODE_OFF in l.afModes -> {
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                b.set(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocus.coerceIn(0f, l.minFocusDiopters))
            }
            touch != null && following -> {
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                b.set(CaptureRequest.CONTROL_AF_REGIONS, touch)
                if (l.aeRegions > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, touch)
            }
            touch != null && CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes -> {
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                if (l.afRegions > 0) b.set(CaptureRequest.CONTROL_AF_REGIONS, touch)
                if (l.aeRegions > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, touch)
            }
            else -> b.set(CaptureRequest.CONTROL_AF_MODE, continuousAf(l))
        }
        if (trigger != null) {
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, trigger)
            s.capture(b.build(), previewCallback, handler)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
        }
        s.setRepeatingRequest(b.build(), previewCallback, handler)
    }

    private fun continuousAf(l: Lens) = when {
        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in l.afModes -> CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes -> CameraMetadata.CONTROL_AF_MODE_AUTO
        else -> CameraMetadata.CONTROL_AF_MODE_OFF
    }

    private val previewCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            latest = result
            val ts = result[CaptureResult.SENSOR_TIMESTAMP] ?: return
            clock.onFrame(ts, result.frameNumber)
            firstFrame?.complete(SystemClock.elapsedRealtime())
            if (ringOn()) ring.onMeta(ts, result)
            trackFocus(result)
        }

        override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) = clock.onDropped()
    }

    private fun onRaw(r: ImageReader) {
        while (true) {
            val img = try { r.acquireNextImage() } catch (_: IllegalStateException) { null } ?: return
            if (rawReader !== r) { img.close(); return }
            ring.onImage(img.timestamp, img)
            shotSignal.trySend(Unit)
        }
    }

    // ================================================================== focus

    private fun trackFocus(r: TotalCaptureResult) {
        val af = r[CaptureResult.CONTROL_AF_STATE] ?: return
        val now = SystemClock.elapsedRealtime()
        if (touch != null) {
            if (following) {
                when (af) {
                    CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN -> focus = FocusState.SCANNING
                    CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED, CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED -> focus = FocusState.LOCKED
                }
            } else if (focus == FocusState.SCANNING && now - focusStart > 60) {
                when (af) {
                    CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED -> { focus = FocusState.LOCKED; focusMs.add((now - focusStart).toFloat()) }
                    CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> focus = FocusState.FAILED
                }
            }
            // the touched point stops mattering when the phone points elsewhere or the light changes
            if (!held && now - touchAt > 1500 && now - evAt > 2500) {
                val moved = motion.travelled - touchTravel > 0.45f
                val scene = r[CaptureResult.CONTROL_AF_SCENE_CHANGE] == CameraMetadata.CONTROL_AF_SCENE_CHANGE_DETECTED
                if (moved || scene || now - touchAt > 12_000) letGo()
            }
            return
        }
        // Continuous focus sometimes gives up near an object: ask it to look again instead of staying blurred.
        if (af == CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED) {
            if (unfocusedSince == 0L) unfocusedSince = now
            if (now - unfocusedSince > 700 && now - lastRescue > 1800) { lastRescue = now; onCamera { repeat(CameraMetadata.CONTROL_AF_TRIGGER_CANCEL) } }
        } else {
            unfocusedSince = 0L
        }
    }

    /**
     * Focus and meter at a point of the picture (0..1, upright, without the crop of the view).
     * [hold]: keep focus and exposure until released. [id]: which touch it is, for [follow].
     */
    fun focusAt(u: Float, v: Float, hold: Boolean, id: Long = 0) = onCamera {
        val l = lens ?: return@onCamera
        if (pro?.focusDiopters != null) return@onCamera
        touch = arrayOf(region(l, u, v))
        touchId = id
        following = false
        touchAt = SystemClock.elapsedRealtime()
        touchTravel = motion.travelled
        focusStart = touchAt
        focus = if (CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes && l.minFocusDiopters > 0f) FocusState.SCANNING else FocusState.LOCKED
        held = false
        repeat(CameraMetadata.CONTROL_AF_TRIGGER_START)
        if (hold) handler.postDelayed({ if (touch != null) { held = true; repeat() } }, 700)
    }

    private fun region(l: Lens, u: Float, v: Float): MeteringRectangle {
        val a = l.activeArray
        val (sx, sy) = l.toSensor(u, v)
        val half = (min(a.width(), a.height()) * 0.055f).roundToInt()
        val cx = (a.left + sx * a.width()).roundToInt().coerceIn(a.left + half, a.right - half)
        val cy = (a.top + sy * a.height()).roundToInt().coerceIn(a.top + half, a.bottom - half)
        return MeteringRectangle(cx - half, cy - half, 2 * half, 2 * half, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }

    /**
     * The subject of touch [id] is now here (several calls per second, see SubjectTracker). Focus and exposure go with it: moving the
     * phone no longer lets it go. The lens only moves again if the subject did, so framing after touching does not lose the focus.
     */
    fun follow(u: Float, v: Float, id: Long) = onCamera {
        val l = lens ?: return@onCamera
        val old = touch?.firstOrNull() ?: return@onCamera
        if (held || id != touchId || pro?.focusDiopters != null) return@onCamera
        touchAt = SystemClock.elapsedRealtime()
        touchTravel = motion.travelled
        if (touchAt - evAt < 1500) return@onCamera  // the light is being adjusted: the lens does not move
        if (!following && focus == FocusState.SCANNING) return@onCamera  // first it finishes focusing where it was touched
        val r = region(l, u, v)
        if (max(abs(r.x - old.x), abs(r.y - old.y)) < r.width * 0.3f) return@onCamera
        touch = arrayOf(r)
        following = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in l.afModes && l.afRegions > 0
        repeat()
    }

    /** There is a touched subject. False once it was let go. */
    val touching: Boolean get() = touch != null

    private fun letGo() = onCamera { touch = null; following = false; held = false; focus = FocusState.IDLE; repeat(CameraMetadata.CONTROL_AF_TRIGGER_CANCEL) }
    fun releaseFocus() = letGo()
    val focusHeld: Boolean get() = held

    // ================================================================== controls

    /** RAW always covers the main lens: below 1× the photo would not match the viewfinder. */
    val zoomRange: ClosedFloatingPointRange<Float>
        get() { val z = lens?.zoom ?: return 1f..1f; return if (plan?.raw == true) max(1f, z.start)..max(1f, z.endInclusive) else z }
    fun setZoom(z: Float) = onCamera { val n = z.coerceIn(zoomRange); if (n != zoom) { zoom = n; repeat() } }
    val currentZoom: Float get() = zoom
    /**
     * Only the light. The focus stays where it is: while the brightness moves, the system sees "another scene" and the continuous
     * focus would look for it again, so the lens is held still and the touch does not expire.
     */
    fun setEv(stops: Float) = onCamera {
        val l = lens ?: return@onCamera
        val n = if (l.evStep > 0f) (stops / l.evStep).roundToInt().coerceIn(l.evRange) else 0
        if (touch != null) {
            evAt = SystemClock.elapsedRealtime()
            touchAt = evAt
            touchTravel = motion.travelled
            if (following && CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes) { following = false; ev = n; repeat(); return@onCamera }
        }
        if (n != ev) { ev = n; repeat() }
    }
    private var evAt = 0L
    fun setPro(p: ProSettings?) = onCamera { if (p != pro) { pro = p; repeat() } }
    fun setTorch(on: Boolean) = onCamera { if (on != torch) { torch = on; repeat() } }

    /** Heat or low memory: stop keeping recent RAW frames. Photos still work, with a little more delay. */
    fun allowRing(on: Boolean) = onCamera { if (on != ringAllowed) { ringAllowed = on; if (!on) ring.clear(); repeat() } }

    /** Feeds the Live encoder. False if this camera cannot do it in the current session. */
    fun setLive(on: Boolean): Boolean {
        val l = live
        if (on && (plan?.live != true || l == null)) return false
        onCamera {
            if (on == liveOn) return@onCamera
            if (on) { if (l?.start() == true) { liveOn = true; repeat() } }
            else { liveOn = false; repeat(); handler.postDelayed({ if (!liveOn) l?.stop() }, 250) }
        }
        return true
    }

    // when the last RAW frame arrived, to notice a stream that stops
    private var rawCount = -1L
    private var rawAt = 0L
    private var rescuedAt = 0L

    /** The viewfinder goes on but RAW frames stopped coming: open the camera again instead of failing the next photos. */
    private fun guardRaw() {
        val now = SystemClock.elapsedRealtime()
        if (session == null || paused || !ringOn() || shots.isLocked || ring.received != rawCount) { rawCount = ring.received; rawAt = now; return }
        if (now - rawAt < 4000 || now - rescuedAt < 30_000) return
        rescuedAt = now
        rawAt = now
        Log.w(TAG, "RAW stream stopped (${ring.held} held): reopening")
        planLog += "${plan?.label}: los RAW dejaron de llegar; se abrió la cámara de nuevo"
        onReopen()
    }

    /** Copies the last measurements into [state]. Called a few times per second, not on every frame. */
    fun publish() {
        guardRaw()
        val r = latest
        val l = lens
        _state.value = _state.value.copy(
            open = session != null, lens = l, plan = plan, raw = raw, ringOn = ringOn(), ringReady = ring.ready, zoom = zoom,
            iso = r?.get(CaptureResult.SENSOR_SENSITIVITY), exposureNs = r?.get(CaptureResult.SENSOR_EXPOSURE_TIME),
            boost = (r?.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100).coerceAtLeast(100) / 100f,
            focusDiopters = r?.get(CaptureResult.LENS_FOCUS_DISTANCE), focus = focus, afLabel = afLabel(r), fps = clock.report(), fpsTarget = fpsRange,
            faces = r?.get(CaptureResult.STATISTICS_FACES)?.size ?: 0, liveCodec = live?.codecName, error = null,
        )
    }

    private fun afLabel(r: TotalCaptureResult?) = when (r?.get(CaptureResult.CONTROL_AF_STATE)) {
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN, CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN -> "buscando"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED, CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED -> "en foco"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED, CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> "sin foco"
        else -> "–"
    }

    // ================================================================== photo

    private val shotSignal = Channel<Unit>(Channel.CONFLATED)
    /** Times in a row that the phone's photo did not arrive in this session. */
    private var jpegMisses = 0
    private class Pending(val exposures: List<Exposure>) {
        val expected = LinkedHashMap<Long, Exposure>()
        @Volatile var failed = 0
        /** The shot is over: frames that arrive from now on are ordinary ones. */
        var closed = false
    }

    fun scene(): SceneReading {
        val r = latest
        val rs = raw
        val clip = if (rs == null || !ringOn()) 0f else ring.peekNewest { img, _ -> runCatching { clippedOf(img, rs) }.getOrDefault(0f) } ?: 0f
        return SceneReading(
            iso = r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 400,
            exposureNs = r?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 20_000_000L,
            boost = (r?.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100).coerceAtLeast(100) / 100f,
            clipped = clip, shake = motion.shake(), faces = r?.get(CaptureResult.STATISTICS_FACES)?.size ?: 0,
            flickerNs = when (r?.get(CaptureResult.STATISTICS_SCENE_FLICKER)) {
                CameraMetadata.STATISTICS_SCENE_FLICKER_50HZ -> 10_000_000L
                CameraMetadata.STATISTICS_SCENE_FLICKER_60HZ -> 8_333_333L
                else -> ShotPlanner.flickerOf(Locale.getDefault().country)  // many phones never report it
            },
        )
    }

    private fun clippedOf(img: Image, rs: RawStream): Float {
        val p = img.planes[0]
        val white = if (rs.bits == 10) 1023 else lens?.white ?: 1023
        return FusionNative.clippedFraction(p.buffer, p.rowStride, rs.bits, img.width, img.height, lens?.cfa ?: 0, white)
    }

    val limits: SensorLimits? get() = lens?.limits(raw)
    val ringReady: Int get() = if (ringOn()) ring.ready else 0

    /**
     * Takes a photo: frames of the ring nearest to the touch plus the new ones of [p], copied to native memory.
     * [pressedNs]: SystemClock.elapsedRealtimeNanos of the touch. [onReference] can use the reference image before it is
     * released (DNG). Null if the camera did not deliver.
     */
    suspend fun shoot(p: ShotPlan, pressedNs: Long, onReference: ((Image, TotalCaptureResult, CameraCharacteristics) -> Unit)? = null): CapturedShot? = shots.withLock {
        val l = lens ?: return null
        val s = session ?: return null
        val d = device ?: return null
        val rs = raw ?: return null
        val reader = rawReader ?: return null
        // the sensor clock is elapsedRealtime or uptime, depending on the phone
        val press = if (l.realtimeClock) pressedNs else pressedNs - (SystemClock.elapsedRealtimeNanos() - System.nanoTime())
        val z = zoom
        val W = rs.size.width
        val H = rs.size.height
        // the whole picture at 1×, not a rounded one
        val cw = if (z <= 1f) W and 1.inv() else ((W / z).toInt() and 15.inv()).coerceIn(256, W)
        val ch = if (z <= 1f) H and 1.inv() else ((H / z).toInt() and 15.inv()).coerceIn(256, H)
        // with zoom there is more sensor around the picture: a margin gives every frame something to put at the edges
        val bw = (cw + 2 * MARGIN).coerceAtMost(W and 1.inv())
        val bh = (ch + 2 * MARGIN).coerceAtMost(H and 1.inv())
        val handle = FusionNative.create(W, H, ((W - bw) / 2) and 1.inv(), ((H - bh) / 2) and 1.inv(), bw, bh)
        if (handle == 0L) return null
        var done = false
        val owned = ArrayList<Image>()     // images out of the ring: whatever happens, they are closed at the end
        var pending: Pending? = null
        try {
            val oldest = press - 700_000_000L
            val taken = if (p.fromRing > 0) ring.takeNear(press, p.fromRing) { t, m -> t > oldest && sharp(m) } else emptyList()
            taken.forEach { owned += it.image }
            val missing = p.fromRing - taken.size
            val base = p.fresh.firstOrNull { it.isNominal } ?: latest?.let { Exposure(it[CaptureResult.SENSOR_SENSITIVITY] ?: 400, it[CaptureResult.SENSOR_EXPOSURE_TIME] ?: 20_000_000L, 1f) }
                ?: return null
            val fresh = ShotPlanner.order(List(missing) { base }, p.fresh, haveReference = taken.isNotEmpty())
            val waiting = Pending(fresh)
            pending = waiting
            var reference: TotalCaptureResult? = null
            var clip = 0f
            var added = 0
            suspend fun ingest(e: RawRing.Entry<Image, TotalCaptureResult>, nominalKnown: Boolean) = withContext(copyDispatcher) {
                try {
                    val iso = e.meta[CaptureResult.SENSOR_SENSITIVITY] ?: base.iso
                    val t = e.meta[CaptureResult.SENSOR_EXPOSURE_TIME] ?: base.exposureNs
                    val evOf = (iso * (t / 1e9) / p.nominal).toFloat()
                    val nominal = nominalKnown && evOf in 0.8f..1.25f
                    if (nominal && reference == null) {
                        reference = e.meta
                        clip = clippedOf(e.image, rs)
                        onReference?.let { f -> runCatching { f(e.image, e.meta, manager.getCameraCharacteristics(l.id)) }.onFailure { Log.w(TAG, "reference", it) } }
                    }
                    val (ns, no) = l.noise(e.meta)
                    val plane = e.image.planes[0]
                    val n = FusionNative.add(handle, plane.buffer, plane.rowStride, rs.bits, evOf.coerceIn(0.01f, 16f), ns, no, nominal)
                    if (n > 0) added = n else Log.w(TAG, "RAW frame rejected: $n")
                } finally {
                    e.image.close()
                }
            }
            if (fresh.isNotEmpty()) {
                if (fresh.size > 6) ring.clear()  // a long burst needs the buffers
                val cb = shotCallback(waiting, reader.surface)
                val requests = fresh.map { e -> stillRequest(d, l, reader.surface, e, rs, showOnScreen = (missing > 0 && e === base) || (e.isNominal && e.exposureNs < 50_000_000L)) }
                s.captureBurst(requests, cb, handler)
            }
            for (e in taken) ingest(e, true)
            if (fresh.isNotEmpty()) {
                val limit = fresh.sumOf { max(it.exposureNs, rs.frameNs) } / 1_000_000 + 160L * fresh.size + 2500
                var got = 0
                withTimeoutOrNull(limit) {
                    while (got + waiting.failed < fresh.size) {
                        val next = synchronized(waiting) { waiting.expected.keys.toList() }.firstNotNullOfOrNull { t -> ring.takeReserved(t) }
                        if (next == null) { withTimeoutOrNull(60) { shotSignal.receive() }; continue }
                        owned += next.image
                        val e = synchronized(waiting) { waiting.expected.remove(next.timestamp) }
                        ingest(next, e?.isNominal == true)
                        got++
                    }
                }
                if (got < fresh.size) Log.w(TAG, "burst: $got of ${fresh.size} new frames (${waiting.failed} failed)")
            }
            val ref = reference ?: latest
            if (added < 1 || ref == null) return null
            val t = ref[CaptureResult.SENSOR_EXPOSURE_TIME] ?: base.exposureNs
            val ts = ref[CaptureResult.SENSOR_TIMESTAMP] ?: press
            val now = if (l.realtimeClock) SystemClock.elapsedRealtimeNanos() else System.nanoTime()
            done = true
            return CapturedShot(
                handle = handle, lens = l, plan = p, sensor = l.sensorInfo(ref, rs.bits), frames = added, width = cw, height = ch,
                faces = faces(ref, l, cw, ch, (bw - cw) / 2, (bh - ch) / 2), iso = ref[CaptureResult.SENSOR_SENSITIVITY] ?: base.iso, exposureNs = t,
                aperture = ref[CaptureResult.LENS_APERTURE] ?: l.aperture, focalMm = ref[CaptureResult.LENS_FOCAL_LENGTH] ?: l.focalMm,
                focusDiopters = ref[CaptureResult.LENS_FOCUS_DISTANCE], flash = torch, zoom = z, gain = p.gain,
                lagMs = (ts + t / 2 - press) / 1e6f, captureMs = (now - press) / 1e6f, sensorTimestampNs = ts, clipped = clip, bits = rs.bits,
            )
        } catch (e: Exception) {
            Log.e(TAG, "shot failed", e)
            return null
        } finally {
            // Frames that nobody will collect go back to the camera, those that have not even started included. One that
            // stays reserved takes a buffer for ever, and without buffers the camera stops delivering RAW.
            pending?.let { w -> synchronized(w) { w.closed = true; w.expected.keys.toList() }.forEach { ring.cancel(it) } }
            owned.forEach { runCatching { it.close() } }   // no effect on those already closed
            if (!done) FusionNative.destroy(handle)
        }
    }

    /** A frame taken while the lens was still moving is no good as the instant of the photo. */
    private fun sharp(r: TotalCaptureResult): Boolean {
        val af = r[CaptureResult.CONTROL_AF_STATE]
        return af != CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN && af != CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN &&
            r[CaptureResult.LENS_STATE] != CameraMetadata.LENS_STATE_MOVING
    }

    /** If focus is still being searched, waits a moment for it. A photo out of focus is never worth the 0.4 s. */
    suspend fun settle() {
        withTimeoutOrNull(450) {
            while (true) {
                val r = latest ?: return@withTimeoutOrNull
                if (sharp(r)) return@withTimeoutOrNull
                delay(12)
            }
        }
    }

    /** Waits, a second and a half at most, for exposure and focus to settle after opening. */
    suspend fun converge() {
        withTimeoutOrNull(1500) {
            var calm = 0
            while (calm < 3) {
                delay(33)
                val r = latest ?: continue
                val ae = r[CaptureResult.CONTROL_AE_STATE]
                calm = if (sharp(r) && ae != CameraMetadata.CONTROL_AE_STATE_SEARCHING && ae != CameraMetadata.CONTROL_AE_STATE_INACTIVE) calm + 1 else 0
            }
        }
    }

    private fun shotCallback(p: Pending, rawTarget: Surface) = object : CameraCaptureSession.CaptureCallback() {
        private var i = 0
        override fun onCaptureStarted(s: CameraCaptureSession, r: CaptureRequest, timestamp: Long, frame: Long) {
            synchronized(p) {
                if (p.closed) return
                ring.reserve(timestamp)
                p.expected[timestamp] = p.exposures.getOrElse(i++) { p.exposures.last() }
            }
        }
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            result[CaptureResult.SENSOR_TIMESTAMP]?.let { ring.onMeta(it, result) }
            shotSignal.trySend(Unit)
        }
        override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) { p.failed++; shotSignal.trySend(Unit) }
        override fun onCaptureBufferLost(s: CameraCaptureSession, r: CaptureRequest, target: Surface, frame: Long) {
            if (target == rawTarget) { p.failed++; shotSignal.trySend(Unit) }   // the same frame can also go to the viewfinder: losing that one is nothing
        }
    }

    private fun stillRequest(d: CameraDevice, l: Lens, target: Surface, e: Exposure, rs: RawStream, showOnScreen: Boolean): CaptureRequest =
        d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(target)
            if (showOnScreen) viewSurface?.let { addTarget(it) }
            if (liveOn && showOnScreen) live?.let { addTarget(it.surface) }
            common(l)
            if (l.manualSensor) {
                set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, e.iso.coerceIn(l.isoRange))
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, e.exposureNs.coerceIn(l.exposureRange))
                set(CaptureRequest.SENSOR_FRAME_DURATION, max(e.exposureNs, rs.frameNs))
            } else {
                set(CaptureRequest.CONTROL_AE_LOCK, true)
            }
            if (pro?.wb == null || pro?.wb == WbPreset.AUTO) set(CaptureRequest.CONTROL_AWB_LOCK, true)
            val f = pro?.focusDiopters ?: latest?.get(CaptureResult.LENS_FOCUS_DISTANCE)
            if (l.minFocusDiopters > 0f && f != null && CameraMetadata.CONTROL_AF_MODE_OFF in l.afModes) {
                set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                set(CaptureRequest.LENS_FOCUS_DISTANCE, f)
            } else {
                set(CaptureRequest.CONTROL_AF_MODE, continuousAf(l))
            }
            if (torch && l.flash) set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
        }.build()

    /** Faces in pixels of the burst. The camera gives them relative to the zoomed view ([w]×[h]), which starts at [dx], [dy]. */
    private fun faces(r: TotalCaptureResult, l: Lens, w: Int, h: Int, dx: Int, dy: Int): IntArray {
        val a = l.activeArray
        return r[CaptureResult.STATISTICS_FACES].orEmpty().take(8).flatMap { f ->
            val b: Rect = f.bounds ?: return@flatMap emptyList()
            fun x(v: Int) = dx + (v - a.left).toFloat() / a.width() * w
            fun y(v: Int) = dy + (v - a.top).toFloat() / a.height() * h
            listOf(x(b.left), y(b.top), x(b.right), y(b.bottom))
                .map { it.roundToInt() }
        }.toIntArray()
    }

    /** Lights the scene for a flash photo: torch on until exposure settles. The caller turns it off afterwards. */
    suspend fun lightUp() {
        setTorch(true)
        delay(250)
        withTimeoutOrNull(1100) {
            var calm = 0
            while (calm < 3) {
                delay(33)
                val st = latest?.get(CaptureResult.CONTROL_AE_STATE)
                calm = if (st == CameraMetadata.CONTROL_AE_STATE_CONVERGED || st == CameraMetadata.CONTROL_AE_STATE_LOCKED) calm + 1 else 0
            }
        }
        ring.clear()
    }

    /** Photo developed by the phone's own processor. [scene]: what it is asked for (night, HDR), if it knows how to. */
    suspend fun shootSystemJpeg(quality: Int, rotation: Int, flash: Boolean, scene: Int? = null): ByteArray? = shots.withLock {
        val l = lens ?: return null
        val s = session ?: return null
        val d = device ?: return null
        val rd = jpegReader ?: return null
        // next to our frames it is an extra: the shutter does not wait for it as if it were the photo
        val extra = plan?.raw == true
        if (extra && jpegMisses >= 2) return null
        // one that arrived after its time would pass for this one
        while (true) { val old = runCatching { rd.acquireNextImage() }.getOrNull() ?: break; old.close() }
        val got = withTimeoutOrNull(if (extra) (if (scene == null) 4000L else 9000L) else if (scene == null) 8000L else 20_000L) {
            suspendCancellableCoroutine<ByteArray?> { cont ->
                rd.setOnImageAvailableListener({ r ->
                    val b = runCatching { r.acquireNextImage()?.use { i -> i.planes[0].buffer.let { buf -> ByteArray(buf.remaining()).also { buf.get(it) } } } }.getOrNull()
                    if (cont.isActive) cont.resume(b)
                }, handler)
                val req = d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(rd.surface)
                    if (liveOn && plan?.raw == true) { live?.let { addTarget(it.surface) }; viewSurface?.let { addTarget(it) } }   // the clip goes on: this photo must not leave a hole in it
                    common(l)
                    set(CaptureRequest.CONTROL_AE_MODE, if (flash && l.flash) CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH else CameraMetadata.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev.coerceIn(l.evRange))
                    // what was touched keeps its focus and its light: asking for another focus mode here would let it go
                    val t = touch
                    if (t != null && !following && CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes) set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                    else set(CaptureRequest.CONTROL_AF_MODE, continuousAf(l))
                    if (t != null && l.afRegions > 0) set(CaptureRequest.CONTROL_AF_REGIONS, t)
                    if (t != null && l.aeRegions > 0) set(CaptureRequest.CONTROL_AE_REGIONS, t)
                    if (held) set(CaptureRequest.CONTROL_AE_LOCK, true)
                    if (scene != null && scene in l.sceneModes) { set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_USE_SCENE_MODE); set(CaptureRequest.CONTROL_SCENE_MODE, scene) }
                    set(CaptureRequest.JPEG_QUALITY, quality.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, rotation)
                }.build()
                try { s.capture(req, object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) { if (cont.isActive) cont.resume(null) }
                }, handler) } catch (e: Exception) { if (cont.isActive) cont.resume(null) }
            }
        }
        jpegMisses = if (got == null) jpegMisses + 1 else 0
        if (extra && jpegMisses == 2) planLog += "${plan?.label}: la foto del teléfono no llegó dos veces; se sigue sin ella"
        got
    }

    val characteristics: CameraCharacteristics? get() = lens?.let { runCatching { manager.getCameraCharacteristics(it.id) }.getOrNull() }

    private companion object {
        const val TAG = "LrCamera"
        /** RAW frames kept from before the touch. At 30 per second, the last 0.2 s. */
        const val RING = 6
        /** Raw pixels kept around a zoomed picture. */
        const val MARGIN = 48
        /** Buffers for frames being copied or exposed. */
        const val SPARE = 5
    }
}
