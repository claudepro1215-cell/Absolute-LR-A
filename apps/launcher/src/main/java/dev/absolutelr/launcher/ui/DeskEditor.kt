package dev.absolutelr.launcher.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import dev.absolutelr.launcher.data.Desk
import dev.absolutelr.launcher.data.DeskRules
import dev.absolutelr.launcher.data.Extent
import dev.absolutelr.launcher.data.Frame
import dev.absolutelr.launcher.data.Guide
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.NameAt
import dev.absolutelr.launcher.data.Plot
import dev.absolutelr.launcher.data.Side
import dev.absolutelr.launcher.data.Spot
import kotlin.math.abs

/** One piece while it is being arranged: its upper left corner, in dp of this screen, and how it is. */
@Immutable
internal data class Item(val x: Float, val y: Float, val scale: Float = 1f, val w: Float = 0f, val h: Float = 0f, val locked: Boolean = false, val name: NameAt = NameAt.AUTO)

/** How a piece takes another size: all of it, only its width, or width and height. */
internal enum class Grip { SCALE, WIDTH, BOX }

/** What there was before the editor opened: cancelling goes back to exactly this. */
internal class Before(val layout: HomeLayout, val settings: LauncherSettings, val widgets: List<Int> = emptyList())

/**
 * The desktop while it is being arranged. Nothing of this is saved until the person says so. Everything that moves with the finger ([shift], [ratio]) is read
 * while drawing or placing: no piece is composed again until it is let go.
 */
@Stable
internal class DeskEditor(from: Desk, val before: Before, select: String? = null) {
    /** Where the first measure starts from. */
    var source by mutableStateOf(from); private set
    var rules by mutableStateOf(from.rules); private set
    val items = mutableStateMapOf<String, Item>()
    /** What each one measures now, with its scale. */
    val extents = mutableStateMapOf<String, Extent>()
    /** What there is on the desktop, in its order: id → how it is called and how it is resized. */
    var pieces by mutableStateOf<Map<String, Pair<String, Grip>>>(emptyMap())
    var frame by mutableStateOf<Frame?>(null); private set
    var ready by mutableStateOf(false); private set
    var selected by mutableStateOf(setOfNotNull(select)); private set

    var moving by mutableStateOf(emptySet<String>()); private set
    var shift by mutableStateOf(Offset.Zero); private set
    var guides by mutableStateOf(emptyList<Guide>()); private set
    /** The one that is changing its size, by how much, and its new measures if it has its own. */
    var sizing by mutableStateOf<String?>(null); private set
    var ratio by mutableFloatStateOf(1f); private set
    /** What the editor has to say about the last thing that was done. */
    var note by mutableStateOf<String?>(null)

    private class Step(val items: Map<String, Item>, val rules: DeskRules)
    private val past = ArrayDeque<Step>()
    private val future = ArrayDeque<Step>()
    private var start: Step? = null
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    val area: Plot get() = rules.area(frame ?: Frame(source.width, source.height))
    val changed: Boolean get() = start?.let { s -> s.rules != rules || s.items.filterKeys { it in pieces } != items.filterKeys { it in pieces } } ?: false

    fun title(id: String) = pieces[id]?.first ?: ""
    fun plot(id: String): Plot? { val i = items[id] ?: return null; val e = extents[id] ?: return null; return if (id in pieces && e.w > 0f && e.h > 0f) Plot(i.x, i.y, e.w, e.h) else null }
    /** Where it is seen right now, with the finger on it. */
    fun seen(id: String): Plot? = plot(id)?.let { p -> if (id in moving) p.moved(shift.x, shift.y) else if (id == sizing) p.copy(w = p.w * ratio, h = p.h * ratio) else p }
    private fun others(but: Set<String>) = pieces.keys.filter { it !in but }.mapNotNull { id -> plot(id)?.let { id to it } }.toMap()

    // ------------------------------------------------------------------ measuring

    /** The screen changed its size: what is arranged so far goes on from there. */
    fun on(f: Frame) {
        val old = frame
        if (old == f) return
        if (old != null && ready) { source = toDesk(); items.clear(); extents.clear(); ready = false; past.clear(); future.clear(); stacks() }
        frame = f
    }

    /** Called while measuring: the first time, everything takes its place; later, whatever has appeared since then. */
    fun take(f: Frame, sizes: Map<String, Extent>, wish: (String, Map<String, Plot>) -> Plot?) {
        if (frame != f) { if (frame != null) return; frame = f }
        sizes.forEach { (id, e) -> if (extents[id] != e) extents[id] = e }
        if (ready && sizes.none { (id, e) -> id !in items && e.w > 0f }) return
        val desk = if (ready) toDesk() else source
        val by = if (ready) 1f else desk.shrink(f)
        val fresh = HashMap<String, Item>()
        desk.settle(f, sizes, wish).forEach { (id, p) ->
            if (id in items) return@forEach
            val s = desk.spots[id]
            fresh[id] = Item(p.x, p.y, ((s?.scale ?: 1f) * by * p.w / sizes.getValue(id).w).coerceIn(Spot.MIN * 0.5f, Spot.MAX), s?.w ?: 0f, s?.h ?: 0f, s?.locked ?: false, s?.name ?: NameAt.AUTO)
        }
        items.putAll(fresh)
        if (!ready) { ready = true; if (start == null) start = Step(items.toMap(), rules); return }
        // what already had its place and only took a moment to be seen (the battery is read after the first frame) is not a change, nor something new to look at
        val late = fresh.filterKeys { it in source.spots || it == Desk.INFO }
        start = start?.let { Step(late + it.items, it.rules) }
        val news = fresh.keys - late.keys
        if (news.isNotEmpty() && sizing == null && moving.isEmpty()) selected = news
    }

    fun toDesk(): Desk {
        val f = frame ?: return source
        val spots = LinkedHashMap<String, Spot>()
        // what is not here now (an app being updated, something turned off in the settings) keeps its place for when it comes back
        if (source.width == f.width && source.height == f.height) spots.putAll(source.spots.filterKeys { it !in items })
        items.forEach { (id, i) ->
            val e = extents[id] ?: return@forEach
            val (side, x) = Spot.of(Plot(i.x, i.y, e.w, e.h), f.width)
            spots[id] = Spot(side, x, i.y, i.scale, i.w, i.h, i.locked, i.name, e.w, e.h)
        }
        return Desk(f.width, f.height, spots, rules)
    }

    /** It is no longer on the desktop. */
    fun lose(id: String) { items.remove(id); extents.remove(id); source = source.without(id); selected = selected - id }

    // ------------------------------------------------------------------ going back

    private fun stacks() { canUndo = past.isNotEmpty(); canRedo = future.isNotEmpty() }
    private fun remember() { past.addLast(Step(items.toMap(), rules)); if (past.size > 60) past.removeFirst(); future.clear(); marginsFrom = null; stacks() }
    /** What was remembered turned out to change nothing. */
    private fun forget() { if (past.isNotEmpty()) past.removeLast(); stacks() }
    private fun put(s: Step) { items.keys.filter { it in s.items }.forEach { items[it] = s.items.getValue(it) }; rules = s.rules; marginsFrom = null; note = null; stacks() }
    fun undo() { val s = past.removeLastOrNull() ?: return; future.addLast(Step(items.toMap(), rules)); put(s) }
    fun redo() { val s = future.removeLastOrNull() ?: return; past.addLast(Step(items.toMap(), rules)); put(s) }

    // ------------------------------------------------------------------ choosing

    /** The one under the finger: the chosen ones first, and then the smallest, so that what is over a large one can be reached. */
    fun at(x: Float, y: Float): String? = pieces.keys.filter { plot(it)?.has(x, y, 6f) == true }.minWithOrNull(compareBy({ it !in selected }, { plot(it)!!.let { p -> p.w * p.h } }))
    fun choose(id: String?) { selected = setOfNotNull(id); note = null }
    fun toggle(id: String) { selected = if (id in selected && selected.size > 1) selected - id else selected + id; note = null }
    fun all() { val u = pieces.keys.filter { plot(it) != null && items[it]?.locked != true }.toSet(); selected = if (selected == u) emptySet() else u; note = null }
    private fun free(ids: Collection<String>) = ids.filter { items[it]?.locked == false && plot(it) != null }.toSet()

    // ------------------------------------------------------------------ moving

    fun grab(id: String): Boolean {
        if (items[id]?.locked == true) { selected = setOf(id); note = "${title(id)} está bloqueado"; return false }
        if (id !in selected) selected = setOf(id)
        note = null; moving = free(selected); shift = Offset.Zero
        return moving.isNotEmpty()
    }

    /** The finger is [dx], [dy] away from where it started. Returns true when it has just lined up with something. */
    fun drag(dx: Float, dy: Float): Boolean {
        val f = frame ?: return false
        val group = moving.mapNotNull(::plot); if (group.isEmpty()) return false
        val a = area
        val (x, y) = Desk.hold(group, dx, dy, a)
        val u = Plot(group.minOf { it.x }, group.minOf { it.y }, 0f, 0f).let { p -> p.copy(w = group.maxOf { it.right } - p.x, h = group.maxOf { it.bottom } - p.y) }
        val s = Desk.snap(u.moved(x, y), others(moving).values, a, f, rules)
        val (nx, ny) = Desk.hold(group, x + s.dx, y + s.dy, a)
        val lined = s.guides.filter { g -> if (g.vertical) abs(nx - x - s.dx) < 0.1f else abs(ny - y - s.dy) < 0.1f }
        val news = lined.any { g -> guides.none { it.vertical == g.vertical && it.at == g.at } }
        shift = Offset(nx, ny); guides = lined
        return news
    }

    /** Let go. On top of another piece, it goes to the nearest free place, unless overlapping is allowed. */
    fun drop() {
        val ids = moving; val by = shift
        guides = emptyList()
        if (ids.isNotEmpty() && by != Offset.Zero) {
            val group = ids.associateWith { plot(it)!!.moved(by.x, by.y) }
            val rest = others(ids)
            var extra: Pair<Float, Float>? = 0f to 0f
            if (!rules.overlap) rest.entries.firstOrNull { (_, r) -> group.values.any { it.hits(r, rules.gap.toFloat()) } }?.key?.let { over ->
                extra = Desk.shift(group.values.toList(), rest.values, area, rules.gap.toFloat()) ?: Desk.shift(group.values.toList(), rest.values, area, 0f)
                note = if (extra == null) "Ahí no hay lugar libre" else "Lo corrí para no tapar ${title(over)}"
            }
            extra?.let { e -> remember(); group.forEach { (id, p) -> items[id] = items.getValue(id).copy(x = p.x + e.first, y = p.y + e.second) } }
        }
        moving = emptySet(); shift = Offset.Zero
    }

    /** A little to one side: for the last millimetre, and for whoever does not drag. */
    fun nudge(dx: Float, dy: Float) {
        val ids = free(selected); if (ids.isEmpty()) { if (selected.isNotEmpty()) note = "Está bloqueado"; return }
        val now = ids.associateWith { plot(it)!! }
        val (x, y) = Desk.hold(now.values.toList(), dx, dy, area)
        if (x == 0f && y == 0f) { note = "Llegó al borde"; return }
        val next = now.mapValues { it.value.moved(x, y) }; val rest = others(ids)
        if (!rules.overlap) rest.entries.firstOrNull { (_, r) -> next.any { (id, p) -> p.hits(r) && !now.getValue(id).hits(r) } }?.let { note = "Choca con ${title(it.key)}"; return }
        note = null; remember(); next.forEach { (id, p) -> items[id] = items.getValue(id).copy(x = p.x, y = p.y) }
    }

    // ------------------------------------------------------------------ size

    fun hold(id: String): Boolean {
        if (items[id]?.locked != false || plot(id) == null) { note = "${title(id)} está bloqueado"; return false }
        note = null; remember(); sizing = id; ratio = 1f; held = plot(id)!!; heldItem = items.getValue(id)
        return true
    }
    private var held = Plot(0f, 0f, 1f, 1f)
    private var heldItem = Item(0f, 0f)

    fun stretch(dx: Float, dy: Float) {
        val id = sizing ?: return; val p = held; val i = heldItem; val a = area
        when (pieces[id]?.second) {
            Grip.WIDTH -> items[id] = i.copy(w = (p.w + dx).coerceIn(minOf(90f * i.scale, p.w), maxOf(p.w, a.right - p.x)) / i.scale)
            Grip.BOX -> items[id] = i.copy(w = (p.w + dx).coerceIn(56f, maxOf(56f, a.right - p.x)) / i.scale, h = (p.h + dy).coerceIn(48f, maxOf(48f, a.bottom - p.y)) / i.scale)
            else -> {
                val most = minOf(Spot.MAX / i.scale, maxOf(1f, (a.right - p.x) / p.w), maxOf(1f, (a.bottom - p.y) / p.h))
                val r = ((p.w + dx + p.h + dy) / (p.w + p.h)).coerceIn(minOf(1f, Spot.MIN / i.scale), most)
                ratio = if (abs(r * i.scale - 1f) < 0.04f && 1f / i.scale <= most) 1f / i.scale else r
            }
        }
    }

    fun release() {
        val id = sizing ?: return
        val e = extents[id]!!
        val whole = pieces[id]?.second == Grip.SCALE || pieces[id]?.second == null
        val next = Plot(held.x, held.y, if (whole) held.w * ratio else e.w, if (whole) held.h * ratio else e.h)
        val scale = heldItem.scale * if (whole) ratio else 1f
        sizing = null; val r = ratio; ratio = 1f
        if (whole && r == 1f || !whole && next == held) { items[id] = heldItem; forget(); return }
        val at = fitted(id, next, held)
        if (at == null) { items[id] = heldItem; note = "No entra de ese tamaño sin tapar otro elemento"; forget(); return }
        items[id] = items.getValue(id).copy(x = at.x, y = at.y, scale = scale)
        if (whole) extents[id] = Extent(at.w, at.h) // it is measured again in this same frame; until then, this is what it is going to be
    }

    /** Where [id] goes with its new size. Null if there is no room for it. */
    private fun fitted(id: String, next: Plot, was: Plot): Plot? {
        val rest = others(setOf(id)); val inside = next.inside(area)
        if (rules.overlap || rest.values.none { inside.hits(it) && !was.hits(it) }) return inside
        return Desk.nearest(inside, rest.values, area, 0f)
    }

    /** Larger or smaller by steps of 5 %. */
    fun grow(steps: Int) {
        val ids = free(selected); if (ids.isEmpty()) { if (selected.isNotEmpty()) note = "Está bloqueado"; return }
        val was = items.toMap(); val old = extents.toMap()
        remember()
        for (id in ids) {
            val i = items.getValue(id); val p = plot(id) ?: continue
            val to = (Math.round(i.scale * 20f) + steps).div(20f).coerceIn(Spot.MIN, Spot.MAX); val k = to / i.scale
            val at = if (to == i.scale || p.w * k > area.w + 0.5f || p.h * k > area.h + 0.5f) null else fitted(id, Plot(p.x, p.y, p.w * k, p.h * k), p)
            if (at == null) {
                items.putAll(was); extents.putAll(old); forget()
                note = if (to == i.scale) (if (steps > 0) "Es el tamaño más grande" else "Es el tamaño más chico") else "No entra más grande sin tapar otro elemento"
                return
            }
            items[id] = i.copy(x = at.x, y = at.y, scale = to); extents[id] = Extent(at.w, at.h)
        }
        note = null
    }

    // ------------------------------------------------------------------ the rest of the tools

    fun lock() { val ids = selected.filter { it in items }; if (ids.isEmpty()) return; remember(); val on = ids.any { items[it]?.locked == false }; ids.forEach { items[it] = items.getValue(it).copy(locked = on) }; note = null }
    val locked: Boolean get() = selected.isNotEmpty() && selected.all { items[it]?.locked == true }
    fun name(id: String, at: NameAt) { val i = items[id] ?: return; if (i.name == at) return; remember(); items[id] = i.copy(name = at) }

    /** All the chosen ones at the same distance, one below the other. */
    fun space(gap: Int) {
        val ids = free(selected); if (ids.size < 2) return
        val now = ids.associateWith { plot(it)!! }; val next = Desk.stack(now, gap.toFloat())
        val over = next.values.maxOf { it.bottom } - area.bottom
        if (over > 0.5f) { note = "No entran con esa separación"; return }
        commit(next, ids)
    }
    /** The separation that they have now. Null if they are not one below the other: then it would mean nothing. */
    fun spacing(): Int? {
        val gaps = free(selected).mapNotNull(::plot).sortedBy { it.y }.zipWithNext { a, b -> b.y - a.bottom }
        return if (gaps.isEmpty() || gaps.any { it < -0.75f }) null else Math.round(gaps.average().toFloat())
    }

    fun line(side: Side) {
        val ids = free(selected); if (ids.isEmpty()) return
        val now = ids.associateWith { plot(it)!! }; val a = area
        // one alone, with the screen; several, among themselves
        val l = if (ids.size == 1) a.x else now.values.minOf { it.x }; val r = if (ids.size == 1) a.right else now.values.maxOf { it.right }
        commit(now.mapValues { (_, p) -> p.copy(x = when (side) { Side.LEFT -> l; Side.CENTER -> (l + r) / 2 - p.w / 2; Side.RIGHT -> r - p.w }) }, ids)
    }

    private fun commit(next: Map<String, Plot>, ids: Set<String>) {
        val rest = others(ids)
        if (!rules.overlap) {
            rest.entries.firstOrNull { (_, r) -> next.any { (id, p) -> p.hits(r) && plot(id)?.hits(r) != true } }?.let { note = "Choca con ${title(it.key)}"; return }
            val l = next.values.toList(); val was = next.keys.map { plot(it)!! }
            for (i in l.indices) for (j in 0 until i) if (l[i].hits(l[j]) && !was[i].hits(was[j])) { note = "Quedarían uno encima del otro"; return }
        }
        note = null; remember(); next.forEach { (id, p) -> items[id] = items.getValue(id).copy(x = p.x, y = p.y) }
    }

    /** The places before the margins began to change: making one larger and then smaller again leaves everything where it was. */
    private var marginsFrom: Map<String, Pair<Plot, Item>>? = null
    fun rule(change: (DeskRules) -> DeskRules) {
        val next = change(rules); if (next == rules) return
        val f = frame
        if (f != null && next.area(f) != rules.area(f)) {
            val from = marginsFrom ?: run { remember(); others(emptySet()).mapValues { (id, p) -> p to items.getValue(id) } }
            rules = next; marginsFrom = from
            val a = next.area(f)
            // what has a width of its own and is wider than what is left takes what is left
            val sized = from.mapValues { (id, v) -> val g = pieces[id]?.second; v.first.let { p -> if (g == Grip.SCALE || g == null) p else p.copy(w = minOf(p.w, a.w), h = if (g == Grip.BOX) minOf(p.h, a.h) else p.h) } }
            Desk.fit(sized, a, next.overlap).forEach { (id, p) ->
                val (was, i) = from.getValue(id)
                if (!i.locked) items[id] = i.copy(x = p.x, y = p.y, w = if (p.w < was.w) p.w / i.scale else i.w, h = if (p.h < was.h) p.h / i.scale else i.h)
            }
        } else { val from = marginsFrom; if (from == null) remember(); rules = next; marginsFrom = from }
        note = null
    }
}
