package dev.absolutelr.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaActionSound
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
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
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class CaptureMode(val label: String) {
    NIGHT("NOCHE"), PHOTO("FOTO"), VIDEO("VIDEO"), PORTRAIT("RETRATO");

    val isPhoto: Boolean get() = this != VIDEO
}

enum class FlashSetting { OFF, AUTO, ON }

data class CameraUiState(
    val ready: Boolean = false,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val hasFrontAndBack: Boolean = true,
    val mode: CaptureMode = CaptureMode.PHOTO,
    val availableModes: List<CaptureMode> = listOf(CaptureMode.PHOTO, CaptureMode.VIDEO),
    val hdrAvailable: Boolean = false,
    val hdrOn: Boolean = false,
    val hasFlash: Boolean = false,
    val flash: FlashSetting = FlashSetting.OFF,
    val torch: Boolean = false,
    val zoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val recording: Boolean = false,
    val recordingMs: Long = 0,
    val capturing: Boolean = false,
    val photoResolution: Size? = null,
    val videoQualities: List<VideoQualityPref> = emptyList(),
    val lastCapture: Uri? = null,
    val captureCount: Int = 0,
    val error: String? = null,
)

/**
 * Owns CameraX for LR Camera. One bind per (lens, mode, HDR, settings) combination;
 * everything else (zoom, focus, flash, torch, rotation) is applied to the bound camera
 * without rebinding, so those controls are instant.
 *
 * Bound to the activity lifecycle: the camera closes as soon as the app is not visible.
 */
class LrCameraController(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val settingsStore: CameraSettingsStore,
) {
    val previewView: PreviewView = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.PERFORMANCE // SurfaceView: lowest latency
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private val main = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var rotation: Int = Surface.ROTATION_0
    private val sound = MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }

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
        } catch (e: Exception) {
            Log.e(TAG, "Camera start failed", e)
            _state.update { it.copy(error = "No se pudo abrir la cámara: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    /** Releases the camera (e.g. while the gallery is open). [start] binds again. */
    fun stop() {
        recording?.stop()
        provider?.unbindAll()
        camera = null
        _state.update { it.copy(ready = false) }
    }

    private fun bind() {
        val p = provider ?: return
        val s = _state.value
        val settings = settingsStore.current
        val base = CameraSelector.Builder().requireLensFacing(s.lensFacing).build()
        val ext = extensions

        // OEM extensions (Night, HDR, Bokeh) only appear if the phone's vendor library offers them.
        fun extAvailable(mode: Int) = ext != null && runCatching { ext.isExtensionAvailable(base, mode) }.getOrDefault(false)
        val modes = buildList {
            if (extAvailable(ExtensionMode.NIGHT)) add(CaptureMode.NIGHT)
            add(CaptureMode.PHOTO)
            add(CaptureMode.VIDEO)
            if (extAvailable(ExtensionMode.BOKEH)) add(CaptureMode.PORTRAIT)
        }
        val hdrAvailable = extAvailable(ExtensionMode.HDR)
        val mode = if (s.mode in modes) s.mode else CaptureMode.PHOTO

        val selector = when {
            mode == CaptureMode.NIGHT && ext != null -> ext.getExtensionEnabledCameraSelector(base, ExtensionMode.NIGHT)
            mode == CaptureMode.PORTRAIT && ext != null -> ext.getExtensionEnabledCameraSelector(base, ExtensionMode.BOKEH)
            mode == CaptureMode.PHOTO && s.hdrOn && hdrAvailable && ext != null -> ext.getExtensionEnabledCameraSelector(base, ExtensionMode.HDR)
            else -> base
        }

        val aspect = if (mode == CaptureMode.VIDEO || settings.aspect == PhotoAspect.R16_9) {
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        } else {
            AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }
        val preview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

        p.unbindAll()
        imageCapture = null
        videoCapture = null
        camera?.cameraInfo?.zoomState?.removeObservers(owner)

        try {
            val cam: Camera
            if (mode == CaptureMode.VIDEO) {
                val wanted = when (settings.videoQuality) {
                    VideoQualityPref.HD -> Quality.HD
                    VideoQualityPref.FHD -> Quality.FHD
                    VideoQualityPref.UHD -> Quality.UHD
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(wanted, FallbackStrategy.lowerQualityOrHigherThan(wanted)))
                    .build()
                val vc = VideoCapture.withOutput(recorder).also { it.targetRotation = rotation }
                cam = p.bindToLifecycle(owner, selector, preview, vc)
                videoCapture = vc
            } else {
                val rs = ResolutionSelector.Builder().setAspectRatioStrategy(aspect).apply {
                    if (settings.resolution == PhotoResolution.MAXIMUM) {
                        // Includes the sensor's "slow" high-resolution sizes, not only stream-rate ones.
                        setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                        setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                    }
                }.build()
                val ic = ImageCapture.Builder()
                    .setCaptureMode(
                        if (settings.priority == CapturePriority.SPEED) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                        else ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY,
                    )
                    .setJpegQuality(settings.jpegQuality)
                    .setFlashMode(s.flash.toCameraX())
                    .setResolutionSelector(rs)
                    .setTargetRotation(rotation)
                    .build()
                cam = p.bindToLifecycle(owner, selector, preview, ic)
                imageCapture = ic
            }
            camera = cam
            cam.cameraInfo.zoomState.observe(owner) { z ->
                _state.update { it.copy(zoom = z.zoomRatio, minZoom = z.minZoomRatio, maxZoom = z.maxZoomRatio) }
            }
            val qualities = runCatching {
                Recorder.getVideoCapabilities(cam.cameraInfo).getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
            }.getOrDefault(emptyList()).mapNotNull {
                when (it) {
                    Quality.HD -> VideoQualityPref.HD
                    Quality.FHD -> VideoQualityPref.FHD
                    Quality.UHD -> VideoQualityPref.UHD
                    else -> null
                }
            }.sortedBy { it.ordinal }
            _state.update {
                it.copy(
                    ready = true,
                    mode = mode,
                    availableModes = modes,
                    hdrAvailable = hdrAvailable,
                    hasFlash = cam.cameraInfo.hasFlashUnit(),
                    torch = false,
                    photoResolution = imageCapture?.resolutionInfo?.resolution,
                    videoQualities = qualities,
                    error = null,
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Bind failed for $mode", e)
            _state.update { it.copy(ready = false, error = "Esta combinación de cámara y modo no está disponible.") }
        }
    }

    fun rebind() = bind()

    // ------------------------------------------------------------ controls

    fun setMode(mode: CaptureMode) {
        if (mode == _state.value.mode || _state.value.recording) return
        _state.update { it.copy(mode = mode) }
        bind()
    }

    fun switchLens() {
        if (_state.value.recording) return
        _state.update {
            it.copy(
                lensFacing = if (it.lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK,
                zoom = 1f,
            )
        }
        bind()
    }

    fun toggleHdr() {
        if (!_state.value.hdrAvailable) return
        _state.update { it.copy(hdrOn = !it.hdrOn) }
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
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(s.minZoom, s.maxZoom))
    }

    fun zoomBy(factor: Float) = setZoom(_state.value.zoom * factor)

    /** Tap-to-focus: AF + AE on the touched point, back to continuous AF after 4 s. */
    fun focusAt(x: Float, y: Float) {
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
    }

    /** Keeps saved photos/videos upright while the UI stays in portrait. */
    fun setRotation(surfaceRotation: Int) {
        if (surfaceRotation == rotation) return
        rotation = surfaceRotation
        imageCapture?.targetRotation = surfaceRotation
        videoCapture?.targetRotation = surfaceRotation
    }

    // ------------------------------------------------------------ capture

    fun takePhoto() {
        val ic = imageCapture ?: return
        if (_state.value.capturing) return
        val s = _state.value
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "LR_${stamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, MEDIA_DIR)
        }
        val metadata = ImageCapture.Metadata().apply {
            isReversedHorizontal = s.lensFacing == CameraSelector.LENS_FACING_FRONT && settingsStore.current.mirrorFront
        }
        val output = ImageCapture.OutputFileOptions
            .Builder(context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            .setMetadata(metadata)
            .build()
        _state.update { it.copy(capturing = true) }
        if (settingsStore.current.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        ic.takePicture(output, main, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                _state.update { it.copy(capturing = false, lastCapture = result.savedUri, captureCount = it.captureCount + 1) }
            }

            override fun onError(e: ImageCaptureException) {
                Log.e(TAG, "Capture failed", e)
                _state.update { it.copy(capturing = false, error = "No se pudo guardar la foto (${e.imageCaptureError}).") }
            }
        })
    }

    @SuppressLint("MissingPermission") // audio is enabled only after checking RECORD_AUDIO
    fun toggleRecording() {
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
                        _state.update {
                            it.copy(recording = false, lastCapture = event.outputResults.outputUri, captureCount = it.captureCount + 1)
                        }
                    }
                }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    fun release() {
        recording?.stop()
        sound.release()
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
