package dev.absolutelr.camera.engine

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** Histogram plus an exposure/focus assist overlay, computed from the real analysis stream. */
class ProFrame(val histogram: FloatArray, val overlay: Bitmap?, val clippedPercent: Float)

/**
 * LR Pro assists, ~8 updates/s from a small YUV stream:
 *  - luminance histogram (64 bins),
 *  - zebra: stripes where luma ≥ 250 (blown highlights),
 *  - focus peaking: cyan where the local Laplacian is strong (in-focus edges).
 * The overlay is produced already rotated to the display orientation.
 */
class ProAnalyzer {
    @Volatile var zebra = true
    @Volatile var peaking = false

    private val _frames = MutableStateFlow<ProFrame?>(null)
    val frames: StateFlow<ProFrame?> = _frames.asStateFlow()

    private var last = 0L
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var which = 0

    fun onFrame(image: ImageProxy) {
        val now = System.nanoTime()
        if (now - last < 120_000_000L) return
        last = now

        val plane = image.planes[0]
        val buf = plane.buffer
        val stride = plane.rowStride
        val w = image.width
        val h = image.height
        val step = 2 // work at half resolution
        val sw = w / step
        val sh = h / step
        val luma = IntArray(sw * sh)
        val hist = IntArray(64)
        var clipped = 0
        for (y in 0 until sh) {
            val row = y * step * stride
            for (x in 0 until sw) {
                val idx = row + x * step
                val v = if (idx < buf.limit()) buf.get(idx).toInt() and 0xFF else 0
                luma[y * sw + x] = v
                hist[v shr 2]++
                if (v >= 250) clipped++
            }
        }
        val total = (sw * sh).toFloat()
        val maxBin = hist.max().coerceAtLeast(1).toFloat()
        val histogram = FloatArray(64) { hist[it] / maxBin }

        var overlay: Bitmap? = null
        if (zebra || peaking) {
            val rot = image.imageInfo.rotationDegrees
            val ow = if (rot == 90 || rot == 270) sh else sw
            val oh = if (rot == 90 || rot == 270) sw else sh
            var bmp = bitmaps[which]
            if (bmp == null || bmp.width != ow || bmp.height != oh) {
                bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
                bitmaps[which] = bmp
            }
            which = 1 - which
            val px = IntArray(ow * oh)
            for (y in 1 until sh - 1) {
                for (x in 1 until sw - 1) {
                    val i = y * sw + x
                    val v = luma[i]
                    var color = 0
                    if (peaking) {
                        val lap = abs(4 * v - luma[i - 1] - luma[i + 1] - luma[i - sw] - luma[i + sw])
                        if (lap > 70) color = PEAK
                    }
                    if (zebra && v >= 250 && ((x + y) / 3) % 2 == 0) color = ZEBRA
                    if (color != 0) {
                        val (dx, dy) = when (rot) {
                            90 -> (sh - 1 - y) to x
                            180 -> (sw - 1 - x) to (sh - 1 - y)
                            270 -> y to (sw - 1 - x)
                            else -> x to y
                        }
                        px[dy * ow + dx] = color
                    }
                }
            }
            bmp.setPixels(px, 0, ow, 0, 0, ow, oh)
            overlay = bmp
        }
        _frames.value = ProFrame(histogram, overlay, clipped * 100f / total)
    }

    fun clear() {
        _frames.value = null
    }

    private companion object {
        const val ZEBRA = 0xB0FFFFFF.toInt()
        const val PEAK = 0xF056CFE1.toInt() // LR cyan
    }
}
