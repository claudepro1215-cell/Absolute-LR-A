package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrActionRow
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.ClockAlign
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.IconPick
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.NameAt
import kotlinx.coroutines.launch

internal fun IconPlace.title() = when (this) { IconPlace.HOME -> "Escritorio"; IconPlace.FLOATING -> "Barra flotante"; IconPlace.DOCK -> "Barra inferior" }

/** What can be done with the apps of a bar. Everything is seen at once, and saved at once. */
internal class BarActions(
    val order: (List<String>) -> Unit = {}, val icon: (AppEntry) -> Unit = {}, val add: () -> Unit = {}, val remove: (AppEntry) -> Unit = {},
    /** Null: there is nothing to go back to. */
    val restore: (() -> Unit)? = null,
)

private val BarRow = 60.dp

/** The apps of a bar, one per row: dragging changes the order, touching the icon changes it, and the cross takes it out. */
@Composable
internal fun BarEditor(place: IconPlace, apps: List<AppEntry>, repo: AppRepository, actions: BarActions) {
    val picks = LocalIconPicks.current
    val act by rememberUpdatedState(actions)
    val byKey = apps.associateBy { it.key }
    val order = remember(byKey.keys.toList()) { mutableStateListOf<String>().apply { addAll(byKey.keys) } }
    var held by remember { mutableStateOf<String?>(null) }
    val by = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val row = with(LocalDensity.current) { BarRow.toPx() }
    val max = if (place == IconPlace.DOCK) HomeLayout.MAX_DOCK else HomeLayout.MAX_FLOATING
    Column(Modifier.fillMaxWidth()) {
        order.toList().forEachIndexed { i, k ->
            val e = byKey[k] ?: return@forEachIndexed
            key(k) {
                val on = held == k
                fun swap(to: Int) { val from = order.indexOf(k); if (from >= 0 && to in order.indices) order.add(to, order.removeAt(from)) }
                Row(
                    Modifier.fillMaxWidth().height(BarRow).zIndex(if (on) 1f else 0f).then(if (on) Modifier else Modifier.follow(i))
                        .graphicsLayer { if (held == k) { translationY = by.value; scaleX = 1.02f; scaleY = 1.02f } }
                        .clip(RoundedCornerShape(18.dp)).background(if (on) Lr.colors.surfaceRaised else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp)
                            .semantics {
                                contentDescription = "Ordenar ${e.label}"
                                customActions = listOf(CustomAccessibilityAction("Subir") { swap(order.indexOf(k) - 1); act.order(order.toList()); true }, CustomAccessibilityAction("Bajar") { swap(order.indexOf(k) + 1); act.order(order.toList()); true })
                            }
                            .pointerInput(k, row) {
                                fun end() { scope.launch { by.animateTo(0f); held = null; act.order(order.toList()) } }
                                var off = 0f
                                detectVerticalDragGestures(onDragStart = { held = k; off = 0f; scope.launch { by.snapTo(0f) } }, onDragEnd = ::end, onDragCancel = ::end) { c, dy ->
                                    c.consume(); off += dy
                                    val at = order.indexOf(k)
                                    if (off > row * 0.55f && at < order.lastIndex) { swap(at + 1); off -= row } else if (off < -row * 0.55f && at > 0) { swap(at - 1); off += row }
                                    val now = off; scope.launch { by.snapTo(now) }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) { LrIcon(DeskIcons.Handle, tint = Lr.colors.textTertiary, size = 20.dp) }
                    Row(
                        Modifier.weight(1f).lrPressable(role = Role.Button) { act.icon(e) }.semantics(mergeDescendants = true) { contentDescription = "Cambiar el ícono de ${e.label}" }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconImage(e, repo, 42.dp, place = place)
                        Spacer(Modifier.width(LrSpacing.m))
                        Column(Modifier.weight(1f)) {
                            LrText(e.label, style = Lr.type.body, maxLines = 1)
                            LrText(if (picks.of(place, k) == null) "Tocá para cambiar el ícono" else "Ícono cambiado", style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
                        }
                    }
                    LrIconButton(LrIcons.Close, "Quitar ${e.label}", { act.remove(e) }, tint = Lr.colors.textTertiary)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(LrSpacing.s)) {
            LrButton(if (apps.size < max) "Agregar app" else "Llena ($max apps)", { act.add() }, enabled = apps.size < max)
            if (actions.restore != null) LrButton("Restaurar", { act.restore?.invoke() }, style = LrButtonStyle.Quiet)
        }
    }
}

/** Another icon for an app, in one place: one of the drawings, the one of another app, a picture, or its own again. */
@Composable
internal fun ColumnScope.PickIconContent(entry: AppEntry, place: IconPlace, apps: List<AppEntry>, repo: AppRepository, onPick: (IconPick?) -> Unit, onPicture: () -> Unit) {
    val now = LocalIconPicks.current.of(place, entry.key)
    var fromApps by remember { mutableStateOf(now is IconPick.OfApp) }
    Row(Modifier.padding(bottom = LrSpacing.s), verticalAlignment = Alignment.CenterVertically) {
        AppIconImage(entry, repo, 52.dp, place = place)
        Spacer(Modifier.width(LrSpacing.m))
        Column(Modifier.weight(1f)) {
            LrText("Ícono de ${entry.label}", style = Lr.type.headline, maxLines = 1)
            LrText("${place.title()} · se aplica al tocarlo", style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Colección LR", !fromApps) { fromApps = false }
        Chip("De otra app", fromApps) { fromApps = true }
        Chip("Una imagen", false, onPicture)
    }
    if (now != null) LrActionRow("Volver al ícono original", LrIcons.Rotate, { onPick(null) }, tone = LrTone.Accent)
    LazyVerticalGrid(GridCells.Adaptive(68.dp), Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (fromApps) items(apps, key = { it.key }) { a -> Choice(a.label, "Ícono de ${a.label}", now == IconPick.OfApp(a.key), { onPick(if (a.key == entry.key) null else IconPick.OfApp(a.key)) }) { AppIconImage(a, repo, 46.dp) } }
        else items(DeskIcons.Drawings.entries.toList(), key = { it.key }) { (name, d) -> Choice(d.first, "Dibujo ${d.first}", now == IconPick.Drawing(name), { onPick(IconPick.Drawing(name)) }) { DrawnIcon(name, 46.dp) } }
    }
}

@Composable
private fun Choice(label: String, spoken: String, on: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) = Column(
    Modifier.lrPressable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = spoken }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, CircleShape).padding(4.dp)) { icon() }
    LrText(label, style = Lr.type.caption, color = if (on) Lr.colors.textPrimary else Lr.colors.textTertiary, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
}

/** One app or folder of the desktop: its name, its icon, and out. */
@Composable
internal fun ColumnScope.PieceAppContent(title: String, name: NameAt, onName: (NameAt) -> Unit, onIcon: (() -> Unit)?, onRename: (() -> Unit)?, onRemove: () -> Unit) {
    LrText(title, style = Lr.type.headline, maxLines = 1, modifier = Modifier.padding(bottom = LrSpacing.s))
    LrText("Nombre", style = Lr.type.body)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) { NameAt.entries.forEach { n -> Chip(n.label, n == name) { onName(n) } } }
    onIcon?.let { LrActionRow("Cambiar ícono", LrIcons.Image, it) }
    onRename?.let { LrActionRow("Renombrar", DeskIcons.Pencil, it) }
    LrActionRow("Quitar del escritorio", LrIcons.Close, onRemove, tone = LrTone.Muted)
}

/** The clock, or the line below it, from the desktop. The same settings as in Personalizar. */
@Composable
internal fun ColumnScope.PieceClockContent(clock: Boolean, settings: LauncherSettings, update: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    LrText(if (clock) "Reloj" else "Batería y alarma", style = Lr.type.headline, modifier = Modifier.padding(bottom = LrSpacing.s))
    if (clock) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ClockStyle.entries.filter { it != ClockStyle.HIDDEN }.forEach { c -> Chip(c.label, c == settings.clockStyle) { update { it.copy(clockStyle = c) } } } }
        Row(Modifier.fillMaxWidth().padding(vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ClockAlign.entries.forEach { c -> Chip(c.label, c == settings.clockAlign) { update { it.copy(clockAlign = c) } } } }
        LrSwitchRow("Fecha", settings.showDate, { v -> update { it.copy(showDate = v) } })
    } else {
        LrSwitchRow("Batería", settings.showBattery, { v -> update { it.copy(showBattery = v) } })
        LrSwitchRow("Próxima alarma", settings.showNextAlarm, { v -> update { it.copy(showNextAlarm = v) } }, detail = "Solo si es dentro de las próximas 24 h")
    }
}

/** A bar, from the desktop. */
@Composable
internal fun ColumnScope.BarContent(place: IconPlace, apps: List<AppEntry>, repo: AppRepository, settings: LauncherSettings, update: ((LauncherSettings) -> LauncherSettings) -> Unit, actions: BarActions) {
    LrText(place.title(), style = Lr.type.headline, modifier = Modifier.padding(bottom = LrSpacing.s))
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
        BarEditor(place, apps, repo, actions)
        if (place == IconPlace.FLOATING) BarLooks(settings, update)
    }
}

@Composable
internal fun BarLooks(settings: LauncherSettings, update: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    LrText("Tamaño de los íconos", style = Lr.type.body, modifier = Modifier.padding(top = LrSpacing.s))
    LrSlider(settings.floatingIconDp.toFloat(), 38f..60f, { v -> update { it.copy(floatingIconDp = v.toInt()) } }, { "${it.toInt()} dp" })
    LrSwitchRow("Nombres debajo de los íconos", settings.floatingLabels, { v -> update { it.copy(floatingLabels = v) } })
}

/** Something else for the desktop. */
@Composable
internal fun ColumnScope.AddPieceContent(settings: LauncherSettings, onApp: () -> Unit, onWidget: () -> Unit, update: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    LrText("Agregar al escritorio", style = Lr.type.headline, modifier = Modifier.padding(bottom = LrSpacing.s))
    LrActionRow("Una app", LrIcons.Grid, onApp)
    LrActionRow("Un widget", LrIcons.Plus, onWidget)
    val d = LauncherSettings()
    if (!settings.showFloating) LrActionRow("La barra flotante", LrIcons.Pulse, { update { it.copy(showFloating = true) } })
    if (settings.clockStyle == ClockStyle.HIDDEN) LrActionRow("El reloj", LrIcons.Clock, { update { it.copy(clockStyle = d.clockStyle) } })
    if (!settings.showBattery && !settings.showNextAlarm) LrActionRow("La batería y la alarma", LrIcons.Battery, { update { it.copy(showBattery = true, showNextAlarm = true) } })
    if (settings.eco == dev.absolutelr.launcher.data.EcoStyle.HIDDEN) LrActionRow("LR Gaming y LR Optimizer", LrIcons.Hole, { update { it.copy(eco = d.eco) } })
    if (!settings.showAlphabetRail) LrActionRow("El abecedario", LrIcons.List, { update { it.copy(showAlphabetRail = true) } })
}

@Composable
internal fun ColumnScope.LeaveContent(onSave: () -> Unit, onDiscard: () -> Unit, onStay: () -> Unit) {
    LrText("¿Guardar los cambios del escritorio?", style = Lr.type.headline, modifier = Modifier.padding(bottom = LrSpacing.s))
    LrActionRow("Guardar", LrIcons.Check, onSave, tone = LrTone.Accent)
    LrActionRow("Descartar", LrIcons.Trash, onDiscard, tone = LrTone.Critical)
    LrActionRow("Seguir editando", DeskIcons.Pencil, onStay)
}
