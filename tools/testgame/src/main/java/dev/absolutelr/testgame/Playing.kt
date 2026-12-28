package dev.absolutelr.testgame

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo

/** An app that is doing something for the person with its screen closed, as one that plays music. LR Gaming has to leave it alone in every mode. */
class Playing : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("p", "p", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "p").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Sonando").build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        return START_STICKY
    }
}
