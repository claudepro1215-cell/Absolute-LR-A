package dev.absolutelr.camera.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** LR Fusion engines that run on RAW bursts. */
enum class RawKind(val label: String, val suffix: String) {
    AUTO("LR Fusion", "FUSION"),
    NIGHT("LR Night", "NIGHT"),
    HDR("LR HDR", "HDR"),
    DETAIL("LR Detail", "DETAIL"),
}

/** Colour looks (index = native look id). */
enum class ColorLook(val label: String) { NATURAL("Natural"), VIVID("Vivid"), DYNAMIC("Dynamic"), CUSTOM("Custom") }

data class LookSettings(
    val look: ColorLook = ColorLook.VIVID,
    val saturation: Float = 0f,
    val contrast: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
)

/** Per-engine capture and development settings. Starting values; tuned against real captures. */
data class EngineTuning(
    val frames: Int,
    val evBias: Float,
    val maxExposureNs: Long,
    val preferLongExposure: Boolean,
    val brighten: Float,
    val hdr: Float,
    val sharpen: Float,
    val denoise: Float,
    val mergeStrength: Float,
    /** automatic exposure in development: scene log-average target (night keeps a night look) */
    val keyTarget: Float,
) {
    companion object {
        fun of(kind: RawKind, sceneIsoTimesExposureNs: Double): EngineTuning {
            // ISO·s: ~1 in daylight, ~10 indoors, >50 at night (AE preview values)
            val dark = sceneIsoTimesExposureNs / 1e9
            return when (kind) {
                RawKind.AUTO -> EngineTuning(
                    frames = if (dark > 20) 10 else 8, evBias = -0.7f, maxExposureNs = 33_000_000L, preferLongExposure = false,
                    brighten = 1f, hdr = 0.45f, sharpen = 0.6f, denoise = 1f, mergeStrength = 1f, keyTarget = 0.20f,
                )
                RawKind.HDR -> EngineTuning(
                    frames = 10, evBias = -1.7f, maxExposureNs = 33_000_000L, preferLongExposure = false,
                    brighten = 1f, hdr = 0.9f, sharpen = 0.55f, denoise = 1f, mergeStrength = 1f, keyTarget = 0.19f,
                )
                RawKind.NIGHT -> EngineTuning(
                    frames = if (dark > 200) 15 else 12, evBias = 0f, maxExposureNs = if (dark > 200) 125_000_000L else 66_000_000L,
                    preferLongExposure = true, brighten = if (dark > 200) 1.5f else 1.25f, hdr = 0.65f, sharpen = 0.45f,
                    denoise = 1.6f, mergeStrength = 1.4f, keyTarget = 0.13f,
                )
                RawKind.DETAIL -> EngineTuning(
                    frames = 12, evBias = -0.5f, maxExposureNs = 16_600_000L, preferLongExposure = false,
                    brighten = 1f, hdr = 0.35f, sharpen = 0.9f, denoise = 0.6f, mergeStrength = 0.8f, keyTarget = 0.19f,
                )
            }
        }
    }
}

class DevelopResult(val uri: Uri, val width: Int, val height: Int, val frames: Int, val mergeWeight: Float, val totalMs: Long)

/** Runs the native pipeline on a captured burst and saves a Display-P3 JPEG with honest EXIF. */
object RawDeveloper {
    private const val TAG = "LrRawDeveloper"

    suspend fun develop(
        context: Context,
        burst: CapturedBurst,
        kind: RawKind,
        tuning: EngineTuning,
        look: LookSettings,
        jpegQuality: Int,
        mediaDir: String,
        evComp: Float = 0f,
    ): DevelopResult? = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        try {
            val rot = burst.rotation
            val rotW = if (rot == 90 || rot == 270) burst.height else burst.width
            val rotH = if (rot == 90 || rot == 270) burst.width else burst.height
            val outW = if (burst.cropW > 0) minOf(burst.cropW, rotW) else rotW
            val outH = if (burst.cropH > 0) minOf(burst.cropH, rotH) else rotH
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888, false, ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
            val ints = intArrayOf(burst.cfa, burst.lscW, burst.lscH, rot, look.look.ordinal, burst.cropW, burst.cropH)
            val params = floatArrayOf(
                burst.plan.gain, tuning.hdr, tuning.sharpen, tuning.denoise, tuning.mergeStrength,
                look.saturation, look.contrast, look.temperature, look.tint, tuning.keyTarget, evComp,
            )
            val stats = FloatArray(12)
            val r = RawNative.process(burst.handle, bmp, burst.meta, burst.lsc, ints, params, stats)
            if (r != 0) {
                Log.e(TAG, "native process failed: $r")
                bmp.recycle()
                return@withContext null
            }
            val frames = stats[0].roundToInt()
            val uri = withContext(Dispatchers.IO) { save(context, bmp, burst, kind, look, frames, jpegQuality, mediaDir) }
            bmp.recycle()
            uri?.let { DevelopResult(it, outW, outH, frames, stats[1], System.currentTimeMillis() - start) }
        } catch (t: Throwable) {
            Log.e(TAG, "develop failed", t)
            null
        } finally {
            RawNative.destroy(burst.handle)
        }
    }

    private fun save(
        context: Context, bmp: Bitmap, burst: CapturedBurst, kind: RawKind, look: LookSettings, frames: Int, quality: Int, mediaDir: String,
    ): Uri? {
        val resolver = context.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "LR_${stamp}_${kind.suffix}")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, mediaDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val e = ExifInterface(pfd.fileDescriptor)
                val now = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                val note = "${kind.label}: $frames cuadros RAW alineados y fusionados · perfil ${look.look.label} · " +
                    "sin IA ni detalle generado"
                e.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
                e.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
                e.setAttribute(ExifInterface.TAG_SOFTWARE, "ABSOLUTE LR Camera")
                e.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, now)
                e.setAttribute(ExifInterface.TAG_DATETIME, now)
                e.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, burst.plan.iso.toString())
                e.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, (burst.plan.exposureNs / 1e9).toString())
                burst.caps.aperture?.let { e.setAttribute(ExifInterface.TAG_F_NUMBER, it.toString()) }
                burst.caps.focalLength?.let { e.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "${(it * 100).roundToInt()}/100") }
                e.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, note)
                e.setAttribute(ExifInterface.TAG_USER_COMMENT, note)
                e.saveAttributes()
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            Log.e(TAG, "saving failed", e)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
