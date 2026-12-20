package dev.absolutelr.camera.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the camera exposes to an independent app for RAW capture. All values are read from the HAL. */
data class RawCaps(
    val cameraId: String,
    val lensFacing: Int,
    val rawSize: Size,
    val previewSize: Size,
    val activeArray: Rect,
    val sensorOrientation: Int,
    val cfa: Int,
    val black: FloatArray,
    val white: Int,
    val isoRange: Range<Int>,
    val exposureRange: Range<Long>,
    val zoomRange: Range<Float>,
    val minFocusDiopters: Float,
    val forwardMatrix: FloatArray?,
    val lensShadingMap: Boolean,
    val ultraHighResolution: Boolean,
    val maxResolutionRaw: Size?,
    val aperture: Float?,
    val focalLength: Float?,
    val minFrameDurationNs: Long,
) {
    val rawMegapixels: Float get() = rawSize.width * rawSize.height / 1e6f

    companion object {
        /** Null when this camera gives no usable Bayer RAW stream to third-party apps. */
        fun probe(context: Context, id: String): RawCaps? = runCatching {
            val m = context.getSystemService(CameraManager::class.java)
            val ch = m.getCameraCharacteristics(id)
            val caps = ch[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES] ?: return null
            if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW !in caps) return null
            val map = ch[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return null
            val raw = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width.toLong() * it.height } ?: return null
            val cfa = ch[CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT] ?: return null
            if (cfa !in 0..3) return null
            val pattern = ch[CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN]
            val black = FloatArray(4) { pos -> pattern?.getOffsetForIndex(pos and 1, pos shr 1)?.toFloat() ?: 64f }
            val preview = map.getOutputSizes(SurfaceTexture::class.java)
                .filter { it.width * 3 == it.height * 4 && it.width <= 1440 }
                .maxByOrNull { it.width } ?: Size(1440, 1080)
            val maxRes = runCatching {
                ch[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION]
                    ?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width.toLong() * it.height }
            }.getOrNull()
            RawCaps(
                cameraId = id,
                lensFacing = ch[CameraCharacteristics.LENS_FACING] ?: CameraMetadata.LENS_FACING_BACK,
                rawSize = raw,
                previewSize = preview,
                activeArray = ch[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE] ?: Rect(0, 0, raw.width, raw.height),
                sensorOrientation = ch[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90,
                cfa = cfa,
                black = black,
                white = ch[CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL] ?: 1023,
                isoRange = ch[CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE] ?: Range(100, 3200),
                exposureRange = ch[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE] ?: Range(100_000L, 250_000_000L),
                zoomRange = ch[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE] ?: Range(1f, 1f),
                minFocusDiopters = ch[CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f,
                forwardMatrix = ch[CameraCharacteristics.SENSOR_FORWARD_MATRIX1]?.toArray(),
                lensShadingMap = ch[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES]
                    ?.contains(CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_ON) == true,
                ultraHighResolution = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR in caps,
                maxResolutionRaw = maxRes,
                aperture = ch[CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES]?.firstOrNull(),
                focalLength = ch[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull(),
                minFrameDurationNs = map.getOutputMinFrameDuration(ImageFormat.RAW_SENSOR, raw),
            )
        }.onFailure { Log.w("LrRaw", "probe $id failed", it) }.getOrNull()
    }
}

fun ColorSpaceTransform.toArray(): FloatArray = FloatArray(9) { i -> getElement(i % 3, i / 3).toFloat() }

/** Exposure of every frame in a burst, and the gain that restores the intended brightness afterwards. */
data class ExposurePlan(val frames: Int, val iso: Int, val exposureNs: Long, val gain: Float)

/** A captured burst held in native memory, with the metadata the developer needs. */
class CapturedBurst(
    val handle: Long,
    /** size of the (zoom-cropped) RAW held in native memory */
    val width: Int,
    val height: Int,
    val frames: Int,
    val meta: FloatArray,
    val lsc: FloatArray?,
    val lscW: Int,
    val lscH: Int,
    val cfa: Int,
    val plan: ExposurePlan,
    val rotation: Int,
    val caps: RawCaps,
    val cropW: Int,
    val cropH: Int,
    val focusDistance: Float?,
)

data class RawPreviewState(
    val ready: Boolean = false,
    val zoom: Float = 1f,
    val iso: Int? = null,
    val exposureNs: Long? = null,
    val fps: Float? = null,
    val error: String? = null,
)

/**
 * Camera2 session for LR Fusion: preview on a TextureView + a RAW_SENSOR ImageReader.
 * Bursts run with manual exposure, locked white balance and fixed focus, and every frame is
 * copied straight into native memory.
 */
class RawCamera(private val context: Context) {
    private val thread = HandlerThread("lr-raw-camera").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }
    private val manager = context.getSystemService(CameraManager::class.java)

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    var caps: RawCaps? = null
        private set
    @Volatile private var latest: TotalCaptureResult? = null
    @Volatile private var lastTs = 0L
    @Volatile private var fpsEma = 0f

    private val _state = MutableStateFlow(RawPreviewState())
    val state: StateFlow<RawPreviewState> = _state.asStateFlow()

    // burst state (camera thread)
    @Volatile private var burstHandle = 0L
    @Volatile private var burstWanted = 0
    @Volatile private var burstGot = 0
    private var burstDone: CompletableDeferred<Unit>? = null
    private val burstResults = ArrayList<TotalCaptureResult>()

    private val previewCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            latest = result
            val ts = result[CaptureResult.SENSOR_TIMESTAMP] ?: return
            val prev = lastTs
            lastTs = ts
            if (prev > 0 && ts > prev) {
                val f = 1e9f / (ts - prev)
                fpsEma = if (fpsEma == 0f) f else fpsEma * 0.9f + f * 0.1f
            }
        }
    }

    fun publishMeta() {
        val r = latest ?: return
        _state.update { it.copy(iso = r[CaptureResult.SENSOR_SENSITIVITY], exposureNs = r[CaptureResult.SENSOR_EXPOSURE_TIME], fps = fpsEma.takeIf { f -> f > 0 }) }
    }

    // ------------------------------------------------------------------ open / close

    @SuppressLint("MissingPermission")
    suspend fun open(caps: RawCaps, view: TextureView, zoom: Float) {
        close()
        this.caps = caps
        _state.value = RawPreviewState(zoom = zoom)
        val texture = awaitSurfaceTexture(view)
        texture.setDefaultBufferSize(caps.previewSize.width, caps.previewSize.height)
        applyViewTransform(view)
        val surface = Surface(texture)
        previewSurface = surface
        val dev = suspendCancellableCoroutine<CameraDevice> { cont ->
            manager.openCamera(caps.cameraId, executor, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) { if (cont.isActive) cont.resume(d) else d.close() }
                override fun onDisconnected(d: CameraDevice) {
                    d.close()
                    _state.update { it.copy(ready = false) }
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("cámara desconectada"))
                }
                override fun onError(d: CameraDevice, error: Int) {
                    d.close()
                    _state.update { it.copy(ready = false, error = "Error de cámara ($error)") }
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("error $error"))
                }
            })
        }
        device = dev
        val rd = ImageReader.newInstance(caps.rawSize.width, caps.rawSize.height, ImageFormat.RAW_SENSOR, 4)
        rd.setOnImageAvailableListener({ r -> onRawImage(r) }, handler)
        reader = rd
        val s = suspendCancellableCoroutine<CameraCaptureSession> { cont ->
            val outputs = listOf(OutputConfiguration(surface), OutputConfiguration(rd.surface))
            dev.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(cs: CameraCaptureSession) { if (cont.isActive) cont.resume(cs) }
                    override fun onConfigureFailed(cs: CameraCaptureSession) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("configuración RAW rechazada"))
                    }
                }))
        }
        session = s
        val b = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
            set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom.coerceIn(caps.zoomRange.lower, caps.zoomRange.upper))
        }
        previewBuilder = b
        s.setRepeatingRequest(b.build(), previewCallback, handler)
        _state.update { it.copy(ready = true, error = null) }
    }

    fun close() {
        handler.removeCallbacksAndMessages(AF_TOKEN)
        abortBurst()
        runCatching { session?.close() }
        runCatching { device?.close() }
        runCatching { reader?.close() }
        runCatching { previewSurface?.release() }
        session = null
        device = null
        reader = null
        previewSurface = null
        previewBuilder = null
        latest = null
        _state.update { it.copy(ready = false) }
    }

    fun release() {
        close()
        thread.quitSafely()
    }

    private suspend fun awaitSurfaceTexture(view: TextureView): SurfaceTexture {
        view.surfaceTexture?.let { return it }
        return suspendCancellableCoroutine { cont ->
            view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { if (cont.isActive) cont.resume(st) }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { applyViewTransform(view) }
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
        }
    }

    /** Centre-crops the 3:4 preview into whatever aspect the view has (3:4 or 9:16). */
    fun applyViewTransform(view: TextureView) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0 || h <= 0) return
        val contentAspect = 3f / 4f // portrait content of a 4:3 sensor stream
        val m = Matrix()
        if (w / h < contentAspect) m.setScale(h * contentAspect / w, 1f, w / 2, h / 2)
        else if (w / h > contentAspect) m.setScale(1f, w / contentAspect / h, w / 2, h / 2)
        view.post { view.setTransform(m) }
    }

    // ------------------------------------------------------------------ controls

    fun setZoom(ratio: Float) {
        val c = caps ?: return
        val z = ratio.coerceIn(c.zoomRange.lower, c.zoomRange.upper)
        val b = previewBuilder ?: return
        b.set(CaptureRequest.CONTROL_ZOOM_RATIO, z)
        runCatching { session?.setRepeatingRequest(b.build(), previewCallback, handler) }
        _state.update { it.copy(zoom = z) }
    }

    /** Tap to focus/meter. (u, v) are normalised view coordinates; the view shows the centre of the 3:4 stream. */
    fun focusAt(u: Float, v: Float, viewAspect: Float) {
        val c = caps ?: return
        val b = previewBuilder ?: return
        val s = session ?: return
        // undo the centre crop of the view
        var cu = u
        var cv = v
        val contentAspect = 3f / 4f
        if (viewAspect < contentAspect) cu = 0.5f + (u - 0.5f) * viewAspect / contentAspect
        else if (viewAspect > contentAspect) cv = 0.5f + (v - 0.5f) * contentAspect / viewAspect
        // portrait view → sensor coordinates
        val (sx, sy) = when (c.sensorOrientation) {
            90 -> cv to 1f - cu
            270 -> 1f - cv to cu
            180 -> 1f - cu to 1f - cv
            else -> cu to cv
        }
        val z = _state.value.zoom
        val a = c.activeArray
        val cx = a.centerX() + (sx - 0.5f) * a.width() / z
        val cy = a.centerY() + (sy - 0.5f) * a.height() / z
        val half = (min(a.width(), a.height()) * 0.06f / z).roundToInt()
        val rect = MeteringRectangle(
            (cx - half).roundToInt().coerceIn(a.left, a.right - 2 * half), (cy - half).roundToInt().coerceIn(a.top, a.bottom - 2 * half),
            2 * half, 2 * half, MeteringRectangle.METERING_WEIGHT_MAX - 1,
        )
        handler.removeCallbacksAndMessages(AF_TOKEN)
        runCatching {
            b.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(rect))
            b.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(rect))
            b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            s.capture(b.build(), previewCallback, handler)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            s.setRepeatingRequest(b.build(), previewCallback, handler)
        }
        handler.postAtTime({
            runCatching {
                b.set(CaptureRequest.CONTROL_AF_REGIONS, null)
                b.set(CaptureRequest.CONTROL_AE_REGIONS, null)
                b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                session?.setRepeatingRequest(b.build(), previewCallback, handler)
            }
        }, AF_TOKEN, android.os.SystemClock.uptimeMillis() + 5000)
    }

    // ------------------------------------------------------------------ burst

    /**
     * Plans the burst from what auto-exposure measured on the preview.
     * [evBias] < 0 underexposes to keep highlights (recovered by the merge + tone mapping).
     */
    fun plan(frames: Int, evBias: Float, maxExposureNs: Long, preferLongExposure: Boolean, brighten: Float): ExposurePlan {
        val c = caps ?: return ExposurePlan(frames, 400, 33_333_333L, 1f)
        val r = latest
        val iso0 = r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 400
        val exp0 = r?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 33_333_333L
        val target = iso0.toDouble() * exp0 // ISO·ns the AE wanted
        val wanted = target * Math.pow(2.0, evBias.toDouble())
        val expMax = min(maxExposureNs, c.exposureRange.upper)
        var exp = if (preferLongExposure) min(expMax, max(exp0, (wanted / c.isoRange.lower).roundToLong())) else min(exp0, expMax)
        exp = exp.coerceIn(c.exposureRange.lower, c.exposureRange.upper)
        var iso = (wanted / exp).roundToInt()
        if (iso < c.isoRange.lower) {
            iso = c.isoRange.lower
            exp = (wanted / iso).roundToLong().coerceIn(c.exposureRange.lower, expMax)
        }
        iso = iso.coerceIn(c.isoRange.lower, c.isoRange.upper)
        val gain = (target / (iso.toDouble() * exp)).toFloat() * brighten
        return ExposurePlan(frames, iso, exp, gain.coerceIn(0.25f, 64f))
    }

    /**
     * Captures [plan].frames RAW frames into native memory. [rotation]: clockwise degrees to make the
     * picture upright; [aspect16x9]: crop of the developed picture. Returns null on failure/timeout.
     */
    suspend fun captureBurst(plan: ExposurePlan, rotation: Int, aspect16x9: Boolean, onProgress: (Int) -> Unit): CapturedBurst? {
        val c = caps ?: return null
        val dev = device ?: return null
        val s = session ?: return null
        val rd = reader ?: return null
        val preview = previewSurface ?: return null
        val z = _state.value.zoom.coerceAtLeast(1f)
        // digital zoom = centred crop of the RAW (no upscaling)
        val W = c.rawSize.width
        val H = c.rawSize.height
        val cw = (((W / z).toInt()) / 32 * 32).coerceIn(256, W)
        val chh = (((H / z).toInt()) / 32 * 32).coerceIn(256, H)
        val cx = ((W - cw) / 2) and 1.inv()
        val cy = ((H - chh) / 2) and 1.inv()
        val handle = RawNative.create(W, H, cx, cy, cw, chh, plan.frames)
        if (handle == 0L) return null
        val focus = latest?.get(CaptureResult.LENS_FOCUS_DISTANCE)
        val done = CompletableDeferred<Unit>()
        synchronized(burstResults) { burstResults.clear() }
        burstGot = 0
        burstWanted = plan.frames
        burstDone = done
        burstHandle = handle
        val frameDuration = max(plan.exposureNs, c.minFrameDurationNs)
        val requests = (0 until plan.frames).map {
            dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(rd.surface)
                addTarget(preview)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, plan.iso)
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, plan.exposureNs)
                set(CaptureRequest.SENSOR_FRAME_DURATION, frameDuration)
                set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                set(CaptureRequest.CONTROL_AWB_LOCK, true)
                set(CaptureRequest.CONTROL_ZOOM_RATIO, z)
                if (c.minFocusDiopters > 0f && focus != null) {
                    set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                    set(CaptureRequest.LENS_FOCUS_DISTANCE, focus)
                }
                if (c.lensShadingMap) set(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_ON)
            }.build()
        }
        val cb = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(cs: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                synchronized(burstResults) { burstResults.add(result) }
            }
        }
        try {
            s.captureBurst(requests, cb, handler)
        } catch (e: Exception) {
            Log.e(TAG, "captureBurst failed", e)
            abortBurst()
            return null
        }
        val timeout = plan.frames * (frameDuration / 1_000_000L + 120L) + 3000L
        val ok = withTimeoutOrNull(timeout) {
            var last = -1
            while (!done.isCompleted) {
                if (burstGot != last) { last = burstGot; onProgress(last) }
                kotlinx.coroutines.delay(30)
            }
            true
        } ?: false
        val got = burstGot
        burstHandle = 0L // stop accepting frames (camera thread checks it)
        // wait briefly for metadata of the first frame
        var r0: TotalCaptureResult? = null
        for (i in 0 until 40) {
            r0 = synchronized(burstResults) { burstResults.firstOrNull() }
            if (r0 != null) break
            kotlinx.coroutines.delay(25)
        }
        if (!ok && got < 3) {
            RawNative.destroy(handle)
            return null
        }
        val res = r0 ?: latest
        val meta = buildMeta(c, res)
        val lscMap = res?.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP)
        val lsc = lscMap?.let { FloatArray(it.gainFactorCount).also { a -> it.copyGainFactors(a, 0) } }
        val rotW = if (rotation == 90 || rotation == 270) chh else cw
        val rotH = if (rotation == 90 || rotation == 270) cw else chh
        var cropW = 0
        var cropH = 0
        if (aspect16x9) {
            if (rotW < rotH) { cropW = (rotH * 9 / 16) and 1.inv(); cropH = rotH; if (cropW > rotW) { cropW = rotW; cropH = (rotW * 16 / 9) and 1.inv() } }
            else { cropH = (rotW * 9 / 16) and 1.inv(); cropW = rotW; if (cropH > rotH) { cropH = rotH; cropW = (rotH * 16 / 9) and 1.inv() } }
        }
        return CapturedBurst(
            handle = handle,
            width = cw,
            height = chh,
            frames = got,
            meta = meta,
            lsc = lsc,
            lscW = lscMap?.columnCount ?: 0,
            lscH = lscMap?.rowCount ?: 0,
            cfa = c.cfa,
            plan = plan,
            rotation = rotation,
            caps = c,
            cropW = cropW,
            cropH = cropH,
            focusDistance = focus,
        )
    }

    private fun onRawImage(r: ImageReader) {
        val img = runCatching { r.acquireNextImage() }.getOrNull() ?: return
        try {
            val h = burstHandle
            if (h != 0L && burstGot < burstWanted) {
                val p = img.planes[0]
                val n = RawNative.add(h, p.buffer, p.rowStride)
                if (n > 0) {
                    burstGot = n
                    if (n >= burstWanted) burstDone?.complete(Unit)
                } else {
                    Log.w(TAG, "RAW frame rejected: $n")
                }
            }
        } finally {
            img.close()
        }
    }

    private fun abortBurst() {
        burstHandle = 0L
        burstDone?.complete(Unit)
    }

    /** black[4], white, wb[4], ccm[9], noiseS, noiseO — from this capture's own result where available. */
    private fun buildMeta(c: RawCaps, r: TotalCaptureResult?): FloatArray {
        val m = FloatArray(20)
        val dynBlack = r?.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)
        for (i in 0 until 4) m[i] = dynBlack?.getOrNull(i) ?: c.black[i]
        m[4] = (r?.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL) ?: c.white).toFloat()
        val wb = r?.get(CaptureResult.COLOR_CORRECTION_GAINS)
        m[5] = wb?.red ?: 2f
        m[6] = wb?.greenEven ?: 1f
        m[7] = wb?.greenOdd ?: 1f
        m[8] = wb?.blue ?: 1.6f
        val ccm = r?.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.toArray()
        val usable = ccm != null && !isNearIdentity(ccm)
        val mat = if (usable) ccm!! else fromForwardMatrix(c.forwardMatrix)
        for (i in 0 until 9) m[9 + i] = mat[i]
        val noise = r?.get(CaptureResult.SENSOR_NOISE_PROFILE)
        val iso = r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 400
        if (noise != null && noise.isNotEmpty()) {
            m[18] = noise.map { it.first }.average().toFloat()
            m[19] = noise.map { it.second }.average().toFloat()
        } else {
            // fallback model (normalised units): shot noise grows with gain, read noise with gain²
            m[18] = 1.7e-4f * iso / 100f
            m[19] = 4e-6f * (iso / 100f) * (iso / 100f)
        }
        return m
    }

    private fun isNearIdentity(a: FloatArray): Boolean {
        var d = 0f
        for (i in 0 until 9) d += kotlin.math.abs(a[i] - if (i % 4 == 0) 1f else 0f)
        return d < 0.05f
    }

    /** camera (white balanced) → XYZ(D50) via FORWARD_MATRIX1, then → linear sRGB (D65, Bradford). */
    private fun fromForwardMatrix(fm: FloatArray?): FloatArray {
        if (fm == null) return floatArrayOf(1.6f, -0.45f, -0.15f, -0.2f, 1.5f, -0.3f, 0f, -0.55f, 1.55f)
        val x = floatArrayOf(3.1338561f, -1.6168667f, -0.4906146f, -0.9787684f, 1.9161415f, 0.0334540f, 0.0719453f, -0.2289914f, 1.4052427f)
        val o = FloatArray(9)
        for (i in 0 until 3) for (j in 0 until 3) o[i * 3 + j] = x[i * 3] * fm[j] + x[i * 3 + 1] * fm[3 + j] + x[i * 3 + 2] * fm[6 + j]
        return o
    }

    private companion object {
        const val TAG = "LrRawCamera"
        val AF_TOKEN = Any()
    }
}
