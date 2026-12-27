package dev.absolutelr.link

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.annotation.Keep
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The only code that runs with the permissions of ADB (uid 2000) or root (uid 0). Shizuku starts it when something needs it, and it goes away half a minute
 * after the last time. It does what [Orders] accepts, and refuses anything else here, on this side.
 */
@Keep
class LinkService() : ILink.Stub() {
    @Keep constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    private val pool = Executors.newCachedThreadPool()
    private val clock = Executors.newSingleThreadScheduledExecutor()
    private val hertz = try { Os.sysconf(OsConstants._SC_CLK_TCK).toInt() } catch (_: Exception) { 100 }

    override fun destroy() { exitProcess(0) }
    override fun uid(): Int = Process.myUid()

    private fun start(order: Array<String>, ms: Int): java.lang.Process {
        val p = ProcessBuilder(*order).redirectErrorStream(true).start()
        p.outputStream.close()
        clock.schedule({ p.destroyForcibly() }, ms.coerceIn(500, 600_000).toLong(), TimeUnit.MILLISECONDS)
        return p
    }

    override fun run(order: Array<String>, timeoutMs: Int): String {
        if (!Orders.accepts(order.asList())) return "$REFUSED\nno permitido"
        return try {
            val p = start(order, timeoutMs)
            val b = ByteArray(24_000); var n = 0
            p.inputStream.use { s -> while (true) { val r = s.read(b, n.coerceAtMost(b.size - 1), b.size - n.coerceAtMost(b.size - 1)); if (r < 0) break; n = (n + r).coerceAtMost(b.size - 1) } }
            val said = String(b, 0, n)
            // some orders say no with words and still end well
            val code = p.waitFor()
            "${if ("SecurityException" in said || "Permission Denial" in said || "Permission denial" in said) DENIED else code}\n$said"
        } catch (e: Exception) { "-1\n${e.message}" }
    }

    override fun say(order: Array<String>, timeoutMs: Int): ParcelFileDescriptor? {
        if (!Orders.accepts(order.asList())) return null
        val (out, into) = ParcelFileDescriptor.createPipe().let { it[0] to it[1] }
        pool.execute {
            try { ParcelFileDescriptor.AutoCloseOutputStream(into).use { w -> val p = start(order, timeoutMs); try { p.inputStream.copyTo(w) } finally { p.destroy() } } } catch (_: Exception) { } // whoever reads may leave before the end
        }
        return out
    }

    /** All of it is done here: with another app in sight, Android may freeze LR, and does not let it come back to the front by itself. */
    override fun openings(part: String, times: Int, back: String): String {
        val open = arrayOf("am", "start", "-W", "-S", "-n", part); val home = arrayOf("am", "start", "--activity-reorder-to-front", "-n", back)
        if (!Orders.accepts(open.asList()) || !Orders.accepts(home.asList())) return ""
        val said = StringBuilder()
        try { repeat(times.coerceIn(1, 5)) { said.append(run(open, 25_000).substringAfter('\n', "")).append("\n\n"); Thread.sleep(1_500) } } finally { run(home, 10_000) }
        return said.toString()
    }

    override fun read(path: String): String = if (!Orders.reads(path)) "" else try { File(path).readText().take(60_000) } catch (_: Exception) { "" }

    private val page = ByteArray(4096)
    private fun small(path: String): String? = try { FileInputStream(path).use { s -> val n = s.read(page); if (n <= 0) null else String(page, 0, n, Charsets.ISO_8859_1) } } catch (_: Exception) { null }

    /** Of each process: number, user, importance, memory of its own (in place and packed), processor used, when it was born, and name. It is what `ps` shows. */
    @Synchronized
    override fun census(): String {
        val out = StringBuilder(48_000).append(SystemClock.elapsedRealtime()).append('\t').append(hertz)
        for (pid in File("/proc").list().orEmpty()) {
            if (!pid[0].isDigit()) continue
            val stat = small("/proc/$pid/stat") ?: continue // it ended in the meantime
            val end = stat.lastIndexOf(')'); if (end < 0) continue
            val f = stat.substring(end + 2).split(' ')
            if (f.size < 20 || f[1] == "2" || pid == "2") continue // the ones of the core have no memory of their own
            val status = small("/proc/$pid/status") ?: continue
            fun kb(k: String): String { val i = status.indexOf("\n$k:"); return if (i < 0) "" else status.substring(i + k.length + 2).trimStart().takeWhile(Char::isDigit) }
            val anon = kb("RssAnon"); if (anon.isEmpty()) continue
            val name = small("/proc/$pid/cmdline")?.substringBefore('\u0000')?.trim().orEmpty().ifEmpty { stat.substring(stat.indexOf('(') + 1, end) }
            out.append('\n').append(pid).append('\t').append(kb("Uid")).append('\t').append(small("/proc/$pid/oom_score_adj")?.trim() ?: "0").append('\t').append(anon).append('\t').append(kb("VmSwap").ifEmpty { "0" })
                .append('\t').append((f[11].toLongOrNull() ?: 0) + (f[12].toLongOrNull() ?: 0)).append('\t').append(f[19]).append('\t').append(name.replace('\t', ' ').replace('\n', ' ').take(120))
        }
        return out.toString()
    }

    companion object {
        /** Android, or HyperOS, does not let this process do it. */ const val DENIED = 77
        /** It is not one of the orders of LR. */ const val REFUSED = 78
    }
}
