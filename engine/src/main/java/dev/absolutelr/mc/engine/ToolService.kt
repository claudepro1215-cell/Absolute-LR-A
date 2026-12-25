package dev.absolutelr.mc.engine

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.util.Log
import dev.absolutelr.mc.core.VulkanInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.system.exitProcess

@Serializable
private data class VulkanAnswer(val major: Int, val minor: Int, val patch: Int, val extensions: Set<String>, val features: Map<String, Boolean>, val turnip: Boolean)

/**
 * Asks a driver what it supports, in a process of its own (:tools) that always dies at the end: a driver can bring down the
 * one that loads it. The answer is a file; that the process is gone means the job is over.
 */
class ToolService : Service() {
    override fun onBind(intent: Intent): IBinder {
        val out = File(intent.getStringExtra("out")!!)
        Thread { vulkan(intent.getBooleanExtra("turnip", false), out) }.start()
        return Binder()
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

        suspend fun vulkan(context: Context, turnip: Boolean): VulkanInfo? {
            val text = run(context, File(context.cacheDir, "tool-vulkan-$turnip.json"), 20_000) { putExtra("turnip", turnip) } ?: return null
            val a = dev.absolutelr.mc.core.LenientJson.decodeFromString(VulkanAnswer.serializer(), text)
            return VulkanInfo(a.major, a.minor, a.patch, a.extensions, a.features, a.turnip)
        }
    }
}
