package com.mio.device

import androidx.annotation.Keep

/** Built by libvulkan_check from what the driver declares. Name and constructor are fixed by the native code. */
@Keep
class VulkanCapabilities(
    val apiVersionMajor: Int,
    val apiVersionMinor: Int,
    val apiVersionPatch: Int,
    val extensions: List<String>,
    val features: Map<String, Boolean>,
    /** False when a driver of its own was asked for and the system's answered instead. */
    val usedCustomDriver: Boolean,
)

@Keep
fun interface VulkanLogCallback {
    fun log(level: String, message: String)
}

@Keep
object VulkanChecker {
    init {
        System.loadLibrary("vulkan_check")
    }

    @JvmStatic
    external fun nativeSetLogCallback(callback: VulkanLogCallback)

    @JvmStatic
    external fun nativeCheckVulkan(useCustomDriver: Boolean, driverPath: String?, driverLib: String?, driverGpu: String?, cacheDir: String?): VulkanCapabilities?
}
