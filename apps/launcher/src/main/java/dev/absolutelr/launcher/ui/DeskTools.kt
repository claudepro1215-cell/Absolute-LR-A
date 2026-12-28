package dev.absolutelr.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.data.Frame
import dev.absolutelr.launcher.data.Plot
import dev.absolutelr.launcher.data.Side
import kotlin.math.roundToInt

/** How far from the corner a finger still takes the handle, in dp. */
private const val HANDLE = 22f

private fun DeskEditor.handle(): Pair<String, Offset>? = selected.singleOrNull()?.takeIf { items[it]?.locked == false }?.let { id -> seen(id)?.let { id to Offset(it.right, it.bottom) } }

/**
 * Over the desktop, while it is being arranged: it takes every touch, so that nothing opens by accident, and draws what helps. Black, a white ring around what is
 * chosen, and very little else. All of it is one drawing: following the finger does not compose anything.
 */
@Composable
internal fun DeskSurface(editor: DeskEditor, frame: Frame) {
    val haptics = LocalHapticFeedback.current
    val feel by rememberUpdatedState(LocalFeel.current.haptics)
    val light = Lr.colors.accent
    val warm = Lr.colors.warning
    fun tick(strong: Boolean = false) { if (feel) haptics.performHapticFeedback(if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove) }
    Canvas(
        // a piece that is by the edge has to be taken without the gesture of going back getting in the way. Android lets a home exclude all of it
        Modifier.fillMaxSize().systemGestureExclusion().pointerInput(editor) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                val k = density
                val x = down.position.x / k; val y = down.position.y / k
                val corner = editor.handle()?.takeIf { (_, c) -> (c - Offset(x, y)).getDistance() <= HANDLE }
                val under = if (corner == null) editor.at(x, y) else null
                if (corner != null) {
                    if (editor.hold(corner.first)) { tick(); try { follow(down, editor::stretch) } finally { editor.release() } } else follow(down) { _, _ -> }
                    return@awaitEachGesture
                }
                // true: it began to move; false: it was lifted; null: held down
                val what = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var r: Boolean? = null
                    while (r == null) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) r = false else if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) r = true
                        c?.consume()
                    }
                    r
                }
                when {
                    under == null -> if (what == false) editor.choose(null) else follow(down) { _, _ -> }
                    what == false -> editor.choose(under)
                    else -> {
                        if (what == null) { tick(true); if (editor.selected.isEmpty() || editor.selected == setOf(under)) editor.choose(under) else editor.toggle(under) }
                        if (what == null && under !in editor.selected) follow(down) { _, _ -> }
                        else {
                            var held = false; var refused = false
                            try {
                                follow(down) { dx, dy ->
                                    if (!held && !refused && (what == true || Offset(dx, dy).getDistance() * k > viewConfiguration.touchSlop)) { held = editor.grab(under); refused = !held }
                                    if (held && editor.drag(dx, dy)) tick()
                                }
                            } finally { if (held) editor.drop() }
                        }
                    }
                }
            }
        },
    ) {
        val k = density; val a = editor.area
        if (editor.rules.grid) grid(a, editor.rules.step, light)
        if (editor.rules.top > 0 || editor.rules.bottom > 0 || editor.rules.sides > 0)
            drawRoundRect(light.copy(alpha = 0.28f), Offset(a.x * k, a.y * k), Size(a.w * k, a.h * k), CornerRadius(14 * k), Stroke(k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * k, 6 * k))))
        for (id in editor.pieces.keys) {
            val p = editor.seen(id) ?: continue
            val on = id in editor.selected; val locked = editor.items[id]?.locked == true
            ring(p, on, light)
            if (locked) padlock(p, if (on) light else light.copy(alpha = 0.7f))
        }
        for (g in editor.guides) {
            val from = (g.from - 10) * k; val to = (g.to + 10) * k; val at = g.at * k
            val s = if (g.vertical) Offset(at, from) else Offset(from, at); val e = if (g.vertical) Offset(at, to) else Offset(to, at)
            drawLine(light.copy(alpha = 0.18f), s, e, 4 * k, StrokeCap.Round); drawLine(Color.White.copy(alpha = 0.95f), s, e, k)
        }
        // while it is over another one, that one says so
        if (editor.moving.isNotEmpty() && !editor.rules.overlap) {
            val m = editor.moving.mapNotNull(editor::seen)
            editor.pieces.keys.filter { it !in editor.moving }.mapNotNull(editor::seen).filter { r -> m.any { it.hits(r) } }.forEach { r -> outline(r, warm.copy(alpha = 0.9f), 1.5f) }
        }
        editor.handle()?.let { (_, c) ->
            // a hole: black, with its ring
            val at = Offset(c.x.coerceIn(8f, frame.width - 8f) * k, c.y.coerceIn(8f, frame.height - 8f) * k)
            drawCircle(light.copy(alpha = 0.16f), 13 * k, at); drawCircle(Color.Black, 8 * k, at); drawCircle(Color.White, 8 * k, at, style = Stroke(2 * k))
        }
    }
}

/** Follows the finger until it leaves the screen, and says how far it is from where it came down, in dp. */
private suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, each: (Float, Float) -> Unit) {
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        val m = c.position - down.position
        c.consume()
        each(m.x / density, m.y / density)
        if (!c.pressed) break
    }
}

private fun DrawScope.outline(p: Plot, color: Color, width: Float, out: Float = 4f) {
    val k = density; val r = minOf(p.w, p.h) / 2 + out
    drawRoundRect(color, Offset((p.x - out) * k, (p.y - out) * k), Size((p.w + 2 * out) * k, (p.h + 2 * out) * k), CornerRadius(minOf(r, 20f) * k), Stroke(width * k))
}

private fun DrawScope.ring(p: Plot, on: Boolean, light: Color) {
    if (!on) { outline(p, light.copy(alpha = 0.22f), 0.75f); return }
    outline(p, light.copy(alpha = 0.07f), 9f); outline(p, light.copy(alpha = 0.16f), 4f); outline(p, Color.White, 1.5f)
}

private fun DrawScope.padlock(p: Plot, color: Color) {
    val k = density; val x = (p.right.coerceAtMost(size.width / k - 4) - 5) * k; val y = (p.y - 3) * k
    drawCircle(Color.Black, 9 * k, Offset(x, y)); drawCircle(color.copy(alpha = 0.5f), 9 * k, Offset(x, y), style = Stroke(0.75f * k))
    drawRoundRect(color, Offset(x - 3.6f * k, y - 0.8f * k), Size(7.2f * k, 5.2f * k), CornerRadius(1.4f * k))
    drawArc(color, 180f, 180f, false, Offset(x - 2.3f * k, y - 4.4f * k), Size(4.6f * k, 6f * k), style = Stroke(1.2f * k))
}

private fun DrawScope.grid(a: Plot, step: Int, light: Color) {
    val k = density; val dots = ArrayList<Offset>()
    var y = a.y
    while (y <= a.bottom + 0.5f) { var x = a.x; while (x <= a.right + 0.5f) { dots += Offset(x * k, y * k); x += step }; y += step }
    drawPoints(dots, PointMode.Points, light.copy(alpha = 0.32f), 1.6f * k, StrokeCap.Round)
}

// ---------------------------------------------------------------------------- the tools

internal class ToolActions(val save: () -> Unit, val cancel: () -> Unit, val edit: (String) -> Unit, val add: () -> Unit, val original: () -> Unit, /** Which ones have something to edit. */ val editable: (String) -> Boolean)

/**
 * The tools, on a piece of dark glass that stays out of the way: it goes to the side where it covers less, and fades while something is being moved.
 */
@Composable
internal fun DeskTools(editor: DeskEditor, frame: Frame, actions: ToolActions) {
    val k = LocalDensity.current.density
    val motion = LocalMotion.current
    var height by remember { mutableIntStateOf(0) }
    var margins by remember { mutableStateOf(false) }
    // null until something is known of where things are: then, the side with less under it
    var top by remember { mutableStateOf<Boolean?>(null) }
    fun covered(up: Boolean): Float {
        val h = height / k; val y = if (up) frame.top + 8 else frame.height - frame.bottom - 8 - h; val me = Plot(0f, y, frame.width, h)
        fun under(id: String) = editor.plot(id)?.let { p -> (minOf(p.bottom, me.bottom) - maxOf(p.y, me.y)).coerceAtLeast(0f) * p.w } ?: 0f
        return editor.pieces.keys.sumOf { id -> (under(id) * if (id in editor.selected) 50f else 1f).toDouble() }.toFloat()
    }
    LaunchedEffect(editor.selected, editor.moving.isEmpty(), editor.ready, height) {
        if (!editor.ready || height == 0 || editor.moving.isNotEmpty()) return@LaunchedEffect
        val up = covered(true); val down = covered(false)
        val now = top
        // what is chosen has to be seen; otherwise it does not go from one side to the other without need
        if (now == null) top = up <= down else if (editor.selected.isNotEmpty() && (if (now) up > down else down > up) && editor.selected.any { id -> val p = editor.plot(id); val h = height / k; p != null && (if (now) p.y < frame.top + 12 + h else p.bottom > frame.height - frame.bottom - 12 - h) }) top = !now
    }
    val place by animateFloatAsState(if (top != false) 0f else 1f, motion.panel(), label = "tools")
    val busy = editor.moving.isNotEmpty() || editor.sizing != null
    val there by animateFloatAsState(if (busy) 0.12f else if (top == null) 0f else 1f, motion.quick(), label = "toolsLight")
    Box(
        Modifier.layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, minHeight = 0)); if (height != p.height) height = p.height
            val y0 = ((frame.top + 8) * k); val y1 = c.maxHeight - (frame.bottom + 8) * k - p.height
            layout(c.maxWidth, c.maxHeight) { p.placeWithLayer((c.maxWidth - p.width) / 2, (y0 + (y1 - y0) * place).roundToInt()) { alpha = there } }
        },
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.padding(horizontal = 10.dp).widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(Color(0xF2050506))
                .border(0.75.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.55f), 0.3f to Color.White.copy(alpha = 0.16f), 1f to Color.White.copy(alpha = 0.07f)), shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .then(if (motion.reduced) Modifier else Modifier.animateContentSize(motion.panel()))
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LrButton("Cancelar", actions.cancel, style = LrButtonStyle.Quiet)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    LrText(headline(editor), style = Lr.type.label, maxLines = 1, textAlign = TextAlign.Center)
                    LrText(detail(editor), style = Lr.type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp), color = if (editor.note != null) Lr.colors.warning else Lr.colors.textTertiary, maxLines = 2, textAlign = TextAlign.Center)
                }
                LrButton("Guardar", actions.save, style = LrButtonStyle.Primary)
            }
            AnimatedVisibility(editor.selected.isNotEmpty(), enter = fadeIn(motion.quick()) + expandVertically(motion.panel()), exit = fadeOut(motion.quick()) + shrinkVertically(motion.panel())) { PieceTools(editor, actions) }
            AnimatedVisibility(margins, enter = fadeIn(motion.quick()) + expandVertically(motion.panel()), exit = fadeOut(motion.quick()) + shrinkVertically(motion.panel())) { RoomTools(editor, actions.original) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Tool(DeskIcons.All, "Todo", on = editor.selected.size > 1) { editor.all() }
                Tool(LrIcons.Plus, "Agregar", onClick = actions.add)
                Tool(DeskIcons.Undo, "Deshacer", enabled = editor.canUndo) { editor.undo() }
                Tool(DeskIcons.Redo, "Rehacer", enabled = editor.canRedo) { editor.redo() }
                Tool(LrIcons.GridLines, "Cuadrícula", on = editor.rules.grid) { editor.rule { it.copy(grid = !it.grid) } }
                Tool(DeskIcons.Margins, "Márgenes", on = margins) { margins = !margins }
                Tool(DeskIcons.Flip, "Panel") { top = !(top ?: true) }
            }
        }
    }
}

private fun headline(e: DeskEditor) = when (e.selected.size) { 0 -> "Editar escritorio"; 1 -> e.title(e.selected.first()); else -> "${e.selected.size} elementos" }

@Composable
private fun detail(e: DeskEditor): String {
    e.note?.let { return it }
    val one = e.selected.singleOrNull() ?: return if (e.selected.isEmpty()) "Arrastrá cualquier elemento" else "Se mueven juntos"
    val p = e.plot(one) ?: return ""
    return "Altura ${p.y.roundToInt()} · Izquierda ${p.x.roundToInt()}"
}

/** What can be done with what is chosen. */
@Composable
private fun PieceTools(e: DeskEditor, actions: ToolActions) {
    val step = if (e.rules.grid) e.rules.step.toFloat() else 4f
    val one = e.selected.singleOrNull()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        if (e.selected.size > 1) {
            Mini(DeskIcons.AlignLeft, "Alinear a la izquierda") { e.line(Side.LEFT) }; Mini(DeskIcons.AlignCenter, "Alinear al centro") { e.line(Side.CENTER) }; Mini(DeskIcons.AlignRight, "Alinear a la derecha") { e.line(Side.RIGHT) }
            e.spacing()?.let { now ->
                Mini(DeskIcons.Minus, "Menos separación") { e.space((now - 2).coerceAtLeast(0)) }
                LrText("$now dp", style = Lr.type.numeric.copy(fontSize = 13.sp), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(44.dp).semantics { contentDescription = "Separación $now" })
                Mini(LrIcons.Plus, "Más separación") { e.space(now + 2) }
            }
        } else {
            Mini(DeskIcons.Minus, "Achicar") { e.grow(-1) }
            LrText("${((one?.let { e.items[it]?.scale } ?: 1f) * 100).roundToInt()} %", style = Lr.type.numeric.copy(fontSize = 13.sp), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(46.dp))
            Mini(LrIcons.Plus, "Agrandar") { e.grow(1) }
        }
        Mini(DeskIcons.Up, "Subir") { e.nudge(0f, -step) }; Mini(DeskIcons.Down, "Bajar") { e.nudge(0f, step) }
        Mini(DeskIcons.Left, "Mover a la izquierda") { e.nudge(-step, 0f) }; Mini(DeskIcons.Right, "Mover a la derecha") { e.nudge(step, 0f) }
        Mini(if (e.locked) DeskIcons.Lock else DeskIcons.Unlock, if (e.locked) "Desbloquear" else "Bloquear", on = e.locked) { e.lock() }
        if (one != null && actions.editable(one)) Mini(DeskIcons.Pencil, "Editar") { actions.edit(one) }
    }
}

@Composable
private fun Mini(icon: ImageVector, what: String, on: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(if (on) Lr.colors.accent else Color.Transparent).lrPressable(role = Role.Button, onClick = onClick).semantics { contentDescription = what },
    contentAlignment = Alignment.Center,
) { LrIcon(icon, tint = if (on) Color.Black else Lr.colors.textPrimary, size = 20.dp) }

@Composable
private fun Tool(icon: ImageVector, label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Column(
    Modifier.width(52.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.lrPressable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(if (on) Lr.colors.accent else Lr.colors.surfaceRaised.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        LrIcon(icon, tint = if (on) Color.Black else Lr.colors.textPrimary, size = 18.dp)
    }
    LrText(label, style = Lr.type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp), color = Lr.colors.textSecondary, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
}

/** The room there is, and what the pieces obey in it. */
@Composable
private fun RoomTools(e: DeskEditor, onOriginal: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        val r = e.rules
        Measure("Margen de arriba", r.top, 0..200) { v -> e.rule { it.copy(top = v) } }
        Measure("Margen de abajo", r.bottom, 0..200) { v -> e.rule { it.copy(bottom = v) } }
        Measure("Margen a los lados", r.sides, 0..60) { v -> e.rule { it.copy(sides = v) } }
        Measure("Separación mínima entre elementos", r.gap, 0..32) { v -> e.rule { it.copy(gap = v) } }
        Measure("Tamaño de la cuadrícula", r.step, 8..48) { v -> e.rule { it.copy(step = v) } }
        LrSwitchRow("Guías de alineación", r.guides, { v -> e.rule { it.copy(guides = v) } }, detail = "Líneas blancas cuando coincide con el centro, un margen u otro elemento")
        LrSwitchRow("Permitir superponer", r.overlap, { v -> e.rule { it.copy(overlap = v) } }, detail = "Sin esto, lo que se suelta encima de otro va al lugar libre más cercano")
        LrSwitchRow("Llegar hasta los bordes", r.edge, { v -> e.rule { it.copy(edge = v) } }, detail = "También debajo de la barra de estado y de la de gestos")
        LrButton("Volver a la distribución original", onOriginal, Modifier.padding(vertical = LrSpacing.s), style = LrButtonStyle.Quiet)
    }
}

@Composable
private fun Measure(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { contentDescription = title }) {
    LrText(title, style = Lr.type.label)
    LrSlider(value.toFloat(), range.first.toFloat()..range.last.toFloat(), { onChange(it.roundToInt()) }, { "${it.roundToInt()} dp" })
}
