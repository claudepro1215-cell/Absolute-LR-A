package dev.absolutelr.system.panel

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last things that happened to the strip and to the panel, for the report of the phone. Only in memory, and nothing of what is on the screen. */
object Trail {
    private const val MOST = 24
    private val all = ArrayDeque<String>()
    @Synchronized fun add(said: String, words: String) {
        Log.i("LrPanel", said)
        if (all.lastOrNull()?.endsWith(words) == true) return
        all.addLast(SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) + " " + words)
        while (all.size > MOST) all.removeFirst()
    }
    @Synchronized fun text(): String = all.joinToString(" · ")
}
