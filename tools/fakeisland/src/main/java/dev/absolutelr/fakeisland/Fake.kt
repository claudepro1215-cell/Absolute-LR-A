package dev.absolutelr.fakeisland

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView

private const val TAG = "FakeIsland"

class Home : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(TextView(this).apply { text = "Isla falsa"; textSize = 28f; setPadding(60, 300, 60, 60) }) }
}

/** As a video or a game: it hides the bars of the system. */
class Full : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(TextView(this).apply { text = "Pantalla completa"; textSize = 28f; setPadding(60, 300, 60, 60) }) }
    override fun onWindowFocusChanged(on: Boolean) { super.onWindowFocusChanged(on); if (on) window.insetsController?.hide(WindowInsets.Type.systemBars()) }
}

/** The pill: as wide as the one with the music on the 12T Pro (28 % of the screen). It says what reaches it. */
class Pill : AccessibilityService() {
    override fun onServiceConnected() {
        val wm = getSystemService(WindowManager::class.java)
        val m = wm.currentWindowMetrics
        val v = object : View(this) {
            private var x0 = 0f; private var y0 = 0f; private var at = 0L
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; at = e.eventTime }
                    MotionEvent.ACTION_UP -> Log.i(TAG, if (e.rawY - y0 > 40) "pulled" else if (kotlin.math.abs(e.rawX - x0) > 40) "swiped" else if (e.eventTime - at > 450) "held" else "touched")
                    MotionEvent.ACTION_CANCEL -> Log.i(TAG, "taken away")
                }
                return true
            }
        }
        v.background = GradientDrawable().apply { setColor(Color.BLACK); setStroke(2, Color.GRAY); cornerRadius = 99f }
        v.visibility = View.GONE
        pill = v
        wm.addView(v, WindowManager.LayoutParams(m.bounds.width() * 28 / 100, m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; fitInsetsTypes = 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; title = "Isla falsa"
        })
        Log.i(TAG, "connected")
    }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    companion object { var pill: View? = null }
}

/** `am broadcast -n dev.absolutelr.fakeisland/.Say -a ORDER` */
class Say : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("low", "Servicio", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("chat", "Mensajes", NotificationManager.IMPORTANCE_DEFAULT))
        fun notice(channel: String, title: String, text: String) = Notification.Builder(app, channel).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
        fun play(state: Int) {
            val s = session ?: MediaSession(app, "fake").also { session = it }
            s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Canción de prueba").putString(MediaMetadata.METADATA_KEY_ARTIST, "Nadie").build())
            s.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(state, 0, 1f, SystemClock.elapsedRealtime()).build())
            s.isActive = true
        }
        when (i.action) {
            "show" -> Pill.pill?.visibility = View.VISIBLE
            "hide" -> Pill.pill?.visibility = View.GONE
            "play" -> play(PlaybackState.STATE_PLAYING)
            "pause" -> play(PlaybackState.STATE_PAUSED)
            "stop" -> { session?.release(); session = null }
            "focus" -> nm.notify(1, notice("low", "Tu viaje", "Llega en 4 min").setOngoing(true).setExtras(Bundle().apply { putString("miui.focus.param", "{}") }).build())
            "unfocus" -> nm.cancel(1)
            "chat" -> nm.notify(2, notice("chat", "Sofi", "¿Alguien tiene resuelto el 4?").build())
            "download" -> nm.notify(3, notice("low", "archivo.zip", "Descargando").setOngoing(true).setProgress(100, 40, false).build())
            "work" -> app.startForegroundService(Intent(app, Works::class.java))
        }
        Log.i(TAG, "order ${i.action}")
    }
    companion object { var session: MediaSession? = null }
}

/** One of those that only say that they work. */
class Works : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        startForeground(9, Notification.Builder(this, "low").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Isla (falsa) se está ejecutando").setContentText("Presiona para obtener más información o detener la app.").build())
        return START_NOT_STICKY
    }
}
