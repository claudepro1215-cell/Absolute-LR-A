package dev.absolutelr.camera.process

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/** Keeps the process alive while photos are being developed after leaving the app. It has no logic of its own. */
class DevelopService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val m = getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Revelado", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(dev.absolutelr.camera.R.drawable.ic_stat_ring)
            .setContentTitle("Revelando fotos").setOngoing(true).setProgress(0, 0, true).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) else startForeground(1, n)
        } catch (e: Exception) {
            Log.w("LrDevelop", "foreground", e)
            stopSelf()
        }
        if (DevelopQueue.get(this).pending == 0) stopSelf()
        return START_NOT_STICKY
    }

    /** Android's limit for this kind of service. The RAW copies are safe: whatever is left continues on the next start. */
    override fun onTimeout(startId: Int) = stopSelf()

    companion object {
        // photos are only taken with the app on screen, so an ordinary start is allowed (and has no deadline to miss)
        private const val CHANNEL = "develop"
        fun start(c: Context) { runCatching { c.startService(Intent(c, DevelopService::class.java)) }.onFailure { Log.w("LrDevelop", "service", it) } }
        fun stop(c: Context) { runCatching { c.stopService(Intent(c, DevelopService::class.java)) } }
    }
}
