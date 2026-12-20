package dev.absolutelr.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaActionSound
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import android.view.TextureView
import dev.absolutelr.camera.engine.EngineTuning
import dev.absolutelr.camera.engine.RawCamera
import dev.absolutelr.camera.engine.RawCaps
import dev.absolutelr.camera.engine.RawDeveloper
import dev.absolutelr.camera.engine.RawKind
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.google.common.util.concurrent.ListenableFuture
import dev.absolutelr.camera.engine.BurstEngine
import dev.absolutelr.camera.engine.BurstKind
import dev.absolutelr.camera.engine.BurstProgress
import dev.absolutelr.camera.engine.LiveRecorder
import dev.absolutelr.camera.engine.ProAnalyzer
import dev.absolutelr.media.MotionPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** Photo engines and capture modes. Each binds its own CameraX use-case set. */
enum class LrMode(val label: String, val engine: String) {
    NIGHT("NOCHE", "LR Night"),
    PRO("PRO", "LR Pro"),
    AUTO("FOTO", "LR Auto"),
    HDR("HDR", "LR HDR"),
    LIVE("LIVE", "LR Live"),
    VIDEO("VIDEO", "Video"),
    DETAIL("DETALLE", "LR Detail"),
    PORTRAIT("RETRATO", "Retrato (Xiaomi)");

    val isPhoto: Boolean get() = this != VIDEO
    val isBurst: Boolean get() = this == NIGHT || this == HDR

    /** Engine used when the RAW path (LR Fusion) is available. */
    val rawKind: RawKind? get() = when (this) {
        AUTO -> RawKind.AUTO
        NIGHT -> RawKind.NIGHT
        HDR -> RawKind.HDR
        DETAIL -> RawKind.DETAIL
        else -> null
    }
}

enum class FlashSetting { OFF, AUTO, ON }
enum class WbPreset(val label: String, val awb: Int) {
    AUTO("Auto", CameraMetadata.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Día", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Nublado", CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    SHADE("Sombra", CameraMetadata.CONTROL_AWB_MODE_SHADE),
    TUNGSTEN("Cálida", CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluor.", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT),
}

/** Manual controls for LR Pro. null = automatic. */
data class ProSettings(
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val ev: Int = 0,
    val wb: WbPreset = WbPreset.AUTO,
    val focusDiopters: Float? = null,
    val raw: Boolean = false,
)

data class ProCaps(
    val isoRange: IntRange? = null,
    val shutterRangeNs: LongRange? = null,
    val evRange: IntRange = 0..0,
    val evStep: Float = 0f,
    val minFocusDiopters: Float = 0f,
    val manualSensor: Boolean = false,
    val rawSupported: Boolean = false,
)

/** Real-time capture metadata from the camera (CaptureResult), not estimates. */
data class LiveMeta(val iso: Int? = null, val exposureNs: Long? = null, val focusDiopters: Float? = null, val fps: Float? = null)

data class CameraUiState(
    val ready: Boolean = false,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val hasFrontAndBack: Boolean = true,
    val mode: LrMode = LrMode.AUTO,
    val availableModes: List<LrMode> = listOf(LrMode.AUTO, LrMode.VIDEO),
    val oemHdrAvailable: Boolean = false,
    val oemHdrOn: Boolean = false,
    val hasFlash: Boolean = false,
    val flash: FlashSetting = FlashSetting.OFF,
    val torch: Boolean = false,
    val zoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val recording: Boolean = false,
    val recordingMs: Long = 0,
    val capturing: Boolean = false,
    val burst: BurstProgress? = null,
    val liveSaving: Boolean = false,
    val photoResolution: Size? = null,
    val streamResolution: Size? = null,
    val videoQualities: List<VideoQualityPref> = emptyList(),
    val pro: ProSettings = ProSettings(),
    val proCaps: ProCaps = ProCaps(),
    val meta: LiveMeta = LiveMeta(),
    val lastCapture: Uri? = null,
    val captureCount: Int = 0,
    val toast: String? = null,
    val error: String? = null,
    /** LR Fusion (Camera2 RAW) is driving the viewfinder instead of CameraX. */
    val rawActive: Boolean = false,
    /** What this lens offers for RAW (diagnostics), null if it has none. */
    val rawCaps: RawCaps? = null,
    val rawProbed: Boolean = false,
    /** Bursts captured and still being developed in the background. */
    val developing: Int = 0,
    /** User exposure compensation in stops (all modes except Pro, which has its own EV). */
    val evComp: Float = 0f,
    val hiResReport: String? = null,
    /** OEM (Xiaomi) processing the system exposes to apps through CameraX Extensions. */
    val oemExtensions: List<String> = emptyList(),
    val hiResRunning: Boolean = false,
)

/**
 * Owns CameraX for LR Camera. Each mode binds the use cases its engine needs:
 *   AUTO / DETAIL / PORTRAIT : Preview + ImageCapture
 *   PRO                      : Preview + ImageCapture (+RAW) + small ImageAnalysis (histogram, zebra, peaking)
 *   NIGHT / HDR              : Preview + full-resolution YUV ImageAnalysis → native burst merge
 *   LIVE                     : Preview + ImageCapture + ImageAnalysis → H.264 ring buffer
 *   VIDEO                    : Preview + VideoCapture
 * Zoom, focus, flash, torch, rotation and Pro values apply without rebinding.
 * Bound to the activity lifecycle: the camera closes when the app is not visible.
 */
class LrCameraController(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val settingsStore: CameraSettingsStore,
) {
    val previewView: PreviewView = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    /** Viewfinder of the RAW path. */
    val rawPreview: TextureView = TextureView(context)
    private val rawCam = RawCamera(context)
    private val developMutex = Mutex()
    private val rawCapsCache = HashMap<Int, RawCaps?>()
    private val rawFailedFor = HashSet<Int>()
    private var videoFpsFallback = false
    private var rawJob: Job? = null

    val proAnalyzer = ProAnalyzer()
    private val burst = BurstEngine(context, MEDIA_DIR)
    private val live = LiveRecorder()

    private val main = ContextCompat.getMainExecutor(context)
    private val analysisExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "lr-analysis") }
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var rotation: Int = Surface.ROTATION_0
    private val sound = MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
    private var metaJob: Job? = null

    @Volatile private var metaIso: Int? = null
    @Volatile private var metaExposure: Long? = null
    @Volatile private var metaFocus: Float? = null
    @Volatile private var lastTs = 0L
    @Volatile private var fpsEma = 0f

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            metaIso = result.get(CaptureResult.SENSOR_SENSITIVITY)
            metaExposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            metaFocus = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
            val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
            val prev = lastTs
            lastTs = ts
            if (prev > 0 && ts > prev) {
                val fps = 1e9f / (ts - prev)
                fpsEma = if (fpsEma == 0f) fps else fpsEma * 0.9f + fps * 0.1f
            }
        }
    }

    // ------------------------------------------------------------ binding

    suspend fun start() {
        try {
            val p = provider ?: ProcessCameraProvider.getInstance(context).await(context).also { provider = it }
            if (extensions == null) {
                extensions = runCatching { ExtensionsManager.getInstanceAsync(context, p).await(context) }.getOrNull()
            }
            val hasBack = p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            val hasFront = p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            _state.update {
                it.copy(
                    hasFrontAndBack = hasBack && hasFront,
                    lensFacing = if (!hasBack && hasFront) CameraSelector.LENS_FACING_FRONT else it.lensFacing,
                )
            }
            bind()
            startMetaTicker()
        } catch (e: Exception) {
            Log.e(TAG, "Camera start failed", e)
            _state.update { it.copy(error = "No se pudo abrir la cámara: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    /** Releases the camera (e.g. while the gallery is open). [start] binds again. */
    fun stop() {
        recording?.stop()
        metaJob?.cancel()
        rawJob?.cancel()
        rawCam.close()
        provider?.unbindAll()
        live.release()
        proAnalyzer.clear()
        camera = null
        _state.update { it.copy(ready = false) }
    }

    private fun startMetaTicker() {
        metaJob?.cancel()
        metaJob = owner.lifecycleScope.launch {
            while (isActive) {
                if (_state.value.rawActive) {
                    rawCam.publishMeta()
                    val r = rawCam.state.value
                    _state.update { it.copy(meta = LiveMeta(r.iso, r.exposureNs, null, r.fps), zoom = r.zoom) }
                } else {
                    _state.update { it.copy(meta = LiveMeta(metaIso, metaExposure, metaFocus, fpsEma.takeIf { f -> f > 0f })) }
                }
                delay(250)
            }
        }
    }

    private fun bind() {
        val p = provider ?: return
        val s = _state.value
        val settings = settingsStore.current
        val base = CameraSelector.Builder().requireLensFacing(s.lensFacing).build()
        val ext = extensions

        fun extAvailable(mode: Int) = ext != null && runCatching { ext.isExtensionAvailable(base, mode) }.getOrDefault(false)
        val modes = buildList {
            add(LrMode.NIGHT); add(LrMode.PRO); add(LrMode.AUTO); add(LrMode.HDR); add(LrMode.LIVE); add(LrMode.VIDEO); add(LrMode.DETAIL)
            if (extAvailable(ExtensionMode.BOKEH)) add(LrMode.PORTRAIT)
        }
        val oemHdr = extAvailable(ExtensionMode.HDR)
        val oemList = listOf(
            ExtensionMode.NIGHT to "Noche", ExtensionMode.HDR to "HDR", ExtensionMode.AUTO to "Auto",
            ExtensionMode.BOKEH to "Retrato", ExtensionMode.FACE_RETOUCH to "Retoque facial",
        ).filter { extAvailable(it.first) }.map { it.second }
        _state.update { it.copy(oemExtensions = oemList) }
        val mode = if (s.mode in modes) s.mode else LrMode.AUTO

        val caps = rawCapsCache.getOrPut(s.lensFacing) {
            runCatching { RawCaps.probe(context, Camera2CameraInfo.from(p.getCameraInfo(base)).cameraId) }.getOrNull()
        }
        _state.update { it.copy(rawCaps = caps, rawProbed = true) }
        val kind = mode.rawKind
        if (kind != null && settings.rawEngine && caps != null && s.lensFacing !in rawFailedFor && !(mode == LrMode.AUTO && s.oemHdrOn)) {
            bindRaw(caps, mode, modes, oemHdr)
            return
        }
        if (_state.value.rawActive || rawJob != null) {
            rawJob?.cancel()
            rawJob = null
            rawCam.close()
            _state.update { it.copy(rawActive = false) }
        }

        val selector = when {
            mode == LrMode.PORTRAIT && ext != null -> ext.getExtensionEnabledCameraSelector(base, ExtensionMode.BOKEH)
            mode == LrMode.AUTO && s.oemHdrOn && oemHdr && ext != null -> ext.getExtensionEnabledCameraSelector(base, ExtensionMode.HDR)
            else -> base
        }

        val aspect = if (mode == LrMode.VIDEO || settings.aspect == PhotoAspect.R16_9) {
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        } else {
            AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }
        val previewBuilder = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
        Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(captureCallback)
        if (mode == LrMode.NIGHT) {
            // Allow long exposures in the dark: the stream may drop to 5 fps.
            Camera2Interop.Extender(previewBuilder).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(5, 30))
        }
        if (mode == LrMode.VIDEO) {
            videoFpsRange(runCatching { p.getCameraInfo(base) }.getOrNull(), settings.videoFps)?.let { previewBuilder.setTargetFrameRate(it) }
        }
        val preview = previewBuilder.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }

        p.unbindAll()
        live.release()
        proAnalyzer.clear()
        imageCapture = null
        videoCapture = null
        camera?.cameraInfo?.zoomState?.removeObservers(owner)

        try {
            val useCases = mutableListOf<UseCase>(preview)
            var analysisSize: Size? = null
            when (mode) {
                LrMode.VIDEO -> {
                    val wanted = when (settings.videoQuality) {
                        VideoQualityPref.HD -> Quality.HD
                        VideoQualityPref.FHD -> Quality.FHD
                        VideoQualityPref.UHD -> Quality.UHD
                    }
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(wanted, FallbackStrategy.lowerQualityOrHigherThan(wanted)))
                        .build()
                    val info = runCatching { p.getCameraInfo(base) }.getOrNull()
                    val stab = settings.videoStabilization && !videoFpsFallback && info != null &&
                        runCatching { Recorder.getVideoCapabilities(info).isStabilizationSupported }.getOrDefault(false)
                    val fpsRange = videoFpsRange(info, settings.videoFps)
                    val vc = VideoCapture.Builder(recorder).apply {
                        if (stab) setVideoStabilizationEnabled(true)
                        fpsRange?.let { setTargetFrameRate(it) }
                    }.build()
                    vc.targetRotation = rotation
                    useCases += vc
                    videoCapture = vc
                }
                LrMode.NIGHT, LrMode.HDR -> {
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setAspectRatioStrategy(aspect)
                                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                                .build(),
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .build()
                    analysis.setAnalyzer(analysisExecutor) { img -> img.use { burst.onFrame(it) } }
                    useCases += analysis
                }
                else -> {
                    val rs = ResolutionSelector.Builder().setAspectRatioStrategy(aspect).apply {
                        if (mode == LrMode.DETAIL || settings.resolution == PhotoResolution.MAXIMUM) {
                            setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                            setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                        }
                    }.build()
                    val info = runCatching { p.getCameraInfo(selector) }.getOrNull()
                    val rawOk = info != null && runCatching {
                        ImageCapture.getImageCaptureCapabilities(info).supportedOutputFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
                    }.getOrDefault(false)
                    val useRaw = mode == LrMode.PRO && s.pro.raw && rawOk
                    val ic = ImageCapture.Builder()
                        .setCaptureMode(
                            if (mode == LrMode.DETAIL || settings.priority == CapturePriority.QUALITY) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                            else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY,
                        )
                        .setJpegQuality(if (mode == LrMode.DETAIL) 100 else settings.jpegQuality)
                        .setFlashMode(if (mode == LrMode.PRO) ImageCapture.FLASH_MODE_OFF else s.flash.toCameraX())
                        .setResolutionSelector(rs)
                        .setTargetRotation(rotation)
                        .apply { if (useRaw) setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG) }
                        .build()
                    useCases += ic
                    imageCapture = ic
                    if (mode == LrMode.PRO || mode == LrMode.LIVE) {
                        val target = if (mode == LrMode.LIVE) Size(1440, 1080) else Size(640, 480)
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(
                                ResolutionSelector.Builder()
                                    .setAspectRatioStrategy(aspect)
                                    .setResolutionStrategy(ResolutionStrategy(target, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                                    .build(),
                            )
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                            .build()
                        if (mode == LrMode.LIVE) {
                            analysis.setAnalyzer(analysisExecutor) { img -> img.use { live.onFrame(it) } }
                        } else {
                            analysis.setAnalyzer(analysisExecutor) { img -> img.use { proAnalyzer.onFrame(it) } }
                        }
                        useCases += analysis
                        analysisSize = target
                    }
                }
            }

            val cam = p.bindToLifecycle(owner, selector, *useCases.toTypedArray())
            camera = cam
            cam.cameraInfo.zoomState.observe(owner) { z ->
                _state.update { it.copy(zoom = z.zoomRatio, minZoom = z.minZoomRatio, maxZoom = z.maxZoomRatio) }
            }
            val qualities = runCatching {
                Recorder.getVideoCapabilities(cam.cameraInfo).getSupportedQualities(DynamicRange.SDR)
            }.getOrDefault(emptyList()).mapNotNull {
                when (it) {
                    Quality.HD -> VideoQualityPref.HD
                    Quality.FHD -> VideoQualityPref.FHD
                    Quality.UHD -> VideoQualityPref.UHD
                    else -> null
                }
            }.sortedBy { it.ordinal }

            val caps = proCaps(cam)
            val streamRes = (useCases.firstOrNull { it is ImageAnalysis } as? ImageAnalysis)?.resolutionInfo?.resolution
            _state.update {
                it.copy(
                    ready = true,
                    mode = mode,
                    availableModes = modes,
                    oemHdrAvailable = oemHdr,
                    hasFlash = cam.cameraInfo.hasFlashUnit(),
                    torch = false,
                    photoResolution = imageCapture?.resolutionInfo?.resolution,
                    streamResolution = streamRes ?: analysisSize,
                    videoQualities = qualities,
                    proCaps = caps,
                    pro = if (caps.rawSupported) it.pro else it.pro.copy(raw = false),
                    error = null,
                )
            }
            if (mode == LrMode.PRO) applyPro(_state.value.pro) else { clearManual(); applyEvComp() }
        } catch (e: Exception) {
            if (mode == LrMode.VIDEO && !videoFpsFallback && settings.videoFps == 60) {
                // the combination (e.g. 4K + 60 fps + stabilization) was refused: retry at 30 fps
                Log.w(TAG, "Video at 60 fps refused, retrying at 30", e)
                videoFpsFallback = true
                _state.update { it.copy(toast = "Esta combinación no admite 60 fps: grabando a 30") }
                bind()
                return
            }
            Log.e(TAG, "Bind failed for $mode", e)
            _state.update { it.copy(ready = false, error = "Este modo no está disponible con esta cámara (${e.javaClass.simpleName}).") }
        }
    }

    /** LR Fusion: CameraX releases the camera and a Camera2 RAW session takes over the viewfinder. */
    private fun bindRaw(caps: RawCaps, mode: LrMode, modes: List<LrMode>, oemHdr: Boolean) {
        if (_state.value.rawActive && rawCam.caps?.cameraId == caps.cameraId && (rawCam.state.value.ready || rawJob?.isActive == true)) {
            // already streaming from this lens: switching between Foto/Noche/HDR/Detalle needs no new session
            _state.update { it.copy(mode = mode, availableModes = modes, oemHdrAvailable = oemHdr) }
            return
        }
        provider?.unbindAll()
        live.release()
        proAnalyzer.clear()
        camera = null
        imageCapture = null
        videoCapture = null
        val zoom = _state.value.zoom.coerceIn(caps.zoomRange.lower, caps.zoomRange.upper)
        _state.update {
            it.copy(
                ready = false, rawActive = true, mode = mode, availableModes = modes, oemHdrAvailable = oemHdr,
                hasFlash = false, torch = false, minZoom = caps.zoomRange.lower, maxZoom = caps.zoomRange.upper, zoom = zoom,
                photoResolution = caps.rawSize, streamResolution = caps.rawSize, error = null,
            )
        }
        rawJob?.cancel()
        rawJob = owner.lifecycleScope.launch {
            try {
                rawCam.open(caps, rawPreview, zoom)
                _state.update { it.copy(ready = true) }
                applyEvComp()
            } catch (e: Exception) {
                Log.e(TAG, "RAW session failed, falling back to CameraX", e)
                rawCam.close()
                rawFailedFor.add(_state.value.lensFacing)
                _state.update { it.copy(rawActive = false, toast = "LR Fusion no pudo abrir RAW: se usa el procesado del sistema") }
                bind()
            }
        }
    }

    /** Fixed frame-rate range for video if the camera supports it (60 fps falls back to 30 when unsupported). */
    private fun videoFpsRange(info: androidx.camera.core.CameraInfo?, wanted: Int): Range<Int>? {
        val fps = if (videoFpsFallback) 30 else wanted
        val ranges = runCatching { info?.supportedFrameRateRanges }.getOrNull().orEmpty()
        return when {
            ranges.any { it.lower == fps && it.upper == fps } -> Range(fps, fps)
            ranges.any { it.upper >= fps } -> Range(minOf(fps, ranges.filter { it.upper >= fps }.minOf { it.lower }.coerceAtLeast(fps / 2)), fps)
            else -> null
        }
    }

    /** Settings changes reset the 60 → 30 fallback so a new combination is tried again. */
    fun resetVideoFallback() { videoFpsFallback = false }

    private fun rawRotation(caps: RawCaps): Int {
        val surfaceDeg = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (caps.lensFacing == CameraMetadata.LENS_FACING_FRONT) (caps.sensorOrientation + surfaceDeg) % 360
        else (caps.sensorOrientation - surfaceDeg + 360) % 360
    }

    private fun captureRaw(kind: RawKind) {
        val s = _state.value
        val caps = rawCam.caps ?: return
        if (s.burst != null || s.developing >= 2) {
            if (s.developing >= 2) _state.update { it.copy(toast = "Esperá a que termine de revelar") }
            return
        }
        val settings = settingsStore.current
        owner.lifecycleScope.launch {
            val r = rawCam.state.value
            val scene = (r.iso ?: 400).toDouble() * (r.exposureNs ?: 33_333_333L)
            val tuning = EngineTuning.of(kind, scene)
            val plan = rawCam.plan(tuning.frames, tuning.evBias, tuning.maxExposureNs, tuning.preferLongExposure, tuning.brighten)
            if (settings.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
            _state.update { it.copy(burst = BurstProgress(kind.label, BurstProgress.Phase.COLLECTING, 0, plan.frames)) }
            val captured = rawCam.captureBurst(plan, rawRotation(caps), settings.aspect == PhotoAspect.R16_9) { n ->
                _state.update { it.copy(burst = BurstProgress(kind.label, BurstProgress.Phase.COLLECTING, n, plan.frames)) }
            }
            if (captured == null) {
                _state.update { it.copy(burst = null, error = "La ráfaga RAW no se completó. Probá de nuevo.") }
                return@launch
            }
            _state.update { it.copy(burst = null, developing = it.developing + 1) }
            val result = developMutex.withLock {
                RawDeveloper.develop(context, captured, kind, tuning, settings.lookSettings, settings.jpegQuality, MEDIA_DIR, _state.value.evComp)
            }
            _state.update {
                if (result != null) {
                    val mp = result.width.toLong() * result.height / 1e6
                    it.copy(
                        developing = it.developing - 1,
                        lastCapture = result.uri,
                        captureCount = it.captureCount + 1,
                        toast = String.format(Locale.ROOT, "%s · %d cuadros RAW · %.1f MP · %.1f s", kind.label, result.frames, mp, result.totalMs / 1000.0),
                    )
                } else {
                    it.copy(developing = it.developing - 1, error = "No se pudo revelar la foto.")
                }
            }
        }
    }

    private fun proCaps(cam: Camera): ProCaps {
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val iso = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
        val minFocus = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val ev = cam.cameraInfo.exposureState
        val rawOk = runCatching {
            ImageCapture.getImageCaptureCapabilities(cam.cameraInfo).supportedOutputFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        }.getOrDefault(false)
        return ProCaps(
            isoRange = iso?.let { it.lower..it.upper },
            shutterRangeNs = exp?.let { it.lower..it.upper },
            evRange = ev.exposureCompensationRange.let { it.lower..it.upper },
            evStep = ev.exposureCompensationStep.toFloat(),
            minFocusDiopters = minFocus,
            manualSensor = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps,
            rawSupported = rawOk,
        )
    }

    fun rebind() {
        videoFpsFallback = false
        bind()
    }

    // ------------------------------------------------------------ Pro

    fun updatePro(change: (ProSettings) -> ProSettings) {
        val old = _state.value.pro
        val new = change(old)
        _state.update { it.copy(pro = new) }
        if (new.raw != old.raw) bind() else applyPro(new)
    }

    private fun applyPro(pro: ProSettings) {
        val cam = camera ?: return
        val control = Camera2CameraControl.from(cam.cameraControl)
        val b = CaptureRequestOptions.Builder()
        val manualExposure = pro.iso != null || pro.shutterNs != null
        if (manualExposure) {
            val iso = pro.iso ?: metaIso ?: 400
            val exp = pro.shutterNs ?: metaExposure ?: 16_666_666L
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exp)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, maxOf(exp, 33_333_333L))
        }
        b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.wb.awb)
        pro.focusDiopters?.let {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, it)
        }
        control.setCaptureRequestOptions(b.build())
        if (!manualExposure) cam.cameraControl.setExposureCompensationIndex(pro.ev)
    }

    private fun clearManual() {
        val cam = camera ?: return
        Camera2CameraControl.from(cam.cameraControl).clearCaptureRequestOptions()
        cam.cameraControl.setExposureCompensationIndex(0)
    }

    /** Tries the 50/200 MP route through the HAL's vendor tags and reports what really happened. */
    fun probeHighRes() {
        val caps = rawCam.caps
        if (!_state.value.rawActive || caps == null || _state.value.hiResRunning) {
            _state.update { it.copy(hiResReport = "Para la prueba, activá LR Fusion y abrí Foto, Noche, HDR o Detalle.") }
            return
        }
        owner.lifecycleScope.launch {
            _state.update { it.copy(hiResRunning = true, ready = false, hiResReport = "Probando…") }
            val report = runCatching { rawCam.probeHighRes(MEDIA_DIR) }.getOrElse { "Error: ${it.message}" }
            _state.update { it.copy(hiResRunning = false, hiResReport = report) }
            runCatching { rawCam.open(caps, rawPreview, _state.value.zoom) }
                .onSuccess { _state.update { it.copy(ready = true) } }
                .onFailure { bind() }
        }
    }

    fun setEvComp(ev: Float) {
        val e = ((ev.coerceIn(-2f, 2f) * 3f).roundToInt() / 3f)
        if (e == _state.value.evComp) return
        _state.update { it.copy(evComp = e) }
        applyEvComp()
    }

    private fun applyEvComp() {
        val s = _state.value
        when {
            s.rawActive -> rawCam.setAeCompensation(s.evComp)
            s.mode != LrMode.PRO -> {
                val cam = camera ?: return
                val st = cam.cameraInfo.exposureState
                val step = st.exposureCompensationStep.toFloat()
                if (step > 0f && st.isExposureCompensationSupported) {
                    val r = st.exposureCompensationRange
                    cam.cameraControl.setExposureCompensationIndex((s.evComp / step).roundToInt().coerceIn(r.lower, r.upper))
                }
            }
        }
    }

    fun setProAssists(zebra: Boolean, peaking: Boolean) {
        proAnalyzer.zebra = zebra
        proAnalyzer.peaking = peaking
    }

    // ------------------------------------------------------------ controls

    fun setMode(mode: LrMode) {
        val s = _state.value
        if (mode == s.mode || s.recording || s.burst != null || s.liveSaving) return
        _state.update { it.copy(mode = mode) }
        bind()
    }

    fun switchLens() {
        val s = _state.value
        if (s.recording || s.burst != null) return
        _state.update {
            it.copy(
                lensFacing = if (it.lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK,
                zoom = 1f,
                pro = ProSettings(raw = it.pro.raw),
            )
        }
        bind()
    }

    fun toggleOemHdr() {
        if (!_state.value.oemHdrAvailable) return
        _state.update { it.copy(oemHdrOn = !it.oemHdrOn) }
        bind()
    }

    fun cycleFlash() {
        val next = when (_state.value.flash) {
            FlashSetting.OFF -> FlashSetting.AUTO
            FlashSetting.AUTO -> FlashSetting.ON
            FlashSetting.ON -> FlashSetting.OFF
        }
        imageCapture?.flashMode = next.toCameraX()
        _state.update { it.copy(flash = next) }
    }

    fun toggleTorch() {
        val on = !_state.value.torch
        camera?.cameraControl?.enableTorch(on)
        _state.update { it.copy(torch = on) }
    }

    fun setZoom(ratio: Float) {
        val s = _state.value
        if (s.rawActive) {
            rawCam.setZoom(ratio.coerceIn(s.minZoom, s.maxZoom))
            _state.update { it.copy(zoom = rawCam.state.value.zoom) }
            return
        }
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(s.minZoom, s.maxZoom))
    }

    fun zoomBy(factor: Float) = setZoom(_state.value.zoom * factor)

    fun focusAt(x: Float, y: Float) {
        if (_state.value.rawActive) {
            val w = rawPreview.width.toFloat()
            val h = rawPreview.height.toFloat()
            if (w > 0 && h > 0) rawCam.focusAt(x / w, y / h, w / h)
            return
        }
        if (_state.value.mode == LrMode.PRO && _state.value.pro.focusDiopters != null) return // manual focus wins
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
    }

    fun setRotation(surfaceRotation: Int) {
        if (surfaceRotation == rotation) return
        rotation = surfaceRotation
        imageCapture?.targetRotation = surfaceRotation
        videoCapture?.targetRotation = surfaceRotation
    }

    // ------------------------------------------------------------ capture

    /** One entry point for the shutter, whatever the mode. */
    fun shutter() {
        val s = _state.value
        when {
            !s.ready -> Unit
            s.rawActive && s.mode.rawKind != null -> captureRaw(s.mode.rawKind!!)
            s.mode == LrMode.VIDEO -> toggleRecording()
            s.mode.isBurst -> captureBurst(if (s.mode == LrMode.NIGHT) BurstKind.NIGHT else BurstKind.HDR)
            s.mode == LrMode.LIVE -> captureLive()
            else -> takePhoto()
        }
    }

    private fun photoValues(name: String, mime: String) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, MEDIA_DIR)
    }

    private fun metadata() = ImageCapture.Metadata().apply {
        isReversedHorizontal = _state.value.lensFacing == CameraSelector.LENS_FACING_FRONT && settingsStore.current.mirrorFront
    }

    private fun takePhoto() {
        val ic = imageCapture ?: return
        if (_state.value.capturing) return
        val stamp = stamp()
        val resolver = context.contentResolver
        val jpeg = ImageCapture.OutputFileOptions
            .Builder(resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoValues("LR_$stamp", "image/jpeg"))
            .setMetadata(metadata())
            .build()
        _state.update { it.copy(capturing = true) }
        if (settingsStore.current.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        val callback = object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                val uri = result.savedUri
                // RAW+JPEG calls this twice; the JPEG is the one shown as "last capture".
                val isJpeg = uri == null || context.contentResolver.getType(uri)?.contains("jpeg") != false
                _state.update {
                    it.copy(
                        capturing = false,
                        lastCapture = if (isJpeg) uri else it.lastCapture,
                        captureCount = if (isJpeg) it.captureCount + 1 else it.captureCount,
                        toast = if (!isJpeg) "RAW (DNG) guardado" else it.toast,
                    )
                }
            }

            override fun onError(e: ImageCaptureException) {
                Log.e(TAG, "Capture failed", e)
                _state.update { it.copy(capturing = false, error = "No se pudo guardar la foto (${e.imageCaptureError}).") }
            }
        }
        if (_state.value.mode == LrMode.PRO && _state.value.pro.raw && ic.outputFormat == ImageCapture.OUTPUT_FORMAT_RAW_JPEG) {
            val raw = ImageCapture.OutputFileOptions
                .Builder(resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoValues("LR_${stamp}_RAW", "image/x-adobe-dng"))
                .setMetadata(metadata())
                .build()
            ic.takePicture(raw, jpeg, main, callback)
        } else {
            ic.takePicture(jpeg, main, callback)
        }
    }

    private fun captureBurst(kind: BurstKind) {
        if (burst.isRunning || _state.value.burst != null) return
        val frames = burst.framesFor(kind)
        if (settingsStore.current.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        owner.lifecycleScope.launch {
            val cam = camera
            // LR HDR: underexpose the burst by ~1.3 EV to keep highlights; shadows are recovered in the merge.
            var evRestore: Int? = null
            if (kind == BurstKind.HDR && cam != null) {
                val step = _state.value.proCaps.evStep.takeIf { it > 0f }
                if (step != null) {
                    val idx = (-1.3f / step).roundToInt().coerceIn(_state.value.proCaps.evRange)
                    evRestore = cam.cameraInfo.exposureState.exposureCompensationIndex
                    cam.cameraControl.setExposureCompensationIndex(idx)
                    delay(450) // let AE settle on the new target
                }
            }
            val result = try {
                burst.capture(kind, frames, settingsStore.current.jpegQuality) { p -> _state.update { it.copy(burst = p) } }
            } finally {
                evRestore?.let { camera?.cameraControl?.setExposureCompensationIndex(it) }
            }
            _state.update {
                if (result != null) {
                    it.copy(
                        burst = null,
                        lastCapture = result.uri,
                        captureCount = it.captureCount + 1,
                        toast = "${kind.label} · ${result.frames} cuadros · ${result.width * result.height / 100_000 / 10f} MP · ${result.processMs / 100 / 10f} s",
                    )
                } else {
                    it.copy(burst = null, error = "La ráfaga no se completó. Mantené la app abierta y probá de nuevo.")
                }
            }
        }
    }

    private fun captureLive() {
        val ic = imageCapture ?: return
        if (_state.value.capturing || _state.value.liveSaving) return
        _state.update { it.copy(capturing = true) }
        if (settingsStore.current.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        val bytes = ByteArrayOutputStream()
        val options = ImageCapture.OutputFileOptions.Builder(bytes).setMetadata(metadata()).build()
        owner.lifecycleScope.launch {
            val clipDeferred = async { live.capture(context.cacheDir) }
            val saved = suspendCancellableCoroutine<Boolean> { cont ->
                ic.takePicture(options, main, object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(result: ImageCapture.OutputFileResults) { cont.resume(true) }
                    override fun onError(e: ImageCaptureException) { Log.e(TAG, "Live still failed", e); cont.resume(false) }
                })
            }
            _state.update { it.copy(capturing = false, liveSaving = true) }
            val clip = clipDeferred.await()
            val uri = if (saved) saveLive(bytes.toByteArray(), clip) else null
            _state.update {
                when {
                    uri == null -> it.copy(liveSaving = false, error = "No se pudo guardar la foto Live.")
                    clip == null -> it.copy(liveSaving = false, lastCapture = uri, captureCount = it.captureCount + 1, toast = "Foto guardada sin movimiento (el clip no estuvo listo)")
                    else -> it.copy(liveSaving = false, lastCapture = uri, captureCount = it.captureCount + 1, toast = "LR Live guardada · ${clip.durationUs / 100_000 / 10f} s de movimiento")
                }
            }
        }
    }

    private suspend fun saveLive(jpeg: ByteArray, clip: LiveRecorder.Clip?): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val base = "LR_${stamp()}"
        val name = if (clip != null) MotionPhoto.fileName(base).removeSuffix(".jpg") else base
        val values = photoValues(name, "image/jpeg").apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (clip != null) MotionPhoto.write(jpeg, clip.mp4, out, clip.presentationUs) else out.write(jpeg)
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            Log.e(TAG, "Saving Live failed", e)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    @SuppressLint("MissingPermission") // audio is enabled only after checking RECORD_AUDIO
    private fun toggleRecording() {
        recording?.let {
            it.stop()
            return
        }
        val vc = videoCapture ?: return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "LR_${stamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, MEDIA_DIR)
        }
        val options = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        var pending = vc.output.prepareRecording(context, options)
        val audio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audio) pending = pending.withAudioEnabled()
        if (settingsStore.current.shutterSound) sound.play(MediaActionSound.START_VIDEO_RECORDING)
        recording = pending.start(main) { event ->
            when (event) {
                is VideoRecordEvent.Start -> _state.update { it.copy(recording = true, recordingMs = 0) }
                is VideoRecordEvent.Status -> _state.update { it.copy(recordingMs = event.recordingStats.recordedDurationNanos / 1_000_000) }
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    if (settingsStore.current.shutterSound) sound.play(MediaActionSound.STOP_VIDEO_RECORDING)
                    if (event.hasError() && event.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE) {
                        Log.e(TAG, "Recording error ${event.error}", event.cause)
                        _state.update { it.copy(recording = false, error = "La grabación terminó con un error (${event.error}).") }
                    } else {
                        _state.update { it.copy(recording = false, lastCapture = event.outputResults.outputUri, captureCount = it.captureCount + 1) }
                    }
                }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
    fun clearToast() = _state.update { it.copy(toast = null) }

    fun release() {
        recording?.stop()
        rawCam.release()
        live.release()
        sound.release()
        analysisExecutor.shutdown()
    }

    private fun FlashSetting.toCameraX() = when (this) {
        FlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
        FlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashSetting.ON -> ImageCapture.FLASH_MODE_ON
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    companion object {
        const val MEDIA_DIR = "DCIM/LR Camera"
        private const val TAG = "LrCamera"
    }
}

/** Awaits a CameraX future on the main thread without extra dependencies. */
private suspend fun <T> ListenableFuture<T>.await(context: Context): T = suspendCancellableCoroutine { cont ->
    addListener(
        {
            try {
                cont.resume(get())
            } catch (e: Exception) {
                cont.resumeWithException(e.cause ?: e)
            }
        },
        ContextCompat.getMainExecutor(context),
    )
}
