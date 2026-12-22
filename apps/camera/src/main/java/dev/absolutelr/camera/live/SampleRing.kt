package dev.absolutelr.camera.live

/** One encoded video frame. */
class Sample(val data: ByteArray, val ptsUs: Long, val key: Boolean)

/** The last seconds of encoded video. Always starts at a key frame, so any cut can be played. */
class SampleRing(private val keepUs: Long) {
    private val ring = ArrayDeque<Sample>()
    /** While a photo is being taken nothing newer than this is discarded. */
    private var holdFromUs = Long.MAX_VALUE

    @get:Synchronized val newestUs: Long get() = ring.lastOrNull()?.ptsUs ?: 0L
    @get:Synchronized val size: Int get() = ring.size
    @get:Synchronized val bytes: Long get() = ring.sumOf { it.data.size.toLong() }

    @Synchronized fun add(s: Sample) {
        if (ring.isEmpty() && !s.key) return
        ring.addLast(s)
        val cutoff = minOf(s.ptsUs - keepUs, holdFromUs)
        val lastKey = ring.indexOfLast { it.key && it.ptsUs <= cutoff }
        repeat(lastKey.coerceAtLeast(0)) { ring.removeFirst() }
    }

    @Synchronized fun hold(fromUs: Long) { holdFromUs = fromUs }
    @Synchronized fun unhold() { holdFromUs = Long.MAX_VALUE }
    @Synchronized fun clear() { ring.clear(); holdFromUs = Long.MAX_VALUE }

    /** Frames around the shutter: from the key frame before (shutter − before) until shutter + after. */
    @Synchronized fun around(shutterUs: Long, beforeUs: Long, afterUs: Long): List<Sample> {
        if (ring.isEmpty()) return emptyList()
        val start = ring.indexOfLast { it.key && it.ptsUs <= shutterUs - beforeUs }.let { if (it >= 0) it else ring.indexOfFirst { s -> s.key } }
        if (start < 0) return emptyList()
        return ring.drop(start).filter { it.ptsUs <= shutterUs + afterUs }
    }
}
