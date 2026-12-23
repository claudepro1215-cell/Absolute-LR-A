package dev.absolutelr.gaming.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.HudItem
import dev.absolutelr.gaming.data.HudLayout
import dev.absolutelr.gaming.data.Side
import dev.absolutelr.gaming.overlay.HudView
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.Vitals
import dev.absolutelr.sysinfo.Reading
import kotlin.math.roundToInt
import kotlin.math.sin

/** The HUD, as it is going to be seen: the preview is the real one, on a screen drawn to scale. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HudScreen(ui: Ui, o: Orders) {
    val h = ui.settings.hud
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.weight(0.44f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 26.dp, bottom = 10.dp)) {
            Say("HUD", style = Type.place)
            Toggle("Mostrar durante el juego", h.enabled, { v -> o.hud { it.copy(enabled = v) } }, detail = if (ui.allowed.overlay) null else "Falta el permiso para mostrar sobre otras apps")
            if (!ui.allowed.overlay) Act("Dar permiso", { o.allow(Permit.OVERLAY) }, weight = Weight.MAIN)
            Group("Datos", if (Need.LINK in ui.allowed.have) "En el orden en que los elegís." else "En el orden en que los elegís. Los que tienen un punto necesitan el enlace avanzado y mientras tanto muestran una raya.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudItem.entries.forEach { i ->
                        val on = i in h.items
                        Box(
                            Modifier.semantics { stateDescription = if (on) "Se muestra" else "Oculto" }.lrPressable(role = Role.Checkbox) { o.hud { it.copy(items = if (on) it.items - i else it.items + i) } }.clip(LrShapes.pill)
                                .background(if (on) Horizon.Ultramarine else Horizon.Marine.copy(alpha = 0.85f)).padding(horizontal = 13.dp, vertical = 9.dp),
                        ) { Say(i.label + if (i.needsLink && Need.LINK !in ui.allowed.have) " •" else "", style = Type.label, color = if (on) Horizon.Ice else Horizon.Titanium, lines = 1) }
                    }
                }
            }
            Group("Forma", null) { Choice(HudLayout.entries.map { it to it.label }, h.layout, { v -> o.hud { it.copy(layout = v) } }) }
            Group("Tamaño, ${(h.scale * 100).roundToInt()} %", null) { Slide(h.scale, { v -> o.hud { it.copy(scale = (v * 20).roundToInt() / 20f) } }, "Tamaño", range = 0.7f..1.8f) }
            Group("Opacidad, ${(h.effectiveOpacity * 100).roundToInt()} %", if (h.through) "Hasta 80 %: con más, Android bloquea los toques que pasan a través." else null) { Slide(h.effectiveOpacity, { v -> o.hud { it.copy(opacity = (v * 20).roundToInt() / 20f) } }, "Opacidad", range = 0.2f..(if (h.through) 0.8f else 1f)) }
            Toggle("Los toques pasan al juego", h.through, { v -> o.hud { it.copy(through = v) } }, detail = if (h.through) "El HUD no estorba" else "Tocar el HUD abre el panel")
            Toggle("Alto contraste", h.contrast, { v -> o.hud { it.copy(contrast = v) } }, detail = "Fondo negro y todo el texto en blanco")
            Hairline(Modifier.padding(vertical = 8.dp))
            Toggle("Acceso lateral al panel", ui.settings.handle, { v -> o.settings { it.copy(handle = v) } }, detail = "Tocalo o deslizá hacia adentro. Mantenelo presionado para moverlo")
            if (ui.settings.handle) Choice(Side.entries.map { it to it.label }, ui.settings.handleSide, { v -> o.settings { it.copy(handleSide = v) } })
        }
        Column(Modifier.weight(0.56f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Preview(h, Modifier.fillMaxWidth().aspectRatio(2712f / 1220f)) { x, y -> o.hud { it.copy(x = x, y = y) } }
            Spacer(Modifier.height(10.dp))
            Say("Arrastrá el HUD para ubicarlo. Los números son de ejemplo.", style = Type.small, color = Horizon.Titanium)
        }
    }
}

@Composable
private fun Preview(h: HudConfig, modifier: Modifier, onMove: (Float, Float) -> Unit) {
    val move by rememberUpdatedState(onMove)
    BoxWithConstraints(modifier.border(1.5.dp, Horizon.UltramarineSoft.copy(alpha = 0.5f), LrShapes.large).clip(LrShapes.large)) {
        val w = constraints.maxWidth.toFloat()
        val tall = constraints.maxHeight.toFloat()
        // the real HUD measures itself for the real screen; here it is reduced as much as the screen is
        val k = w / LocalContext.current.resources.displayMetrics.let { maxOf(it.widthPixels, it.heightPixels) }
        var x by remember(h.x) { mutableStateOf(h.x) }
        var y by remember(h.y) { mutableStateOf(h.y) }
        val big = h.copy(scale = h.scale * k * 1.25f)
        AndroidView(
            { HudView(it, big) },
            Modifier.alpha(h.effectiveOpacity).semantics { contentDescription = "Vista previa del HUD" }
                .layout { m, c ->
                    val p = m.measure(Constraints())
                    layout(c.maxWidth, c.maxHeight) {
                        // same rule as the real window: held by the nearest corner
                        val px = if (x > 0.66f) x * w - p.width else if (x >= 0.34f) x * w - p.width / 2f else x * w
                        val py = if (y > 0.5f) y * tall - p.height else y * tall
                        p.place(px.roundToInt().coerceIn(0, maxOf(0, c.maxWidth - p.width)), py.roundToInt().coerceIn(0, maxOf(0, c.maxHeight - p.height)))
                    }
                },
            update = { v -> v.configure(big); v.show(Sample) },
        )
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(onDragEnd = {
                // near the middle and near the edges it lines up by itself
                x = when { x in 0.44f..0.56f -> 0.5f; x < 0.05f -> 0.02f; x > 0.95f -> 0.98f; else -> x }
                y = when { y < 0.08f -> 0.03f; y > 0.92f -> 0.97f; else -> y }
                move(x, y)
            }) { c, d -> c.consume(); x = (x + d.x / size.width).coerceIn(0f, 1f); y = (y + d.y / size.height).coerceIn(0f, 1f) }
        })
    }
}

/** Example data for the preview. */
private val Sample = Live(
    "", "", 0L, Profile.BALANCED, seconds = 1512,
    vitals = Vitals(fps = Reading.measured(59f), cpu = Reading.measured(38f), gpu = Reading.measured(71f), tBattery = Reading.measured(37f), level = Reading.measured(82), ramTotal = Reading.measured(7_900_000_000L), ramFree = Reading.measured(2_700_000_000L), power = Reading.estimated(4.3f), hz = Reading.measured(120f)),
    low = 52f, pace = 16.6f, frames = FloatArray(150) { 16.6f + 1.6f * sin(it * 0.9f) + (if (it == 61 || it == 118) 19f else 0f) },
)
