package dev.absolutelr.camera.video

import dev.absolutelr.camera.capture.Learned

/** Ways of asking the camera for the same video mode. Which one keeps the rate depends on the phone, so it is measured. */
enum class VideoPath(val label: String) {
    PLAIN("directo"),
    /** Says what each stream is for: some phones only then use their video pipeline. */
    PURPOSE("con el propósito de cada flujo"),
    /** Half the pixels on the viewfinder: less memory traffic, for the phone that cannot do both. The file does not change. */
    LIGHT("con el visor en 720p"),
}

/**
 * Remembers the frames per second that each way really delivered for each mode. The one in use stays while it keeps the rate; if it
 * does not, the next one is tried, once each, and in the end the fastest stays. Nothing is assumed: only measured frames count.
 */
class RatePaths(private val store: Learned.Store, system: String) {
    init { if (store["system"] != system) { store.clear(); store["system"] = system } }

    private fun read(mode: String): Map<VideoPath, Float> = store[mode].orEmpty().split(',').mapNotNull { p ->
        val (n, v) = p.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        VideoPath.entries.firstOrNull { it.name == n }?.let { path -> v.toFloatOrNull()?.let { path to it } }
    }.toMap()

    fun pick(mode: String, target: Int, options: List<VideoPath>): VideoPath {
        val seen = read(mode).filterKeys { it in options }
        return seen.entries.firstOrNull { it.value >= target * GOOD }?.key ?: options.firstOrNull { it !in seen } ?: seen.maxByOrNull { it.value }?.key ?: VideoPath.PLAIN
    }

    /** Notes what [path] delivered. True if it is worth opening again to use another one. */
    fun measured(mode: String, path: VideoPath, fps: Float, target: Int, options: List<VideoPath>): Boolean {
        val all = read(mode).toMutableMap()
        all[path] = maxOf(all[path] ?: 0f, fps)   // a hot moment does not erase what it showed that it can do
        store[mode] = all.entries.joinToString(",") { "${it.key.name}:${"%.1f".format(java.util.Locale.ROOT, it.value)}" }
        return pick(mode, target, options) != path
    }

    fun describe(mode: String): String = read(mode).entries.joinToString("; ") { "${it.key.label}: ${"%.1f".format(java.util.Locale("es", "AR"), it.value)} fps" }

    private companion object { const val GOOD = 0.95f }
}
