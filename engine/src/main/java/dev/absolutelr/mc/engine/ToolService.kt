package dev.absolutelr.mc.engine

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.util.Log
import com.oracle.dalvik.VMLauncher
import com.tungsten.fclauncher.bridge.FCLBridge
import dev.absolutelr.mc.core.VulkanInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.system.exitProcess

@Serializable
private data class VulkanAnswer(val major: Int, val minor: Int, val patch: Int, val extensions: Set<String>, val features: Map<String, Boolean>, val turnip: Boolean)

/**
 * Does the jobs that can end the process, in a process of its own (:tools) that always dies at the end: running Java for a
 * task and asking a driver what it supports. The answer is a file; that the process is gone means the job is over.
 */
class ToolService : Service() {
    override fun onBind(intent: Intent): IBinder {
        val out = File(intent.getStringExtra("out")!!)
        when (intent.getStringExtra("job")) {
            // The bridge sets itself up on the thread that loads it, and needs one with a message loop: this one.
            "java" -> System.loadLibrary("pojavexec").also { Thread(null, { java(intent.getStringExtra("home")!!, intent.getStringArrayExtra("args")!!, out) }, "lr-tool", 8L shl 20).start() }
            "vulkan" -> Thread { vulkan(intent.getBooleanExtra("turnip", false), out) }.start()
        }
        return Binder()
    }

    private fun java(home: String, args: Array<String>, out: File) {
        val log = StringBuilder()
        lateinit var bridge: FCLBridge
        bridge = FCLBridge(object : FCLBridge.Listener {
            override fun onLog(text: String) { log.append(text); Log.i("LR-tool", text.trimEnd()) }
            override fun onCursor(grabbed: Boolean) = Unit
            override fun onExit(code: Int) {
                Thread.sleep(200) // the last lines are still in the pipe
                out.writeText("$code\n$log")
            }
        })
        bridge.redirectStdio("")
        val libs = File(home).walk().filter { it.isFile && it.name.endsWith(".so") }.associateBy { it.name }
        val dirs = listOfNotNull(libs["libjava.so"]?.parent, libs["libjli.so"]?.parent, libs["libjvm.so"]?.parent, "/system/lib64", applicationInfo.nativeLibraryDir)
        bridge.setenv("JAVA_HOME", home)
        bridge.setenv("TMPDIR", cacheDir.path)
        bridge.setenv("LD_LIBRARY_PATH", "/system/lib64:${applicationInfo.nativeLibraryDir}") // never Java's folders: see LaunchPlanner
        for (n in listOf("libjli.so", "libjvm.so", "libverify.so", "libjava.so", "libnet.so", "libnio.so")) libs[n]?.let { bridge.dlopen(it.path) }
        bridge.setLdLibraryPath(dirs.joinToString(":"))
        bridge.setupExitTrap(bridge)
        FCLBridge.initializeHooks()
        val code = VMLauncher.launchJVM(arrayOf("$home/bin/java") + args)
        bridge.onExit(code)
        exitProcess(0)
    }

    private fun vulkan(turnip: Boolean, out: File) {
        val i = Vulkan.query(this, turnip)
        if (i != null) out.writeText(dev.absolutelr.mc.core.LenientJson.encodeToString(VulkanAnswer.serializer(), VulkanAnswer(i.major, i.minor, i.patch, i.extensions, i.features, i.turnip)))
        exitProcess(0)
    }

    companion object {
        private suspend fun run(context: Context, out: File, timeoutMs: Long, extras: Intent.() -> Unit): String? {
            out.delete()
            val done = CompletableDeferred<Unit>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit
                override fun onServiceDisconnected(name: ComponentName) { done.complete(Unit) }
                override fun onBindingDied(name: ComponentName) { done.complete(Unit) }
            }
            val app = context.applicationContext
            val intent = Intent(app, ToolService::class.java).putExtra("out", out.path).apply(extras)
            if (!app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) return null
            try {
                withTimeoutOrNull(timeoutMs) { done.await() } ?: Log.w("LR-engine", "La tarea superó $timeoutMs ms")
            } finally {
                app.unbindService(connection)
            }
            return out.takeIf { it.isFile }?.readText()
        }

        /** Runs Java with [args] and returns its exit code and output; null if the process died without answering. */
        suspend fun java(context: Context, home: File, args: List<String>, timeoutMs: Long = 120_000): Pair<Int, String>? {
            val text = run(context, File(context.cacheDir, "tool-java.txt"), timeoutMs) {
                putExtra("job", "java"); putExtra("home", home.path); putExtra("args", args.toTypedArray())
            } ?: return null
            return (text.substringBefore('\n').toIntOrNull() ?: -1) to text.substringAfter('\n')
        }

        suspend fun vulkan(context: Context, turnip: Boolean): VulkanInfo? {
            val text = run(context, File(context.cacheDir, "tool-vulkan-$turnip.json"), 20_000) { putExtra("job", "vulkan"); putExtra("turnip", turnip) } ?: return null
            val a = dev.absolutelr.mc.core.LenientJson.decodeFromString(VulkanAnswer.serializer(), text)
            return VulkanInfo(a.major, a.minor, a.patch, a.extensions, a.features, a.turnip)
        }
    }
}
