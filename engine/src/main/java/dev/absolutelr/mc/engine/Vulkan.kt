package dev.absolutelr.mc.engine

import android.content.Context
import android.util.Log
import com.mio.device.VulkanChecker
import dev.absolutelr.mc.core.VulkanInfo
import java.io.File

object Vulkan {
    /**
     * What the driver declares, asked to the driver. A faulty one can take the process down, so this runs in the
     * tools process, never in the interface's. null = no answer.
     */
    fun query(context: Context, turnip: Boolean): VulkanInfo? {
        val cache = File(context.cacheDir, "vulkan-check").apply { mkdirs() }
        return try {
            VulkanChecker.nativeSetLogCallback { level, message -> Log.i("LR-vulkan", "$level $message") }
            val c = VulkanChecker.nativeCheckVulkan(turnip, context.applicationInfo.nativeLibraryDir, "libvulkan_freedreno.so", "adreno", cache.path) ?: return null
            if (turnip && !c.usedCustomDriver) return null
            VulkanInfo(c.apiVersionMajor, c.apiVersionMinor, c.apiVersionPatch, c.extensions.toSet(), c.features, c.usedCustomDriver)
        } catch (e: UnsatisfiedLinkError) {
            Log.w("LR-vulkan", "Sin comprobador de Vulkan", e)
            null
        } finally {
            cache.deleteRecursively()
        }
    }
}
