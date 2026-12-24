package dev.absolutelr.system.panel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import dev.absolutelr.system.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * An accessibility service only because it is the one kind of app that Android lets draw above the status bar. It asks for no
 * events and cannot see what is on the screen (res/xml/panel_service.xml): between openings it does nothing at all.
 *
 * It needs nothing from the screens of the app: Android starts it, and it goes on with them closed. It never turns itself on, nor
 * asks to be started again: that is for Android and for the person.
 */
class PanelService : AccessibilityService() {
    private var window: PanelWindow? = null
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { window?.screen(i.action != Intent.ACTION_SCREEN_OFF, i.action == Intent.ACTION_USER_PRESENT) }
    }

    override fun onServiceConnected() {
        // Android may connect it again without having let go of it before
        release()
        live = this
        _place.value = Place.PREPARING
        _running.value = true
        val app = App.get(this)
        app.diary.connected()
        Log.i(TAG, "service connected")
        // whatever goes wrong here would close the whole app, and Android would leave the service as "not working"
        try {
            window = PanelWindow(this, app) { if (live === this) _place.value = it }
            registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }, RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            Log.e(TAG, "the panel could not be prepared", e)
            app.diary.fault("al preparar el panel", e)
            _place.value = Place.FAILED
        }
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); window?.arrange() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_MODERATE) window?.forget() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onUnbind(i: Intent?): Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() { stop(); super.onDestroy() }

    private fun release() {
        val w = window
        window = null
        try { w?.destroy() } catch (e: Exception) { Log.w(TAG, "a window was already gone", e) }
        try { unregisterReceiver(screen) } catch (_: Exception) { }
    }

    private fun stop() {
        release()
        if (live !== this) return
        live = null
        _running.value = false
        _place.value = null
        val byHand = !enabled(this)
        App.get(this).diary.ended(byHand)
        Log.i(TAG, "service let go, ${if (byHand) "turned off" else "still turned on"}")
    }

    companion object {
        private const val TAG = "LrPanel"
        /** How long Android may take to connect it before it is said that it is not running. */
        const val PATIENCE_MS = 5_000L
        private var live: PanelService? = null
        private val _running = MutableStateFlow(false)
        /** Connected by Android right now, which is more than having the permission. */
        val running: StateFlow<Boolean> = _running
        private val _place = MutableStateFlow<Place?>(null)
        /** What it has on the screen; null if it is not connected. */
        val place: StateFlow<Place?> = _place

        /** From the app itself. False if the service is off. */
        fun open(notices: Boolean = false): Boolean { val w = live?.window ?: return false; w.open(notices); return true }

        /** Opens and closes it [cycles] times, measuring. False if the service is off. */
        fun measure(cycles: Int, then: (Trial) -> Unit): Boolean { val w = live?.window ?: return false; w.measure(cycles, then); return true }

        fun refresh() { live?.window?.refresh() }

        /** Turned on in the settings of Android, even if it is not running. */
        fun enabled(c: Context): Boolean {
            val me = ComponentName(c, PanelService::class.java)
            return Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** What Android itself has connected, with its type: null if this one is not there. */
        fun seen(c: Context): AccessibilityServiceInfo? {
            val me = ComponentName(c, PanelService::class.java)
            return try { c.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).firstOrNull { ComponentName.unflattenFromString(it.id) == me } } catch (_: Exception) { null }
        }
    }
}
