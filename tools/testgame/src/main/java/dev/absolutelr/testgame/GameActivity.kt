package dev.absolutelr.testgame

import android.app.Activity
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.sin

/**
 * Draws at a rhythm that is known beforehand (30 per second, and 12 during five seconds of every thirty), so that what LR
 * Gaming measures can be checked against the truth, which goes to the log.
 */
class GameActivity : Activity(), SurfaceHolder.Callback {
    @Volatile private var on = false

    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(SurfaceView(this).also { it.holder.addCallback(this) }) }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = Unit
    override fun surfaceDestroyed(h: SurfaceHolder) { on = false }
    override fun surfaceCreated(h: SurfaceHolder) {
        on = true
        Thread {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            var n = 0
            var next = System.nanoTime()
            var second = next
            var count = 0
            val start = next
            while (on) {
                val s = (System.nanoTime() - start) / 1e9
                val fps = if (s % 30 in 20.0..25.0) 12 else 30
                try {
                    val c = h.lockHardwareCanvas() ?: break
                    c.drawColor(Color.rgb(40, 70, 50 + (n % 60)))
                    p.color = Color.WHITE
                    c.drawCircle(c.width / 2f + c.width / 3f * sin(n * 0.05f), c.height / 2f, 60f, p)
                    h.unlockCanvasAndPost(c)
                } catch (_: Exception) { break }
                n++; count++
                val now = System.nanoTime()
                if (now - second >= 1_000_000_000L) { Log.i("TestGame", "drawn=$count target=$fps"); count = 0; second = now }
                next += 1_000_000_000L / fps
                val wait = next - System.nanoTime()
                if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt()) else next = System.nanoTime()
            }
        }.start()
    }
}
