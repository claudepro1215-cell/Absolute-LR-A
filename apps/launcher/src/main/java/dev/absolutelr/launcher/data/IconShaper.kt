package dev.absolutelr.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

/**
 * Draws any app icon in the LR silhouette: a continuous rounded square (corner = 30 %).
 * The mask is applied with an anti-aliased DST_IN pass, so edges stay smooth
 * (Canvas.clipPath on a software bitmap would be jagged).
 */
object IconShaper {
    private const val CORNER = 0.30f
    private const val LEGACY_PADDING = 0.17f
    private val PLATE = Color.parseColor("#202B37") // LR surfaceRaised

    fun render(drawable: Drawable, size: Int, shape: IconShape = IconShape.LR): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (drawable is AdaptiveIconDrawable) {
            // Layers are 108 dp with the visible 72 dp in the middle: extend 25 % each side.
            val inset = (size * 0.25f).toInt()
            listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
                layer.setBounds(-inset, -inset, size + inset, size + inset)
                layer.draw(canvas)
            }
        } else {
            canvas.drawColor(PLATE)
            val pad = (size * LEGACY_PADDING).toInt()
            drawable.setBounds(pad, pad, size - pad, size - pad)
            drawable.draw(canvas)
        }
        val f = size.toFloat()
        val path = Path().apply {
            when (shape) {
                IconShape.CIRCLE -> addCircle(f / 2, f / 2, f / 2, Path.Direction.CW)
                IconShape.ROUNDED -> addRoundRect(0f, 0f, f, f, f * 0.18f, f * 0.18f, Path.Direction.CW)
                IconShape.TEARDROP -> addRoundRect(0f, 0f, f, f, floatArrayOf(f / 2, f / 2, f / 2, f / 2, f * 0.16f, f * 0.16f, f / 2, f / 2), Path.Direction.CW)
                else -> addRoundRect(0f, 0f, f, f, f * CORNER, f * CORNER, Path.Direction.CW)
            }
        }
        val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        canvas.drawPath(path, mask)
        return bmp
    }
}
