package dev.absolutelr.camera.video

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.DynamicRangeProfiles
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import dev.absolutelr.camera.BuildConfig
import dev.absolutelr.camera.capture.FrameClock
import dev.absolutelr.camera.capture.Learned
import dev.absolutelr.camera.capture.Lens
import dev.absolutelr.camera.capture.ViewfinderGone
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.MediaWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Video straight on Camera2: the camera writes into the hardware encoder through a surface that lives as long as the
 * session, so starting and stopping a recording never rebuilds anything and the picture does not jump.
 *
 * What is on the label is what is configured, and the rate is then measured on the frames that arrive.
 */
class VideoEngine(private val context: Context) : VideoBackend {
    private val thread = HandlerThread("lr-video", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { r -> if (Thread.currentThread() === thread) r.run() else handler.post(r) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager = context.getSystemService(CameraManager::class.java)
    private val gate = Mutex()

    private val _state = MutableStateFlow(VideoState())
    override val state: StateFlow<VideoState> = _state.asStateFlow()
    override var onSaved: (Uri?, String?) -> Unit = { _, _ -> }
    /** The camera was taken away or failed. */
    var onLost: (String) -> Unit = {}
    val clock = FrameClock()
    /** This way of asking does not keep the rate and there is another to try: open again. */
    var onReopen: () -> Unit = {}
    /** False while somebody else measures (test bench). */
    @Volatile var learning = true
    private val paths = RatePaths(object : Learned.Store {
        private val p = context.getSharedPreferences("lr_video_paths", Context.MODE_PRIVATE)
        override fun get(key: String) = p.getString(key, null)
        override fun set(key: String, value: String?) = p.edit().putString(key, value).apply()
        override fun clear() = p.edit().clear().apply()
    }, "${android.os.Build.VERSION.INCREMENTAL}/${BuildConfig.VERSION_NAME}")
    private val power = context.getSystemService(android.os.PowerManager::class.java)
    @Volatile private var path = VideoPath.PLAIN
    private var lastTake: String? = null
    private fun pathReport(m: VideoMode) = path.label + paths.describe(key(m)).let { if (it.isEmpty()) "" else " (medido: $it)" }
    private fun key(m: VideoMode) = "${lens?.id} ${m.short}${if (m.hdr) " HDR" else ""}${if (m.stabilization != 0) " EIS" else ""}"

    /** Why a combination was not used, for the diagnostics screen. */
    val log = ArrayList<String>()

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var viewSurface: Surface? = null
    private var recordSurface: Surface? = null
    @Volatile private var lens: Lens? = null
    @Volatile private var mode: VideoMode? = null
    private var fps: Range<Int>? = null
    @Volatile private var first: CompletableDeferred<Unit>? = null
    private var rotation = Surface.ROTATION_0
    private var recordingRotation = 90

    // state of the repeating request (video thread only)
    private var zoom = 1f
    private var ev = 0
    private var evStops = 0f
    private var torch = false
    @Volatile private var touch: Array<MeteringRectangle>? = null
    private var touchUntil = 0L
    private var touchId = 0L
    /** The touched subject moved and [follow] goes after it. */
    private var following = false
    private var held = false
    private var writing = false

    private class Take(val recorder: MediaRecorder, val uri: Uri, val file: ParcelFileDescriptor, val since: Long) { var pausedAt = 0L; var pausedMs = 0L }
    private var take: Take? = null
    private var ticker: Job? = null
    private val takeLock = Mutex()

    // ================================================================== open and close

    /** Opens [l] with the richest mode it accepts of [modes]. Throws if none works. */
    suspend fun start(l: Lens, modes: VideoModes, s: CameraSettings, surface: suspend (Size) -> Surface) = gate.withLock {
        closeLocked()
        val ladder = modes.ladder(s)
        if (ladder.isEmpty()) throw IllegalStateException("la cámara no publica tamaños de video")
        lens = l
        zoom = zoom.coerceIn(l.zoom)
        val opening = CompletableDeferred<CameraDevice>()
        scope.launch { try { opening.complete(openDevice(l.id)) } catch (e: Exception) { opening.completeExceptionally(e) } }
        path = pathFor(ladder.first(), modes)
        val view = surface(viewfinder(l, if (path == VideoPath.LIGHT) 1280 else 1920))
        device = opening.await()
        if (!view.isValid) { closeLocked(); throw ViewfinderGone() }
        viewSurface = view
        var error: Exception? = null
        for (m in ladder) {
            try {
                if (m !== ladder.first()) path = VideoPath.PLAIN
                configure(m, modes, view)
                mode = m
                val rates = modes.rates(m.size)
                _state.value = VideoState(
                    ready = true, lastTake = lastTake, zoom = zoom, minZoom = l.zoom.start, maxZoom = l.zoom.endInclusive.coerceAtMost(12f), hasFlash = l.flash, label = m.label, short = m.short, sizes = modes.sizes,
                    rates = (rates + m.fps).distinct().sorted(), hdr = m.hdr, stabilization = m.stabilization != 0, codec = if (m.hevc) "HEVC" else "H.264",
                )
                watch(m, modes)
                return@withLock
            } catch (e: Exception) {
                if (!view.isValid) { closeLocked(); throw ViewfinderGone() }
                Log.w(TAG, "${m.label} rejected", e)
                log += "${m.label}: ${e.message ?: e.javaClass.simpleName}"
                error = e
                releaseSession()
                if (device == null) break
            }
        }
        closeLocked()
        throw IllegalStateException("La cámara no aceptó ningún modo de video (${error?.message ?: "sin detalle"})", error)
    }

    private fun options(modes: VideoModes) = VideoPath.entries.filter { it != VideoPath.PURPOSE || (USE_RECORD in modes.useCases && USE_PREVIEW in modes.useCases) }
    /** Up to 30 fps any way works. */
    private fun pathFor(m: VideoMode, modes: VideoModes) = if (m.fps < 50) VideoPath.PLAIN else paths.pick(key(m), m.fps, options(modes))

    private fun viewfinder(l: Lens, widest: Int): Size {
        val map = manager.getCameraCharacteristics(l.id)[android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
        return map?.getOutputSizes(SurfaceHolder::class.java).orEmpty().filter { it.width * 9 == it.height * 16 && it.width <= widest }.maxByOrNull { it.width } ?: Size(1920, 1080)
    }

    @SuppressLint("MissingPermission")
    private suspend fun openDevice(id: String): CameraDevice = suspendCancellableCoroutine { cont ->
        manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) { if (cont.isActive) cont.resume(d) else d.close() }
            override fun onDisconnected(d: CameraDevice) = lost(d, "Otra app tomó la cámara")
            override fun onError(d: CameraDevice, error: Int) = lost(d, "La cámara informó un error ($error)")
            private fun lost(d: CameraDevice, why: String) {
                d.close()
                if (cont.isActive) { cont.resumeWithException(IllegalStateException(why)); return }
                if (device !== d) return
                device = null
                session = null
                finish(why)
                _state.update { it.copy(ready = false, error = why) }
                onLost(why)
            }
        })
    }

    private suspend fun configure(m: VideoMode, modes: VideoModes, view: Surface) {
        val d = device ?: throw IllegalStateException("cámara cerrada")
        val rec = MediaCodec.createPersistentInputSurface()
        recordSurface = rec
        // the surface only gets its size and format from an encoder: a recorder is prepared once and thrown away
        val scratch = File(context.cacheDir, "video_probe.mp4")
        try {
            val r = recorder(m, rec, null, scratch, false, Long.MAX_VALUE)
            r.release()
        } finally { scratch.delete() }
        fps = modes.range(m.fps)
        val outputs = listOf(view, rec).map { s -> OutputConfiguration(s).apply {
            if (m.hdr) dynamicRangeProfile = DynamicRangeProfiles.HLG10
            if (path == VideoPath.PURPOSE) streamUseCase = if (s === rec) USE_RECORD else USE_PREVIEW
        } }
        val s = withTimeoutOrNull(4500) {
            suspendCancellableCoroutine<CameraCaptureSession> { cont ->
                val cfg = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor, object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(cs: CameraCaptureSession) { if (cont.isActive) cont.resume(cs) else cs.close() }
                    override fun onConfigureFailed(cs: CameraCaptureSession) { if (cont.isActive) cont.resumeWithException(IllegalStateException("la cámara rechazó la combinación")) }
                })
                // rate and stabilisation decide how the pipeline is built: they go with the session, not after it
                cfg.sessionParameters = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { pipeline(m) }.build()
                if (runCatching { d.isSessionConfigurationSupported(cfg) }.getOrDefault(true)) d.createCaptureSession(cfg)
                else if (cont.isActive) cont.resumeWithException(IllegalStateException("combinación no admitida"))
            }
        } ?: throw IllegalStateException("la cámara no respondió")
        session = s
        mode = m
        clock.reset()
        val f = CompletableDeferred<Unit>()
        first = f
        onCamera { repeat() }
        if (withTimeoutOrNull(3500) { f.await() } == null) throw IllegalStateException("no llegaron imágenes")
    }

    /** Compares what was asked for with the frames that really arrive. */
    private fun watch(m: VideoMode, modes: VideoModes) = scope.launch {
        var looks = 0
        while (isActive && mode === m) {
            delay(1500)
            val r = clock.report() ?: continue
            // once, when it has settled, with the phone cool and nothing being recorded: does this way keep the rate?
            if (++looks == 2 && learning && m.fps >= 50 && modes.steady(m.fps) && take == null && r.frames > 60 && power.currentThermalStatus < android.os.PowerManager.THERMAL_STATUS_MODERATE &&
                paths.measured(key(m), path, r.fps, m.fps, options(modes))) {
                Log.i(TAG, "${m.label}, ${path.label}: ${r.fps} fps, trying another way")
                onReopen()
                return@launch
            }
            if (take == null) _state.update { it.copy(measuredFps = r.fps, path = pathReport(m), label = if (r.fps < m.fps * 0.9f && r.frames > 60) m.label.replace("${m.fps} fps", "${r.fps.roundToInt()} fps reales de ${m.fps}") else m.label) }
        }
    }

    private fun releaseSession() {
        runCatching { session?.close() }
        session = null
        mode = null
        first = null
        writing = false
        runCatching { recordSurface?.release() }
        recordSurface = null
    }

    private fun closeLocked() {
        releaseSession()
        runCatching { device?.close() }
        device = null
        viewSurface = null
        touch = null
        following = false
        held = false
        torch = false
        _state.value = VideoState(zoom = zoom, lastTake = lastTake)
    }

    /** A recording in progress is finished and saved first. */
    override fun stop() { scope.launch { end(null); gate.withLock { closeLocked() } } }
    suspend fun close() { end(null); gate.withLock { closeLocked() } }
    fun release() { scope.launch { close(); thread.quitSafely() } }

    // ================================================================== repeating request

    private fun onCamera(f: () -> Unit) { if (Thread.currentThread() === thread) f() else handler.post { runCatching(f).onFailure { Log.w(TAG, "camera task", it) } } }

    private fun CaptureRequest.Builder.pipeline(m: VideoMode) {
        fps?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, m.stabilization)
    }

    private fun repeat(trigger: Int? = null) {
        val s = session ?: return
        val d = device ?: return
        val l = lens ?: return
        val m = mode ?: return
        val view = viewSurface ?: return
        // same template and same values with and without the encoder: exposure and focus do not notice the start
        val b = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
        b.addTarget(view)
        if (writing) recordSurface?.let { b.addTarget(it) }
        b.pipeline(m)
        b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
        b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev.coerceIn(l.evRange))
        b.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
        if (l.zoom.endInclusive > l.zoom.start) b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        if (l.stabilized && m.stabilization == 0) b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        if (torch && l.flash) b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
        val t = touch
        if (t != null && following) {
            // continuous, for a smooth change in the recording, but inside the region of the subject
            b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            b.set(CaptureRequest.CONTROL_AF_REGIONS, t)
            if (l.aeRegions > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, t)
        } else if (t != null && CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes) {
            b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
            if (l.afRegions > 0) b.set(CaptureRequest.CONTROL_AF_REGIONS, t)
            if (l.aeRegions > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, t)
        } else {
            b.set(CaptureRequest.CONTROL_AF_MODE, if (CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO in l.afModes) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO else CameraMetadata.CONTROL_AF_MODE_OFF)
        }
        if (held) { b.set(CaptureRequest.CONTROL_AE_LOCK, true); b.set(CaptureRequest.CONTROL_AWB_LOCK, true) }
        if (trigger != null) {
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, trigger)
            s.capture(b.build(), callback, handler)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
        }
        s.setRepeatingRequest(b.build(), callback, handler)
    }

    private val callback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            result[CaptureResult.SENSOR_TIMESTAMP]?.let { clock.onFrame(it, result.frameNumber) }
            first?.complete(Unit)
        }
    }

    // ================================================================== controls

    override fun setRotation(r: Int) { rotation = r }
    override fun setZoom(z: Float) = onCamera {
        val l = lens ?: return@onCamera
        val n = z.coerceIn(l.zoom)
        if (n != zoom) { zoom = n; repeat(); _state.update { it.copy(zoom = n) } }
    }
    override fun setTorch(on: Boolean) = onCamera { if (on != torch) { torch = on; repeat() } }
    override fun setEv(stops: Float) = onCamera {
        evStops = stops
        val l = lens ?: return@onCamera
        val n = if (l.evStep > 0f) (stops / l.evStep).roundToInt().coerceIn(l.evRange) else 0
        // the light moves, the focus does not (see CameraEngine.setEv)
        val still = touch != null && following && CameraMetadata.CONTROL_AF_MODE_AUTO in l.afModes
        if (touch != null) { evAt = SystemClock.elapsedRealtime(); touchUntil = max(touchUntil, evAt + 6000) }
        if (still) following = false
        if (n != ev || still) { ev = n; repeat() }
    }
    private var evAt = 0L

    override fun focusAt(u: Float, v: Float, x: Float, y: Float, hold: Boolean, id: Long) = onCamera {
        val l = lens ?: return@onCamera
        val mine = arrayOf(region(l, u, v))
        touch = mine
        touchId = id
        following = false
        held = false
        repeat(CameraMetadata.CONTROL_AF_TRIGGER_START)
        handler.removeCallbacks(forget)
        if (hold) handler.postDelayed({ if (touch === mine) { held = true; repeat() } }, 700)
        else { touchUntil = SystemClock.elapsedRealtime() + 6000; handler.postDelayed(forget, 6000) }
    }

    private fun region(l: Lens, u: Float, v: Float): MeteringRectangle {
        val a = l.activeArray
        // the 16:9 picture uses the full length of the 4:3 sensor and the middle 3/4 of its width
        val (sx, sy) = l.toSensor(0.5f + (u - 0.5f) * 0.75f, v)
        val half = (min(a.width(), a.height()) * 0.06f).roundToInt()
        val cx = (a.left + sx * a.width()).roundToInt().coerceIn(a.left + half, a.right - half)
        val cy = (a.top + sy * a.height()).roundToInt().coerceIn(a.top + half, a.bottom - half)
        return MeteringRectangle(cx - half, cy - half, 2 * half, 2 * half, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }

    /** Back to focusing on its own, a while after the touch, or after the last news of the subject if it is being followed. */
    private val forget = object : Runnable {
        override fun run() {
            if (touch == null || held) return
            val left = touchUntil - SystemClock.elapsedRealtime()
            if (left > 0) handler.postDelayed(this, left) else releaseFocus()
        }
    }

    override val touching: Boolean get() = touch != null

    override fun follow(u: Float, v: Float, id: Long) = onCamera {
        val l = lens ?: return@onCamera
        val old = touch?.firstOrNull() ?: return@onCamera
        if (held || id != touchId) return@onCamera
        touchUntil = max(touchUntil, SystemClock.elapsedRealtime() + 1500)
        if (SystemClock.elapsedRealtime() - evAt < 1500) return@onCamera
        val r = region(l, u, v)
        if (max(abs(r.x - old.x), abs(r.y - old.y)) < r.width * 0.3f) return@onCamera
        touch = arrayOf(r)
        following = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO in l.afModes && l.afRegions > 0
        repeat()
    }

    override fun releaseFocus() = onCamera { touch = null; following = false; held = false; repeat(CameraMetadata.CONTROL_AF_TRIGGER_CANCEL) }

    // ================================================================== recording

    private fun recorder(m: VideoMode, input: Surface, fd: ParcelFileDescriptor?, scratch: File?, sound: Boolean, limit: Long): MediaRecorder {
        val r = MediaRecorder(context)
        try {
            if (sound) r.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            if (fd != null) r.setOutputFile(fd.fileDescriptor) else r.setOutputFile(scratch!!)
            r.setVideoEncodingBitRate(m.bitRate)
            r.setVideoFrameRate(m.fps)
            r.setVideoSize(m.width, m.height)
            r.setVideoEncoder(if (m.hevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264)
            if (m.hdr) r.setVideoEncodingProfileLevel(CodecProfileLevel.HEVCProfileMain10, if (m.width >= 3840) CodecProfileLevel.HEVCHighTierLevel52 else CodecProfileLevel.HEVCHighTierLevel41)
            if (sound) {
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(256_000)
                r.setAudioSamplingRate(48_000)
                r.setAudioChannels(2)
            }
            r.setInputSurface(input)
            r.setOrientationHint(recordingRotation)
            if (limit < Long.MAX_VALUE) r.setMaxFileSize(limit)
            r.prepare()
            return r
        } catch (e: Exception) {
            r.release()
            throw IllegalStateException("el codificador no aceptó ${m.label} ${if (m.hevc) "HEVC" else "H.264"}", e)
        }
    }

    override fun toggleRecording(name: String) { scope.launch { if (take != null) end(null) else begin(name) } }

    private suspend fun begin(name: String) = takeLock.withLock {
        if (take != null) return@withLock
        val m = mode ?: return@withLock
        val l = lens ?: return@withLock
        val input = recordSurface ?: return@withLock
        val free = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (free < 600_000_000L) { onSaved(null, "Queda muy poco espacio para grabar (${free / 1_000_000} MB)."); return@withLock }
        val d = when (rotation) { Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0 }
        recordingRotation = if (l.isFront) (l.orientation + d) % 360 else (l.orientation - d + 360) % 360
        val resolver = context.contentResolver
        // hidden from other apps until it is complete
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaWriter(context).videoValues(name, System.currentTimeMillis()).apply { put(MediaStore.MediaColumns.IS_PENDING, 1) })
        val file = uri?.let { runCatching { resolver.openFileDescriptor(it, "rw") }.getOrNull() }
        if (uri == null || file == null) { uri?.let { resolver.delete(it, null, null) }; onSaved(null, "No se pudo crear el archivo del video."); return@withLock }
        try {
            val sound = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val r = recorder(m, input, file, null, sound, free - 400_000_000L)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) finish("Se terminó el espacio: el video quedó guardado hasta ahí.") }
            r.setOnErrorListener { _, what, extra -> Log.e(TAG, "recorder $what/$extra"); finish("El codificador informó un error ($what). Se guardó lo grabado hasta ahí.") }
            onCamera { writing = true; repeat() }
            r.start()
            take = Take(r, uri, file, SystemClock.elapsedRealtime())
            _state.update { it.copy(recording = true, paused = false, ms = 0, bytes = 0, label = m.label + if (sound) "" else " · sin sonido (falta el permiso)") }
            ticker?.cancel()
            ticker = scope.launch {
                while (isActive) {
                    val t = take ?: break
                    val now = if (t.pausedAt > 0) t.pausedAt else SystemClock.elapsedRealtime()
                    _state.update { it.copy(ms = now - t.since - t.pausedMs, bytes = runCatching { t.file.statSize }.getOrDefault(0L)) }
                    delay(250)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "recording did not start", e)
            onCamera { writing = false; repeat() }
            runCatching { file.close() }
            runCatching { resolver.delete(uri, null, null) }
            onSaved(null, "La grabación no pudo empezar: ${e.message}")
        }
    }

    override fun finish(why: String?) { scope.launch { end(why) } }

    private suspend fun end(why: String?) = takeLock.withLock {
        val t = take ?: return@withLock
        take = null
        ticker?.cancel()
        // first the camera stops writing, then the encoder closes: the other way round it writes into a surface nobody reads
        onCamera { writing = false; repeat() }
        delay(70)
        // MediaRecorder throws if not a single frame was written: then there is no file to keep
        val good = runCatching { t.recorder.stop() }.onFailure { Log.w(TAG, "stop", it) }.isSuccess
        runCatching { t.recorder.release() }
        runCatching { t.file.close() }
        val resolver = context.contentResolver
        if (good) runCatching { resolver.update(t.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } else runCatching { resolver.delete(t.uri, null, null) }
        _state.update { it.copy(recording = false, paused = false) }
        val real = if (good) measure(t.uri) else null
        val m = mode
        if (real != null && m != null) { lastTake = "${m.label}: ${"%.1f".format(Locale("es", "AR"), real.first)} fps reales en el archivo, ${real.second} cuadros"; _state.update { it.copy(lastTake = lastTake) } }
        val slow = if (real != null && m != null && real.second > 60 && real.first < m.fps * 0.95f) "El video quedó a ${real.first.roundToInt()} fps reales, no a ${m.fps}" + (if (power.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE) ": el teléfono está caliente." else ".") else null
        onSaved(t.uri.takeIf { good }, why ?: slow ?: if (good) null else "La grabación fue demasiado corta.")
    }

    /** Frames per second and frames that are really in the file. */
    private fun measure(uri: Uri): Pair<Float, Int>? = runCatching {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(context, uri)
            val n = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: return null
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            n * 1000f / ms to n
        }
    }.onFailure { Log.w(TAG, "measure", it) }.getOrNull()

    override fun togglePause() {
        val t = take ?: return
        runCatching {
            if (t.pausedAt == 0L) { t.recorder.pause(); t.pausedAt = SystemClock.elapsedRealtime() } else { t.recorder.resume(); t.pausedMs += SystemClock.elapsedRealtime() - t.pausedAt; t.pausedAt = 0L }
            _state.update { it.copy(paused = t.pausedAt > 0) }
        }.onFailure { Log.w(TAG, "pause", it) }
    }

    private companion object {
        const val TAG = "LrVideo"
        const val USE_PREVIEW = CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_PREVIEW.toLong()
        const val USE_RECORD = CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_RECORD.toLong()
    }
}
