package dev.absolutelr.adaptive

/** One line of what Android writes down about who is in sight and who works (UsageEvents). [kind] is its number; [part], the screen or the service. */
class Trail(val kind: Int, val pkg: String, val part: String, val at: Long)

/** What an app did in a stretch, in ms. [front]: in sight. [behind]: with a service that Android may not end, out of sight. [last]: the last time in sight, or 0. */
class Used(val pkg: String, val front: Long, val behind: Long, val last: Long, val opened: Int)

/** A stretch of the life of the phone, as it was used. */
class Day(val from: Long, val to: Long, val apps: Map<String, Used>, /** ms with the screen on. Null: Android did not say. */ val lit: Long?, /** Times that the person went from one app to another. */ val hops: Int, /** Who is in sight at the end. */ val front: String?)

object Usage {
    const val RESUMED = 1; const val PAUSED = 2; const val LIT = 15; const val DARK = 16; const val WORKS = 19; const val RESTS = 20; const val STOPPED = 23; const val OFF = 26; const val ON = 27

    /**
     * [events] in order, and better from some time before [from], so that what was already going on is known. [home]: the launcher, which is a way through and
     * not somewhere to be.
     */
    fun day(events: List<Trail>, from: Long, to: Long, home: Set<String> = emptySet()): Day {
        class One { val parts = HashSet<String>(); var since = 0L; val fronts = ArrayList<LongArray>(); val jobs = HashMap<String, Long>(); val works = ArrayList<LongArray>(); var last = 0L; var opened = 0 }
        val all = HashMap<String, One>()
        val lights = ArrayList<LongArray>(); var litSince: Long? = null; var said = false
        var hops = 0; var before: String? = null; var now: String? = null
        val start = events.firstOrNull()?.at?.coerceAtMost(from) ?: from

        fun leave(o: One, at: Long) { if (o.parts.isNotEmpty()) { o.parts.clear(); o.fronts += longArrayOf(o.since, at); o.last = at } }
        fun end(at: Long) { all.values.forEach { o -> leave(o, at); o.jobs.values.forEach { o.works += longArrayOf(it, at) }; o.jobs.clear() }; litSince?.let { lights += longArrayOf(it, at) }; litSince = null; now = null }

        for (e in events) {
            if (e.at > to) break
            when (e.kind) {
                RESUMED -> {
                    val o = all.getOrPut(e.pkg) { One() }
                    if (o.parts.isEmpty()) { o.since = e.at; if (e.at >= from && e.pkg != now) o.opened++ }
                    o.parts += e.part; now = e.pkg
                    if (e.pkg !in home) { if (before != null && before != e.pkg && e.at >= from) hops++; before = e.pkg }
                }
                PAUSED, STOPPED -> all[e.pkg]?.let { o -> if (o.parts.remove(e.part) && o.parts.isEmpty()) { o.fronts += longArrayOf(o.since, e.at); o.last = e.at; if (now == e.pkg) now = null } }
                WORKS -> all.getOrPut(e.pkg) { One() }.jobs.putIfAbsent(e.part, e.at)
                // it was already working when what is known begins
                RESTS -> all.getOrPut(e.pkg) { One() }.let { o -> o.works += longArrayOf(o.jobs.remove(e.part) ?: start, e.at) }
                LIT -> { said = true; if (litSince == null) litSince = e.at }
                DARK -> { if (!said) lights += longArrayOf(start, e.at) else litSince?.let { lights += longArrayOf(it, e.at) }; litSince = null; said = true; all.values.forEach { leave(it, e.at) }; now = null }
                OFF -> end(e.at)
                ON -> end(all.values.maxOfOrNull { it.last } ?: e.at)
            }
        }
        val front = now
        end(to)
        fun cut(l: List<LongArray>) = join(l.mapNotNull { (a, b) -> longArrayOf(maxOf(a, from), minOf(b, to)).takeIf { it[1] > it[0] } })
        return Day(from, to, all.mapNotNull { (p, o) ->
            val f = cut(o.fronts); val w = cut(o.works)
            if (f.isEmpty() && w.isEmpty() && o.last == 0L) null else p to Used(p, f.sum(), w.sum() - shared(f, w), o.last, o.opened)
        }.toMap(), if (said) cut(lights).sum() else null, hops, front)
    }

    private fun List<LongArray>.sum() = sumOf { it[1] - it[0] }
    private operator fun LongArray.component1() = this[0]
    private operator fun LongArray.component2() = this[1]

    /** The same time, with nothing counted twice. */
    private fun join(l: List<LongArray>): List<LongArray> {
        val out = ArrayList<LongArray>()
        for (x in l.sortedBy { it[0] }) { val o = out.lastOrNull(); if (o != null && x[0] <= o[1]) o[1] = maxOf(o[1], x[1]) else out += x.copyOf() }
        return out
    }
    private fun shared(a: List<LongArray>, b: List<LongArray>): Long = a.sumOf { x -> b.sumOf { y -> (minOf(x[1], y[1]) - maxOf(x[0], y[0])).coerceAtLeast(0) } }
}

/** Who is in sight, followed little by little: only what is new is read each time. */
class Sight(private val home: Set<String>) {
    var front: String? = null; private set
    private val parts = HashSet<String>()
    private val hops = ArrayDeque<Long>()
    private var before: String? = null

    fun feed(events: List<Trail>) {
        for (e in events) when (e.kind) {
            Usage.RESUMED -> {
                if (e.pkg != front) { front = e.pkg; parts.clear() }
                parts += e.part
                if (e.pkg !in home) { if (before != null && before != e.pkg) hops += e.at; before = e.pkg }
            }
            Usage.PAUSED, Usage.STOPPED -> if (e.pkg == front) { parts -= e.part; if (parts.isEmpty()) front = null }
            Usage.DARK, Usage.OFF, Usage.ON -> { front = null; parts.clear() }
        }
    }
    /** In the last ten minutes. */
    fun hops(now: Long): Int { while (hops.isNotEmpty() && now - hops.first() > 600_000) hops.removeFirst(); return hops.size }
}
