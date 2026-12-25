package dev.absolutelr.mc.controls

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.mc.App
import dev.absolutelr.mc.core.LenientJson
import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Aim
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Presets
import dev.absolutelr.mc.design.Glyphs
import dev.absolutelr.mc.ui.Btn
import dev.absolutelr.mc.ui.Choice
import dev.absolutelr.mc.ui.Field
import dev.absolutelr.mc.ui.IconBtn
import dev.absolutelr.mc.ui.Ink
import dev.absolutelr.mc.ui.Slider
import dev.absolutelr.mc.ui.Switch
import dev.absolutelr.mc.ui.Txt
import dev.absolutelr.mc.ui.Type
import kotlin.math.roundToInt

/** The editor: the screen of the game, with its controls where they will be, and one panel in the only place that is always free. */
class ControlsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = App.get(this)
        val start = LenientJson.decodeFromString(Layout.serializer(), savedInstanceState?.getString(LAYOUT) ?: intent.getStringExtra(LAYOUT)!!)
        val original = LenientJson.decodeFromString(Layout.serializer(), intent.getStringExtra(LAYOUT)!!)
        now = start
        setContent {
            Editor(start, original, { now = it }, ::finish) { l ->
                // Without an id it was imported: it becomes a new profile.
                app.controls.update { if (l.id.isEmpty()) it.saveAs(l, l.name) else it.save(l) }
                finish()
            }
        }
    }

    private lateinit var now: Layout
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString(LAYOUT, LenientJson.encodeToString(Layout.serializer(), now)) }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        }
    }

    companion object {
        private const val LAYOUT = "layout"
        fun intent(context: Context, l: Layout): Intent = Intent(context, ControlsActivity::class.java).putExtra(LAYOUT, LenientJson.encodeToString(Layout.serializer(), l))
    }
}

@Composable
private fun Editor(start: Layout, original: Layout, keep: (Layout) -> Unit, close: () -> Unit, save: (Layout) -> Unit) {
    var layout by remember { mutableStateOf(start) }
    var selected by remember { mutableStateOf<Act?>(null) }
    var trying by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var said by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<EditorView?>(null) }
    fun set(l: Layout) { layout = l; keep(l) }
    val changed = layout != original || layout.id.isEmpty()
    fun leave() { if (trying) trying = false else if (changed) leaving = true else close() }
    BackHandler(onBack = ::leave)

    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.black)) {
        val room = maxHeight
        AndroidView(
            { c -> EditorView(c).also { view = it } }, Modifier.fillMaxSize(),
            update = { v ->
                v.onSelect = { selected = it; if (it != null) open = true }; v.onEdit = ::set; v.onTry = { said = it }; v.onDrag = { dragging = it }
                v.show(layout, selected, trying, playing)
            },
        )
        val still = remember { MutableInteractionSource() }
        val panel = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Ink.black.copy(alpha = 0.9f)).clickable(still, null) {}
        when {
            dragging -> Unit
            trying -> Row(panel.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Txt(said.ifEmpty { "Tocá los controles" }, Type.strong, if (said.isEmpty()) Ink.soft else Ink.text, Modifier.widthIn(min = 170.dp, max = 300.dp), lines = 2)
                Btn("Terminar") { trying = false }
            }
            !open -> Row(panel.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Glyphs.BACK, "Salir") { leave() }
                IconBtn(Glyphs.SETTINGS, "Mostrar el panel") { open = true }
                IconBtn(Glyphs.CHECK, "Guardar", color = if (changed) Ink.accentText else Ink.faint, enabled = changed) { save(layout) }
            }
            else -> Column(panel.width(344.dp).heightIn(max = room * 0.72f)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Glyphs.BACK, "Salir") { leave() }
                    Txt(selected?.label ?: layout.name, Type.head, modifier = Modifier.weight(1f), lines = 1)
                    IconBtn(Glyphs.PLAY, "Probar") { selected = null; trying = true }
                    IconBtn(Glyphs.HIDE, "Ocultar el panel") { open = false }
                    IconBtn(Glyphs.CHECK, "Guardar", color = if (changed) Ink.accentText else Ink.faint, enabled = changed) { save(layout) }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
                    val item = selected?.let(layout::item)
                    if (item != null) OneControl(layout, item, ::set) { selected = null } else Whole(layout, playing, { playing = it; selected = null }, ::set)
                    val bad = remember(layout, playing) { view?.overlaps.orEmpty() }
                    if (bad.isNotEmpty()) Txt("Se pisan: " + bad.take(3).joinToString("; ") { (a, b) -> "${a.label} y ${b.label}" }, Type.small, Ink.warn)
                }
            }
        }
        if (leaving) Box(Modifier.fillMaxSize().background(Ink.black.copy(alpha = 0.6f)).clickable(remember { MutableInteractionSource() }, null) { leaving = false }, Alignment.Center) {
            Column(Modifier.width(344.dp).clip(RoundedCornerShape(14.dp)).background(Ink.raised).padding(18.dp), Arrangement.spacedBy(12.dp)) {
                Txt("¿Guardar los cambios?", Type.title)
                if (layout.fixed) Txt("${layout.base.title} no se modifica: se guarda como un perfil tuyo.", Type.small, Ink.soft)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Guardar", glyph = Glyphs.CHECK) { save(layout) }; Btn("Descartar", onClick = close) }
            }
        }
    }
}

private fun percent(v: Float) = "${(v * 100).roundToInt()} %"

@Composable
private fun OneControl(l: Layout, i: dev.absolutelr.mc.core.controls.Item, set: (Layout) -> Unit, done: () -> Unit) {
    Txt(i.act.hint + ". Arrastralo para moverlo; con dos dedos cambia de tamaño.", Type.small, Ink.soft)
    if (i.act != Act.PAUSE) Switch("Visible", i.visible) { set(l.with(i.copy(visible = it))) }
    Slider("Tamaño", "${i.size.roundToInt()} dp", i.size, Layout.MIN_SIZE..Layout.MAX_SIZE, 2f) { set(l.with(i.copy(size = it))) }
    Slider("Opacidad", percent(i.opacity), i.opacity, 0.1f..1f, 0.05f) { set(l.with(i.copy(opacity = it))) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Btn("Volver a su lugar", glyph = Glyphs.RESTORE) { set(l.with(Presets.of(l.base).item(i.act)!!)) }
        Btn("Listo", onClick = done)
    }
}

@Composable
private fun Whole(l: Layout, playing: Boolean, scope: (Boolean) -> Unit, set: (Layout) -> Unit) {
    Choice("", listOf(true to "Jugando", false to "En un menú"), playing, onPick = scope)
    if (!l.fixed) Field(l.name, "Nombre") { set(l.copy(name = it.take(40))) } else Txt("Este perfil es fijo. Lo que cambies se guarda en una copia.", Type.small, Ink.soft)
    Choice("Caminar", listOf(MoveStyle.DPAD to "Flechas", MoveStyle.STICK to "Joystick", MoveStyle.FREE_STICK to "Joystick libre"), l.move, if (l.move == MoveStyle.FREE_STICK) "Aparece donde apoyás el dedo, en la mitad izquierda." else if (l.move == MoveStyle.DPAD) "El centro es agacharse." else "") { set(l.copy(move = it)) }
    Choice("Actuar sobre el mundo", listOf(Aim.TAP to "Tocándolo", Aim.CROSSHAIR to "Con botones"), l.aim, if (l.aim == Aim.TAP) "Un toque usa y mantener rompe, siempre donde apunta la mira." else "El resto de la pantalla solo mira alrededor.") { set(l.copy(aim = it)) }
    if (l.aim == Aim.TAP) Slider("Mantener para romper", "${l.holdMs} ms", l.holdMs.toFloat(), 150f..800f, 10f) { set(l.copy(holdMs = it.toInt())) }
    Slider("Sensibilidad de la vista", percent(l.sensitivity), l.sensitivity, 0.2f..4f, 0.05f) { set(l.copy(sensitivity = it)) }
    Slider("Opacidad", percent(l.opacity), l.opacity, 0.1f..1f, 0.05f) { set(l.copy(opacity = it)) }
    Slider("Tamaño de todo", percent(l.scale), l.scale, 0.6f..1.6f, 0.05f) { set(l.copy(scale = it)) }
    if (l.move != MoveStyle.DPAD) Switch("Correr empujando a fondo", l.sprintByPushing) { set(l.copy(sprintByPushing = it)) }
    Switch("Agacharse queda trabado", l.sneakLocks) { set(l.copy(sneakLocks = it)) }
    Switch("Mirar deslizando desde los botones", l.lookFromButtons, "Atacar, usar, saltar y agacharse") { set(l.copy(lookFromButtons = it)) }
    Switch("Soltar la pila manteniendo un espacio", l.dropByHolding) { set(l.copy(dropByHolding = it)) }
    Switch("Invertir el eje vertical", l.invertY) { set(l.copy(invertY = it)) }
    Switch("Vibrar al tocar", l.haptics) { set(l.copy(haptics = it)) }
    Btn("Restaurar la distribución original", Modifier.fillMaxWidth(), Glyphs.RESTORE) { set(Presets.of(l.base).copy(id = l.id, name = l.name)) }
}
