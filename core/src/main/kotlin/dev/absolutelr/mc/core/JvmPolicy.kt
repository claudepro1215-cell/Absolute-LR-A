package dev.absolutelr.mc.core

import java.io.File

/** What the phone has, read once before launching. */
data class Device(val totalRamMb: Int, val availableRamMb: Int, val cpuCores: Int)

/**
 * Turns a profile and a phone into JVM arguments.
 *
 * Every argument here either has a stated reason or is not here. Lists of flags copied from desktop guides are left out
 * on purpose: they were tuned for servers with other collectors, heaps and core layouts.
 */
object JvmPolicy {
    /** Java that runs a version: what Mojang declares, moved to the runtime that ships. */
    fun runtimeFor(declared: Int?): Int = when {
        declared == null || declared <= 8 -> 8
        declared <= 17 -> 17
        declared <= 21 -> 21
        else -> 25
    }

    /**
     * Heap limit. The game's textures, buffers and compiled shaders live outside the heap, in the same memory as Android:
     * a heap that is too big does not make the game faster, it takes room from the driver and brings the system's
     * low-memory killer closer.
     */
    fun heapMb(device: Device, modded: Boolean): Int {
        val wanted = if (modded) 3072 else 2048
        // At most 40% of the phone's memory, and never more than what is free now minus room for native memory.
        val ceiling = device.totalRamMb * 40 / 100
        val free = device.availableRamMb + 256 // the launcher closes and gives back about this much
        return minOf(wanted, ceiling, maxOf(free - 900, 768)).coerceIn(768, 4096) / 64 * 64
    }

    fun arguments(profile: JvmProfile, java: Int, heapMb: Int): List<String> = buildList {
        add("-Xmx${heapMb}m")
        when (profile) {
            // No archive, even if another instance made one: this is how the engine ships.
            JvmProfile.REFERENCE -> if (java > 8) add("-Xshare:off")
            // The archive of Java's own classes, which the JVM picks up by itself from its folder. One that also held the
            // game's was measured and dropped: Mojang signs its jar and the JVM leaves signed classes out. See OPTIMIZATION.md.
            JvmProfile.CLASS_ARCHIVE -> Unit
            JvmProfile.LOW_PAUSE -> if (java >= 21) {
                add("-XX:+UseZGC")
                if (java == 21) add("-XX:+ZGenerational") // the only mode from Java 24 on, where the flag is gone
            }
        }
    }

    fun gcLogArgument(java: Int, file: File): String =
        if (java == 8) "-Xloggc:${file.path}" else "-Xlog:gc,gc+phases:file=${file.path}:uptime,level,tags:filecount=0"
}
