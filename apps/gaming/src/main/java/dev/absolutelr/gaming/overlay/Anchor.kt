package dev.absolutelr.gaming.overlay

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

/**
 * A window of one transparent pixel over the game. Android lets any window ask for a brightness, an orientation and a refresh
 * rate, and forgets it when the window goes away. Doing it like this, nothing in the settings of the phone is touched: even if
 * the app dies in the middle of a game, everything goes back to normal by itself.
 */
class Anchor(context: Context) {
    private val app = context
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private val params = LayoutParams(1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "LR Gaming ajustes"
    }

    /** 0–1, or null for Android's. */
    var brightness: Float? = null; set(v) { field = v; apply() }
    var landscape = false; set(v) { field = v; apply() }
    /** Hz, or 0 to ask for nothing. */
    var refresh = 0f; set(v) { field = v; apply() }

    private fun apply() {
        params.screenBrightness = brightness?.coerceIn(0.01f, 1f) ?: LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        params.screenOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        params.preferredRefreshRate = refresh
        val needed = brightness != null || landscape || refresh > 0f
        val v = view
        try {
            when {
                needed && v == null -> View(app).let { wm.addView(it, params); view = it }
                needed -> wm.updateViewLayout(v, params)
                v != null -> { wm.removeViewImmediate(v); view = null }
            }
        } catch (_: Exception) { view = null } // the permission was withdrawn
    }

    fun close() { brightness = null; landscape = false; refresh = 0f }
}
