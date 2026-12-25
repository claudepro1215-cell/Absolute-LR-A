package com.miui.screenrecorder

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView

class Home : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(TextView(this).apply { text = "Pantalla del grabador"; textSize = 28f; setPadding(60, 300, 60, 60) }) }
}

/** Between one test and the next. */
class Stop : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { c.stopService(Intent(c, com.miui.screenrecorder.service.RecorderService::class.java)) } }
