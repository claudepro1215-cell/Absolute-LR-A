package dev.absolutelr.optimizer.phone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.absolutelr.link.Link
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * What Android tells whoever has DUMP and the usage data. Those permissions can be given to LR once, with ADB, and they stay: then LR asks by itself, also after a restart, when
 * the bridge is not there. Without it, the bridge asks. Null: nobody can, or Android said nothing.
 */
class Teller(context: Context) {
    private val app = context.applicationContext
    /** Android asks for both: with DUMP alone, what matters here answers that it is not allowed. */
    val own: Boolean get() = listOf(Manifest.permission.DUMP, Manifest.permission.PACKAGE_USAGE_STATS).all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val any: Boolean get() = own || Link.usable

    /** Blocks: never from the main thread. */
    fun ask(vararg what: String, ms: Long = 12_000): String? = (if (own) mine(what, ms) else null) ?: if (Link.usable) Link.text("dumpsys", *what, ms = ms.toInt()) else null

    private fun mine(what: Array<out String>, ms: Long): String? = try {
        val p = ProcessBuilder("/system/bin/dumpsys", "-t", "${(ms / 1000).coerceIn(2, 60)}", *what).redirectErrorStream(true).start()
        p.outputStream.close()
        val guard = clock.schedule({ p.destroyForcibly() }, ms, TimeUnit.MILLISECONDS)
        val said = try { p.inputStream.bufferedReader().use { it.readText() } } finally { guard.cancel(false); p.destroy() }
        said.takeUnless { it.isBlank() || it.length < 400 && ("Permission Denial" in it || "Can't find service" in it) }
    } catch (_: Exception) { null }

    /** Ends the questions that never end. One thread for all of them, that goes away when there is nothing to watch over. */
    private companion object { val clock = ScheduledThreadPoolExecutor(1) { Thread(it, "lr-guard").apply { isDaemon = true } }.apply { setKeepAliveTime(10, TimeUnit.SECONDS); allowCoreThreadTimeOut(true); removeOnCancelPolicy = true } }
}
