package dev.absolutelr.launcher.ui

import dev.absolutelr.launcher.data.RowSpacing
import dev.absolutelr.launcher.data.IconSide
import dev.absolutelr.launcher.data.FloatingSide
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSettingRow
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitch
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.HomeModel
import dev.absolutelr.launcher.data.AccentPreset
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.Category
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.FavoritesAlign
import dev.absolutelr.launcher.data.FontChoice
import dev.absolutelr.launcher.data.GestureAction
import dev.absolutelr.launcher.data.HomeStyle
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.MotionSpeed
import dev.absolutelr.launcher.data.SettingsSnapshot
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class CustomizeTab(val label: String, val showsDrawer: Boolean = false) {
    HOME("Inicio"), APPS("Apps", true), LOOK("Aspecto"), CLOCK("Reloj e info"), GESTURES("Gestos"), MOTION("Animación"), BACKUPS("Copias"),
}

internal class CustomizeCallbacks(
    val update: ((LauncherSettings) -> LauncherSettings) -> Unit,
    val askText: (title: String, initial: String, onDone: (String) -> Unit) -> Unit,
    val askApp: (title: String, onPick: (AppEntry) -> Unit) -> Unit,
    val snapshot: (String) -> Unit,
    val restore: (SettingsSnapshot) -> Unit,
    val deleteSnapshot: (SettingsSnapshot) -> Unit,
    val unhide: (AppEntry) -> Unit,
    val addCategory: (String) -> Unit,
    val renameCategory: (String, String) -> Unit,
    val deleteCategory: (String) -> Unit,
    val addWidget: () -> Unit,
    val removeWidget: (Int) -> Unit,
    val wallpaper: () -> Unit,
    val clearHistory: () -> Unit,
    val close: () -> Unit,
)

@Composable
internal fun CustomizeScreen(
    settings: LauncherSettings,
    home: HomeModel,
    apps: List<AppEntry>,
    letters: List<Pair<Char, List<AppEntry>>>,
    hidden: List<AppEntry>,
    customCategories: List<Category>,
    snapshots: List<SettingsSnapshot>,
    widgetIds: List<Int>,
    widgets: LauncherWidgets,
    repo: AppRepository,
    appLabel: (String) -> String?,
    cb: CustomizeCallbacks,
) {
    var tab by rememberSaveable { mutableStateOf(CustomizeTab.HOME) }
    BackHandler(onBack = cb.close)
    Column(Modifier.fillMaxSize()) {
        // ---- top bar
        Row(
            Modifier.fillMaxWidth().background(Lr.colors.background).windowInsetsPadding(WindowInsets.statusBars).padding(LrSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LrIconButton(LrIcons.ChevronLeft, "Volver", cb.close, tint = Lr.colors.textPrimary)
            LrText("Personalizar", style = Lr.type.title, modifier = Modifier.weight(1f))
        }
        // ---- live preview: the real home/drawer composables, scaled; the wallpaper shows through
        Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
            LivePreview(tab.showsDrawer, settings, home, apps, letters, repo)
        }
        // ---- tabs
        Row(
            Modifier.fillMaxWidth().background(Lr.colors.background).horizontalScroll(rememberScrollState()).padding(horizontal = LrSpacing.m, vertical = LrSpacing.s),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CustomizeTab.entries.forEach { t -> Chip(t.label, t == tab) { tab = t } }
        }
        // ---- settings
        Column(
            Modifier.fillMaxWidth().weight(1f).background(Lr.colors.background).verticalScroll(rememberScrollState())
                .padding(horizontal = LrSpacing.l).windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            val u = cb.update
            when (tab) {
                CustomizeTab.HOME -> {
                    Choice("Estilo de inicio", HomeStyle.entries, settings.homeStyle, { it.label }) { v -> u { it.copy(homeStyle = v) } }
                    Choice("Favoritos", FavoritesAlign.entries, settings.favoritesAlign, { it.label }) { v -> u { it.copy(favoritesAlign = v) } }
                    Toggle("Íconos en la lista de favoritos", settings.showFavoriteIcons) { v -> u { it.copy(showFavoriteIcons = v) } }
                    Header("Columna flotante")
                    Toggle("Mostrar la columna flotante", settings.showFloating, "Hasta 7 apps aparte de favoritos, en su propio borde") { v -> u { it.copy(showFloating = v) } }
                    if (settings.showFloating) {
                        Choice("Lado", FloatingSide.entries, settings.floatingSide, { it.label }) { v -> u { it.copy(floatingSide = v) } }
                        Slider("Tamaño de los íconos", settings.floatingIconDp.toFloat(), 38f..60f, { "${it.toInt()} dp" }) { v -> u { it.copy(floatingIconDp = v.toInt()) } }
                        Toggle("Nombres debajo de los íconos", settings.floatingLabels) { v -> u { it.copy(floatingLabels = v) } }
                        Caption("Para sumar o reordenar apps, mantené presionada una app y elegí «Agregar a la columna flotante».")
                    }
                    Header("Pantalla principal")
                    Toggle("Barra inferior", settings.showDock, "Hasta 4 apps abajo de todo") { v -> u { it.copy(showDock = v) } }
                    Toggle("Riel alfabético", settings.showAlphabetRail, "Letras en el borde para llegar a cualquier app") { v -> u { it.copy(showAlphabetRail = v) } }
                    Toggle("Widgets", settings.showWidgets) { v -> u { it.copy(showWidgets = v) } }
                    val pm = androidx.compose.ui.platform.LocalContext.current.packageManager
                    widgetIds.forEach { id ->
                        val label = runCatching { widgets.manager.getAppWidgetInfo(id)?.loadLabel(pm) }.getOrNull() ?: "Widget $id"
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            LrText(label, style = Lr.type.body, modifier = Modifier.weight(1f), maxLines = 1)
                            LrButton("Quitar", { cb.removeWidget(id) }, style = LrButtonStyle.Quiet)
                        }
                    }
                    LrButton("Agregar widget", cb.addWidget, Modifier.padding(vertical = LrSpacing.s))
                }
                CustomizeTab.APPS -> {
                    Choice("Organización", DrawerStyle.entries, settings.drawerStyle, { it.label }) { v -> u { it.copy(drawerStyle = v) } }
                    Caption("Cambiar de estilo no borra nada: carpetas, categorías y secciones se conservan.")
                    Choice("Ícono en las listas", IconSide.entries, settings.iconSide, { it.label }) { v -> u { it.copy(iconSide = v) } }
                    Choice("Espacio entre filas", RowSpacing.entries, settings.rowSpacing, { it.label }) { v -> u { it.copy(rowSpacing = v) } }
                    Stepper("Columnas", settings.gridColumns, 3..6) { v -> u { it.copy(gridColumns = v) } }
                    Slider("Tamaño de íconos", settings.iconSizeDp.toFloat(), 40f..68f, { "${it.toInt()} dp" }) { v -> u { it.copy(iconSizeDp = v.toInt()) } }
                    Choice("Separación", listOf(0, 1, 2), settings.gridSpacing, { listOf("Compacta", "Normal", "Amplia")[it] }) { v -> u { it.copy(gridSpacing = v) } }
                    Toggle("Nombres de las apps", settings.showLabels) { v -> u { it.copy(showLabels = v) } }
                    Toggle("Recientes arriba del cajón", settings.showRecents) { v -> u { it.copy(showRecents = v) } }
                    Header("Categorías propias")
                    customCategories.forEach { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            LrText(c.name, style = Lr.type.body, modifier = Modifier.weight(1f))
                            LrButton("Renombrar", { cb.askText("Renombrar categoría", c.name) { n -> cb.renameCategory(c.id, n) } }, style = LrButtonStyle.Quiet)
                            LrButton("Eliminar", { cb.deleteCategory(c.id) }, style = LrButtonStyle.Quiet)
                        }
                    }
                    LrButton("Nueva categoría", { cb.askText("Nueva categoría", "") { cb.addCategory(it) } }, Modifier.padding(vertical = LrSpacing.s))
                    Header("Apps ocultas")
                    if (hidden.isEmpty()) Caption("Ninguna. Ocultá apps desde su menú (mantener presionado).")
                    hidden.forEach { e ->
                        AppListRow(e, repo, 32.dp, { _, _ -> }, {}, trailing = { LrButton("Mostrar", { cb.unhide(e) }, style = LrButtonStyle.Quiet) })
                    }
                }
                CustomizeTab.LOOK -> {
                    Header("Color de acento")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(LrSpacing.m)) {
                        AccentPreset.entries.forEach { a ->
                            val on = a == settings.accent
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.lrPressable(role = Role.RadioButton) { u { it.copy(accent = a) } }) {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).background(Color(a.argb))
                                        .border(if (on) 3.dp else 0.dp, if (on) Lr.colors.textPrimary else Color.Transparent, CircleShape),
                                )
                                LrText(a.label, style = Lr.type.caption, color = if (on) Lr.colors.textPrimary else Lr.colors.textTertiary, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    Choice("Forma de íconos", IconShape.entries, settings.iconShape, { it.label }) { v -> u { it.copy(iconShape = v) } }
                    Slider("Tamaño de texto", settings.textScale, 0.85f..1.3f, ::pct) { v -> u { it.copy(textScale = (v * 20).toInt() / 20f) } }
                    Choice("Tipografía", FontChoice.entries, settings.font, { it.label }) { v -> u { it.copy(font = v) } }
                    Slider("Oscurecer fondo", settings.wallpaperDim, 0f..0.85f, ::pct) { v -> u { it.copy(wallpaperDim = (v * 20).toInt() / 20f) } }
                    Toggle("Desenfoque detrás del cajón", settings.blur, "Si el sistema lo permite (se desactiva en ahorro de batería)") { v -> u { it.copy(blur = v) } }
                    LrButton("Cambiar fondo de pantalla", cb.wallpaper, Modifier.padding(vertical = LrSpacing.s))
                }
                CustomizeTab.CLOCK -> {
                    Choice("Reloj", ClockStyle.entries, settings.clockStyle, { it.label }) { v -> u { it.copy(clockStyle = v) } }
                    Toggle("Fecha", settings.showDate) { v -> u { it.copy(showDate = v) } }
                    Toggle("Batería", settings.showBattery) { v -> u { it.copy(showBattery = v) } }
                    Toggle("Próxima alarma", settings.showNextAlarm, "Solo si es dentro de las próximas 24 h") { v -> u { it.copy(showNextAlarm = v) } }
                    Toggle("LR Center y LR Gaming", settings.showEcosystem, "Debajo del reloj. Por ahora son solo visuales") { v -> u { it.copy(showEcosystem = v) } }
                    Caption("Tocá el reloj para abrir las alarmas y la fecha para el calendario.")
                }
                CustomizeTab.GESTURES -> {
                    GestureChoice("Deslizar hacia abajo", settings.swipeDown, "", appLabel, cb, allowApp = false) { a, _ -> u { it.copy(swipeDown = a) } }
                    GestureChoice("Deslizar a la izquierda", settings.swipeLeft, settings.swipeLeftApp, appLabel, cb) { a, k -> u { it.copy(swipeLeft = a, swipeLeftApp = k ?: it.swipeLeftApp) } }
                    GestureChoice("Deslizar a la derecha", settings.swipeRight, settings.swipeRightApp, appLabel, cb) { a, k -> u { it.copy(swipeRight = a, swipeRightApp = k ?: it.swipeRightApp) } }
                    GestureChoice("Doble toque", settings.doubleTap, settings.doubleTapApp, appLabel, cb) { a, k -> u { it.copy(doubleTap = a, doubleTapApp = k ?: it.doubleTapApp) } }
                    Caption("Deslizar hacia arriba abre todas las apps. Los gestos laterales empiezan lejos de los bordes, así no chocan con el gesto de volver de HyperOS.")
                    Header("Búsqueda")
                    Toggle("Guardar búsquedas recientes", settings.searchHistory) { v -> u { it.copy(searchHistory = v) } }
                    LrButton("Borrar historial", cb.clearHistory, Modifier.padding(vertical = LrSpacing.s), style = LrButtonStyle.Quiet)
                }
                CustomizeTab.MOTION -> {
                    Choice("Velocidad de las animaciones", MotionSpeed.entries, settings.motion, { it.label }) { v -> u { it.copy(motion = v) } }
                    Caption("Rápida acorta todas las transiciones; Reducida las elimina. Los gestos siguen al dedo siempre.")
                }
                CustomizeTab.BACKUPS -> {
                    LrButton("Guardar la configuración actual", { cb.askText("Nombre de la copia", "Mi configuración") { cb.snapshot(it) } },
                        Modifier.fillMaxWidth().padding(vertical = LrSpacing.s), style = LrButtonStyle.Primary)
                    Caption("Al salir de Personalizar se guarda una copia automática si cambiaste algo.")
                    snapshots.forEach { s ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                LrText(s.name, style = Lr.type.body, maxLines = 1)
                                LrText(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(s.timeMs)), style = Lr.type.caption, color = Lr.colors.textTertiary)
                            }
                            LrButton("Restaurar", { cb.restore(s) }, style = LrButtonStyle.Quiet)
                            LrButton("Eliminar", { cb.deleteSnapshot(s) }, style = LrButtonStyle.Quiet)
                        }
                    }
                }
            }
            Spacer(Modifier.height(LrSpacing.xxl))
        }
    }
}

@Composable
private fun LivePreview(drawer: Boolean, settings: LauncherSettings, home: HomeModel, apps: List<AppEntry>, letters: List<Pair<Char, List<AppEntry>>>, repo: AppRepository) {
    val conf = LocalConfiguration.current
    val screenW = conf.screenWidthDp.dp
    val screenH = conf.screenHeightDp.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = LrSpacing.s), contentAlignment = Alignment.Center) {
        val scale = (maxHeight / screenH).coerceAtMost(0.5f)
        Box(
            Modifier
                .size(screenW * scale, screenH * scale)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, Lr.colors.outline, RoundedCornerShape(22.dp)),
        ) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .requiredSize(screenW, screenH)
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) },
            ) {
                LauncherTheme(settings) {
                    if (drawer) {
                        PreviewDrawer(settings, apps, repo)
                    } else {
                        HomeContent(home, settings, letters, repo, { _, _ -> }, {}, {}, {}, null, preview = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewDrawer(settings: LauncherSettings, apps: List<AppEntry>, repo: AppRepository) {
    Column(Modifier.fillMaxSize().background(Lr.colors.background.copy(alpha = 0.92f)).padding(top = 48.dp)) {
        Box(Modifier.padding(horizontal = LrSpacing.l).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(Lr.colors.surface))
        Spacer(Modifier.height(LrSpacing.l))
        val sample = apps.take(24)
        if (settings.drawerStyle == DrawerStyle.LIST) {
            sample.take(14).forEach { AppListRow(it, repo, (settings.iconSizeDp * 0.78f).dp, { _, _ -> }, {}, follow = true) }
        } else {
            if (settings.drawerStyle != DrawerStyle.GRID) LrText(if (settings.drawerStyle == DrawerStyle.CATEGORIES) "Redes sociales" else "Mi sección", style = Lr.type.headline, modifier = Modifier.padding(LrSpacing.m))
            val sp = when (settings.gridSpacing) { 0 -> 0.dp; 1 -> 6.dp; else -> 14.dp }
            sample.chunked(settings.gridColumns).take(6).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = LrSpacing.s, vertical = sp / 2)) {
                    row.forEach { AppTile(it, repo, settings.iconSizeDp.dp, settings.showLabels, { _, _ -> }, {}, Modifier.weight(1f)) }
                    repeat(settings.gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- controls

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    LrText(
        label, style = Lr.type.label, color = if (on) Lr.colors.background else Lr.colors.textSecondary,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Lr.colors.accent else Lr.colors.surface)
            .lrPressable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun Header(text: String) =
    LrText(text, style = Lr.type.label, color = Lr.colors.accent, modifier = Modifier.padding(top = LrSpacing.l, bottom = LrSpacing.xs))

@Composable
private fun Caption(text: String) =
    LrText(text, style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.padding(vertical = LrSpacing.xs))

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = LrSpacing.s)) {
        LrText(title, style = Lr.type.body)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o -> Chip(label(o), o == selected) { onSelect(o) } }
        }
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) =
    LrSettingRow(title, detail = detail) { LrSwitch(value, onChange) }

@Composable
private fun Slider(title: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = LrSpacing.s)) {
        LrText(title, style = Lr.type.body)
        LrSlider(value, range, onChange, format)
    }
}

@Composable
private fun Stepper(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    LrSettingRow(title) {
        LrButton("−", { onChange((value - 1).coerceIn(range)) }, style = LrButtonStyle.Quiet, enabled = value > range.first)
        LrText("$value", style = Lr.type.numeric, modifier = Modifier.width(28.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        LrButton("+", { onChange((value + 1).coerceIn(range)) }, style = LrButtonStyle.Quiet, enabled = value < range.last)
    }
}

@Composable
private fun GestureChoice(
    title: String, value: GestureAction, appKey: String, appLabel: (String) -> String?, cb: CustomizeCallbacks,
    allowApp: Boolean = true, onChange: (GestureAction, String?) -> Unit,
) {
    val options = GestureAction.entries.filter { allowApp || it != GestureAction.OPEN_APP }
    Choice(title, options, value, { if (it == GestureAction.OPEN_APP && value == it && appKey.isNotEmpty()) appLabel(appKey) ?: it.label else it.label }) { a ->
        if (a == GestureAction.OPEN_APP) cb.askApp("App para “$title”") { e -> onChange(a, e.key) } else onChange(a, null)
    }
}
