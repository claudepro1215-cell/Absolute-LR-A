package dev.absolutelr.launcher.ui

import android.content.pm.ShortcutInfo
import android.graphics.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrActionRow
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.Group
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.LrProblem
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.Category
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.LrApp
import dev.absolutelr.launcher.data.LrAppState
import dev.absolutelr.launcher.data.LrSlot
import dev.absolutelr.launcher.data.Section

/** Bottom-sheet contents of the launcher. Kept during the exit animation by the caller. */
internal sealed interface LauncherSheet {
    data object None : LauncherSheet
    data class AppActions(val entry: AppEntry) : LauncherSheet
    data class FolderPicker(val entry: AppEntry) : LauncherSheet
    data class CategoryPicker(val entry: AppEntry) : LauncherSheet
    data class SectionPicker(val entry: AppEntry) : LauncherSheet
    data class FolderActions(val folderId: String, val name: String) : LauncherSheet
    data class GroupActions(val group: Group, val custom: Boolean) : LauncherSheet
    data class TextInput(val title: String, val initial: String, val onDone: (String) -> Unit) : LauncherSheet
    data class PickApp(val title: String, val without: Set<String> = emptySet(), val onPick: (AppEntry) -> Unit) : LauncherSheet
    /** [back]: where it goes once chosen. */
    data class PickIcon(val place: IconPlace, val entry: AppEntry, val back: LauncherSheet = None) : LauncherSheet
    data class Bar(val place: IconPlace) : LauncherSheet
    /** A piece of the desktop that is being arranged. */
    data class Piece(val id: String) : LauncherSheet
    data object AddPiece : LauncherSheet
    data object PickWidget : LauncherSheet
    data object LeaveEditor : LauncherSheet
    data object HomeMenu : LauncherSheet
    data class LrTrouble(val problem: LrProblem) : LauncherSheet
}

@Composable
private fun SheetHeader(title: String, subtitle: String? = null, entry: AppEntry? = null, repo: AppRepository? = null) {
    Row(Modifier.padding(bottom = LrSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        if (entry != null && repo != null) {
            AppIconImage(entry, repo, 44.dp)
            Spacer(Modifier.width(LrSpacing.m))
        }
        Column {
            LrText(title, style = Lr.type.headline, maxLines = 1)
            subtitle?.let { LrText(it, style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1) }
        }
    }
}

@Composable
internal fun ColumnScope.AppActionsContent(
    entry: AppEntry,
    repo: AppRepository,
    isFavorite: Boolean,
    inDock: Boolean,
    isFloating: Boolean,
    folderOf: HomeItem.Folder?,
    isTopLevelFavorite: Boolean,
    category: String,
    section: String?,
    loadShortcuts: suspend (AppEntry) -> List<ShortcutInfo>,
    shortcutIcon: suspend (ShortcutInfo, Int) -> ImageBitmap?,
    onShortcut: (ShortcutInfo) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleDock: () -> Unit,
    onToggleFloating: () -> Unit,
    onMoveFloating: (Int) -> Unit,
    onFolder: () -> Unit,
    onTakeOut: () -> Unit,
    onMove: (Int) -> Unit,
    onCategory: () -> Unit,
    onSection: () -> Unit,
    onHide: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    /** To move it on the desktop. Null if it is not there. */
    onArrange: (() -> Unit)? = null,
    /** The places where it is, whose icon can be another one. */
    places: List<IconPlace> = emptyList(),
    onIcon: (IconPlace) -> Unit = {},
) {
    SheetHeader(entry.label, if (entry.isWorkProfile) "Perfil de trabajo" else entry.packageName, entry, repo)
    val loaded by loadedFor(entry.key, { null }) { loadShortcuts(entry) }
    val shortcuts = loaded.orEmpty()
    if (shortcuts.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Lr.colors.surfaceRaised.copy(alpha = 0.6f)).padding(vertical = 4.dp)) {
            shortcuts.forEach { s ->
                val px = with(LocalDensity.current) { 22.dp.roundToPx() }
                val icon by loadedFor(s.`package` to s.id, { null }) { shortcutIcon(s, px) }
                Row(
                    Modifier.fillMaxWidth().lrPressable(role = Role.Button) { onShortcut(s) }.padding(horizontal = LrSpacing.m, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icon?.let { Image(it, null, Modifier.size(22.dp)) } ?: Spacer(Modifier.size(22.dp))
                    Spacer(Modifier.width(LrSpacing.m))
                    LrText((s.shortLabel ?: s.longLabel ?: "").toString(), style = Lr.type.body, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(LrSpacing.s))
    }
    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
        onArrange?.let { LrActionRow("Mover en el escritorio", DeskIcons.All, it, tone = LrTone.Accent) }
        places.forEach { p -> LrActionRow(if (places.size == 1) "Cambiar ícono" else "Cambiar ícono · ${p.title()}", LrIcons.Image, { onIcon(p) }) }
        LrActionRow(if (isFavorite) "Quitar de favoritos" else "Agregar a favoritos", if (isFavorite) LrIcons.Close else LrIcons.Plus, onToggleFavorite)
        if (isTopLevelFavorite) {
            Row {
                LrActionRow("Subir", LrIcons.ChevronLeft, { onMove(-1) }, Modifier.weight(1f))
                LrActionRow("Bajar", LrIcons.ChevronRight, { onMove(1) }, Modifier.weight(1f))
            }
        }
        LrActionRow(if (inDock) "Quitar de la barra inferior" else "Poner en la barra inferior", LrIcons.Display, onToggleDock)
        LrActionRow(if (isFloating) "Quitar de la barra flotante" else "Agregar a la barra flotante", LrIcons.Pulse, onToggleFloating)
        if (isFloating) {
            Row {
                LrActionRow("Subir en la barra", LrIcons.ChevronLeft, { onMoveFloating(-1) }, Modifier.weight(1f))
                LrActionRow("Bajar", LrIcons.ChevronRight, { onMoveFloating(1) }, Modifier.weight(1f))
            }
        }
        if (folderOf != null) LrActionRow("Sacar de “${folderOf.name}”", LrIcons.Folder, onTakeOut)
        else LrActionRow("Agregar a una carpeta", LrIcons.Folder, onFolder)
        LrActionRow("Categoría: $category", LrIcons.Grid, onCategory)
        LrActionRow("Sección: ${section ?: "Sin ordenar"}", LrIcons.Sliders, onSection)
        LrActionRow("Ocultar", LrIcons.Close, onHide, tone = LrTone.Muted)
        LrActionRow("Información de la app", LrIcons.Info, onInfo)
        LrActionRow("Desinstalar", LrIcons.Trash, onUninstall, tone = LrTone.Critical)
    }
}

@Composable
internal fun ColumnScope.FolderPickerContent(folders: List<HomeItem.Folder>, onPick: (String) -> Unit, onNew: () -> Unit) {
    SheetHeader("Agregar a carpeta")
    folders.forEach { f -> LrActionRow("${f.name} · ${f.keys.size}", LrIcons.Folder, { onPick(f.id) }) }
    LrActionRow("Nueva carpeta", LrIcons.Plus, onNew, tone = LrTone.Accent)
}

@Composable
internal fun ColumnScope.CategoryPickerContent(categories: List<Category>, current: String, onPick: (String) -> Unit, onNew: () -> Unit) {
    SheetHeader("Categoría")
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        categories.forEach { c -> LrActionRow(c.name, if (c.id == current) LrIcons.Check else null, { onPick(c.id) }, tone = if (c.id == current) LrTone.Accent else LrTone.Neutral) }
        LrActionRow("Nueva categoría", LrIcons.Plus, onNew, tone = LrTone.Accent)
    }
}

@Composable
internal fun ColumnScope.SectionPickerContent(sections: List<Section>, current: String?, onPick: (String) -> Unit, onUnsorted: () -> Unit, onNew: () -> Unit) {
    SheetHeader("Mover a sección", "Organización personalizada")
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        sections.forEach { s -> LrActionRow(s.name, if (s.id == current) LrIcons.Check else null, { onPick(s.id) }, tone = if (s.id == current) LrTone.Accent else LrTone.Neutral) }
        LrActionRow("Sin ordenar", if (current == null) LrIcons.Check else null, onUnsorted)
        LrActionRow("Nueva sección", LrIcons.Plus, onNew, tone = LrTone.Accent)
    }
}

@Composable
internal fun ColumnScope.GroupActionsContent(
    group: Group, custom: Boolean, onRename: () -> Unit, onMove: (Int) -> Unit, onDelete: () -> Unit, onMoveApps: () -> Unit,
) {
    SheetHeader(group.title, "${group.apps.size} apps")
    if (group.isUserGroup) {
        LrActionRow("Renombrar", LrIcons.Sliders, onRename)
        if (custom) {
            Row {
                LrActionRow("Subir", LrIcons.ChevronLeft, { onMove(-1) }, Modifier.weight(1f))
                LrActionRow("Bajar", LrIcons.ChevronRight, { onMove(1) }, Modifier.weight(1f))
            }
        }
        LrActionRow(if (custom) "Eliminar sección" else "Eliminar categoría", LrIcons.Trash, onDelete, tone = LrTone.Critical)
    } else {
        LrText(
            "Categoría automática. Para cambiar la categoría de una app, mantenela presionada.",
            style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.padding(bottom = LrSpacing.s),
        )
    }
    LrActionRow("Organizar apps de esta lista", LrIcons.Grid, onMoveApps)
}

@Composable
internal fun ColumnScope.TextInputContent(title: String, initial: String, onDone: (String) -> Unit) {
    var text by remember(title, initial) { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    SheetHeader(title)
    BasicTextField(
        value = text,
        onValueChange = { text = it.take(40) },
        singleLine = true,
        textStyle = Lr.type.title.copy(color = Lr.colors.textPrimary),
        cursorBrush = SolidColor(Lr.colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onDone(text) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).clip(RoundedCornerShape(14.dp))
            .background(Lr.colors.surfaceRaised).padding(LrSpacing.m),
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Spacer(Modifier.height(LrSpacing.m))
    LrButton("Listo", { if (text.isNotBlank()) onDone(text) }, Modifier.fillMaxWidth(), style = LrButtonStyle.Primary, enabled = text.isNotBlank())
}

@Composable
internal fun ColumnScope.PickAppContent(title: String, apps: List<AppEntry>, repo: AppRepository, onPick: (AppEntry) -> Unit) {
    SheetHeader(title)
    Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
        apps.forEach { e -> AppListRow(e, repo, 34.dp, { a, _ -> onPick(a) }, {}) }
    }
}

@Composable
internal fun ColumnScope.HomeMenuContent(
    onCustomize: () -> Unit, onWallpaper: () -> Unit, onWidget: () -> Unit, lrApps: List<LrSlot>, repo: AppRepository, onOpenLr: (LrSlot) -> Unit, onSystemSettings: () -> Unit,
    onLrSettings: (LrSlot) -> Unit = {}, orphan: AppEntry? = null, onRemoveOrphan: (AppEntry) -> Unit = {}, onArrange: () -> Unit = {},
) {
    SheetHeader("LR Launcher")
    LrActionRow("Editar escritorio", DeskIcons.All, onArrange, tone = LrTone.Accent)
    LrActionRow("Personalizar", LrIcons.Sliders, onCustomize, tone = LrTone.Accent)
    LrActionRow("Fondo de pantalla", LrIcons.Image, onWallpaper)
    LrActionRow("Agregar widget", LrIcons.Plus, onWidget)
    lrApps.filter { it.state is LrAppState.Ready }.forEach { slot ->
        Row(
            Modifier.fillMaxWidth().lrPressable(role = Role.Button) { onOpenLr(slot) }.heightIn(min = 52.dp).padding(horizontal = LrSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LrAppIcon(slot, repo, 36.dp)
            Spacer(Modifier.width(LrSpacing.m))
            LrText(slot.label, style = Lr.type.body, maxLines = 1)
        }
    }
    // a page of LR Optimizer, one touch away
    lrApps.firstOrNull { it.app == LrApp.OPTIMIZER && it.state is LrAppState.Ready }?.let { slot -> LrActionRow(LrApp.SETTINGS_TITLE, LrIcons.Gear, { onLrSettings(slot) }) }
    LrActionRow("Ajustes del sistema", LrIcons.Chip, onSystemSettings)
    orphan?.let { e -> LrActionRow("Quitar ${e.label}", LrIcons.Trash, { onRemoveOrphan(e) }, tone = LrTone.Muted) }
}

@Composable
internal fun ColumnScope.FolderActionsContent(name: String, onOpen: () -> Unit, onRename: () -> Unit, onMove: ((Int) -> Unit)?, onDissolve: () -> Unit, onArrange: () -> Unit = {}) {
    SheetHeader(name, "Carpeta")
    LrActionRow("Abrir", LrIcons.Folder, onOpen)
    LrActionRow("Mover en el escritorio", DeskIcons.All, onArrange, tone = LrTone.Accent)
    LrActionRow("Renombrar", LrIcons.Sliders, onRename)
    // on the free desktop the order says nothing: each one is where it was put
    if (onMove != null) Row {
        LrActionRow("Subir", LrIcons.ChevronLeft, { onMove(-1) }, Modifier.weight(1f))
        LrActionRow("Bajar", LrIcons.ChevronRight, { onMove(1) }, Modifier.weight(1f))
    }
    LrActionRow("Deshacer carpeta", LrIcons.Trash, onDissolve, tone = LrTone.Critical)
}

/** An LR app that did not open: why, and the real way out. */
@Composable
internal fun ColumnScope.LrTroubleContent(
    problem: LrProblem, slot: LrSlot, repo: AppRepository, onDownloads: () -> Unit, onInfo: () -> Unit, onOpen: (LrSlot) -> Unit,
) {
    val name = slot.label
    // it may have been installed while this was on screen
    val arrived = slot.state is LrAppState.Ready && problem.state !is LrAppState.Ready
    Row(Modifier.padding(bottom = LrSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        LrAppIcon(slot, repo, 48.dp)
        Spacer(Modifier.width(LrSpacing.m))
        LrText(
            when {
                arrived -> "$name ya está lista"
                problem.state == LrAppState.Missing -> "$name no está instalada"
                problem.state == LrAppState.Off -> "$name está desactivada"
                else -> "Android no dejó abrir $name"
            },
            style = Lr.type.headline,
        )
    }
    LrText(
        when {
            arrived -> "Se instaló recién. Podés abrirla desde acá."
            problem.state == LrAppState.Missing -> "Instalá su APK y esta tarjeta empieza a funcionar sola: el Launcher se entera sin reiniciarse."
            problem.state == LrAppState.Off -> "Se activa desde la información de la app, en los ajustes del teléfono."
            else -> "Está instalada, pero el sistema rechazó la apertura. Mirá en su información si está bloqueada o suspendida."
        },
        style = Lr.type.body, color = Lr.colors.textSecondary, modifier = Modifier.padding(bottom = LrSpacing.s),
    )
    when {
        arrived -> LrActionRow("Abrir $name", LrIcons.ChevronRight, { onOpen(slot) }, tone = LrTone.Accent)
        problem.state == LrAppState.Missing -> LrActionRow("Ver las descargas en GitHub", LrIcons.Share, onDownloads, tone = LrTone.Accent)
        problem.state == LrAppState.Off -> LrActionRow("Abrir la información de la app", LrIcons.Info, onInfo, tone = LrTone.Accent)
        else -> {
            LrActionRow("Reintentar", LrIcons.Rotate, { onOpen(slot) }, tone = LrTone.Accent)
            LrActionRow("Información de la app", LrIcons.Info, onInfo)
        }
    }
}

/** Open folder: a glass card that grows from the centre over a dimmed home. */
@Composable
internal fun FolderOverlay(
    folder: HomeCell.FolderCell?,
    visible: Boolean,
    repo: AppRepository,
    iconSize: Int,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val motion = LocalMotion.current
    AnimatedVisibility(visible, enter = fadeIn(motion.quick()), exit = fadeOut(motion.quick())) {
        Box(Modifier.fillMaxSize().background(Lr.colors.background.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
    }
    AnimatedVisibility(
        visible, enter = fadeIn(motion.quick()) + scaleIn(motion.panel(), initialScale = 0.86f),
        exit = fadeOut(motion.quick()) + scaleOut(motion.quick(), targetScale = 0.92f),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val f = folder ?: return@Box
            Column(
                Modifier
                    .padding(LrSpacing.xl)
                    .fillMaxWidth()
                    .shadow(24.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Lr.colors.surface.copy(alpha = 0.97f))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(LrSpacing.l),
            ) {
                LrText(f.name, style = Lr.type.title, modifier = Modifier.padding(start = LrSpacing.s, bottom = LrSpacing.m))
                f.apps.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        row.forEach { e -> AppTile(e, repo, iconSize.dp, true, { a, r -> onDismiss(); onOpen(a, r) }, onAppMenu, Modifier.weight(1f)) }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
