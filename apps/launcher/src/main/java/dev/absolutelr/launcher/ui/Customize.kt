package dev.absolutelr.launcher.ui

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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSettingRow
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.HomeModel
import dev.absolutelr.launcher.data.AccentPreset
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.BoxModel
import dev.absolutelr.launcher.DrawerContent
import dev.absolutelr.hole.Brake
import dev.absolutelr.hole.HoleStatus
import dev.absolutelr.launcher.data.AppFilter
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppRow
import dev.absolutelr.launcher.data.AppSort
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.BoxTab
import dev.absolutelr.launcher.data.BoxTransition
import dev.absolutelr.launcher.data.Category
import dev.absolutelr.launcher.data.ClockAlign
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.EcoStyle
import dev.absolutelr.launcher.data.FavoritesAlign
import dev.absolutelr.launcher.data.FontChoice
import dev.absolutelr.launcher.data.GestureAction
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.HoleFrame
import dev.absolutelr.launcher.data.HolePower
import dev.absolutelr.launcher.data.HoleTone
import dev.absolutelr.launcher.data.Visits
import dev.absolutelr.launcher.data.HomeStyle
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.LrSlot
import dev.absolutelr.launcher.data.MotionSpeed
import dev.absolutelr.launcher.data.SearchPlace
import dev.absolutelr.launcher.data.SettingsSnapshot
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal enum class CustomizeTab(val label: String, val showsDrawer: Boolean = false) {
    HOME("Inicio"), BACKDROP("Fondo"), APPS("Caja de apps", true), LOOK("Aspecto"), CLOCK("Reloj"), SEARCH("Búsqueda"), GESTURES("Gestos"),
    MOTION("Movimiento"), ACCESS("Accesibilidad"), BACKUPS("Copias"),
}

/** A copy of everything, in a file of the person. [undo]: null when no file was brought. */
internal class FileCopies(val save: () -> Unit = {}, val bring: () -> Unit = {}, val undo: (() -> Unit)? = null)

/** The hole as the wallpaper of Android: whether it is already behind home and on the lock screen, and the way to put it. */
internal class LockHole(val home: Boolean = false, val lock: Boolean = false, val set: () -> Unit = {})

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
    val clearRecents: () -> Unit,
    val reset: () -> Unit,
    val close: () -> Unit,
    val copies: FileCopies = FileCopies(),
    val lock: LockHole = LockHole(),
    /** To the editor of the desktop, and back to the home that lays itself out. */
    val arrange: () -> Unit = {},
    val original: () -> Unit = {},
    val bar: (IconPlace) -> BarActions = { BarActions() },
)

@Composable
internal fun CustomizeScreen(
    first: CustomizeTab,
    settings: LauncherSettings,
    home: HomeModel,
    apps: List<AppEntry>,
    letters: List<Pair<Char, List<AppEntry>>>,
    hidden: List<AppEntry>,
    lrApps: List<LrSlot>,
    hole: HoleLink,
    box: BoxModel,
    customCategories: List<Category>,
    snapshots: List<SettingsSnapshot>,
    widgetIds: List<Int>,
    widgets: LauncherWidgets,
    repo: AppRepository,
    appLabel: (String) -> String?,
    cb: CustomizeCallbacks,
) {
    var tab by rememberSaveable { mutableStateOf(first) }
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
            // for the backdrop there is no miniature: what is seen is the real one, changing
            if (tab != CustomizeTab.BACKDROP) LivePreview(tab.showsDrawer, settings, home, apps, letters, lrApps, box, repo)
        }
        // ---- tabs
        LazyRow(
            Modifier.fillMaxWidth().background(Lr.colors.background),
            state = rememberLazyListState((first.ordinal - 1).coerceAtLeast(0)), // the open one is in sight from the start
            contentPadding = PaddingValues(horizontal = LrSpacing.m, vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(CustomizeTab.entries) { t -> Chip(t.label, t == tab) { tab = t } }
        }
        // ---- settings
        Column(
            Modifier.fillMaxWidth().weight(1f).background(Lr.colors.background).verticalScroll(rememberScrollState())
                .padding(horizontal = LrSpacing.l).windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            val u = cb.update
            when (tab) {
                CustomizeTab.HOME -> {
                    val free = settings.desk != null
                    Header("Escritorio")
                    LrButton("Editar escritorio", cb.arrange, Modifier.fillMaxWidth().padding(vertical = LrSpacing.xs), style = LrButtonStyle.Primary)
                    if (free) {
                        Caption("Cada elemento está donde lo pusiste.")
                        LrButton("Volver a la distribución original", cb.original, style = LrButtonStyle.Quiet)
                    } else Caption("Mové, agrandá y ubicá cada elemento por separado. Hasta que lo guardes, el inicio queda como está.")
                    Choice("Favoritos", HomeStyle.entries, settings.homeStyle, { it.label }) { v -> u { it.copy(homeStyle = v) } }
                    if (!free) Choice("Ubicación del contenido", FavoritesAlign.entries, settings.favoritesAlign, { it.label }) { v -> u { it.copy(favoritesAlign = v) } }
                    Choice("LR Gaming y LR Optimizer", EcoStyle.entries, settings.eco, { it.label }) { v -> u { it.copy(eco = v) } }
                    Choice("Mano que sostiene el teléfono", Hand.entries, settings.hand, { it.label }) { v -> u { it.copy(hand = v) } }
                    Caption(if (free) "En la caja de apps, el abecedario y el botón de búsqueda van de ese lado. En el escritorio, el abecedario está donde lo pusiste." else "El abecedario y el botón de búsqueda van de ese lado.")
                    Toggle("Íconos en la lista de favoritos", settings.showFavoriteIcons) { v -> u { it.copy(showFavoriteIcons = v) } }
                    Toggle("Abecedario", settings.showAlphabetRail, "Deslizá el dedo por las letras para llegar a cualquier app") { v -> u { it.copy(showAlphabetRail = v) } }
                    if (home.favorites.isEmpty()) Caption("Para sumar favoritos, mantené presionada una app.")
                    Header("Barra flotante")
                    Toggle("Mostrar la barra flotante", settings.showFloating, "Hasta 7 apps aparte de favoritos") { v -> u { it.copy(showFloating = v) } }
                    if (settings.showFloating) {
                        Caption("Tocá una app para cambiarle el ícono. Arrastrala desde las dos líneas para cambiar el orden.")
                        BarEditor(IconPlace.FLOATING, home.floating, repo, cb.bar(IconPlace.FLOATING))
                        // on the free desktop, its side is the place where it was put
                        if (!free) Choice("Lado", FloatingSide.entries, settings.floatingSide, { it.label }) { v -> u { it.copy(floatingSide = v) } }
                        BarLooks(settings, u)
                    }
                    Header("Barra inferior")
                    Toggle("Mostrar la barra inferior", settings.showDock, "Hasta 4 apps abajo de todo") { v -> u { it.copy(showDock = v) } }
                    if (settings.showDock) BarEditor(IconPlace.DOCK, home.dock, repo, cb.bar(IconPlace.DOCK))
                    Header("Widgets")
                    Toggle("Mostrar widgets", settings.showWidgets) { v -> u { it.copy(showWidgets = v) } }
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
                CustomizeTab.BACKDROP -> {
                    Choice("Detrás de todo", Backdrop.entries, settings.backdrop, { it.label }) { v -> u { it.copy(backdrop = v) } }
                    when (settings.backdrop) {
                        Backdrop.HOLE -> {
                            if (settings.holePower != HolePower.STILL) {
                                Slider("Velocidad de giro", settings.holeSpeed, 0.1f..6f, { String.format(Locale.getDefault(), "%.1f×", it) }) { v -> u { it.copy(holeSpeed = (v * 10).roundToInt() / 10f) } }
                                Choice("Planetas y sorpresas", Visits.entries, settings.holeVisits, { it.label }) { v -> u { it.copy(holeVisits = v) } }
                                LrButton("Ver algo pasar ahora", hole::invite, Modifier.padding(vertical = LrSpacing.s))
                            }
                            Header("Bloqueo e inicio")
                            Caption(when {
                                cb.lock.lock -> "Es el mismo agujero en las dos pantallas: al desbloquear sigue desde donde estaba."
                                cb.lock.home -> "Está en el inicio. Android dice que el bloqueo tiene otro fondo."
                                else -> "Un solo agujero para las dos pantallas, sin corte al desbloquear. Android te pregunta dónde ponerlo."
                            })
                            if (!cb.lock.lock) LrButton("Usar también en el bloqueo", cb.lock.set, Modifier.padding(vertical = LrSpacing.s))
                            Header("Rendimiento")
                            Choice("Consumo", HolePower.entries, settings.holePower, { it.label }) { v -> u { it.copy(holePower = v) } }
                            Caption(settings.holePower.detail + ".")
                            HoleReadout(hole)
                            Toggle("Bajar solo cuando hace falta", settings.holeAutoSave, "Baja a 60 cuadros por segundo con el ahorro de batería o con 20 % o menos. La definición no cambia") { v -> u { it.copy(holeAutoSave = v) } }
                            Header("Aspecto")
                            Slider("Intensidad de la luz", settings.holeIntensity, 0.3f..1.6f, ::pct) { v -> u { it.copy(holeIntensity = step(v)) } }
                            Choice("Ubicación", HoleFrame.entries, settings.holeFrame, { it.label }) { v -> u { it.copy(holeFrame = v) } }
                            Caption("Acá arriba se ve centrado para ajustarlo. La ubicación se aplica al volver al inicio.")
                            Choice("Tono", HoleTone.entries, settings.holeTone, { it.label }) { v -> u { it.copy(holeTone = v) } }
                            Toggle("Estrellas", settings.holeStars, "Sin ellas el cielo queda negro puro: en esta pantalla, píxeles apagados") { v -> u { it.copy(holeStars = v) } }
                            if (settings.holePower == HolePower.SMOOTH || settings.holePower == HolePower.BALANCED) Toggle("Polvo que cae", settings.holeDust) { v -> u { it.copy(holeDust = v) } }
                        }
                        Backdrop.WALLPAPER -> {
                            Slider("Oscurecer", settings.wallpaperDim, 0f..0.85f, ::pct) { v -> u { it.copy(wallpaperDim = step(v)) } }
                            Toggle("Desenfoque detrás de la caja", settings.blur, "Si el sistema lo permite (se desactiva en ahorro de batería)") { v -> u { it.copy(blur = v) } }
                            LrButton("Cambiar fondo de pantalla", cb.wallpaper, Modifier.padding(vertical = LrSpacing.s))
                        }
                        Backdrop.BLACK -> Caption("Lo que menos gasta en una pantalla OLED: los píxeles negros están apagados.")
                    }
                }
                CustomizeTab.APPS -> {
                    Choice("Orden", AppSort.entries, settings.sort, { it.label }) { v -> u { it.copy(sort = v) } }
                    Choice("Filtro", AppFilter.entries, settings.filter, { it.label }) { v -> u { it.copy(filter = v) } }
                    Choice("Vista", DrawerStyle.entries, settings.drawerStyle, { it.label }) { v -> u { it.copy(drawerStyle = v) } }
                    Caption("El abecedario siempre lleva a la lista A–Z. Cambiar de vista no borra carpetas, categorías ni secciones.")
                    Choice("Sección al abrir", BoxTab.entries, settings.boxTab, { it.label }) { v -> u { it.copy(boxTab = v) } }
                    Toggle("Recientes arriba de la lista", settings.showRecents) { v -> u { it.copy(showRecents = v) } }
                    LrButton("Borrar recientes", cb.clearRecents, style = LrButtonStyle.Quiet)
                    if (settings.drawerStyle != DrawerStyle.LIST) {
                        Header("Cuadrícula")
                        Stepper("Columnas", settings.gridColumns, 3..6) { v -> u { it.copy(gridColumns = v) } }
                        Choice("Separación", listOf(0, 1, 2), settings.gridSpacing, { listOf("Compacta", "Normal", "Amplia")[it] }) { v -> u { it.copy(gridSpacing = v) } }
                        Toggle("Nombres de las apps", settings.showLabels) { v -> u { it.copy(showLabels = v) } }
                    }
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
                    Slider("Tamaño de los íconos", settings.iconSizeDp.toFloat(), 36f..76f, { "${it.toInt()} dp" }) { v -> u { it.copy(iconSizeDp = v.toInt()) } }
                    Slider("Tamaño del texto", settings.textScale, 0.8f..1.6f, ::pct) { v -> u { it.copy(textScale = step(v)) } }
                    Slider("Espacio entre apps", settings.rowPadDp.toFloat(), 2f..22f, { "${it.toInt()} dp" }) { v -> u { it.copy(rowPadDp = v.toInt()) } }
                    Choice("Tipografía", FontChoice.entries, settings.font, { it.label }) { v -> u { it.copy(font = v) } }
                    Choice("Forma de los íconos", IconShape.entries, settings.iconShape, { it.label }) { v -> u { it.copy(iconShape = v) } }
                    Choice("Ícono en las listas", IconSide.entries, settings.iconSide, { it.label }) { v -> u { it.copy(iconSide = v) } }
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
                    Header("Transparencia")
                    if (settings.lessTransparency) Caption("Está activado «Menos transparencia» en Accesibilidad.")
                    else Slider("Cuánto tapa la caja de apps", settings.boxOpacity, 0.5f..1f, ::pct) { v -> u { it.copy(boxOpacity = step(v)) } }
                }
                CustomizeTab.CLOCK -> {
                    Choice("Reloj", ClockStyle.entries, settings.clockStyle, { it.label }) { v -> u { it.copy(clockStyle = v) } }
                    Choice("Alineación", ClockAlign.entries, settings.clockAlign, { it.label }) { v -> u { it.copy(clockAlign = v) } }
                    Toggle("Fecha", settings.showDate) { v -> u { it.copy(showDate = v) } }
                    Toggle("Batería", settings.showBattery) { v -> u { it.copy(showBattery = v) } }
                    Toggle("Próxima alarma", settings.showNextAlarm, "Solo si es dentro de las próximas 24 h") { v -> u { it.copy(showNextAlarm = v) } }
                    Caption("Tocá el reloj para abrir las alarmas y la fecha para el calendario.")
                }
                CustomizeTab.SEARCH -> {
                    Choice("Campo de búsqueda", SearchPlace.entries, settings.searchPlace, { it.label }) { v -> u { it.copy(searchPlace = v) } }
                    Toggle("Abrir la caja con el teclado", settings.searchOnOpen, "Deslizás hacia arriba y ya podés escribir") { v -> u { it.copy(searchOnOpen = v) } }
                    Toggle("Abrir sola la única coincidencia", settings.searchAutoOpen, "Cuando queda una sola app, se abre sin tocarla") { v -> u { it.copy(searchAutoOpen = v) } }
                    Toggle("Perdonar errores de tipeo", settings.searchFuzzy, "«watsap» encuentra WhatsApp") { v -> u { it.copy(searchFuzzy = v) } }
                    Toggle("Buscar también en la web y en Play Store", settings.searchActions, "Aparecen después de las apps") { v -> u { it.copy(searchActions = v) } }
                    Toggle("Incluir apps ocultas", settings.searchHidden) { v -> u { it.copy(searchHidden = v) } }
                    Toggle("Guardar búsquedas recientes", settings.searchHistory) { v -> u { it.copy(searchHistory = v) } }
                    LrButton("Borrar historial", cb.clearHistory, Modifier.padding(vertical = LrSpacing.s), style = LrButtonStyle.Quiet)
                }
                CustomizeTab.GESTURES -> {
                    GestureChoice("Deslizar hacia abajo", settings.swipeDown, "", appLabel, cb, allowApp = false) { a, _ -> u { it.copy(swipeDown = a) } }
                    GestureChoice("Deslizar a la izquierda", settings.swipeLeft, settings.swipeLeftApp, appLabel, cb) { a, k -> u { it.copy(swipeLeft = a, swipeLeftApp = k ?: it.swipeLeftApp) } }
                    GestureChoice("Deslizar a la derecha", settings.swipeRight, settings.swipeRightApp, appLabel, cb) { a, k -> u { it.copy(swipeRight = a, swipeRightApp = k ?: it.swipeRightApp) } }
                    GestureChoice("Doble toque", settings.doubleTap, settings.doubleTapApp, appLabel, cb) { a, k -> u { it.copy(doubleTap = a, doubleTapApp = k ?: it.doubleTapApp) } }
                    Caption("Deslizar hacia arriba abre todas las apps. Los gestos laterales empiezan lejos de los bordes, así no chocan con el gesto de volver de HyperOS.")
                }
                CustomizeTab.MOTION -> {
                    Choice("Velocidad de las animaciones", MotionSpeed.entries, settings.motion, { it.label }) { v -> u { it.copy(motion = v) } }
                    Caption("Reducida las quita. También se quitan solas si en Android elegiste «Quitar animaciones». Los gestos siguen al dedo siempre.")
                    Choice("Al abrir la caja de apps", BoxTransition.entries, settings.transition, { it.label }) { v -> u { it.copy(transition = v) } }
                    Toggle("Filas en cascada", settings.cascade, "Al abrir la caja, las apps llegan una detrás de otra") { v -> u { it.copy(cascade = v) } }
                    Toggle("Letras que se abren", settings.railWave, "El abecedario se separa alrededor del dedo") { v -> u { it.copy(railWave = v) } }
                    Toggle(
                        "Pedir la frecuencia máxima", settings.maxRefresh,
                        if (settings.holePower == HolePower.SAVER) "Con el fondo en bajo consumo no se pide: decide el teléfono" else "120 Hz mientras el Launcher está a la vista. Sin esto, decide el teléfono y gasta menos",
                    ) { v -> u { it.copy(maxRefresh = v) } }
                }
                CustomizeTab.ACCESS -> {
                    Toggle("Texto en negrita", settings.boldText) { v -> u { it.copy(boldText = v) } }
                    Toggle("Contraste alto", settings.highContrast, "Textos más claros y paneles más oscuros") { v -> u { it.copy(highContrast = v) } }
                    Toggle("Menos transparencia", settings.lessTransparency, "Tarjetas y caja de apps con fondo sólido") { v -> u { it.copy(lessTransparency = v) } }
                    Toggle("Menos movimiento", settings.motion == MotionSpeed.REDUCED, "Sin animaciones ni viajes de cámara. El disco sigue girando") { v -> u { it.copy(motion = if (v) MotionSpeed.REDUCED else MotionSpeed.NORMAL) } }
                    Toggle("Vibrar al recorrer el abecedario", settings.haptics) { v -> u { it.copy(haptics = v) } }
                    Toggle("Letra de lectura fácil", settings.font == FontChoice.READABLE, "Atkinson Hyperlegible, pensada para baja visión") { v -> u { it.copy(font = if (v) FontChoice.READABLE else FontChoice.LR) } }
                    Slider("Tamaño del texto", settings.textScale, 0.8f..1.6f, ::pct) { v -> u { it.copy(textScale = step(v)) } }
                    Caption("Con TalkBack, el abecedario ofrece una acción por letra en su menú de acciones.")
                }
                CustomizeTab.BACKUPS -> {
                    LrButton("Guardar la configuración actual", { cb.askText("Nombre de la copia", "Mi configuración") { cb.snapshot(it) } },
                        Modifier.fillMaxWidth().padding(vertical = LrSpacing.s), style = LrButtonStyle.Primary)
                    Caption("Al salir de Personalizar se guarda una copia automática si cambiaste algo.")
                    LrButton("Volver a los valores de fábrica", cb.reset, style = LrButtonStyle.Quiet)
                    Caption("También vuelven la distribución y los íconos originales. Antes se guarda una copia. Favoritos, carpetas y categorías no se tocan.")
                    Spacer(Modifier.height(LrSpacing.m))
                    LrButton("Guardar todo en un archivo", cb.copies.save, Modifier.fillMaxWidth().padding(vertical = LrSpacing.xs))
                    LrButton("Traer todo de un archivo", cb.copies.bring, Modifier.fillMaxWidth().padding(vertical = LrSpacing.xs))
                    Caption("Configuración, escritorio, íconos, favoritos, carpetas, secciones y apps ocultas. Sirve para pasar a otro teléfono o a otra versión del Launcher. Los widgets no: Android los ata a cada instalación.")
                    cb.copies.undo?.let { LrButton("Volver a como estaba antes de traerlo", it, style = LrButtonStyle.Quiet) }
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

/** Values in steps of 5 %: the text next to the slider is what is saved. */
private fun step(v: Float): Float = Math.round(v * 20f) / 20f

/** What the hole is doing at this moment, measured by the hole itself. */
@Composable
private fun HoleReadout(hole: HoleLink) {
    var now by remember { mutableStateOf<HoleStatus?>(null) }
    LaunchedEffect(hole) { while (true) { now = hole.status(); delay(500) } }
    val s = now ?: return
    if (s.width == 0) return
    val why = when (s.brake) {
        Brake.BATTERY -> " Bajó por la batería."
        Brake.HEAT -> " Bajó porque el teléfono está caliente."
        Brake.SLOW -> " Bajó porque no llegaba a tiempo."
        Brake.NONE -> ""
    }
    val r = s.rhythm
    fun ms(v: Float) = String.format(Locale.getDefault(), "%.1f ms", v)
    val doing = if (s.resting) "Ahora mismo no dibuja nada." else buildString {
        append("Medido ahora: ${s.fps} por segundo, a ${s.width}×${s.height}.")
        if (r.frames > 0) append(" Entre cuadros: ${ms(r.median)}, y el 99 % en ${ms(r.p99)} o menos. Llegaron tarde ${r.late} de ${r.frames}.")
        if (r.cpu > 0f) append(" Cada uno ocupa ${ms(r.cpu)} de procesador")
        if (r.cpu > 0f && r.gpu > 0f) append(" y ${ms(r.gpu)} de gráficos")
        if (r.cpu > 0f) append(".")
    }
    LrText("$doing$why", style = Lr.type.caption, color = Lr.colors.accent, modifier = Modifier.padding(vertical = LrSpacing.xs))
}

@Composable
private fun LivePreview(
    drawer: Boolean, settings: LauncherSettings, home: HomeModel, apps: List<AppEntry>, letters: List<Pair<Char, List<AppEntry>>>, lrApps: List<LrSlot>, box: BoxModel, repo: AppRepository,
) {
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
                    Box(Modifier.fillMaxSize()) {
                        if (drawer) {
                            PreviewDrawer(settings, (box.all as? DrawerContent.Alphabetical)?.model?.rows?.mapNotNull { (it as? AppRow)?.value } ?: apps, repo)
                        } else {
                            HomeContent(home, settings, lrApps, repo, { _, _ -> }, {}, {}, {}, { _, _ -> }, null, preview = true, free = FreeParts(letters = letters.map { it.first }, rail = true))
                        }
                        if (settings.showAlphabetRail && (drawer || settings.desk == null)) AlphabetRail(letters.map { it.first }, settings.hand, false, screenH, {}, {}, {}, enabled = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewDrawer(settings: LauncherSettings, apps: List<AppEntry>, repo: AppRepository) {
    val m = marginsFor(settings)
    Column(Modifier.fillMaxSize().background(Space.Void.copy(alpha = if (settings.lessTransparency) 1f else settings.boxOpacity)).padding(top = 90.dp, start = m.start, end = m.end)) {
        LrText("Aplicaciones", style = Lr.type.numericLarge, modifier = Modifier.padding(start = 16.dp, bottom = LrSpacing.l))
        val sample = apps.take(24)
        if (settings.drawerStyle == DrawerStyle.LIST) {
            sample.take(14).forEach { AppListRow(it, repo, listIcon(settings), { _, _ -> }, {}, follow = true) }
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
internal fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    LrText(
        label, style = Lr.type.label, color = if (on) Lr.colors.background else Lr.colors.textSecondary,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Lr.colors.accent else Lr.colors.surface)
            .lrPressable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp, vertical = 11.dp),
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
    LrSwitchRow(title, value, onChange, detail = detail)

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
