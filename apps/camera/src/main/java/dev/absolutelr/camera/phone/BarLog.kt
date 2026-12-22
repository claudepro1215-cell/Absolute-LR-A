package dev.absolutelr.camera.phone

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What happened each time LR worked over the phone's camera app, for the report: that can only be known on the real phone. */
object BarLog {
    private const val LINES = 120
    private var file: File? = null

    @Synchronized fun open(c: Context) { if (file == null) file = File(c.applicationContext.filesDir, "bar.log") }

    @Synchronized fun add(what: String) {
        val f = file ?: return
        runCatching {
            val old = if (f.exists()) f.readLines() else emptyList()
            f.writeText((old + "${SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.US).format(Date())}  $what").takeLast(LINES).joinToString("\n"))
        }
    }

    @Synchronized fun read(c: Context): String? { open(c); return runCatching { file?.takeIf { it.exists() }?.readText()?.ifBlank { null } }.getOrNull() }
}
