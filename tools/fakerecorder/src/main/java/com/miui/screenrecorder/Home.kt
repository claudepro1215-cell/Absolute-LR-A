package com.miui.screenrecorder

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class Home : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(TextView(this).apply { text = "Pantalla del grabador"; textSize = 28f; setPadding(60, 300, 60, 60) }) }
}
