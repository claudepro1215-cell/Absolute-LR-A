package dev.absolutelr.camera.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraExtensionCharacteristics
import android.hardware.camera2.CameraExtensionSession
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.ExtensionSessionConfiguration
import android.hardware.camera2.params.OutputConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/**
 * The manufacturer's own photo processing through the door that Android has for it (Camera2 extensions): the app asks for
 * "night" or "HDR", and the phone captures and develops with its algorithms. Which ones exist is up to each phone.
 */
class ExtensionShot(context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)

    class Shot(val jpeg: ByteArray?, val ms: Long, val why: String?)

    fun offered(id: String): List<Int> = runCatching { manager.getCameraExtensionCharacteristics(id).supportedExtensions.toList() }.getOrDefault(emptyList())

    /** Opens the camera, lets it settle and takes one photo. The camera must be free. */
    @SuppressLint("MissingPermission")
    suspend fun take(id: String, extension: Int, rotation: Int, quality: Int): Shot {
        val t0 = SystemClock.elapsedRealtime()
        fun fail(why: String) = Shot(null, SystemClock.elapsedRealtime() - t0, why)
        val x = runCatching { manager.getCameraExtensionCharacteristics(id) }.getOrNull() ?: return fail("sin datos de la extensión")
        val big = runCatching { x.getExtensionSupportedSizes(extension, ImageFormat.JPEG) }.getOrDefault(emptyList()).maxByOrNull { it.width.toLong() * it.height } ?: return fail("no entrega JPEG")
        val ratio = big.width.toFloat() / big.height
        val view = runCatching { x.getExtensionSupportedSizes(extension, SurfaceTexture::class.java) }.getOrDefault(emptyList())
            .filter { kotlin.math.abs(it.width.toFloat() / it.height - ratio) < 0.03f && it.width <= 1920 }.maxByOrNull { it.width } ?: Size(1440, 1080)
        val thread = HandlerThread("lr-extension").apply { start() }
        val handler = Handler(thread.looper)
        val executor = Executor { handler.post(it) }
        val still = ImageReader.newInstance(big.width, big.height, ImageFormat.JPEG, 2)
        // nobody looks at this preview: it only exists so that exposure, white balance and focus settle
        val preview = ImageReader.newInstance(view.width, view.height, ImageFormat.PRIVATE, 4, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        preview.setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, handler)
        var device: CameraDevice? = null
        var session: CameraExtensionSession? = null
        try {
            val d = withTimeoutOrNull(5000) {
                suspendCancellableCoroutine<CameraDevice?> { c ->
                    manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
                        override fun onOpened(d: CameraDevice) { if (c.isActive) c.resume(d) else d.close() }
                        override fun onDisconnected(d: CameraDevice) { d.close(); if (c.isActive) c.resume(null) }
                        override fun onError(d: CameraDevice, error: Int) { d.close(); if (c.isActive) c.resume(null) }
                    })
                }
            } ?: return fail("la cámara no se abrió")
            device = d
            val s = withTimeoutOrNull(8000) {
                suspendCancellableCoroutine<CameraExtensionSession?> { c ->
                    d.createExtensionSession(ExtensionSessionConfiguration(extension, listOf(OutputConfiguration(preview.surface), OutputConfiguration(still.surface)), executor, object : CameraExtensionSession.StateCallback() {
                        override fun onConfigured(s: CameraExtensionSession) { if (c.isActive) c.resume(s) else runCatching { s.close() } }
                        override fun onConfigureFailed(s: CameraExtensionSession) { if (c.isActive) c.resume(null) }
                    }))
                }
            } ?: return fail("la extensión no aceptó la sesión")
            session = s
            val none = object : CameraExtensionSession.ExtensionCaptureCallback() {}
            s.setRepeatingRequest(d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(preview.surface) }.build(), executor, none)
            delay(2500)
            val keys = if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { x.getAvailableCaptureRequestKeys(extension) }.getOrDefault(emptySet()) else emptySet()
            var why: String? = null
            val t1 = SystemClock.elapsedRealtime()
            val bytes = withTimeoutOrNull(25_000) {
                suspendCancellableCoroutine<ByteArray?> { c ->
                    still.setOnImageAvailableListener({ r ->
                        val b = runCatching { r.acquireNextImage()?.use { i -> i.planes[0].buffer.let { q -> ByteArray(q.remaining()).also { q.get(it) } } } }.getOrNull()
                        if (c.isActive) c.resume(b)
                    }, handler)
                    s.capture(d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                        addTarget(still.surface)
                        if (CaptureRequest.JPEG_ORIENTATION in keys) set(CaptureRequest.JPEG_ORIENTATION, rotation)
                        if (CaptureRequest.JPEG_QUALITY in keys) set(CaptureRequest.JPEG_QUALITY, quality.toByte())
                    }.build(), executor, object : CameraExtensionSession.ExtensionCaptureCallback() {
                        override fun onCaptureFailed(s: CameraExtensionSession, r: CaptureRequest) { why = "la captura falló"; if (c.isActive) c.resume(null) }
                    })
                }
            }
            return Shot(bytes, SystemClock.elapsedRealtime() - t1, if (bytes == null) why ?: "no llegó la foto" else null)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("LrExtension", "extension $extension of $id", e)
            return fail(e.message ?: e.javaClass.simpleName)
        } finally {
            runCatching { session?.close() }
            runCatching { device?.close() }
            delay(300)
            still.close(); preview.close(); thread.quitSafely()
        }
    }

    companion object {
        fun name(e: Int) = when (e) {
            CameraExtensionCharacteristics.EXTENSION_AUTOMATIC -> "Automático"
            CameraExtensionCharacteristics.EXTENSION_FACE_RETOUCH -> "Retoque de cara"
            CameraExtensionCharacteristics.EXTENSION_BOKEH -> "Retrato"
            CameraExtensionCharacteristics.EXTENSION_HDR -> "HDR"
            CameraExtensionCharacteristics.EXTENSION_NIGHT -> "Noche"
            else -> "extensión $e"
        }
        fun vendorKeys(c: CameraCharacteristics): List<String> =
            (runCatching { c.availableCaptureRequestKeys.map { it.name } }.getOrDefault(emptyList()) + runCatching { c.availableCaptureResultKeys.map { it.name } }.getOrDefault(emptyList()) +
                runCatching { c.keys.map { it.name } }.getOrDefault(emptyList()) + runCatching { c.availableSessionKeys.orEmpty().map { it.name } }.getOrDefault(emptyList())).filter { VendorMap.isVendor(it) }.distinct()
    }
}
