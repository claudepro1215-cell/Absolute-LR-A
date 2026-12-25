package dev.absolutelr.mc.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import dev.absolutelr.mc.R
import dev.absolutelr.mc.design.Glyphs
import dev.absolutelr.mc.design.Hues

/**
 * What is on screen from "Play" to the first image of the game. The mark lights up with each thing the game itself has announced:
 * there is no percentage because nobody knows it. It is drawn when a step is reached and stays still in between.
 */
@SuppressLint("ViewConstructor")
class StartView(context: Context, private val name: String, private val detail: String) : View(context) {
    private val dp = resources.displayMetrics.density
    private val steps = listOf("jvmStart" to "Abriendo Java", "bootstrap" to "Abriendo Minecraft", "window" to "Preparando la imagen", "firstFrame" to "Listo")
    private var reached = 0

    fun show(milestones: Set<String>) {
        val now = steps.indexOfLast { it.first in milestones } + 1
        if (now != reached) { reached = now; invalidate() }
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = resources.getFont(R.font.lz_title); textSize = 26 * dp; color = Hues.TEXT }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = resources.getFont(R.font.lz_text); textSize = 14 * dp; color = Hues.SOFT }

    override fun onDraw(c: Canvas) {
        c.drawColor(Hues.BLACK)
        val size = 132 * dp
        val x = width / 2f - 190 * dp; val y = height / 2f - size / 2
        fill.color = Hues.TEXT; c.drawPath(Glyphs.path(Glyphs.MARK_L, x, y, size, 96f), fill)
        val z = Glyphs.path(Glyphs.MARK_Z, x, y, size, 96f)
        fill.color = Hues.RAISED; c.drawPath(z, fill)
        // From the foot of the diagonal upwards, one part for each step.
        val top = y + size * 8 / 96; val bottom = y + size * 62 / 96
        c.save(); c.clipRect(x, bottom - (bottom - top) * reached / steps.size, x + size, bottom)
        fill.color = Hues.ACCENT; c.drawPath(z, fill)
        c.restore()

        val tx = x + size + 28 * dp
        c.drawText(name, tx, height / 2f - 18 * dp, title)
        c.drawText(detail, tx, height / 2f + 6 * dp, small)
        small.color = Hues.ACCENT_TEXT
        c.drawText(steps[reached.coerceAtMost(steps.size - 1)].second, tx, height / 2f + 40 * dp, small)
        small.color = Hues.SOFT
    }
}
