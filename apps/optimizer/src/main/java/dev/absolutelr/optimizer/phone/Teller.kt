package dev.absolutelr.optimizer.phone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.absolutelr.link.Link
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * What Android tells whoever has DUMP. That permission can be given to LR once, with ADB, and it stays: then LR asks by itself, also after a restart, when
 * the bridge is not there. Without it, the bridge asks. Null: nobody can, or Android said nothing.
 */
class Teller(context: Context) {
    private val app = context.applicationContext
    val own: Boolean get() = app.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED
    val any: Boolean get() = own || Link.usable

    /** Blocks: never from the main thread. */
    fun ask(vararg what: String, ms: Long = 12_000): String? = (if (own) mine(what, ms) else null) ?: if (Link.usable) Link.text("dumpsys", *what, ms = ms.toInt()) else null

    private fun mine(what: Array<out String>, ms: Long): String? = try {
        val p = ProcessBuilder("/system/bin/dumpsys", "-t", "${(ms / 1000).coerceIn(2, 60)}", *what).redirectErrorStream(true).start()
        p.outputStream.close()
        val guard = thread(isDaemon = true) { if (!p.waitFor(ms, TimeUnit.MILLISECONDS)) p.destroyForcibly() }
        val said = p.inputStream.bufferedReader().use { it.readText() }
        guard.interrupt()
        said.takeUnless { it.isBlank() || it.length < 400 && ("Permission Denial" in it || "Can't find service" in it) }
    } catch (_: Exception) { null }
}
