package dev.absolutelr.gaming.link

import android.annotation.SuppressLint
import android.content.Context
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The only code of LR Gaming that runs with the permissions of ADB (uid 2000) or root (uid 0). Shizuku starts it in its own
 * process, only while the app needs it, and it goes away with the app. It reads the statistics of the system and runs a
 * short list of programs of Android; anything else is refused here, on this side.
 */
@Keep
class LinkService() : ILink.Stub() {
    @Keep constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    private val worker = Executors.newSingleThreadExecutor()
    private val services = HashMap<String, IBinder>()

    override fun destroy() { exitProcess(0) }

    override fun uid(): Int = Process.myUid()

    /** Same as `dumpsys service args`, without starting a program every time: it is asked for twice per second. */
    override fun dump(service: String, args: Array<String>): String {
        if (service !in READABLE) return ""
        val binder = find(service) ?: return run(arrayOf("dumpsys", service, *args), 2500).substringAfter('\n', "")
        val pipe = ParcelFileDescriptor.createPipe()
        worker.execute {
            try { binder.dump(pipe[1].fileDescriptor, args) } catch (_: Exception) { synchronized(services) { services.remove(service) } } finally { pipe[1].closeQuietly() }
        }
        return ParcelFileDescriptor.AutoCloseInputStream(pipe[0]).use { it.limited() }
    }

    override fun read(path: String): String {
        if (path.contains("..") || !(path.startsWith("/sys/") || path == "/proc/stat")) return ""
        return try { File(path).inputStream().use { it.limited() } } catch (_: Exception) { "" }
    }

    /** First line, pages in memory; then "thread⇥ticks⇥name". Only statistics: nothing of what the process does or holds. */
    override fun threads(pid: Int): String {
        val ids = File("/proc/$pid/task").list() ?: return ""
        val out = StringBuilder(ids.size * 24)
        out.append(try { File("/proc/$pid/statm").readText().split(' ').getOrNull(1) ?: "0" } catch (_: Exception) { "0" })
        for (id in ids) try {
            val s = File("/proc/$pid/task/$id/stat").readText()
            val end = s.lastIndexOf(')')
            val f = s.substring(end + 2).split(' ')
            out.append('\n').append(id).append('\t').append(f[11].toLong() + f[12].toLong()).append('\t').append(s, s.indexOf('(') + 1, end)
        } catch (_: Exception) { } // threads come and go
        return out.toString()
    }

    override fun zones(): String {
        val out = StringBuilder()
        var missing = 0
        for (i in 0 until 160) {
            val d = File("/sys/class/thermal/thermal_zone$i")
            if (!d.exists()) { if (++missing > 8) break else continue }
            fun get(n: String) = try { File(d, n).readText().trim() } catch (e: Exception) { if (e.message?.contains("denied") == true || e.message?.contains("EACCES") == true) "denied" else "error" }
            out.append(i).append('\t').append(get("type")).append('\t').append(get("temp")).append('\n')
        }
        return out.toString()
    }

    /** First line: exit code. The rest: what the program printed. */
    override fun run(command: Array<String>, timeoutMs: Int): String {
        if (command.isEmpty() || command[0] !in PROGRAMS) return "-1\nno permitido"
        return try {
            val p = ProcessBuilder(*command).redirectErrorStream(true).start()
            p.outputStream.close()
            val killer = Executors.newSingleThreadScheduledExecutor()
            killer.schedule({ p.destroyForcibly() }, timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            val out = p.inputStream.use { it.limited() }
            val code = p.waitFor()
            killer.shutdownNow()
            "$code\n$out"
        } catch (e: Exception) { "-1\n${e.message}" }
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun find(name: String): IBinder? = synchronized(services) {
        services[name] ?: try {
            (Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, name) as IBinder?)?.also { services[name] = it }
        } catch (_: Exception) { null }
    }

    private fun InputStream.limited(): String {
        val out = ByteArrayOutputStream()
        val b = ByteArray(8192)
        while (out.size() < MAX) { val n = read(b); if (n < 0) break; out.write(b, 0, n) }
        return out.toString("UTF-8")
    }

    private fun ParcelFileDescriptor.closeQuietly() { try { close() } catch (_: Exception) { } }

    private companion object {
        const val MAX = 400_000 // under the size limit of one Binder call
        val READABLE = setOf("SurfaceFlinger", "thermalservice")
        val PROGRAMS = setOf("settings", "cmd", "am", "input", "pidof", "dumpsys", "getprop")
    }
}
