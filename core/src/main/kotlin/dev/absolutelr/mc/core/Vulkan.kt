package dev.absolutelr.mc.core

/** What a Vulkan driver declares, read from the driver itself. */
data class VulkanInfo(val major: Int, val minor: Int, val patch: Int, val extensions: Set<String>, val features: Map<String, Boolean>, val turnip: Boolean) {
    val version get() = "$major.$minor.$patch"
}

/**
 * What the game's Vulkan renderer asks of the driver, version by version. The table comes from Fold Craft Launcher
 * (VulkanDependency.kt, GPL-3.0), whose authors read it from the game.
 */
object VulkanNeeds {
    private class Need(val name: String, val extension: Boolean, val since: Int, val until: Int = Int.MAX_VALUE)

    private const val V26_2 = 2602
    private const val V26_3 = 2603
    private val needs = listOf(
        Need("VK_KHR_dynamic_rendering", true, V26_2, V26_3),
        Need("VK_KHR_push_descriptor", true, V26_2, V26_3),
        Need("VK_KHR_synchronization2", true, V26_2),
        Need("VK_EXT_vertex_attribute_divisor", true, V26_2),
        Need("VK_KHR_swapchain", true, V26_2),
        Need("multiDrawIndirect", false, V26_2),
        Need("fillModeNonSolid", false, V26_2, V26_2),
        Need("drawIndirectFirstInstance", false, V26_3),
        Need("samplerAnisotropy", false, V26_2),
        Need("shaderDrawParameters", false, V26_2),
        Need("timelineSemaphore", false, V26_2),
        Need("hostQueryReset", false, V26_2),
        Need("synchronization2", false, V26_2),
        Need("dynamicRendering", false, V26_2, V26_3),
        Need("vertexAttributeInstanceRateDivisor", false, V26_2),
    )

    /** What is missing for a game version; empty = it should start. Starting well is another matter: that takes a test. */
    fun missing(info: VulkanInfo, gameVersion: String): List<String> {
        if (info.major == 1 && info.minor < 2) return listOf("Vulkan 1.2")
        val m = Regex("""^(\d+)\.(\d+)""").find(gameVersion) ?: return emptyList()
        val v = m.groupValues[1].toInt() * 100 + m.groupValues[2].toInt()
        return needs.filter { v in it.since..it.until }
            .filterNot { if (it.extension) it.name in info.extensions else info.features[it.name] == true }.map { it.name }
    }
}
