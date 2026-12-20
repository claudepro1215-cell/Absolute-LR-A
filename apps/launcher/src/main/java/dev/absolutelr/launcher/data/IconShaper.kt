package dev.absolutelr.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

/**
 * Draws any app icon in the chosen silhouette, at the requested pixel size (never upscaled from a
 * smaller bitmap). The circle is the ABSOLUTE LR default.
 *
 * - Adaptive icons: background + foreground at the platform's 108→72 dp crop, so every app has the
 *   same visual size inside the circle.
 * - Legacy icons are measured first:
 *   - full-bleed squares fill the circle (slightly over-scaled so no corner shows),
 *   - icons that are already round fill it edge to edge,
 *   - anything else (irregular shapes, transparent artwork) sits at 64 % on a graphite plate, so it
 *     reads at the same weight as its neighbours instead of floating smaller.
 * The silhouette is filled through a BitmapShader: one anti-aliased edge, no halo.
 */
object IconShaper {
    private const val CORNER = 0.30f
    private val PLATE = Color.parseColor("#1B2129")

    private enum class LegacyKind { FULL_BLEED, ROUND, IRREGULAR }

    fun render(drawable: Drawable, size: Int, shape: IconShape = IconShape.CIRCLE): Bitmap {
        // 1) the artwork, square and unmasked
        val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(art)
        if (drawable is AdaptiveIconDrawable) {
            // Layers are 108 dp with the visible 72 dp in the middle: extend 25 % each side.
            val inset = (size * 0.25f).toInt()
            listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
                layer.setBounds(-inset, -inset, size + inset, size + inset)
                layer.draw(canvas)
            }
        } else {
            when (classify(drawable)) {
                LegacyKind.FULL_BLEED -> {
                    val over = (size * 0.04f).toInt()
                    drawable.setBounds(-over, -over, size + over, size + over)
                    drawable.draw(canvas)
                }
                LegacyKind.ROUND -> {
                    val over = (size * 0.02f).toInt()
                    canvas.drawColor(PLATE)
                    drawable.setBounds(-over, -over, size + over, size + over)
                    drawable.draw(canvas)
                }
                LegacyKind.IRREGULAR -> {
                    canvas.drawColor(PLATE)
                    val pad = (size * 0.18f).toInt()
                    drawable.setBounds(pad, pad, size - pad, size - pad)
                    drawable.draw(canvas)
                }
            }
        }
        // 2) the silhouette, filled with the artwork through a shader: one anti-aliased edge,
        //    no transfer modes (which some renderers ignore), nothing outside the shape.
        val f = size.toFloat()
        val path = Path().apply {
            when (shape) {
                IconShape.CIRCLE -> addCircle(f / 2, f / 2, f / 2, Path.Direction.CW)
                IconShape.ROUNDED -> addRoundRect(0f, 0f, f, f, f * 0.18f, f * 0.18f, Path.Direction.CW)
                IconShape.TEARDROP -> addRoundRect(0f, 0f, f, f, floatArrayOf(f / 2, f / 2, f / 2, f / 2, f * 0.16f, f * 0.16f, f / 2, f / 2), Path.Direction.CW)
                else -> addRoundRect(0f, 0f, f, f, f * CORNER, f * CORNER, Path.Direction.CW)
            }
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawPath(path, paint)
        art.recycle()
        return out
    }

    /** Samples a 48 px rendering: opaque corners → full-bleed; clear corners but opaque edge midpoints → round. */
    private fun classify(d: Drawable): LegacyKind {
        val n = 48
        val probe = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val old = d.copyBounds()
        d.setBounds(0, 0, n, n)
        d.draw(Canvas(probe))
        d.bounds = old
        fun a(x: Int, y: Int) = Color.alpha(probe.getPixel(x, y))
        val e = 2
        val m = n / 2
        val corners = listOf(a(e, e), a(n - 1 - e, e), a(e, n - 1 - e), a(n - 1 - e, n - 1 - e))
        val mids = listOf(a(m, e + 1), a(m, n - 2 - e), a(e + 1, m), a(n - 2 - e, m))
        probe.recycle()
        return when {
            corners.all { it > 200 } -> LegacyKind.FULL_BLEED
            corners.all { it < 40 } && mids.all { it > 200 } -> LegacyKind.ROUND
            else -> LegacyKind.IRREGULAR
        }
    }
}
