package com.miui.screenrecorder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log

private const val TAG = "FakeRecorder"

/** The button. `settings put global fake_recorder_deaf 1` makes it ignore whoever touches it. */
class QuickService : TileService() {
    override fun onClick() {
        val deaf = Settings.Global.getInt(contentResolver, "fake_recorder_deaf", 0) == 1
        Log.i(TAG, if (deaf) "touched, ignored" else "touched")
        if (!deaf) startForegroundService(Intent(this, RecorderService::class.java))
    }
}

/** Touched once it "records"; touched again, it stops. */
class RecorderService : Service() {
    private var on = false
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("r", "Grabación", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "r").setSmallIcon(android.R.drawable.presence_video_online).setContentTitle("Grabando (falso)").build())
        on = !on
        Log.i(TAG, if (on) "recording" else "stopped")
        if (!on) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        return START_NOT_STICKY
    }
}
