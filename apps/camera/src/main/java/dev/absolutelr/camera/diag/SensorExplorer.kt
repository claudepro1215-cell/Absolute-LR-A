package dev.absolutelr.camera.diag

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Size
import dev.absolutelr.camera.store.MediaWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/** A way of asking the camera for more pixels than its normal output. */
data class HighRes(
    val cameraId: String,
    val width: Int,
    val height: Int,
    val format: Int,
    /** Uses the official maximum-resolution mode of Android 12+. */
    val maxPixelMode: Boolean,
    /** 0 = ordinary session; ≥ 0x8000 = a session type defined by the manufacturer. */
    val sessionType: Int,
    /** Manufacturer parameters set to 1 for the capture. */
    val vendorKeys: List<String>,
    val source: String,
) {
    val megapixels: Float get() = width.toFloat() * height / 1e6f
    /** The camera may accept a size and deliver its normal one instead: that is not this mode, however good the picture is. */
    fun isDelivered(w: Int, h: Int): Boolean = w.toLong() * h >= width.toLong() * height * 9 / 10
    val label: String get() = String.format(Locale.ROOT, "%.0f MP · %d×%d %s", megapixels, width, height, formatName(format))

    fun toJson(): JSONObject = JSONObject().put("id", cameraId).put("w", width).put("h", height).put("f", format).put("mpm", maxPixelMode).put("type", sessionType)
        .put("keys", vendorKeys.joinToString(",")).put("source", source)

    companion object {
        fun fromJson(j: JSONObject) = HighRes(j.getString("id"), j.getInt("w"), j.getInt("h"), j.getInt("f"), j.getBoolean("mpm"), j.getInt("type"),
            j.getString("keys").split(',').filter { it.isNotEmpty() }, j.getString("source"))

        fun formatName(f: Int) = when (f) {
            ImageFormat.JPEG -> "JPEG"; ImageFormat.YUV_420_888 -> "YUV"; ImageFormat.RAW_SENSOR -> "RAW16"; ImageFormat.RAW10 -> "RAW10"; ImageFormat.RAW12 -> "RAW12"
            ImageFormat.HEIC -> "HEIC"; ImageFormat.PRIVATE -> "PRIV"; ImageFormat.JPEG_R -> "Ultra HDR"; ImageFormat.RAW_PRIVATE -> "RAW propietario"; ImageFormat.DEPTH16 -> "Profundidad"
            else -> "0x" + Integer.toHexString(f)
        }
    }
}

/**
 * Finds out what the sensor really offers to an ordinary app: every camera, size and manufacturer parameter that the
 * system publishes, and then one real capture of each promising combination, checked pixel by pixel ([Authenticity]).
 *
 * It only uses the public camera API with the app's own identity. It changes nothing in the system.
 */
class SensorExplorer(private val context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val prefs = context.getSharedPreferences("lr_highres", Context.MODE_PRIVATE)

    /** One capture. [ok]: a picture of the size that was asked for arrived; [verdict] then says whether it is real. */
    class Attempt(val config: HighRes, val ok: Boolean, val detail: String, val verdict: Authenticity.Result?, val ms: Long)

    class Report(val text: String, val attempts: List<Attempt>) {
        /** The only modes that the app offers as native: right size and authentic content. */
        val native: List<Attempt> get() = attempts.filter { it.ok && it.verdict?.verdict == Authenticity.Verdict.NATIVE }
    }

    // ------------------------------------------------------------------ verified modes

    /** Mode verified on this phone with an authentic capture, or null. [mp]: 50 or 200. */
    fun verified(mp: Int): HighRes? = prefs.getString("ok_$mp", null)?.takeIf { prefs.getString("build", "") == Build.FINGERPRINT }
        ?.let { runCatching { HighRes.fromJson(JSONObject(it)) }.getOrNull() }
    val lastReport: String? get() = prefs.getString("report", null)
    val explored: Boolean get() = lastReport != null && prefs.getString("build", "") == Build.FINGERPRINT

    private fun remember(r: Report) {
        val e = prefs.edit().putString("report", r.text).putString("build", Build.FINGERPRINT).remove("ok_50").remove("ok_200")
        r.native.filter { it.config.megapixels in 40f..80f && it.config.format == ImageFormat.JPEG }.minByOrNull { it.ms }?.let { e.putString("ok_50", it.config.toJson().toString()) }
        r.native.filter { it.config.megapixels > 150f && it.config.format == ImageFormat.JPEG }.minByOrNull { it.ms }?.let { e.putString("ok_200", it.config.toJson().toString()) }
        e.apply()
    }

    // ------------------------------------------------------------------ what the system publishes

    private fun mp(s: Size) = s.width.toLong() * s.height

    private fun value(v: Any?): String = when (v) {
        null -> "sin valor"
        is IntArray -> v.joinToString(",", limit = 40)
        is ByteArray -> v.joinToString(",", limit = 40)
        is LongArray -> v.joinToString(",", limit = 40)
        is FloatArray -> v.joinToString(",", limit = 40)
        is DoubleArray -> v.joinToString(",", limit = 40)
        is Array<*> -> v.joinToString(",", limit = 40)
        else -> v.toString().take(300)
    }

    /** Ids that exist, listed or not. Asking for a characteristic is harmless; unknown ids just fail. */
    private fun ids(): List<String> {
        val listed = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
        val hidden = ((0..12) + (20..24) + listOf(60, 61, 62, 63, 100, 101, 120, 121)).map { "$it" }.filter { it !in listed }
            .filter { id -> runCatching { manager.getCameraCharacteristics(id); true }.getOrDefault(false) }
        return listed + hidden
    }

    private fun describe(sb: StringBuilder, id: String, listed: Boolean, found: MutableList<HighRes>) {
        val c = manager.getCameraCharacteristics(id)
        val caps = c[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]?.toList().orEmpty()
        val facing = when (c[CameraCharacteristics.LENS_FACING]) { CameraMetadata.LENS_FACING_FRONT -> "frontal"; CameraMetadata.LENS_FACING_BACK -> "trasera"; else -> "externa" }
        val focal = c[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.joinToString()
        sb.append("\n══ Cámara $id ($facing${if (!listed) ", no listada" else ""}) · focal ${focal ?: "?"} mm\n")
        val px = c[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE]
        sb.append("Matriz publicada: $px · área activa ${c[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]}\n")
        sb.append("Matriz en resolución máxima: ${c[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION] ?: "no publicada"} · agrupación ${c[CameraCharacteristics.SENSOR_INFO_BINNING_FACTOR] ?: "no publicada"}\n")
        sb.append("Tamaño físico ${c[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]} mm · nivel ${c[CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL]} · blanco ${c[CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL]} · Bayer ${c[CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT]}\n")
        sb.append("Capacidades: ${caps.joinToString { capability(it) }}\n")
        if (c.physicalCameraIds.isNotEmpty()) sb.append("Cámaras físicas dentro: ${c.physicalCameraIds.joinToString()}\n")
        val map = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
        val maxMap = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION]
        var normal = 0L
        for (f in map?.outputFormats?.toList().orEmpty()) {
            val std = map!!.getOutputSizes(f).orEmpty()
            val hi = runCatching { map.getHighResolutionOutputSizes(f) }.getOrNull().orEmpty()
            val top = std.maxByOrNull { mp(it) } ?: continue
            if (f == ImageFormat.JPEG) normal = mp(top)
            val ns = map.getOutputMinFrameDuration(f, top)
            sb.append("· ${HighRes.formatName(f)}: hasta $top${if (ns > 0) " a ${(1e9 / ns).toInt()} fps" else ""}${if (hi.isNotEmpty()) " · alta resolución ${hi.joinToString()}" else ""}\n")
            for (s in hi) if (mp(s) > normal * 13 / 10) found += HighRes(id, s.width, s.height, f, false, 0, emptyList(), "lista de alta resolución")
        }
        val rawTop = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { mp(it) }
        val binned = minOf(rawTop?.let { mp(it) } ?: Long.MAX_VALUE, 13_500_000L).let { if (it == Long.MAX_VALUE) 13_500_000L else it }
        // a "normal" output larger than the binned sensor is already a high-resolution mode
        map?.getOutputSizes(ImageFormat.JPEG)?.filter { mp(it) > binned * 14 / 10 }?.maxByOrNull { mp(it) }?.let { found += HighRes(id, it.width, it.height, ImageFormat.JPEG, false, 0, emptyList(), "lista normal") }
        if (maxMap == null) sb.append("Mapa de resolución máxima (Android 12): no publicado\n")
        else for (f in maxMap.outputFormats) {
            val s = maxMap.getOutputSizes(f)?.maxByOrNull { mp(it) } ?: continue
            sb.append("· Resolución máxima ${HighRes.formatName(f)}: $s\n")
            if (f == ImageFormat.JPEG || f == ImageFormat.YUV_420_888 || f == ImageFormat.RAW_SENSOR || f == ImageFormat.RAW10) found += HighRes(id, s.width, s.height, f, true, 0, emptyList(), "mapa de resolución máxima")
        }
        // manufacturer parameters: names and real values, nothing guessed
        val interesting = Regex("qcfa|remosaic|superres|ultra|hires|highres|fullsize|binning|pixel|quad|tetra|200m|50m|108m|rawsize|customsize|sat\\.|optical", RegexOption.IGNORE_CASE)
        val vendor = c.keys.filter { !it.name.startsWith("android.") }
        sb.append("Parámetros del fabricante visibles: ${vendor.size}\n")
        val requestKeys = runCatching { c.availableCaptureRequestKeys }.getOrDefault(emptyList()).filter { !it.name.startsWith("android.") }.map { it.name }
        val remosaic = requestKeys.filter { it.contains("remosaic", true) && it.contains("enable", true) }
        for (k in vendor.filter { interesting.containsMatchIn(it.name) }) {
            @Suppress("UNCHECKED_CAST") val v = runCatching { c.get(k as CameraCharacteristics.Key<Any>) }.getOrNull()
            sb.append("  ${k.name} = ${value(v)}\n")
            if (v is IntArray) for (i in 0 until v.size - 1) {
                val w = v[i]; val h = v[i + 1]
                if (w in 4000..20000 && h in 3000..16000 && w > h && w.toLong() * h > binned * 14 / 10) {
                    found += HighRes(id, w, h, ImageFormat.JPEG, false, 0, remosaic, k.name)
                }
            }
        }
        requestKeys.filter { interesting.containsMatchIn(it) }.takeIf { it.isNotEmpty() }?.let { sb.append("Parámetros de captura: ${it.joinToString()}\n") }
        val session = runCatching { c.availableSessionKeys }.getOrNull().orEmpty().map { it.name }.filter { !it.startsWith("android.") }
        if (session.isNotEmpty()) sb.append("Parámetros de sesión: ${session.joinToString(limit = 30)}\n")
    }

    private fun capability(c: Int) = when (c) {
        0 -> "básica"; 1 -> "sensor manual"; 2 -> "posproceso manual"; 3 -> "RAW"; 4 -> "reproceso privado"; 5 -> "lectura de ajustes"; 6 -> "ráfaga"; 7 -> "reproceso YUV"
        8 -> "profundidad"; 9 -> "alta velocidad"; 10 -> "movimiento"; 11 -> "varias lentes"; 12 -> "monocroma"; 13 -> "seguro"; 14 -> "sistema"; 15 -> "procesamiento sin conexión"
        16 -> "sensor de ultra alta resolución"; 17 -> "remosaico"; 18 -> "HDR de 10 bits"; 19 -> "casos de uso"; 20 -> "perfiles de color"; else -> "$c"
    }

    // ------------------------------------------------------------------ the exploration

    /**
     * Runs everything. The app's own camera must be closed. [deep]: also tries the manufacturer's session types, which can
     * make the camera service restart for a few seconds. [say] receives one line per step.
     */
    suspend fun explore(deep: Boolean, say: (String) -> Unit): Report {
        val sb = StringBuilder()
        sb.append("LR Camera · Explorador del sensor\n${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} · ${Build.DISPLAY}\n")
        val found = ArrayList<HighRes>()
        val listed = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
        say("Leyendo las cámaras…")
        for (id in ids()) runCatching { describe(sb, id, id in listed, found) }.onFailure { sb.append("Cámara $id: ${it.message}\n") }

        val main = listed.firstOrNull { runCatching { manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraMetadata.LENS_FACING_BACK }.getOrDefault(false) }
        if (main != null) {
            // sizes of this sensor (HP1: 16320×12240, and 2×2 grouped 8160×6120), asked directly in case they are accepted without being listed
            val keys = runCatching { manager.getCameraCharacteristics(main).availableCaptureRequestKeys }.getOrDefault(emptyList()).map { it.name }
                .filter { it.contains("remosaic", true) && it.contains("enable", true) }
            for (s in listOf(8160 to 6120, 8192 to 6144, 16320 to 12240, 16384 to 12288)) found += HighRes(main, s.first, s.second, ImageFormat.JPEG, false, 0, keys, "tamaño del sensor, sin anunciar")
            if (deep) for (t in listOf(0x8001, 0x8003, 0x8005, 0x8030, 0x80F0, 0x80F1, 0x80F2, 0x80F3, 0x80F5, 0x9000, 0x9001)) {
                found += HighRes(main, 8160, 6120, ImageFormat.JPEG, false, t, keys, "tipo de sesión 0x${Integer.toHexString(t)}")
                found += HighRes(main, 16320, 12240, ImageFormat.JPEG, false, t, keys, "tipo de sesión 0x${Integer.toHexString(t)}")
            }
        }
        val todo = found.distinctBy { listOf(it.cameraId, it.width, it.height, it.format, it.maxPixelMode, it.sessionType) }
            .sortedWith(compareBy({ it.sessionType != 0 }, { it.source.startsWith("tamaño") }, { it.megapixels }))
        sb.append("\n══ Capturas de prueba (${todo.size})\n")
        val out = ArrayList<Attempt>()
        for ((i, h) in todo.withIndex()) {
            say("Prueba ${i + 1} de ${todo.size}: ${h.label}")
            val a = runCatching { attempt(h) }.getOrElse { Attempt(h, false, it.message ?: it.javaClass.simpleName, null, 0) }
            out += a
            sb.append("${if (a.ok) "✔" else "✘"} ${h.label} [${h.source}]: ${a.detail}\n")
            a.verdict?.let { v ->
                sb.append(String.format(Locale.ROOT, "   %s (escalón %.1f dB%s)\n", v.verdict.label, v.stepDb, if (v.verdict == Authenticity.Verdict.ENLARGED) String.format(Locale.ROOT, ", ampliada ×%.2f", v.factor) else ""))
                sb.append("   Energía por frecuencia (dB): ${v.curveDb.joinToString(" ") { d -> d.toInt().toString() }}\n")
            }
            if (!a.ok) delay(150)
        }
        val best = Report("", out).native.maxOfOrNull { it.config.megapixels }
        sb.append("\n══ Resultado\n")
        sb.append(when {
            best != null && best > 150 -> "Se obtuvo una captura auténtica de 200 MP.\n"
            best != null && best > 40 -> "Se obtuvo una captura auténtica de 50 MP. 200 MP: no se consiguió.\n"
            best != null -> String.format(Locale.ROOT, "Se obtuvo una captura auténtica de %.0f MP. 50 y 200 MP: no se consiguieron.\n", best)
            out.any { it.ok } -> "La cámara entregó archivos grandes, pero ninguno demostró ser auténtico (ver arriba).\n"
            else -> "Este sistema no entrega a una app común nada por encima de la resolución normal.\n"
        })
        return Report(sb.toString(), out).also { remember(it) }
    }

    // ------------------------------------------------------------------ one capture

    private class Camera(val device: CameraDevice, val thread: HandlerThread, val handler: Handler, val executor: Executor) {
        fun close() { runCatching { device.close() }; thread.quitSafely() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun open(id: String): Camera? {
        val t = HandlerThread("lr-explore").apply { start() }
        val h = Handler(t.looper)
        val ex = Executor { h.post(it) }
        val d = withTimeoutOrNull(5000) {
            suspendCancellableCoroutine<CameraDevice?> { cont ->
                try {
                    manager.openCamera(id, ex, object : CameraDevice.StateCallback() {
                        override fun onOpened(d: CameraDevice) { if (cont.isActive) cont.resume(d) else d.close() }
                        override fun onDisconnected(d: CameraDevice) { d.close(); if (cont.isActive) cont.resume(null) }
                        override fun onError(d: CameraDevice, e: Int) { d.close(); if (cont.isActive) cont.resume(null) }
                    })
                } catch (e: Exception) { if (cont.isActive) cont.resume(null) }
            }
        }
        if (d == null) { t.quitSafely(); return null }
        return Camera(d, t, h, ex)
    }

    private suspend fun attempt(h: HighRes): Attempt {
        val t0 = SystemClock.elapsedRealtime()
        var verdict: Authenticity.Result? = null
        var detail = ""
        var full = false
        val why = capture(h, 97, 0) { image, _ ->
            val file = if (image.format == ImageFormat.JPEG) spill(image) else null
            val (real, luma, side) = measure(image, file)
            full = h.isDelivered(real.width, real.height)
            detail = String.format(Locale.ROOT, "%sentregó %d×%d (%.1f MP), %.1f MB", if (full) "" else "aceptó el pedido, pero ", real.width, real.height, mp(real) / 1e6, image.planes.sumOf { it.buffer.remaining() } / 1e6)
            if (luma != null && full) verdict = Authenticity.analyse(luma, side, side)
            if (file != null && full && mp(real) > 30_000_000L) {
                val saved = MediaWriter(context).image("LR_PRUEBA_${(mp(real) / 1_000_000)}MP_${System.currentTimeMillis()}.jpg", "image/jpeg", System.currentTimeMillis()) { o -> file.inputStream().use { it.copyTo(o, 1 shl 18) } }
                if (saved != null) detail += ", guardada en la galería"
            }
            file?.delete()
        }
        return Attempt(h, why == null && full, why ?: detail, verdict, SystemClock.elapsedRealtime() - t0)
    }

    /** The encoded picture in a temporary file, straight from the camera's buffer: 200 MP can be more than 100 MB, and an app has 256 MB of heap. */
    fun spill(image: Image): File {
        val f = File(context.cacheDir, "highres.jpg")
        FileOutputStream(f).use { o -> val b = image.planes[0].buffer.duplicate(); while (b.hasRemaining()) o.channel.write(b) }
        return f
    }

    /** Size of a picture according to the picture itself, not to what was asked for. */
    fun sizeOf(file: File): Size { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(file.path, o); return Size(o.outWidth, o.outHeight) }

    /** Real size of what arrived and the luminance of its centre at 100 %. */
    private fun measure(image: Image, file: File?): Triple<Size, FloatArray?, Int> {
        val side = 768
        if (file != null) {
            val s = sizeOf(file)
            if (s.width < side || s.height < side) return Triple(s, null, 0)
            val dec = BitmapRegionDecoder.newInstance(file.path)
            val x = (s.width - side) / 2
            val y = (s.height - side) / 2
            val bmp: Bitmap = dec.decodeRegion(Rect(x, y, x + side, y + side), BitmapFactory.Options())
            dec.recycle()
            val px = IntArray(side * side)
            bmp.getPixels(px, 0, side, 0, 0, side, side)
            bmp.recycle()
            return Triple(s, FloatArray(px.size) { val c = px[it]; 0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255) }, side)
        }
        val s = Size(image.width, image.height)
        val p = image.planes[0]
        val luma = FloatArray(side * side)
        val raw = image.format == ImageFormat.RAW_SENSOR
        val step = if (raw) 2 else 1  // same colour of the mosaic
        if (image.format != ImageFormat.YUV_420_888 && !raw) return Triple(s, null, 0)
        if (s.width < side * step || s.height < side * step) return Triple(s, null, 0)
        val x0 = (s.width - side * step) / 2 and 1.inv()
        val y0 = (s.height - side * step) / 2 and 1.inv()
        for (y in 0 until side) for (x in 0 until side) {
            val at = (y0 + y * step) * p.rowStride + (x0 + x * step) * p.pixelStride
            luma[y * side + x] = if (raw) ((p.buffer.get(at).toInt() and 255) or ((p.buffer.get(at + 1).toInt() and 255) shl 8)).toFloat() else (p.buffer.get(at).toInt() and 255).toFloat()
        }
        return Triple(s, luma, side)
    }

    /** One capture with [h]. Returns null if it worked, or the reason why not. [use] gets the image before it is released. */
    suspend fun capture(h: HighRes, quality: Int, rotation: Int, use: (Image, TotalCaptureResult?) -> Unit): String? {
        val chars = manager.getCameraCharacteristics(h.cameraId)
        // one buffer is enough for one capture, and a RAW of 200 MP takes 400 MB
        val reader = try { ImageReader.newInstance(h.width, h.height, h.format, if (h.megapixels > 100) 1 else 2) } catch (e: Exception) { return "sin memoria para el búfer (${e.message})" }
        val cam = open(h.cameraId) ?: run { reader.close(); return "la cámara no se pudo abrir" }
        // auto-exposure and focus need a running stream: a small one next to the big one, or the big one alone if that is refused
        val small = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 3)
        small.setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, cam.handler)
        try {
            var withPreview = true
            var session = session(cam, h, listOf(reader, small))
            if (session == null) { withPreview = false; session = session(cam, h, listOf(reader)) }
            session ?: return "el sistema rechazó la combinación"
            val main = chars[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
            fun request(template: Int, target: ImageReader, big: Boolean) = cam.device.createCaptureRequest(template).apply {
                addTarget(target.surface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                if (main) set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                if (big) {
                    if (h.format == ImageFormat.JPEG) { set(CaptureRequest.JPEG_QUALITY, quality.toByte()); set(CaptureRequest.JPEG_ORIENTATION, rotation) }
                    if (h.maxPixelMode) set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                    // the type of a manufacturer key is not public: byte is the usual one, integer the alternative
                    for (k in h.vendorKeys) runCatching { set(CaptureRequest.Key(k, Byte::class.javaObjectType), 1.toByte()) }
                        .recoverCatching { set(CaptureRequest.Key(k, Int::class.javaObjectType), 1) }
                }
            }.build()
            if (withPreview) {
                session.setRepeatingRequest(request(CameraDevice.TEMPLATE_PREVIEW, small, false), null, cam.handler)
                delay(900)
            }
            var result: TotalCaptureResult? = null
            var failed: String? = null
            val image = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<Image?> { cont ->
                    reader.setOnImageAvailableListener({ r -> val i = runCatching { r.acquireNextImage() }.getOrNull(); if (cont.isActive) cont.resume(i) else i?.close() }, cam.handler)
                    try {
                        session.capture(request(CameraDevice.TEMPLATE_STILL_CAPTURE, reader, true), object : CameraCaptureSession.CaptureCallback() {
                            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, t: TotalCaptureResult) { result = t }
                            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                                failed = "la cámara informó un fallo (${f.reason})"
                                if (cont.isActive) cont.resume(null)
                            }
                        }, cam.handler)
                    } catch (e: Exception) { failed = e.message; if (cont.isActive) cont.resume(null) }
                }
            } ?: return failed ?: "la imagen nunca llegó"
            image.use { use(it, result) }
            runCatching { session.close() }
            return null
        } catch (e: Exception) {
            Log.w("LrExplore", h.label, e)
            return e.message ?: e.javaClass.simpleName
        } finally {
            cam.close()
            runCatching { small.close() }
            runCatching { reader.close() }
            delay(120)
        }
    }

    private suspend fun session(cam: Camera, h: HighRes, readers: List<ImageReader>): CameraCaptureSession? {
        val outs = readers.mapIndexed { i, r ->
            OutputConfiguration(r.surface).apply { if (h.maxPixelMode) addSensorPixelModeUsed(if (i == 0) CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION else CameraMetadata.SENSOR_PIXEL_MODE_DEFAULT) }
        }
        return withTimeoutOrNull(5000) {
            suspendCancellableCoroutine { cont ->
                try {
                    val type = if (h.sessionType == 0) SessionConfiguration.SESSION_REGULAR else h.sessionType
                    cam.device.createCaptureSession(SessionConfiguration(type, outs, cam.executor, object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) { if (cont.isActive) cont.resume(s) else s.close() }
                        override fun onConfigureFailed(s: CameraCaptureSession) { if (cont.isActive) cont.resume(null) }
                    }))
                } catch (e: Exception) { if (cont.isActive) cont.resume(null) }
            }
        }
    }

    companion object {
        /** Exposure data of a high-resolution capture, for the history. */
        fun exposure(r: TotalCaptureResult?): Pair<Int?, Long?> = r?.get(CaptureResult.SENSOR_SENSITIVITY) to r?.get(CaptureResult.SENSOR_EXPOSURE_TIME)
    }
}
