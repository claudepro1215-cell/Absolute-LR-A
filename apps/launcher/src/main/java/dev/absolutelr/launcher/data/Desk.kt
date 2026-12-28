package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToInt

/** A rectangle of the desktop, in dp from the upper left corner of the screen. */
@Immutable
data class Plot(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val cx: Float get() = x + w / 2
    val cy: Float get() = y + h / 2

    fun moved(dx: Float, dy: Float) = if (dx == 0f && dy == 0f) this else copy(x = x + dx, y = y + dy)
    fun has(px: Float, py: Float, around: Float = 0f) = px >= x - around && px <= right + around && py >= y - around && py <= bottom + around

    /** Whether one covers the other, or they are nearer than [gap]. Sharing an edge is not covering. */
    fun hits(o: Plot, gap: Float = 0f) = x < o.right + gap - SLACK && o.x < right + gap - SLACK && y < o.bottom + gap - SLACK && o.y < bottom + gap - SLACK

    /** The same one, inside [area]. What is larger than it starts where it starts. */
    fun inside(area: Plot) = copy(x = x.coerceIn(area.x, maxOf(area.x, area.right - w)), y = y.coerceIn(area.y, maxOf(area.y, area.bottom - h)))

    companion object { private const val SLACK = 0.75f }
}

@Immutable data class Extent(val w: Float, val h: Float)

/** The screen, in dp, and what the bars of the system cover of it. */
@Immutable data class Frame(val width: Float, val height: Float, val top: Float = 0f, val bottom: Float = 0f)

/** From which side a piece keeps its distance: when its text is longer, or the screen another one, it is that side that does not move. */
enum class Side { LEFT, CENTER, RIGHT }

/** Where the name of an app goes on the free desktop. */
enum class NameAt(val label: String) { AUTO("Como en Personalizar"), SIDE("Al lado"), BELOW("Debajo"), NONE("Sin nombre") }

/** Where the person put one piece, and how. Everything in dp of the screen where it was arranged. */
@Immutable
data class Spot(
    val side: Side, val x: Float, val y: Float,
    val scale: Float = 1f,
    /** Only for what has a size of its own (cards, widgets, bottom bar); 0 = the usual one. Before [scale]. */
    val w: Float = 0f, val h: Float = 0f,
    val locked: Boolean = false,
    val name: NameAt = NameAt.AUTO,
    /** What it measured when it was arranged. 0 = not known. */
    val nw: Float = 0f, val nh: Float = 0f,
) {
    fun on(width: Float, height: Float, by: Float, e: Extent, base: Float): Plot {
        val left = when (side) { Side.LEFT -> x * by; Side.CENTER -> width / 2 + x * by - e.w / 2; Side.RIGHT -> width - x * by - e.w }
        if (abs(height - base) < 0.5f) return Plot(left, y, e.w, e.h)
        // on a screen of another height, each one keeps its proportion: what was evenly spaced still is
        val tall = if (nh > 0f) nh else e.h / by
        return Plot(left, (y + tall / 2) * height / base - e.h / 2, e.w, e.h)
    }

    companion object {
        const val MIN = 0.5f
        const val MAX = 3f

        /** Which side [p] is nearer to on a screen of [width], and how far. */
        fun of(p: Plot, width: Float): Pair<Side, Float> {
            val l = p.x; val r = width - p.right
            return when { abs(l - r) <= width * 0.04f -> Side.CENTER to p.cx - width / 2; l < r -> Side.LEFT to l; else -> Side.RIGHT to r }
        }
    }
}

/** What the editor obeys. In dp. */
@Immutable
data class DeskRules(
    val grid: Boolean = false, val step: Int = 16,
    val guides: Boolean = true,
    /** One piece on top of another, when the person wants it so. */
    val overlap: Boolean = false,
    /** The least air between two pieces. */
    val gap: Int = 0,
    val top: Int = 0, val bottom: Int = 0, val sides: Int = 0,
    /** Also under the bars of the system. */
    val edge: Boolean = false,
) {
    /** Where a piece can be. */
    fun area(f: Frame): Plot {
        val y = (if (edge) 0f else f.top) + top
        val end = f.height - (if (edge) 0f else f.bottom) - bottom
        return Plot(sides.toFloat(), y, (f.width - 2 * sides).coerceAtLeast(80f), (end - y).coerceAtLeast(120f))
    }
}

@Immutable data class Guide(val vertical: Boolean, val at: Float, val from: Float, val to: Float)
@Immutable data class Snapped(val dx: Float, val dy: Float, val guides: List<Guide> = emptyList())

/**
 * The desktop as the person arranged it: where each piece is, on the screen where it was arranged. Without one, home is laid out by itself, as always.
 * Pure (no Android), so that every rule is tested.
 */
@Immutable
data class Desk(val width: Float, val height: Float, val spots: Map<String, Spot> = emptyMap(), val rules: DeskRules = DeskRules()) {

    /** How much everything gets smaller on [f]. Only as much as needed so that what fitted there fits here; on a screen lying down, not beyond what a finger can hit. */
    fun shrink(f: Frame): Float {
        val r = minOf(f.width / width, f.height / height)
        if (r >= 0.98f) return 1f
        return r.coerceAtLeast(if ((width < height) == (f.width < f.height)) 0.5f else 0.7f)
    }

    /**
     * Where everything goes on [f]. [sizes] is what each piece measures now, in the order of home. What was arranged keeps its place; what has grown since then
     * (a longer text, larger icons) or came to a smaller screen moves to the nearest free place instead of covering another one; what is new goes near where [wish] says.
     * Where not even that is left, it comes out smaller than it measures: whoever draws it has to make it that much smaller.
     */
    fun settle(f: Frame, sizes: Map<String, Extent>, wish: (String, Map<String, Plot>) -> Plot? = { _, _ -> null }): Map<String, Plot> {
        val area = rules.area(f)
        val by = shrink(f)
        val here = sizes.filterValues { it.w > 0f && it.h > 0f }
        val out = LinkedHashMap<String, Plot>()
        val placed = here.filterKeys { it in spots }
        val target = placed.mapValues { (id, e) -> spots.getValue(id).on(f.width, f.height, by, e, height).inside(area) }
        fun was(id: String) = spots.getValue(id).let { s -> if (s.nw > 0f && s.nh > 0f) s.on(width, height, 1f, Extent(s.nw, s.nh), height) else null }
        fun grew(id: String) = spots.getValue(id).let { s -> s.nw > 0f && (placed.getValue(id).w > s.nw * by + 1.5f || placed.getValue(id).h > s.nh * by + 1.5f) }
        val order = placed.keys.sortedWith(compareBy({ grew(it) }, { !spots.getValue(it).locked }, { target.getValue(it).y }, { target.getValue(it).x }))
        for (id in order) {
            val p = target.getValue(id); val mine = was(id)
            // one that already covered another when it was arranged, or whose size was not known, is there on purpose
            val bad = !rules.overlap && mine != null && out.any { (o, q) -> p.hits(q) && was(o)?.hits(mine) == false }
            out[id] = if (bad) room(p, out.values, area) ?: p else p
        }
        for ((id, e) in here) if (id !in out) {
            val at = (wish(id, out) ?: Plot(area.cx - e.w / 2, area.cy - e.h / 2, e.w, e.h)).copy(w = e.w, h = e.h).inside(area)
            out[id] = nearest(at, out.values, area, rules.gap.toFloat()) ?: room(at, out.values, area) ?: at
        }
        return out
    }

    fun without(id: String) = if (id in spots) copy(spots = spots - id) else this

    /** An app took the place of another one: its place on the desktop too. */
    fun replace(old: (String) -> Boolean, new: String): Desk {
        val gone = spots.keys.filter { it.startsWith(APP) && old(it.removePrefix(APP)) }
        if (gone.isEmpty()) return this
        val s = spots.getValue(gone.first())
        return copy(spots = (spots - gone.toSet()).let { if (APP + new in it) it else it + (APP + new to s) })
    }

    /** One line, without '=' nor line breaks. */
    fun encode(): String = buildString {
        fun b(v: Boolean) = if (v) "1" else "0"
        append("1;").append(width).append(';').append(height).append(';')
        append(listOf(b(rules.grid), rules.step, b(rules.guides), b(rules.overlap), rules.gap, rules.top, rules.bottom, rules.sides, b(rules.edge)).joinToString(","))
        spots.forEach { (id, s) -> append(';').append(listOf(URLEncoder.encode(id, "UTF-8"), s.side.name, s.x, s.y, s.scale, s.w, s.h, b(s.locked), s.name.name, s.nw, s.nh).joinToString(",")) }
    }

    companion object {
        const val APP = "a:"
        const val CLOCK = "clock"
        const val INFO = "info"
        const val COLUMN = "column"
        const val DOCK = "dock"
        const val RAIL = "rail"
        const val LR = "lr:"
        const val WIDGET = "w:"

        /** Null for what is not one: then home is laid out by itself. A piece that cannot be read is left out, and finds a place as if it were new. */
        fun decode(text: String): Desk? = try {
            val p = text.split(';')
            fun num(s: String) = s.toFloat().also { require(it.isFinite()) }
            val w = num(p[1]); val h = num(p[2]); val r = p[3].split(',')
            require(p[0] == "1" && w > 0f && h > 0f)
            val spots = LinkedHashMap<String, Spot>()
            p.drop(4).forEach { l ->
                runCatching {
                    val f = l.split(',')
                    spots[URLDecoder.decode(f[0], "UTF-8")] = Spot(
                        Side.valueOf(f[1]), num(f[2]), num(f[3]), num(f[4]).coerceIn(Spot.MIN, Spot.MAX), num(f[5]).coerceAtLeast(0f), num(f[6]).coerceAtLeast(0f), f[7] == "1",
                        LauncherSettings.enumOr(f[8], NameAt.AUTO), num(f[9]), num(f[10]),
                    )
                }
            }
            Desk(w, h, spots, DeskRules(r[0] == "1", r[1].toInt().coerceIn(8, 48), r[2] == "1", r[3] == "1", r[4].toInt().coerceIn(0, 32), r[5].toInt().coerceIn(0, 200), r[6].toInt().coerceIn(0, 200), r[7].toInt().coerceIn(0, 60), r[8] == "1"))
        } catch (_: Exception) { null }

        /** The place without anything in it that is nearest to [p]. Null if there is none in [area]. */
        fun nearest(p: Plot, others: Collection<Plot>, area: Plot, gap: Float): Plot? = shift(listOf(p), others, area, gap)?.let { p.moved(it.first, it.second) }

        /** The same, and when it does not fit anywhere, a little smaller each time. */
        private fun room(p: Plot, others: Collection<Plot>, area: Plot): Plot? = listOf(1f, 0.85f, 0.7f, 0.55f).firstNotNullOfOrNull { k -> nearest(p.copy(w = p.w * k, h = p.h * k), others, area, 0f) }

        /** The shortest way for all of [group] together to be over nothing. */
        fun shift(group: List<Plot>, others: Collection<Plot>, area: Plot, gap: Float): Pair<Float, Float>? {
            if (group.isEmpty()) return 0f to 0f
            val near = others.toList()
            val x0 = group.minOf { it.x }; val y0 = group.minOf { it.y }; val x1 = group.maxOf { it.right }; val y1 = group.maxOf { it.bottom }
            val dxs = sortedSetOf(0f, area.x - x0, area.right - x1); val dys = sortedSetOf(0f, area.y - y0, area.bottom - y1)
            for (g in group) for (o in near) { dxs += o.right + gap - g.x; dxs += o.x - gap - g.right; dys += o.bottom + gap - g.y; dys += o.y - gap - g.bottom }
            val xs = dxs.filter { x0 + it >= area.x - 0.5f && x1 + it <= area.right + 0.5f }.sortedBy { abs(it) }
            val ys = dys.filter { y0 + it >= area.y - 0.5f && y1 + it <= area.bottom + 0.5f }.sortedBy { abs(it) }
            // a large group only slides along one side: every pair of ways would be too many
            val straight = group.size > 6
            var best = Float.MAX_VALUE; var at: Pair<Float, Float>? = null
            for (dx in xs) {
                if (dx * dx >= best) break
                for (dy in ys) {
                    val d = dx * dx + dy * dy
                    if (d >= best) break
                    if (straight && dx != 0f && dy != 0f) continue
                    if (group.none { g -> val m = g.moved(dx, dy); near.any { m.hits(it, gap) } }) { best = d; at = dx to dy }
                }
            }
            return at
        }

        /** How far the group can really go: never out of [area]. */
        fun hold(group: List<Plot>, dx: Float, dy: Float, area: Plot): Pair<Float, Float> {
            if (group.isEmpty()) return 0f to 0f
            val x0 = group.minOf { it.x }; val y0 = group.minOf { it.y }; val x1 = group.maxOf { it.right }; val y1 = group.maxOf { it.bottom }
            fun one(d: Float, lo: Float, hi: Float) = if (lo > hi) 0f else d.coerceIn(lo, hi)
            return one(dx, area.x - x0, area.right - x1) to one(dy, area.y - y0, area.bottom - y1)
        }

        /** What [m] (the group, as one rectangle) lines up with: the middle of the screen, the margins and the other pieces; otherwise, the grid. */
        fun snap(m: Plot, others: Collection<Plot>, area: Plot, f: Frame, rules: DeskRules, reach: Float = 6f): Snapped {
            class Line(val delta: Float, val at: Float, val from: Float, val to: Float)
            var bx: Line? = null; var by: Line? = null
            fun x(delta: Float, at: Float, o: Plot?) { if (abs(delta) <= reach && abs(delta) < abs(bx?.delta ?: 99f)) bx = Line(delta, at, minOf(m.y, o?.y ?: 0f), maxOf(m.bottom, o?.bottom ?: f.height)) }
            fun y(delta: Float, at: Float, o: Plot?) { if (abs(delta) <= reach && abs(delta) < abs(by?.delta ?: 99f)) by = Line(delta, at, minOf(m.x, o?.x ?: 0f), maxOf(m.right, o?.right ?: f.width)) }
            if (rules.guides) {
                x(f.width / 2 - m.cx, f.width / 2, null); x(area.x - m.x, area.x, null); x(area.right - m.right, area.right, null)
                y(f.height / 2 - m.cy, f.height / 2, null); y(area.y - m.y, area.y, null); y(area.bottom - m.bottom, area.bottom, null)
                for (o in others) {
                    x(o.x - m.x, o.x, o); x(o.right - m.right, o.right, o); x(o.cx - m.cx, o.cx, o); x(o.right + rules.gap - m.x, o.right, o); x(o.x - rules.gap - m.right, o.x, o)
                    y(o.y - m.y, o.y, o); y(o.bottom - m.bottom, o.bottom, o); y(o.cy - m.cy, o.cy, o); y(o.bottom + rules.gap - m.y, o.bottom, o); y(o.y - rules.gap - m.bottom, o.y, o)
                }
            }
            fun grid(v: Float, from: Float) = from + ((v - from) / rules.step).roundToInt() * rules.step - v
            val dx = bx?.delta ?: if (rules.grid) grid(m.x, area.x) else 0f
            val dy = by?.delta ?: if (rules.grid) grid(m.y, area.y) else 0f
            return Snapped(dx, dy, listOfNotNull(bx?.let { Guide(true, it.at, it.from, it.to) }, by?.let { Guide(false, it.at, it.from, it.to) }))
        }

        /** One below the other, in the order that they already have, with the same [gap]. The first one does not move. */
        fun stack(group: Map<String, Plot>, gap: Float): Map<String, Plot> {
            var y = Float.NaN
            return group.entries.sortedWith(compareBy({ it.value.y }, { it.value.x })).associate { (id, p) -> val q = if (y.isNaN()) p else p.copy(y = y); y = q.bottom + gap; id to q }
        }

        /** After the margins change: everything inside, and what that pushed over another piece, out of it. */
        fun fit(all: Map<String, Plot>, area: Plot, overlap: Boolean): Map<String, Plot> {
            val out = LinkedHashMap<String, Plot>()
            for ((id, p) in all.entries.sortedWith(compareBy({ it.value.y }, { it.value.x }))) {
                val q = p.inside(area)
                out[id] = if (!overlap && out.any { (o, r) -> q.hits(r) && !p.hits(all.getValue(o)) }) nearest(q, out.values, area, 0f) ?: q else q
            }
            return out
        }
    }
}
