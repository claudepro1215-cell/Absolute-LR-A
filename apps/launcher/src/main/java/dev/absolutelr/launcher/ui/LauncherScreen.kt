package dev.absolutelr.launcher.ui

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.LrSheet
import dev.absolutelr.launcher.DrawerContent
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.LauncherEvent
import dev.absolutelr.launcher.LauncherViewModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.GestureAction
import dev.absolutelr.launcher.data.Organization
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SWIPE_DOWN_PX_S = 1500f
private const val CENTER_PACKAGE = "dev.absolutelr.center"

@Composable
fun LauncherScreen(vm: LauncherViewModel, widgets: LauncherWidgets) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    LauncherTheme(settings) {
        Box(Modifier.fillMaxSize()) {
            LauncherRoot(vm, widgets)
            LauncherIntro(enabled = !LocalMotion.current.reduced)
        }
    }
}

@Composable
private fun LauncherRoot(vm: LauncherViewModel, widgets: LauncherWidgets) {
    val home by vm.home.collectAsStateWithLifecycle()
    val drawerContent by vm.drawer.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val letters by vm.letters.collectAsStateWithLifecycle()
    val org by vm.organization.collectAsStateWithLifecycle()
    val widgetIds by vm.widgetIds.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val drawer = remember { DrawerController(scope) }
    drawer.motion = motion
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val searchFocus = remember { FocusRequester() }

    var sheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var lastSheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var lastFolder by remember { mutableStateOf<HomeCell.FolderCell?>(null) }
    var pendingSearchFocus by remember { mutableStateOf(false) }
    var customizing by remember { mutableStateOf(false) }
    var settingsOnEnter by remember { mutableStateOf(settings) }
    var pendingWidget by remember { mutableIntStateOf(-1) }

    fun showSheet(s: LauncherSheet) {
        if (s != LauncherSheet.None) lastSheet = s
        sheet = s
    }

    fun closeSheet() { sheet = LauncherSheet.None }

    fun closeAll(animated: Boolean) {
        sheet = LauncherSheet.None
        openFolderId = null
        if (animated) drawer.animateTo(0f) else drawer.snapClosed()
    }

    fun openCustomize() {
        closeAll(animated = false)
        settingsOnEnter = vm.settings.value
        customizing = true
    }

    fun closeCustomize() {
        if (vm.settings.value != settingsOnEnter) vm.snapshot("Automática")
        customizing = false
    }

    drawer.onClose = {
        keyboard?.hide()
        focus.clearFocus()
        vm.setQuery("")
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                LauncherEvent.CloseAll -> { if (customizing) closeCustomize(); closeAll(animated = true) }
                LauncherEvent.Reset -> closeAll(animated = false)
            }
        }
    }

    // search focus once the drawer has finished opening
    LaunchedEffect(pendingSearchFocus) {
        if (!pendingSearchFocus) return@LaunchedEffect
        snapshotFlow { drawer.isOpen }.first { it }
        runCatching { searchFocus.requestFocus() }
        keyboard?.show()
        pendingSearchFocus = false
    }

    // window blur behind the drawer, in a few steps (a binder call per step, not per frame)
    LaunchedEffect(settings.blur) {
        val w = activity?.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < 31) return@LaunchedEffect
        val wm = context.getSystemService(WindowManager::class.java)
        if (!settings.blur || !wm.isCrossWindowBlurEnabled) {
            runCatching { w.setBackgroundBlurRadius(0) }
            return@LaunchedEffect
        }
        snapshotFlow { (drawer.progress * 6).roundToInt() }.distinctUntilChanged().collect { step ->
            runCatching { w.setBackgroundBlurRadius(step * 14) }
        }
    }

    // warm the icon cache for what appears first
    val density = LocalDensity.current
    LaunchedEffect(loaded, home, settings.iconSizeDp, settings.iconShape) {
        if (!loaded) return@LaunchedEffect
        val favs = home.favorites.flatMap { c -> when (c) { is HomeCell.AppCell -> listOf(c.entry); is HomeCell.FolderCell -> c.apps.take(4) } } + home.dock
        with(density) {
            vm.repo.prefetch(favs, (settings.iconSizeDp * 0.78f).dp.roundToPx(), settings.iconShape)
            val first = (drawerContent as? DrawerContent.Alphabetical)?.model?.rows?.mapNotNull { (it as? dev.absolutelr.launcher.data.AppRow)?.value }?.take(40).orEmpty()
            val size = if (settings.drawerStyle == DrawerStyle.LIST) (settings.iconSizeDp * 0.74f).dp else settings.iconSizeDp.dp
            vm.repo.prefetch(first, size.roundToPx(), settings.iconShape)
        }
    }

    val pickWidget = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pendingWidget
        pendingWidget = -1
        if (id < 0) return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK && widgets.isBound(id)) {
            val info = widgets.manager.getAppWidgetInfo(id)
            if (info?.configure != null && activity != null) {
                runCatching { widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, 0x4C52, null) }
            }
            vm.addWidget(id)
        } else {
            widgets.release(id)
        }
    }
    fun addWidget() {
        closeSheet()
        val id = widgets.allocate()
        pendingWidget = id
        try {
            pickWidget.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        } catch (e: Exception) {
            widgets.release(id)
            pendingWidget = -1
            vm.toast("Este sistema no ofrece el selector de widgets")
        }
    }

    val launch: (AppEntry, Rect?) -> Unit = { entry, bounds -> vm.launch(entry, bounds, revealOptions(view, bounds)) }
    val appMenu: (AppEntry) -> Unit = { showSheet(LauncherSheet.AppActions(it)) }

    fun perform(action: GestureAction, appKey: String) {
        when (action) {
            GestureAction.NONE -> Unit
            GestureAction.SEARCH -> { drawer.animateTo(1f); pendingSearchFocus = true }
            GestureAction.DRAWER -> drawer.animateTo(1f)
            GestureAction.NOTIFICATIONS -> if (!expandNotifications(context)) vm.toast("El sistema no permite abrir las notificaciones desde el launcher")
            GestureAction.CUSTOMIZE -> openCustomize()
            GestureAction.OPEN_APP -> vm.findApp(appKey)?.let { launch(it, null) } ?: vm.toast("Elegí la app en Personalizar › Gestos")
        }
    }

    BackHandler(enabled = true) {}
    BackHandler(enabled = drawer.isVisible) { drawer.animateTo(0f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        drawer.heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val widthPx = constraints.maxWidth.toFloat()
        val dragState = rememberDraggableState { dy -> drawer.dragBy(dy) }
        val currentSettings by rememberUpdatedState(settings)
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val wasClosed = !drawer.isVisible
                drawer.settle(-velocity)
                if (wasClosed && velocity > SWIPE_DOWN_PX_S) perform(currentSettings.swipeDown, "")
            },
        )
        val edge = with(density) { 36.dp.toPx() }
        val swipeMin = with(density) { 90.dp.toPx() }
        val homeGestures = Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { perform(currentSettings.doubleTap, currentSettings.doubleTapApp) },
                    onLongPress = { showSheet(LauncherSheet.HomeMenu) },
                )
            }
            .pointerInput(Unit) {
                // horizontal swipes that start away from the screen edges (the edges belong to the system back gesture)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.position.x < edge || down.position.x > widthPx - edge) return@awaitEachGesture
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        dx += c.position.x - c.previousPosition.x
                        dy += c.position.y - c.previousPosition.y
                    }
                    if (abs(dx) > swipeMin && abs(dx) > abs(dy) * 2) {
                        if (dx < 0) perform(currentSettings.swipeLeft, currentSettings.swipeLeftApp)
                        else perform(currentSettings.swipeRight, currentSettings.swipeRightApp)
                    }
                }
            }

        if (!customizing) {
            HomeContent(
                home = home,
                settings = settings,
                letters = letters,
                repo = vm.repo,
                onOpen = launch,
                onAppMenu = appMenu,
                onOpenFolder = { id -> openFolderId = id },
                onFolderMenu = { id ->
                    val f = home.favorites.firstOrNull { it.id == id } as? HomeCell.FolderCell
                    if (f != null) showSheet(LauncherSheet.FolderActions(f.id, f.name))
                },
                widgets = { WidgetArea(widgetIds, widgets) },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // read only here (draw phase): dragging never recomposes the home page
                        val p = drawer.progress
                        alpha = 1f - p
                        val s = 1f - 0.06f * p
                        scaleX = s
                        scaleY = s
                    }
                    .then(homeGestures)
                    .then(dragModifier),
            )
        }

        if (drawer.isVisible && !customizing) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = drawer.progress
                        alpha = p
                        translationY = (1f - p) * size.height * 0.08f
                    }
                    .background(Color(0xFF080B10).copy(alpha = if (settings.blur) 0.78f else 0.9f))
                    .then(dragModifier),
            ) {
                DrawerView(
                    content = drawerContent,
                    search = search,
                    settings = settings,
                    repo = vm.repo,
                    drawer = drawer,
                    searchFocus = searchFocus,
                    loaded = loaded,
                    actions = DrawerActions(
                        onQuery = vm::setQuery,
                        onOpen = { e, r, fromSearch -> vm.launch(e, r, revealOptions(view, r), fromSearch) },
                        onMenu = appMenu,
                        onStyle = { s -> vm.updateSettings { it.copy(drawerStyle = s) } },
                        onGroupMenu = { g -> showSheet(LauncherSheet.GroupActions(g, settings.drawerStyle == DrawerStyle.CUSTOM)) },
                        onNewGroup = {
                            if (settings.drawerStyle == DrawerStyle.CUSTOM) showSheet(LauncherSheet.TextInput("Nueva sección", "") { n -> vm.addSection(n); closeSheet() })
                            else showSheet(LauncherSheet.TextInput("Nueva categoría", "") { n -> vm.addCategory(n); closeSheet() })
                        },
                        loadShortcuts = vm::shortcuts,
                        shortcutIcon = { s, px -> vm.repo.shortcutIcon(s, px) },
                        onShortcut = vm::startShortcut,
                        onClearHistory = vm::clearSearchHistory,
                    ),
                )
            }
        }

        // ---- folder
        val folder = openFolderId?.let { id -> home.favorites.firstOrNull { it.id == id } as? HomeCell.FolderCell }
        SideEffect { if (folder != null) lastFolder = folder }
        LaunchedEffect(openFolderId, folder == null) {
            val id = openFolderId
            if (id != null && folder == null && vm.layout.value.folders().none { it.id == id }) openFolderId = null
        }
        FolderOverlay(
            folder = folder ?: lastFolder,
            visible = folder != null,
            repo = vm.repo,
            iconSize = settings.iconSizeDp,
            onOpen = launch,
            onAppMenu = appMenu,
            onDismiss = { openFolderId = null },
        )

        // ---- customisation
        AnimatedVisibility(
            visible = customizing,
            enter = fadeIn(motion.quick()) + slideInVertically(motion.panel()) { it / 6 },
            exit = fadeOut(motion.quick()) + slideOutVertically(motion.quick()) { it / 8 },
        ) {
            val apps by vm.apps.collectAsStateWithLifecycle()
            val hidden by vm.hiddenApps.collectAsStateWithLifecycle()
            val snapshots by vm.snapshots.collectAsStateWithLifecycle()
            CustomizeScreen(
                settings = settings, home = home, apps = apps, letters = letters, hidden = hidden,
                customCategories = org.customCategories, snapshots = snapshots, widgetIds = widgetIds, widgets = widgets,
                repo = vm.repo, appLabel = { k -> vm.findApp(k)?.label },
                cb = CustomizeCallbacks(
                    update = vm::updateSettings,
                    askText = { t, i, done -> showSheet(LauncherSheet.TextInput(t, i) { v -> done(v); closeSheet() }) },
                    askApp = { t, pick -> showSheet(LauncherSheet.PickApp(t) { e -> pick(e); closeSheet() }) },
                    snapshot = vm::snapshot,
                    restore = vm::restore,
                    deleteSnapshot = vm::deleteSnapshot,
                    unhide = { e -> vm.setHidden(e, false) },
                    addCategory = { vm.addCategory(it) },
                    renameCategory = vm::renameCategory,
                    deleteCategory = vm::deleteCategory,
                    addWidget = ::addWidget,
                    removeWidget = { id -> vm.removeWidget(id); widgets.release(id) },
                    wallpaper = { safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla")) },
                    clearHistory = vm::clearSearchHistory,
                    close = ::closeCustomize,
                ),
            )
        }

        // ---- bottom sheet (content kept during the exit animation)
        LrSheet(visible = sheet != LauncherSheet.None, onDismiss = ::closeSheet) {
            when (val s = if (sheet == LauncherSheet.None) lastSheet else sheet) {
                is LauncherSheet.AppActions -> {
                    val e = s.entry
                    val fav = layout.isOnHome(e.key)
                    AppActionsContent(
                        entry = e, repo = vm.repo, isFavorite = fav, inDock = layout.isInDock(e.key), isFloating = layout.isFloating(e.key), folderOf = layout.folderOf(e.key),
                        isTopLevelFavorite = layout.grid.any { it is dev.absolutelr.launcher.data.HomeItem.App && it.key == e.key },
                        category = org.allCategories.firstOrNull { it.id == org.categoryOf(e.key, e.autoCategory) }?.name ?: "",
                        section = org.sectionOf(e.key)?.name,
                        loadShortcuts = vm::shortcuts,
                        shortcutIcon = { sc, px -> vm.repo.shortcutIcon(sc, px) },
                        onShortcut = { sc -> closeSheet(); vm.startShortcut(sc) },
                        onToggleFavorite = { if (fav) vm.removeFromHome(e) else vm.addToHome(e); closeSheet() },
                        onToggleDock = { vm.toggleDock(e); closeSheet() },
                        onToggleFloating = {
                            vm.toggleFloating(e)
                            if (!layout.isFloating(e.key) && !vm.settings.value.showFloating) vm.updateSettings { it.copy(showFloating = true) }
                            closeSheet()
                        },
                        onMoveFloating = { d -> vm.moveFloating(e, d) },
                        onFolder = { showSheet(LauncherSheet.FolderPicker(e)) },
                        onTakeOut = { vm.takeOutOfFolder(e); closeSheet() },
                        onMove = { d -> vm.moveFavorite("a:${e.key}", d) },
                        onCategory = { showSheet(LauncherSheet.CategoryPicker(e)) },
                        onSection = { showSheet(LauncherSheet.SectionPicker(e)) },
                        onHide = { vm.setHidden(e, true); closeSheet() },
                        onInfo = { vm.openAppInfo(e); closeSheet() },
                        onUninstall = { vm.uninstall(e); closeSheet() },
                    )
                }
                is LauncherSheet.FolderPicker -> FolderPickerContent(
                    folders = layout.folders(),
                    onPick = { id -> vm.addToFolder(s.entry, id); closeSheet() },
                    onNew = {
                        val id = vm.createFolder(s.entry)
                        closeSheet()
                        if (id != null) openFolderId = id
                    },
                )
                is LauncherSheet.CategoryPicker -> CategoryPickerContent(
                    categories = org.allCategories,
                    current = org.categoryOf(s.entry.key, s.entry.autoCategory),
                    onPick = { id -> vm.setCategory(s.entry, id); closeSheet() },
                    onNew = { showSheet(LauncherSheet.TextInput("Nueva categoría", "") { n -> vm.setCategory(s.entry, vm.addCategory(n)); closeSheet() }) },
                )
                is LauncherSheet.SectionPicker -> SectionPickerContent(
                    sections = org.sections,
                    current = org.sectionOf(s.entry.key)?.id,
                    onPick = { id -> vm.moveToSection(s.entry, id); closeSheet() },
                    onUnsorted = { vm.moveToSection(s.entry, Organization.UNSORTED_ID); closeSheet() },
                    onNew = { showSheet(LauncherSheet.TextInput("Nueva sección", "") { n -> vm.moveToSection(s.entry, vm.addSection(n)); closeSheet() }) },
                )
                is LauncherSheet.FolderActions -> FolderActionsContent(
                    name = s.name,
                    onOpen = { closeSheet(); openFolderId = s.folderId },
                    onRename = { showSheet(LauncherSheet.TextInput("Renombrar carpeta", s.name) { n -> vm.renameFolder(s.folderId, n); closeSheet() }) },
                    onMove = { d -> vm.moveFavorite(s.folderId, d) },
                    onDissolve = { vm.dissolveFolder(s.folderId); closeSheet() },
                )
                is LauncherSheet.GroupActions -> GroupActionsContent(
                    group = s.group, custom = s.custom,
                    onRename = {
                        showSheet(LauncherSheet.TextInput("Renombrar", s.group.title) { n ->
                            if (s.custom) vm.renameSection(s.group.id, n) else vm.renameCategory(s.group.id, n)
                            closeSheet()
                        })
                    },
                    onMove = { d -> vm.moveSection(s.group.id, d) },
                    onDelete = { if (s.custom) vm.deleteSection(s.group.id) else vm.deleteCategory(s.group.id); closeSheet() },
                    onMoveApps = { closeSheet(); vm.toast("Mantené presionada una app de la lista para moverla") },
                )
                is LauncherSheet.TextInput -> TextInputContent(s.title, s.initial, s.onDone)
                is LauncherSheet.PickApp -> {
                    val apps by vm.apps.collectAsStateWithLifecycle()
                    PickAppContent(s.title, apps, vm.repo, s.onPick)
                }
                LauncherSheet.HomeMenu -> HomeMenuContent(
                    onCustomize = { closeSheet(); openCustomize() },
                    onWallpaper = { closeSheet(); safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla")) },
                    onWidget = ::addWidget,
                    onCenter = launchIntent(context, CENTER_PACKAGE)?.let { intent -> { closeSheet(); context.startActivity(intent) } },
                    onSystemSettings = { closeSheet(); safeStart(context, Intent(Settings.ACTION_SETTINGS)) },
                )
                LauncherSheet.None -> Unit
            }
        }
    }
}

/** Clip-reveal from the icon's bounds; the window manager animates it, not us. */
private fun revealOptions(view: View, bounds: Rect?) = bounds?.let {
    ActivityOptions.makeClipRevealAnimation(view, it.left, it.top, it.width(), it.height()).toBundle()
}

private fun launchIntent(context: Context, pkg: String): Intent? =
    context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** StatusBarManager.expandNotificationsPanel (EXPAND_STATUS_BAR). Not public API: may be refused by the system. */
@Suppress("WrongConstant")
private fun expandNotifications(context: Context): Boolean = runCatching {
    val sb = context.getSystemService("statusbar") ?: return false
    sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
    true
}.getOrDefault(false)
