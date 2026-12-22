package dev.absolutelr.camera.capture

/**
 * The last RAW frames, each with its own metadata.
 *
 * Images and results arrive separately and in any order; they are paired by sensor timestamp. Frames nobody
 * asked for are released as soon as [capacity] is exceeded, oldest first. Frames of a shot in progress
 * ([reserve]) are never dropped.
 */
class RawRing<I : Any, M : Any>(@Volatile var capacity: Int, private val release: (I) -> Unit) {
    class Entry<I, M>(val timestamp: Long, val image: I, val meta: M)

    private val lock = Any()
    private val images = LinkedHashMap<Long, I>()
    private val metas = LinkedHashMap<Long, M>()
    private val reserved = HashSet<Long>()
    @Volatile var received = 0L
        private set

    /** Paired frames ready to be used. */
    val ready: Int get() = synchronized(lock) { images.keys.count { it !in reserved && metas.containsKey(it) } }
    val held: Int get() = synchronized(lock) { images.size }

    fun onImage(timestamp: Long, image: I) {
        val drop = ArrayList<I>()
        synchronized(lock) {
            received++
            images.put(timestamp, image)?.let { drop += it }
            evict(drop)
        }
        drop.forEach(release)
    }

    fun onMeta(timestamp: Long, meta: M) = synchronized(lock) {
        metas[timestamp] = meta
        while (metas.size > 48) metas.remove(metas.keys.first())
    }

    /** Marks a frame that belongs to a shot (known when its exposure starts, before the image arrives). */
    fun reserve(timestamp: Long) = synchronized(lock) { reserved.add(timestamp); Unit }

    fun cancel(timestamp: Long) {
        val image = synchronized(lock) { reserved.remove(timestamp); metas.remove(timestamp); images.remove(timestamp) }
        image?.let(release)
    }

    /** Takes a reserved frame out once its image and metadata are both here. */
    fun takeReserved(timestamp: Long): Entry<I, M>? = synchronized(lock) {
        val m = metas[timestamp] ?: return null
        val i = images.remove(timestamp) ?: return null
        metas.remove(timestamp); reserved.remove(timestamp)
        Entry(timestamp, i, m)
    }

    /** Up to [n] free frames accepted by [ok], those nearest to [moment] first. They leave the ring: the caller owns them. */
    fun takeNear(moment: Long, n: Int, ok: (Long, M) -> Boolean): List<Entry<I, M>> = synchronized(lock) {
        images.keys.filter { it !in reserved }.mapNotNull { t -> metas[t]?.takeIf { ok(t, it) }?.let { t to it } }
            .sortedBy { kotlin.math.abs(it.first - moment) }.take(n)
            .map { (t, m) -> Entry(t, images.remove(t)!!, m).also { metas.remove(t) } }
    }

    /** Looks at the newest paired frame without taking it. [use] must be quick: it runs under the lock. */
    fun <R> peekNewest(use: (I, M) -> R): R? = synchronized(lock) {
        val t = images.keys.filter { metas.containsKey(it) }.maxOrNull() ?: return null
        use(images.getValue(t), metas.getValue(t))
    }

    fun clear() {
        val all = synchronized(lock) { images.values.toList().also { images.clear(); metas.clear(); reserved.clear() } }
        all.forEach(release)
    }

    private fun evict(drop: MutableList<I>) {
        var free = images.keys.count { it !in reserved }
        val it = images.entries.iterator()
        while (free > capacity && it.hasNext()) {
            val e = it.next()
            if (e.key in reserved) continue
            drop += e.value
            it.remove()
            free--
        }
    }
}
