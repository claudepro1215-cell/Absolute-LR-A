package com.miui.powercenter

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.TextView

/** The saver of Android follows the key of Xiaomi, as on the phone (its power service watches that key). */
class Fake : Application() {
    override fun onCreate() {
        super.onCreate()
        contentResolver.registerContentObserver(Settings.System.getUriFor(SAVE), false, object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(self: Boolean) { val on = get(this@Fake, SAVE); Log.i(TAG, "saver key: $on"); Settings.Global.putInt(contentResolver, "low_power", if (on) 1 else 0) }
        })
    }

    companion object {
        const val TAG = "FakeMiui"
        const val SAVE = "POWER_SAVE_MODE_OPEN"
        const val FAST = "POWER_PERFORMANCE_MODE_OPEN"
        fun get(c: Context, k: String) = Settings.System.getInt(c.contentResolver, k, 0) == 1
        fun put(c: Context, k: String, on: Boolean) { Settings.System.putInt(c.contentResolver, k, if (on) 1 else 0) }
    }
}

class PowerMainActivity : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(TextView(this).apply { text = "Pantalla de batería"; textSize = 28f; setPadding(60, 300, 60, 60) }) }
}

class Post : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val answer = RemoteInput.getResultsFromIntent(i)?.getCharSequence("answer")
        val m = c.getSystemService(NotificationManager::class.java)
        if (answer != null) { Log.i(Fake.TAG, "answered: $answer"); m.cancel(7); return }
        if (i.hasExtra("read")) { Log.i(Fake.TAG, "marked as read"); m.cancel(7); return }
        m.createNotificationChannel(NotificationChannel("chat", "Mensajes", NotificationManager.IMPORTANCE_DEFAULT))
        fun to(code: Int, extra: Bundle?, mutable: Boolean) = PendingIntent.getBroadcast(c, code, Intent(c, Post::class.java).apply { if (extra != null) putExtras(extra) }, PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) 0x02000000 else PendingIntent.FLAG_IMMUTABLE)
        val reply = Notification.Action.Builder(null, "Responder", to(1, null, true)).addRemoteInput(RemoteInput.Builder("answer").setLabel("Mensaje").build()).build()
        val read = Notification.Action.Builder(null, "Leído", to(2, Bundle().apply { putBoolean("read", true) }, false)).build()
        m.notify(7, Notification.Builder(c, "chat").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("Prueba LR").setContentText("¿Me contestás desde el panel?").addAction(reply).addAction(read)
            .setContentIntent(PendingIntent.getActivity(c, 3, Intent(c, PowerMainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build())
    }
}
