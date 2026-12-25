package dev.absolutelr.mc.engine

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.system.Os
import dev.absolutelr.mc.core.EnginePaths
import dev.absolutelr.mc.core.VersionInfo
import dev.absolutelr.mc.core.VersionOrder
import dev.absolutelr.mc.core.JvmPolicy
import dev.absolutelr.mc.core.safeChild
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.IOException
import java.net.Inet4Address

/**
 * Unpacks the engine's pieces: only the Java and the LWJGL that the chosen version needs, the first time it needs them.
 * Upstream unpacks the four Javas and both LWJGL on first start.
 */
class Runtimes(private val context: Context) {
    val root: File = File(context.filesDir, "runtime")
    private val nativeLibs = File(context.applicationInfo.nativeLibraryDir)
    private val abi = Build.SUPPORTED_ABIS.first { it in setOf("arm64-v8a", "x86_64") }

    val paths = EnginePaths(root, nativeLibs, File(context.cacheDir, "game").apply { mkdirs() }, abi, Build.VERSION.RELEASE, soc())

    private class Piece(val target: File, val asset: String, val install: (File) -> Unit)

    private fun pieces(version: VersionInfo): List<Piece> {
        val java = JvmPolicy.runtimeFor(version.declaredJava)
        val lwjgl = if (VersionOrder.compare(version.lwjglVersion ?: "2.9.4", "3.4.1") >= 0) "3.4.1" else "3.3.3"
        return buildList {
            add(Piece(paths.java(java), "engine/java/jre$java") { java(it, java) })
            add(Piece(paths.lwjgl(lwjgl), "engine/app_runtime/lwjgl/$lwjgl") { copy("engine/app_runtime/lwjgl/$lwjgl", it) })
            val cacio = if (java == 8) "caciocavallo" else "caciocavallo17"
            add(Piece(File(root, cacio), "engine/app_runtime/$cacio") { copy("engine/app_runtime/$cacio", it) })
            add(Piece(File(root, "agents"), "engine/game") { copy("engine/game", it) })
            version.jnaVersion?.let { v ->
                val from = "engine/app_runtime/jna/$v/natives/$abi"
                if (!context.assets.list(from).isNullOrEmpty()) add(Piece(File(root, "jna/$v"), from) { copy(from, it) })
            }
        }
    }

    fun missing(version: VersionInfo): Boolean = pieces(version).any { !ready(it) }

    @Synchronized
    fun prepare(version: VersionInfo, onStep: (String) -> Unit = {}) {
        for (p in pieces(version)) {
            if (ready(p)) continue
            onStep(p.target.name)
            // Built aside and moved at the end: a cut in the middle never leaves a Java that looks complete.
            val tmp = File(root, ".tmp-${p.target.name}").apply { deleteRecursively(); mkdirs() }
            p.install(tmp)
            File(tmp, ".ready").writeText(stamp())
            p.target.deleteRecursively()
            p.target.parentFile!!.mkdirs()
            if (!tmp.renameTo(p.target)) throw IOException("No se pudo instalar ${p.target.name}")
        }
        writeDns()
    }

    /** The pieces change with the app, so they are replaced when it is updated. */
    private fun stamp() = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()

    private fun ready(p: Piece) = File(p.target, ".ready").let { it.isFile && it.readText() == stamp() }

    private fun java(dir: File, major: Int) {
        for (part in listOf("universal", "bin")) untar("engine/java/jre$major/$part.tar.xz", dir)
        dir.walk().filter { it.name.endsWith(".pack") }.toList().forEach { pack ->
            val p = ProcessBuilder(File(nativeLibs, "libunpack200.so").path, "-r", pack.path, pack.path.removeSuffix(".pack")).directory(nativeLibs).redirectErrorStream(true).start()
            p.inputStream.readBytes()
            if (p.waitFor() != 0) throw IOException("No se pudo desempaquetar ${pack.name}")
        }
        val lib = dir.walk().first { it.name == "libjava.so" }.parentFile!!
        File(lib, "libfreetype.so.6").takeIf { it.isFile }?.renameTo(File(lib, "libfreetype.so"))
        // Java's windows and sound have no Android version: the engine brings its own.
        for (own in listOf("libawt_xawt.so", "libjsound.so")) File(nativeLibs, own).takeIf { it.isFile }?.copyTo(File(lib, own), overwrite = true)
    }

    private fun untar(asset: String, dir: File) {
        TarArchiveInputStream(XZCompressorInputStream(context.assets.open(asset).buffered(1 shl 16))).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val name = e.name.removePrefix("./").trimEnd('/')
                if (name.isEmpty()) continue
                val out = safeChild(dir, name)
                when {
                    e.isDirectory -> out.mkdirs()
                    e.isSymbolicLink -> {
                        safeChild(dir, File(File(name).parent ?: "", e.linkName).path) // must stay inside
                        out.parentFile!!.mkdirs()
                        Os.symlink(e.linkName, out.path)
                    }
                    else -> {
                        out.parentFile!!.mkdirs()
                        out.outputStream().use { tar.copyTo(it, 1 shl 16) }
                    }
                }
            }
        }
    }

    private fun copy(asset: String, target: File) {
        val children = context.assets.list(asset).orEmpty()
        if (children.isEmpty()) {
            target.parentFile!!.mkdirs()
            context.assets.open(asset).use { i -> target.outputStream().use { i.copyTo(it) } }
        } else {
            target.mkdirs()
            children.forEach { copy("$asset/$it", File(target, it)) }
        }
    }

    /** Java looks for /etc/resolv.conf, which Android does not have. */
    private fun writeDns() {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val own = cm.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty().filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        File(root, "resolv.conf").writeText((own + listOf("1.1.1.1", "8.8.8.8")).distinct().joinToString("\n", postfix = "\n") { "nameserver $it" })
    }

    private fun soc(): String = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
}
