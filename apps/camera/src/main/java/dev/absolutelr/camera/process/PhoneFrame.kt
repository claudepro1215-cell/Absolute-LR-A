package dev.absolutelr.camera.process

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** The phone's own photo as the engine wants it: upright, same framing as ours, Display P3, no bigger than needed. */
object PhoneFrame {
    class Frame(val bitmap: Bitmap?, val why: String = "")

    /** [w]×[h]: size of our photo, already rotated and cropped. */
    fun decode(bytes: ByteArray, w: Int, h: Int, mirror: Boolean): Frame {
        if (w <= 0 || h <= 0) return Frame(null, "sin tamaño de salida")
        var turned = false
        val full = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { d, info, _ ->
            val a = info.size.width
            val b = info.size.height
            turned = (a > b) != (w > h) && abs(a - b) > a / 20 && abs(w - h) > w / 20
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
            // a 200 MP file comes in at the size closest to ours from above: the engine averages the rest
            d.setTargetSampleSize(sample(a, b, w, h))
        }
        if (turned) { full.recycle(); return Frame(null, "está girada respecto de la ráfaga") }
        val (cw, ch) = fit(full.width, full.height, w, h)
        if (cw == full.width && ch == full.height && !mirror && full.config == Bitmap.Config.ARGB_8888) return Frame(full)
        val m = Matrix().apply { if (mirror) setScale(-1f, 1f) }
        val cut = Bitmap.createBitmap(full, (full.width - cw) / 2, (full.height - ch) / 2, cw, ch, m, false)
        val out = if (cut.config == Bitmap.Config.ARGB_8888) cut else cut.copy(Bitmap.Config.ARGB_8888, false).also { cut.recycle() }
        if (out !== full) full.recycle()
        return Frame(out)
    }

    /** How many times smaller a photo of [a]×[b] can be read without falling below [w]×[h]. */
    fun sample(a: Int, b: Int, w: Int, h: Int): Int {
        val (cw, ch) = fit(a, b, w, h)
        return min(cw / w.toFloat(), ch / h.toFloat()).let { (it + 0.03f).toInt() }.coerceIn(1, 8)
    }

    /** The largest piece of [a]×[b] with the proportions of [w]×[h]. Both cameras crop around the middle. */
    fun fit(a: Int, b: Int, w: Int, h: Int): Pair<Int, Int> =
        if (a.toLong() * h > b.toLong() * w) (b.toLong() * w / h.toDouble()).roundToInt().coerceAtMost(a) to b else a to (a.toLong() * h / w.toDouble()).roundToInt().coerceAtMost(b)

    /**
     * A photo that another app has just taken. Some save a quick version first and replace it when the good one is ready: it is read
     * once it has stopped changing. Waits [LIMIT_MS] at most, then takes what there is.
     */
    suspend fun settled(context: Context, uri: Uri): ByteArray? {
        var last = -1L
        var calm = 0
        var waited = 0L
        while (waited < LIMIT_MS) {
            val n = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: return null
            if (n > 0 && n == last) { if (++calm >= 3) break } else calm = 0
            last = n
            delay(STEP_MS)
            waited += STEP_MS
        }
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }

    private const val STEP_MS = 500L
    private const val LIMIT_MS = 12_000L
}
