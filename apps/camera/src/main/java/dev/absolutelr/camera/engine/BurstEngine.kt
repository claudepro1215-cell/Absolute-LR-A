package dev.absolutelr.camera.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BurstKind(val label: String) { NIGHT("LR Night"), HDR("LR HDR") }

data class BurstProgress(val label: String, val phase: Phase, val collected: Int, val total: Int) {
    enum class Phase { COLLECTING, PROCESSING, SAVING }
}

data class BurstResult(val uri: Uri, val frames: Int, val width: Int, val height: Int, val processMs: Long)

/**
 * Collects consecutive YUV frames from the ImageAnalysis stream and hands them to the
 * native merge. Frames are copied into native memory immediately, so the ImageProxy is
 * returned to CameraX at once and the preview never stalls.
 */
class BurstEngine(private val context: Context, private val mediaDir: String) {

    private class Session(val total: Int, val done: CompletableDeferred<Unit>) {
        var handle = 0L
        var count = 0
        var width = 0
        var height = 0
        var rotation = 0
        var meanLuma = -1f
    }

    private val lock = Any()
    private var session: Session? = null

    /** Mean luma (0–255) of the latest analysis frame; used to size the burst. */
    @Volatile var sceneLuma: Float = 128f
        private set

    @Volatile private var lastLumaSample = 0L

    /** Analyzer callback. Cheap when no burst is running: samples luma 4×/s. */
    fun onFrame(image: ImageProxy) {
        val now = System.nanoTime()
        if (now - lastLumaSample > 250_000_000L) {
            lastLumaSample = now
            sceneLuma = sampleLuma(image)
        }
        synchronized(lock) {
            val s = session ?: return
            if (s.count >= s.total) return
            if (s.handle == 0L) {
                s.width = image.width and 1.inv()
                s.height = image.height and 1.inv()
                s.rotation = image.imageInfo.rotationDegrees
                s.handle = NativeEngine.nativeCreate(s.width, s.height, s.total)
            }
            if ((image.width and 1.inv()) != s.width || (image.height and 1.inv()) != s.height) return
            val p = image.planes
            val r = NativeEngine.nativeAddFrame(
                s.handle, p[0].buffer, p[0].rowStride, p[1].buffer, p[2].buffer, p[1].rowStride, p[1].pixelStride,
            )
            if (r > 0) s.count = r
            if (s.count >= s.total) s.done.complete(Unit)
        }
    }

    val isRunning: Boolean get() = synchronized(lock) { session != null }

    fun framesFor(kind: BurstKind): Int = when (kind) {
        BurstKind.NIGHT -> when {
            sceneLuma < 25f -> 12
            sceneLuma < 60f -> 10
            else -> 8
        }
        BurstKind.HDR -> 8
    }

    /**
     * Runs one burst: collect → merge → save. [onProgress] is called on the caller's context.
     * Returns null if the stream stopped (camera closed) or processing failed.
     */
    suspend fun capture(kind: BurstKind, frames: Int, jpegQuality: Int, onProgress: (BurstProgress) -> Unit): BurstResult? {
        val done = CompletableDeferred<Unit>()
        val s = Session(frames, done)
        synchronized(lock) { session = s }
        try {
            onProgress(BurstProgress(kind.label, BurstProgress.Phase.COLLECTING, 0, frames))
            // Long exposures in the dark can run at 5–10 fps: allow ~0.4 s per frame.
            val ok = withTimeoutOrNull(frames * 400L + 2_000L) {
                while (!done.isCompleted) {
                    onProgress(BurstProgress(kind.label, BurstProgress.Phase.COLLECTING, synchronized(lock) { s.count }, frames))
                    kotlinx.coroutines.delay(60)
                }
                true
            } ?: false
            synchronized(lock) { session = null } // stop collecting; analyzer may still be inside onFrame
            val collected = synchronized(lock) { s.count }
            if (s.handle == 0L || (!ok && collected < 3)) return null

            onProgress(BurstProgress(kind.label, BurstProgress.Phase.PROCESSING, collected, frames))
            val start = System.currentTimeMillis()
            val rotated = s.rotation == 90 || s.rotation == 270
            val outW = if (rotated) s.height else s.width
            val outH = if (rotated) s.width else s.height
            val stats = IntArray(4)
            val bitmap = withContext(Dispatchers.Default) {
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val (lift, gain, shoulder, sharpen, chroma, target) = params(kind, sceneLuma)
                val r = NativeEngine.nativeProcess(s.handle, bmp, s.rotation, lift, gain, shoulder, sharpen, chroma, target, stats)
                if (r != 0) {
                    Log.e(TAG, "nativeProcess failed: $r")
                    bmp.recycle()
                    null
                } else {
                    bmp
                }
            } ?: return null
            val processMs = System.currentTimeMillis() - start

            onProgress(BurstProgress(kind.label, BurstProgress.Phase.SAVING, collected, frames))
            val uri = withContext(Dispatchers.IO) { save(bitmap, kind, stats[0], jpegQuality) }
            bitmap.recycle()
            return uri?.let { BurstResult(it, stats[0], outW, outH, processMs) }
        } finally {
            synchronized(lock) {
                session = null
                if (s.handle != 0L) NativeEngine.nativeDestroy(s.handle)
                s.handle = 0L
            }
        }
    }

    private data class P(val lift: Float, val gain: Float, val shoulder: Float, val sharpen: Float, val chroma: Float, val target: Float)

    /** Tuning per engine. Starting values; to be refined against real captures on diting. */
    private fun params(kind: BurstKind, luma: Float): P = when (kind) {
        BurstKind.NIGHT -> if (luma < 25f) P(0.62f, 4.5f, 1.1f, 0.35f, 2f, 120f) else P(0.48f, 3.0f, 0.9f, 0.40f, 1f, 118f)
        BurstKind.HDR -> P(0.50f, 3.2f, 1.25f, 0.45f, 1f, 122f)
    }

    private fun save(bitmap: Bitmap, kind: BurstKind, frames: Int, quality: Int): Uri? {
        val resolver = context.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "LR_${stamp}_${kind.name}")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, mediaDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                val now = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                val note = "${kind.label}: $frames cuadros alineados y fusionados. Sin IA ni detalle generado."
                exif.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
                exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "ABSOLUTE LR Camera")
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, now)
                exif.setAttribute(ExifInterface.TAG_DATETIME, now)
                exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, note)
                exif.setAttribute(ExifInterface.TAG_USER_COMMENT, note)
                exif.saveAttributes()
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            Log.e(TAG, "Saving burst failed", e)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun sampleLuma(image: ImageProxy): Float {
        val plane = image.planes[0]
        val buf = plane.buffer
        val stride = plane.rowStride
        var sum = 0L
        var n = 0
        val stepY = (image.height / 24).coerceAtLeast(1)
        val stepX = (image.width / 32).coerceAtLeast(1)
        var y = 0
        while (y < image.height) {
            var x = 0
            val row = y * stride
            while (x < image.width) {
                val idx = row + x
                if (idx < buf.limit()) { sum += buf.get(idx).toInt() and 0xFF; n++ }
                x += stepX
            }
            y += stepY
        }
        return if (n > 0) sum.toFloat() / n else 128f
    }

    private companion object {
        const val TAG = "LrBurst"
    }
}
