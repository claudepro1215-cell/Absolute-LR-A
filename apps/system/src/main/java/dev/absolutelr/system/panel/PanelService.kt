package dev.absolutelr.system.panel

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import dev.absolutelr.system.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * An accessibility service only because it is the one kind of app that Android lets draw above the status bar. It asks for no
 * events and cannot see what is on the screen (res/xml/panel_service.xml): between openings it does nothing at all.
 */
class PanelService : AccessibilityService() {
    private var window: PanelWindow? = null
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { window?.screen(i.action != Intent.ACTION_SCREEN_OFF) }
    }

    override fun onServiceConnected() {
        window?.destroy()
        window = PanelWindow(this, App.get(this))
        try { unregisterReceiver(screen) } catch (_: Exception) { }
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }, RECEIVER_NOT_EXPORTED)
        live = this
        _running.value = true
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); window?.arrange() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_MODERATE) window?.forget() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onUnbind(i: Intent?): Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() { stop(); super.onDestroy() }

    private fun stop() {
        window?.destroy(); window = null
        try { unregisterReceiver(screen) } catch (_: Exception) { }
        if (live === this) { live = null; _running.value = false }
    }

    companion object {
        private var live: PanelService? = null
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running

        /** From the app itself. False if the service is off. */
        fun open(notices: Boolean = false): Boolean { val w = live?.window ?: return false; w.open(notices); return true }

        /** Opens and closes it [cycles] times, measuring. False if the service is off. */
        fun measure(cycles: Int, then: (Trial) -> Unit): Boolean { val w = live?.window ?: return false; w.measure(cycles, then); return true }

        fun refresh() { live?.window?.refresh() }

        /** Turned on in the settings of Android, even if it has not started yet. */
        fun enabled(c: Context): Boolean {
            val me = ComponentName(c, PanelService::class.java)
            return Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
