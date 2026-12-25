package dev.absolutelr.system.link

import android.content.Context
import android.os.Process
import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The only code of LR System that runs with the permissions of ADB (uid 2000) or root (uid 0). Shizuku starts it when a button
 * needs it, and it goes away half a minute later. It runs what [Orders.accepts] and refuses anything else here, on this side.
 */
@Keep
class LinkService() : ILink.Stub() {
    @Keep constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun destroy() { exitProcess(0) }

    override fun uid(): Int = Process.myUid()

    override fun run(order: String): Int {
        if (!Orders.accepts(order)) return -1
        return try {
            val p = ProcessBuilder(order.split(' ')).redirectErrorStream(true).start()
            p.outputStream.close()
            if (!p.waitFor(4, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1 }
            // some orders say no with words and still end well
            val said = p.inputStream.run { ByteArray(4096).let { String(it, 0, read(it).coerceAtLeast(0)) } }
            if ("SecurityException" in said || "Permission Denial" in said) DENIED else p.exitValue()
        } catch (_: Exception) { -1 }
    }

    /** Three things that Android tells to ADB, read and cut down to the recorder: nothing about any other app leaves this process. */
    override fun recorder(): String = try {
        val mine = "${Orders.RECORDER}/"
        Awake(
            read("cmd settings get secure sysui_qs_tiles") { l -> l.any { mine in it } },
            read("dumpsys -t 3 activity services ${Orders.RECORDER}") { Awake.services(it) } + read("dumpsys -t 3 window windows") { Awake.windows(it) },
        ).write()
    } catch (_: Exception) { "" }

    private fun <T> read(order: String, take: (Sequence<String>) -> T): T {
        val p = ProcessBuilder(order.split(' ')).redirectErrorStream(true).start()
        p.outputStream.close()
        return try { p.inputStream.bufferedReader().useLines(take) } finally { p.destroy() }
    }

    companion object {
        /** Android, or HyperOS, does not let this process do it. */
        const val DENIED = 77
    }
}
