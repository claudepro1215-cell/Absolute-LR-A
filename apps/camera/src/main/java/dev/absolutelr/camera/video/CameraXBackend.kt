package dev.absolutelr.camera.video

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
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
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.MediaWriter
import dev.absolutelr.camera.store.VideoSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

data class VideoState(
    val ready: Boolean = false,
    val recording: Boolean = false,
    val paused: Boolean = false,
    val ms: Long = 0,
    val bytes: Long = 0,
    val zoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val hasFlash: Boolean = false,
    /** What is really configured: "4K · 60 fps · HDR". */
    val label: String = "",
    val sizes: List<VideoSize> = emptyList(),
    val hdr: Boolean = false,
    val stabilization: Boolean = false,
    val error: String? = null,
)

/**
 * Video and Xiaomi's own portrait effect, on CameraX. It is only loaded when one of these modes is opened, so it costs
 * nothing to the start of the app.
 */
class CameraXBackend(private val context: Context, private val owner: LifecycleOwner) {
    enum class Use { VIDEO, PORTRAIT }

    val view: PreviewView by lazy {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE; scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    private val main = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var camera: Camera? = null
    private var video: VideoCapture<Recorder>? = null
    private var still: ImageCapture? = null
    private var recording: Recording? = null
    private var rotation = Surface.ROTATION_0
    private var evStops = 0f

    private val _state = MutableStateFlow(VideoState())
    val state: StateFlow<VideoState> = _state.asStateFlow()

    /** (uri, error) when a recording ends. */
    var onSaved: (Uri?, String?) -> Unit = { _, _ -> }

    private suspend fun prepare(): ProcessCameraProvider {
        val p = provider ?: ProcessCameraProvider.getInstance(context).await(context).also { provider = it }
        if (extensions == null) extensions = runCatching { ExtensionsManager.getInstanceAsync(context, p).await(context) }.getOrNull()
        return p
    }

    private fun selector(front: Boolean) = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    /** Does the system offer its portrait effect to apps? */
    suspend fun portraitAvailable(front: Boolean): Boolean = runCatching { prepare(); extensions?.isExtensionAvailable(selector(front), ExtensionMode.BOKEH) == true }.getOrDefault(false)

    suspend fun start(use: Use, front: Boolean, s: CameraSettings) {
        val p = prepare()
        val base = selector(front)
        val info = runCatching { p.getCameraInfo(base) }.getOrNull()
        p.unbindAll()
        _state.value = VideoState()
        if (use == Use.PORTRAIT) {
            val ext = extensions ?: error("sin extensiones")
            val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()).build()
            preview.surfaceProvider = view.surfaceProvider
            val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(s.jpegQuality).setTargetRotation(rotation).build()
            still = ic
            video = null
            bind(p, ext.getExtensionEnabledCameraSelector(base, ExtensionMode.BOKEH), listOf(preview, ic), "Retrato (procesado por Xiaomi)", info, false, false)
            return
        }
        still = null
        // From the richest combination to the simplest: what the camera refuses is dropped step by step and shown as such
        val hdrOk = s.videoHdr && info != null && runCatching { DynamicRange.HLG_10_BIT in Recorder.getVideoCapabilities(info).supportedDynamicRanges }.getOrDefault(false)
        val stabOk = s.videoStabilization && info != null && runCatching { Recorder.getVideoCapabilities(info).isStabilizationSupported }.getOrDefault(false)
        val tries = buildList {
            add(Triple(s.videoFps, hdrOk, stabOk))
            if (stabOk) add(Triple(s.videoFps, hdrOk, false))
            if (hdrOk) add(Triple(s.videoFps, false, false))
            if (s.videoFps == 60) add(Triple(30, false, stabOk))
            add(Triple(30, false, false))
        }.distinct()
        var last: Exception? = null
        for ((fps, hdr, stab) in tries) {
            try { bindVideo(p, base, info, s, fps, hdr, stab); return } catch (e: Exception) { Log.w(TAG, "video $fps hdr=$hdr stab=$stab", e); last = e; p.unbindAll() }
        }
        throw last ?: IllegalStateException("sin video")
    }

    private fun bindVideo(p: ProcessCameraProvider, base: CameraSelector, info: CameraInfo?, s: CameraSettings, fps: Int, hdr: Boolean, stab: Boolean) {
        val wanted = when (s.videoSize) { VideoSize.HD -> Quality.HD; VideoSize.FHD -> Quality.FHD; else -> Quality.UHD }
        val range = fpsRange(info, fps)
        if (fps == 60 && (range == null || range.upper < 60)) throw IllegalStateException("sin 60 fps")
        val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(wanted, FallbackStrategy.lowerQualityOrHigherThan(wanted))).build()
        val dyn = if (hdr) DynamicRange.HLG_10_BIT else DynamicRange.SDR
        val vc = VideoCapture.Builder(recorder).apply {
            setDynamicRange(dyn)
            if (stab) setVideoStabilizationEnabled(true)
            range?.let { setTargetFrameRate(it) }
        }.build()
        vc.targetRotation = rotation
        val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build())
            .apply { range?.let { setTargetFrameRate(it) } }.build()
        preview.surfaceProvider = view.surfaceProvider
        bind(p, base, listOf(preview, vc), null, info, hdr, stab)
        video = vc
        val q = runCatching { Recorder.getVideoCapabilities(camera!!.cameraInfo).getSupportedQualities(dyn) }.getOrDefault(emptyList())
        val sizes = q.mapNotNull { when (it) { Quality.HD -> VideoSize.HD; Quality.FHD -> VideoSize.FHD; Quality.UHD -> VideoSize.UHD; else -> null } }.sortedBy { it.ordinal }
        val got = vc.resolutionInfo?.resolution
        val name = when { got == null -> s.videoSize.label; maxOf(got.width, got.height) >= 3800 -> "4K"; maxOf(got.width, got.height) >= 1900 -> "1080p"; else -> "720p" }
        _state.update { it.copy(sizes = sizes, label = listOfNotNull(name, "${range?.upper ?: 30} fps", "HDR".takeIf { hdr }, "estabilizado".takeIf { stab }).joinToString(" · ")) }
    }

    private fun bind(p: ProcessCameraProvider, sel: CameraSelector, cases: List<UseCase>, label: String?, info: CameraInfo?, hdr: Boolean, stab: Boolean) {
        val cam = p.bindToLifecycle(owner, sel, *cases.toTypedArray())
        camera = cam
        cam.cameraInfo.zoomState.observe(owner) { z -> _state.update { it.copy(zoom = z.zoomRatio, minZoom = z.minZoomRatio, maxZoom = z.maxZoomRatio) } }
        _state.update { it.copy(ready = true, hasFlash = cam.cameraInfo.hasFlashUnit(), label = label ?: it.label, hdr = hdr, stabilization = stab, error = null) }
        setEv(evStops)
    }

    private fun fpsRange(info: CameraInfo?, fps: Int): Range<Int>? {
        val r = runCatching { info?.supportedFrameRateRanges }.getOrNull().orEmpty()
        return r.firstOrNull { it.lower == fps && it.upper == fps } ?: r.filter { it.upper == fps }.maxByOrNull { it.lower }
    }

    fun stop() {
        recording?.stop()
        camera?.cameraInfo?.zoomState?.removeObservers(owner)
        provider?.unbindAll()
        camera = null
        video = null
        still = null
        _state.value = VideoState()
    }

    // ------------------------------------------------------------------ controls

    fun setRotation(r: Int) { rotation = r; if (recording == null) video?.targetRotation = r; still?.targetRotation = r }
    fun setZoom(z: Float) { val s = _state.value; camera?.cameraControl?.setZoomRatio(z.coerceIn(s.minZoom, s.maxZoom)) }
    fun setTorch(on: Boolean) { camera?.cameraControl?.enableTorch(on) }
    fun setEv(stops: Float) {
        evStops = stops
        val cam = camera ?: return
        val e = cam.cameraInfo.exposureState
        val step = e.exposureCompensationStep.toFloat()
        if (step > 0f && e.isExposureCompensationSupported) cam.cameraControl.setExposureCompensationIndex((stops / step).roundToInt().coerceIn(e.exposureCompensationRange.lower, e.exposureCompensationRange.upper))
    }

    /** [hold]: keep focus and exposure at that point until the next touch. */
    fun focusAt(x: Float, y: Float, hold: Boolean) {
        val point = view.meteringPointFactory.createPoint(x, y)
        val a = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE).apply { if (hold) disableAutoCancel() else setAutoCancelDuration(5, TimeUnit.SECONDS) }.build()
        camera?.cameraControl?.startFocusAndMetering(a)
    }

    // ------------------------------------------------------------------ recording

    @SuppressLint("MissingPermission") // sound is added only after checking the permission
    fun toggleRecording(name: String) {
        recording?.let { it.stop(); return }
        val vc = video ?: return
        val now = System.currentTimeMillis()
        val out = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(MediaWriter(context).videoValues(name, now)).build()
        var pending = vc.output.prepareRecording(context, out)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) pending = pending.withAudioEnabled()
        recording = pending.start(main) { e ->
            when (e) {
                is VideoRecordEvent.Start -> _state.update { it.copy(recording = true, paused = false, ms = 0, bytes = 0) }
                is VideoRecordEvent.Pause -> _state.update { it.copy(paused = true) }
                is VideoRecordEvent.Resume -> _state.update { it.copy(paused = false) }
                is VideoRecordEvent.Status -> _state.update { it.copy(ms = e.recordingStats.recordedDurationNanos / 1_000_000, bytes = e.recordingStats.numBytesRecorded) }
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    _state.update { it.copy(recording = false, paused = false) }
                    val bad = e.hasError() && e.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                    if (bad) Log.e(TAG, "recording ended with ${e.error}", e.cause)
                    onSaved(e.outputResults.outputUri.takeIf { it != Uri.EMPTY }, if (bad) "La grabación terminó con un error (${e.error}). Lo grabado hasta ahí se conserva si el archivo era válido." else null)
                }
            }
        }
    }

    fun togglePause() { recording?.let { if (_state.value.paused) it.resume() else it.pause() } }

    /** Photo with the phone's portrait effect. */
    suspend fun takePortrait(name: String, mirror: Boolean): Uri? {
        val ic = still ?: return null
        val now = System.currentTimeMillis()
        val opts = ImageCapture.OutputFileOptions.Builder(context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaWriter(context).videoValues(name, now).apply { put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg") })
            .setMetadata(ImageCapture.Metadata().apply { isReversedHorizontal = mirror }).build()
        return suspendCancellableCoroutine { cont ->
            ic.takePicture(opts, main, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(r: ImageCapture.OutputFileResults) { if (cont.isActive) cont.resume(r.savedUri) }
                override fun onError(e: ImageCaptureException) { Log.e(TAG, "portrait", e); if (cont.isActive) cont.resume(null) }
            })
        }
    }

    private companion object { const val TAG = "LrVideo" }
}

/** Awaits a CameraX future without extra dependencies. */
private suspend fun <T> ListenableFuture<T>.await(context: Context): T = suspendCancellableCoroutine { cont ->
    addListener({ try { cont.resume(get()) } catch (e: Exception) { cont.resumeWithException(e.cause ?: e) } }, ContextCompat.getMainExecutor(context))
}
