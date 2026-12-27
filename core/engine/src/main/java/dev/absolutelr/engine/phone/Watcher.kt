package dev.absolutelr.engine.phone

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Signal

/**
 * Tells the engine when something is changed from somewhere else: the panel of the phone, its settings, the keys of the side. Nothing is asked
 * over and over: Android warns. It only listens while the app is in front, and away from it none of this is registered.
 */
class Watcher(context: Context, private val engine: Engine) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(AudioManager::class.java)
    private val screens = app.getSystemService(DisplayManager::class.java)
    private var on = false

    private val keys: Map<Uri, Signal> = mapOf(
        Settings.System.SCREEN_BRIGHTNESS to Signal.BRIGHTNESS, Settings.System.SCREEN_BRIGHTNESS_MODE to Signal.BRIGHTNESS, Settings.System.SCREEN_OFF_TIMEOUT to Signal.TIMEOUT,
        Settings.System.ACCELEROMETER_ROTATION to Signal.ROTATION, Settings.System.FONT_SCALE to Signal.FONT, Settings.System.SOUND_EFFECTS_ENABLED to Signal.TOUCH,
        Settings.System.RINGTONE to Signal.TONES, Settings.System.NOTIFICATION_SOUND to Signal.TONES, Settings.System.ALARM_ALERT to Signal.TONES,
    ).mapKeys { Settings.System.getUriFor(it.key) } + PowerItems.watched.associate { Settings.System.getUriFor(it) to Signal.POWER } +
        listOf(Settings.Global.WINDOW_ANIMATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.ANIMATOR_DURATION_SCALE, "disable_window_blurs").associate { Settings.Global.getUriFor(it) to Signal.FLOW } +
        listOf("adaptive_battery_management_enabled", "app_standby_enabled", "low_power").associate { Settings.Global.getUriFor(it) to Signal.POWER } +
        listOf("mobile_data_always_on", "ble_scan_always_enabled").associate { Settings.Global.getUriFor(it) to Signal.RADIO } +
        listOf("long_press_timeout", "miui_refresh_rate", "user_refresh_rate").associate { Settings.Secure.getUriFor(it) to Signal.FLOW } +
        listOf("peak_refresh_rate", "user_refresh_rate").associate { Settings.System.getUriFor(it) to Signal.FLOW }

    private val eyes = object : ContentObserver(main) {
        override fun onChange(self: Boolean, uri: Uri?) { keys[uri]?.let { engine.refresh(setOf(it)) } ?: engine.refresh() }
    }
    private val news = object : BroadcastReceiver() {
        override fun onReceive(context: Context, i: Intent) = when (i.action) {
            AudioManager.RINGER_MODE_CHANGED_ACTION -> engine.refresh(setOf(Signal.MODE, Signal.VOLUME))
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> engine.refresh(setOf(Signal.QUIET, Signal.MODE))
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> engine.refresh(setOf(Signal.POWER, Signal.FLOW))
            else -> engine.refresh(setOf(Signal.VOLUME))
        }
    }
    private val outputs = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) = engine.refresh(setOf(Signal.OUTPUT, Signal.VOLUME))
        override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) = engine.refresh(setOf(Signal.OUTPUT, Signal.VOLUME))
    }
    private val panels = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) { if (id == Display.DEFAULT_DISPLAY) engine.refresh(setOf(Signal.DISPLAY)) }
    }

    fun start() {
        if (on) { engine.refresh(); return }
        on = true
        keys.keys.forEach { app.contentResolver.registerContentObserver(it, false, eyes) }
        app.registerReceiver(news, IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION"); addAction(AudioManager.RINGER_MODE_CHANGED_ACTION); addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED); addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, Context.RECEIVER_EXPORTED)
        audio.registerAudioDeviceCallback(outputs, main)
        screens.registerDisplayListener(panels, main)
        engine.refresh()
    }

    fun stop() {
        if (!on) return
        on = false
        app.contentResolver.unregisterContentObserver(eyes)
        app.unregisterReceiver(news)
        audio.unregisterAudioDeviceCallback(outputs)
        screens.unregisterDisplayListener(panels)
    }
}
