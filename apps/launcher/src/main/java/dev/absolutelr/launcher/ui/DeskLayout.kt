package dev.absolutelr.launcher.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.launcher.data.Desk
import dev.absolutelr.launcher.data.DeskRules
import dev.absolutelr.launcher.data.Extent
import dev.absolutelr.launcher.data.Frame
import dev.absolutelr.launcher.data.NameAt
import dev.absolutelr.launcher.data.Plot
import dev.absolutelr.launcher.data.Side
import dev.absolutelr.launcher.data.Spot
import kotlin.math.abs
import kotlin.math.roundToInt

/** The screen in dp, with what the bars of the system cover. */
@Composable
internal fun rememberFrame(width: Dp, height: Dp): Frame {
    val d = LocalDensity.current
    val top = with(d) { WindowInsets.statusBars.getTop(d).toDp().value }
    val bottom = with(d) { WindowInsets.navigationBars.getBottom(d).toDp().value }
    return remember(width, height, top, bottom) { Frame(width.value, height.value, top, bottom) }
}

/**
 * Where each piece of the home that lays itself out has ended up. The editor starts from here: when it opens nothing moves, and from then on every piece is on its
 * own. Only a reference to each one is kept, that nobody reads until then.
 */
internal class DeskMap {
    private class Mark(val side: Side, val pad: Dp, val sized: Boolean, val at: LayoutCoordinates)
    private val marks = HashMap<String, Mark>()
    var scroll: ScrollState? = null

    /** [side]: which side of the piece is the one that has to stay. [pad]: the air that it has around on the free desktop. [sized]: its width and height are its own. */
    fun mark(id: String, side: Side = Side.LEFT, pad: Dp = 0.dp, sized: Boolean = false): Modifier = Modifier.onPlaced { marks[id] = Mark(side, pad, sized, it) }

    /** The desktop as it is on screen. What is cut by an edge, because there is more than fits, stays out: it will find a place. */
    fun read(f: Frame, d: Density, rail: Pair<Side, Float>?): Desk = with(d) {
        val area = DeskRules().area(f); val spots = LinkedHashMap<String, Spot>()
        marks.forEach { (id, m) ->
            if (!m.at.isAttached) return@forEach
            val p = m.at.positionInRoot(); val x = p.x.toDp().value; val y = p.y.toDp().value; val w = m.at.size.width.toDp().value; val h = m.at.size.height.toDp().value; val pad = m.pad.value
            if (w <= 0f || h <= 0f || y + h > area.bottom + 1f || y < area.y - 1f) return@forEach
            val at = when (m.side) { Side.LEFT -> x - pad; Side.CENTER -> x + w / 2 - f.width / 2; Side.RIGHT -> f.width - x - w - pad }
            spots[id] = Spot(m.side, at, y - pad, w = if (m.sized) w else 0f, h = if (m.sized) h else 0f)
        }
        rail?.let { (side, y) -> spots[Desk.RAIL] = Spot(side, 0f, y) }
        Desk(f.width, f.height, spots)
    }
}

/** One piece of the free desktop. [size]: the usual measure of the ones that have it of their own. [draw] receives how the person wants the name of an app. */
internal class DeskPiece(val id: String, val name: String, val grip: Grip = Grip.SCALE, val size: Extent = Extent(0f, 0f), val draw: @Composable (NameAt) -> Unit)

/** The last answer of [Desk.settle]: it is only asked again when something that it depends on changes. */
private class Settled {
    private var desk: Desk? = null; private var frame: Frame? = null; private var sizes: Map<String, Extent>? = null
    var plots: Map<String, Plot> = emptyMap(); private set
    fun of(d: Desk, f: Frame, s: Map<String, Extent>, wish: (String, Map<String, Plot>) -> Plot?): Map<String, Plot> {
        if (d != desk || f != frame || s != sizes) { plots = d.settle(f, s, wish); desk = d; frame = f; sizes = s }
        return plots
    }
}

/**
 * The desktop that the person arranged: each piece with its own size, in its own place. At rest it costs the same as the other one: everything is measured and
 * placed once. With [editor], the places are the ones of the editor.
 */
@Composable
internal fun DeskLayout(
    pieces: List<DeskPiece>, desk: Desk, frame: Frame, editor: DeskEditor?, wish: (String, Map<String, Plot>) -> Plot?, modifier: Modifier = Modifier,
    /** Where one of them ended up, for who draws it from outside. */
    onPlace: ((String, Plot) -> Unit)? = null,
    /** What was not in [desk] has a place now. */
    onFound: ((Map<String, Spot>) -> Unit)? = null,
) {
    val d = LocalDensity.current
    val presence = LocalPresence.current
    val by = desk.shrink(frame)
    val memory = remember { Settled() }
    var found by remember { mutableStateOf<Map<String, Spot>>(emptyMap()) }
    if (editor != null) {
        SideEffect { val now = pieces.associate { it.id to (it.name to it.grip) }; if (editor.pieces != now) editor.pieces = now }
        LaunchedEffect(editor, frame) { editor.on(frame) }
    }
    if (onFound != null) LaunchedEffect(found) { if (found.isNotEmpty()) onFound(found) }
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            pieces.forEachIndexed { i, p ->
                key(p.id) {
                    val item = editor?.items?.get(p.id); val spot = desk.spots[p.id]
                    val scale = item?.scale ?: ((spot?.scale ?: 1f) * by)
                    // a widget is not drawn by us: it is given more or less room, and it decides
                    val inner = if (p.grip == Grip.BOX) d else remember(d, scale) { Density(d.density * scale, d.fontScale) }
                    Box(if (editor == null) Modifier.arrive(i, presence, flat = p.id != Desk.COLUMN) else Modifier.spoken(p, editor)) {
                        CompositionLocalProvider(LocalDensity provides inner) { p.draw(item?.name ?: spot?.name ?: NameAt.AUTO) }
                    }
                }
            }
        },
    ) { ms, c ->
        val k = d.density
        val sizes = LinkedHashMap<String, Extent>()
        val all = ms.mapIndexed { i, m ->
            val p = pieces[i]; val item = editor?.items?.get(p.id); val spot = desk.spots[p.id]
            val scale = item?.scale ?: ((spot?.scale ?: 1f) * by)
            fun own(a: Float?, b: Float?, usual: Float) = ((a ?: b ?: 0f).takeIf { it > 0f } ?: usual) * scale * k
            val w = own(item?.w, spot?.w, p.size.w).roundToInt().coerceIn(1, maxOf(1, c.maxWidth))
            val h = own(item?.h, spot?.h, p.size.h).roundToInt().coerceIn(1, maxOf(1, c.maxHeight))
            m.measure(when (p.grip) { Grip.SCALE -> Constraints(); Grip.WIDTH -> Constraints.fixedWidth(w); Grip.BOX -> Constraints.fixed(w, h) }).also { sizes[p.id] = Extent(it.width / k, it.height / k) }
        }
        val plots: Map<String, Plot> = if (editor != null) { editor.take(frame, sizes, wish); emptyMap() } else memory.of(desk, frame, sizes, wish)
        // on the screen where it was arranged: on another one, these places would not be the ones of there
        if (onFound != null && by == 1f && abs(desk.width - frame.width) < 0.5f && abs(desk.height - frame.height) < 0.5f) {
            val news = plots.filterKeys { it !in desk.spots }.mapValues { (id, p) -> val e = sizes.getValue(id); val (s, x) = Spot.of(p, frame.width); Spot(s, x, p.y, (p.w / e.w).coerceIn(Spot.MIN, 1f), nw = p.w, nh = p.h) }
            if (news != found) found = news
        }
        layout(c.maxWidth, c.maxHeight) {
            all.forEachIndexed { i, p ->
                if (p.width == 0 || p.height == 0) return@forEachIndexed
                val id = pieces[i].id
                if (editor != null) {
                    val at = editor.items[id] ?: return@forEachIndexed
                    p.placeWithLayer((at.x * k).roundToInt(), (at.y * k).roundToInt()) {
                        if (id in editor.moving) { translationX = editor.shift.x * k; translationY = editor.shift.y * k }
                        if (id == editor.sizing) { transformOrigin = TransformOrigin(0f, 0f); scaleX = editor.ratio; scaleY = editor.ratio }
                    }
                } else {
                    val at = plots[id] ?: return@forEachIndexed
                    onPlace?.invoke(id, at)
                    val fit = at.w * k / p.width
                    if (fit > 0.99f) p.place((at.x * k).roundToInt(), (at.y * k).roundToInt())
                    else p.placeWithLayer((at.x * k).roundToInt(), (at.y * k).roundToInt()) { transformOrigin = TransformOrigin(0f, 0f); scaleX = fit; scaleY = fit }
                }
            }
        }
    }
}

/** What a screen reader says of a piece that is being arranged, and everything that can be done with it without dragging. */
private fun Modifier.spoken(p: DeskPiece, e: DeskEditor): Modifier = clearAndSetSemantics {
    contentDescription = "Mover ${p.name}"
    selected = p.id in e.selected
    stateDescription = if (e.items[p.id]?.locked == true) "Bloqueado" else "Libre"
    fun act(label: String, what: () -> Unit) = CustomAccessibilityAction(label) { if (e.selected != setOf(p.id)) e.choose(p.id); what(); true }
    customActions = listOf(
        act("Elegir") { }, act("Subir") { e.nudge(0f, -8f) }, act("Bajar") { e.nudge(0f, 8f) }, act("A la izquierda") { e.nudge(-8f, 0f) }, act("A la derecha") { e.nudge(8f, 0f) },
        act("Agrandar") { e.grow(1) }, act("Achicar") { e.grow(-1) }, act("Bloquear o desbloquear") { e.lock() },
    )
}
