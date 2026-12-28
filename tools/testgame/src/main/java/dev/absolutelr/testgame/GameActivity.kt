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
 *
 * Other rhythms, by properties of the emulator (`setprop debug.lr.fps 60`): `fps` 0 = as many as the screen takes, `load` =
 * milliseconds of processor per frame, `px` = width of the picture (a small one is cheap to draw even with no GPU).
 */
class GameActivity : Activity(), SurfaceHolder.Callback {
    @Volatile private var on = false

    private fun prop(k: String, d: Int): Int = try {
        (Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.lr.$k") as String).toIntOrNull() ?: d
    } catch (_: Exception) { d }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (packageName.endsWith("musica")) startForegroundService(android.content.Intent(this, Playing::class.java))
        if (!packageName.endsWith("testgame")) { setContentView(android.widget.TextView(this).apply { text = packageName }); return }
        setContentView(SurfaceView(this).also { v ->
            val px = prop("px", 0)
            if (px > 0) v.holder.setFixedSize(px, px * 9 / 20)
            v.holder.addCallback(this)
        })
    }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = Unit
    override fun surfaceDestroyed(h: SurfaceHolder) { on = false }
    override fun surfaceCreated(h: SurfaceHolder) {
        on = true
        Thread({
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val small = prop("px", 0) > 0
            var n = 0
            var next = System.nanoTime()
            var second = next
            var count = 0
            var rhythm = prop("fps", -1)
            var load = prop("load", 0)
            val start = next
            while (on) {
                val s = (System.nanoTime() - start) / 1e9
                val fps = if (rhythm >= 0) rhythm else if (s % 30 in 20.0..25.0) 12 else 30
                if (load > 0) { val until = System.nanoTime() + load * 1_000_000L; var x = 0.0; while (System.nanoTime() < until) x += sin(x + 1); if (x == 0.123) Log.i("TestGame", "") }
                try {
                    val c = (if (small) h.lockCanvas() else h.lockHardwareCanvas()) ?: break
                    c.drawColor(Color.rgb(40, 70, 50 + (n % 60)))
                    p.color = Color.WHITE
                    c.drawCircle(c.width / 2f + c.width / 3f * sin(n * 0.05f), c.height / 2f, c.width / 40f, p)
                    h.unlockCanvasAndPost(c)
                } catch (_: Exception) { break }
                n++; count++
                val now = System.nanoTime()
                if (now - second >= 1_000_000_000L) { Log.i("TestGame", "drawn=$count target=$fps"); count = 0; second = now; rhythm = prop("fps", -1); load = prop("load", 0) }
                if (fps == 0) continue
                next += 1_000_000_000L / fps
                val wait = next - System.nanoTime()
                if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt()) else next = System.nanoTime()
            }
        }, "GameRender").start()
    }
}
