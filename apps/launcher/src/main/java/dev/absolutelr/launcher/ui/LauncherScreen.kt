package dev.absolutelr.launcher.ui

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.LrSheet
import dev.absolutelr.launcher.DrawerContent
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.HoleWallpaper
import dev.absolutelr.launcher.LauncherActivity
import dev.absolutelr.launcher.LauncherEvent
import dev.absolutelr.launcher.LauncherViewModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRow
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.Backup
import dev.absolutelr.launcher.data.Desk
import dev.absolutelr.launcher.data.BoxTransition
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.EcoStyle
import dev.absolutelr.launcher.data.GestureAction
import dev.absolutelr.launcher.data.HolePower
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeStyle
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.NameAt
import dev.absolutelr.launcher.data.Plot
import dev.absolutelr.launcher.data.Side
import dev.absolutelr.launcher.data.LrAppState
import dev.absolutelr.launcher.data.LrSlot
import dev.absolutelr.launcher.data.Organization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SWIPE_DOWN_PX_S = 1500f

/** Part of the height that the finger travels from home to the box. */
private const val REACH = 0.62f

@Composable
fun LauncherScreen(vm: LauncherViewModel, widgets: LauncherWidgets) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    LauncherTheme(settings) {
        Box(Modifier.fillMaxSize()) {
            LauncherRoot(vm, widgets)
            // with the live hole behind, the hole itself is the entrance
            LauncherIntro(enabled = !LocalMotion.current.reduced && settings.backdrop != Backdrop.HOLE)
        }
    }
}

@Composable
private fun LauncherRoot(vm: LauncherViewModel, widgets: LauncherWidgets) {
    val home by vm.home.collectAsStateWithLifecycle()
    val box by vm.box.collectAsStateWithLifecycle()
    val lrApps by vm.lrApps.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val search = vm.search.collectAsStateWithLifecycle() // read only by the search: a letter does not compose all this again
    val letters by vm.letters.collectAsStateWithLifecycle()
    val org by vm.organization.collectAsStateWithLifecycle()
    val widgetIds by vm.widgetIds.collectAsStateWithLifecycle()
    val orphan by vm.orphan.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val drawer = remember { DrawerController(scope) }
    drawer.motion = motion
    val hole = remember { HoleLink() }
    drawer.onProgress = hole::depth
    val state = remember { BoxState(settings.boxTab) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val searchFocus = remember { FocusRequester() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val presence = remember { Presence(scope, here = vm.home.value.ready) }
    presence.motion = motion

    var sheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var lastSheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var lastFolder by remember { mutableStateOf<HomeCell.FolderCell?>(null) }
    var customizing by remember { mutableStateOf(false) }
    var customizeTab by remember { mutableStateOf(CustomizeTab.HOME) }
    var settingsOnEnter by remember { mutableStateOf(settings) }
    var pendingWidget by remember { mutableIntStateOf(-1) }
    // the desktop: what is being arranged, and the request to begin, with what it begins with
    val editor = vm.editor
    val map = remember { DeskMap() }
    var arrange by remember { mutableStateOf<String?>(null) }
    var pictureFor by remember { mutableStateOf<LauncherSheet.PickIcon?>(null) }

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

    fun openCustomize(tab: CustomizeTab = CustomizeTab.HOME) {
        closeAll(animated = false)
        customizeTab = tab
        settingsOnEnter = vm.settings.value
        customizing = true
    }

    /** [select]: the piece that is already chosen when it opens; "" for none. */
    fun openEditor(select: String = "") {
        closeAll(animated = false)
        customizing = false
        arrange = select
    }

    fun closeCustomize() {
        if (vm.settings.value != settingsOnEnter) vm.snapshot("Automática")
        customizing = false
    }

    drawer.onClose = {
        keyboard?.hide()
        focus.clearFocus()
    }

    /** Everything as it was when the editor opened, also the widgets that were brought meanwhile. */
    fun cancelEdit() {
        vm.editor?.let { e -> (vm.widgetIds.value - e.before.widgets.toSet()).forEach { vm.removeWidget(it); widgets.release(it) } }
        vm.leaveDesk()
    }

    /** What can be done with a bar, from wherever it is being done: [back] is where it goes on after choosing something. */
    fun barActions(place: IconPlace, back: LauncherSheet = LauncherSheet.None): BarActions {
        val apps = if (place == IconPlace.DOCK) home.dock else home.floating
        return BarActions(
            order = { vm.arrange(place, it) }, icon = { e -> showSheet(LauncherSheet.PickIcon(place, e, back)) }, remove = { e -> vm.takeOut(place, e) },
            add = { showSheet(LauncherSheet.PickApp("Agregar a la ${place.title().lowercase()}", apps.map { it.key }.toSet()) { e -> vm.addTo(place, e); showSheet(back) }) },
            restore = if (place == IconPlace.FLOATING) vm::restoreColumn else null,
        )
    }

    /** The piece of the desktop where this app is. */
    fun pieceOf(e: AppEntry): String? = when {
        settings.homeStyle != HomeStyle.MINIMAL && layout.grid.any { it is HomeItem.App && it.key == e.key } -> Desk.APP + e.key
        settings.showFloating && layout.isFloating(e.key) -> Desk.COLUMN
        settings.showDock && layout.isInDock(e.key) -> Desk.DOCK
        lrApps.any { (it.state as? LrAppState.Ready)?.entry?.key == e.key } && settings.eco != EcoStyle.HIDDEN -> Desk.LR + lrApps.first { (it.state as? LrAppState.Ready)?.entry?.key == e.key }.app.name
        else -> null
    }

    // what is written goes to the search, and only in this direction
    LaunchedEffect(Unit) { state.text.follow(vm::setQuery) }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                LauncherEvent.CloseAll -> when {
                    vm.editor == null -> { if (customizing) closeCustomize(); closeAll(animated = true) }
                    // the button of home, in the middle of arranging: nothing is lost without asking
                    vm.unsaved -> showSheet(LauncherSheet.LeaveEditor)
                    else -> { closeSheet(); cancelEdit() }
                }
                // it goes to choose a picture and comes back: what was open is what it comes back to. And what is being arranged waits for whoever is coming back
                LauncherEvent.Reset -> if (pictureFor == null && vm.editor == null) closeAll(animated = false)
            }
        }
    }
    LaunchedEffect(Unit) { vm.lrProblem.collect { showSheet(LauncherSheet.LrTrouble(it)) } }

    // closed: the next time it starts from the section the person chose
    LaunchedEffect(settings.boxTab) { if (!drawer.isMoved) state.reset(settings.boxTab) }
    LaunchedEffect(Unit) {
        snapshotFlow { drawer.isVisible }.collectLatest { seen ->
            if (seen) { state.tidy(vm.settings.value.boxTab); return@collectLatest }
            state.stale = true
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                // it closed because an app was opened: the work waits until home has finished coming back, not in the middle of it
                lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
                delay(450)
            }
            state.tidy(vm.settings.value.boxTab)
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { drawer.isOpen }.collect { open -> if (open && vm.settings.value.searchOnOpen && !state.fromRail) state.searching = true }
    }

    // home comes in when its apps are known, and settles again each time that the person comes back to it
    LaunchedEffect(home.ready) { if (!home.ready) delay(1_200); presence.ready() }
    val left = remember { booleanArrayOf(false) }
    // our hole may be the wallpaper of Android: then this window has none, and lets that one through. The person can change it while the launcher is out
    var hosted by remember { mutableStateOf(HoleWallpaper.home) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { left[0] = true; if (hosted) HoleWallpaper.depth(0f) } // the lock screen sees it from its usual distance
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        hole.depth(drawer.progress)
        // asked apart: while the phone unlocks, the service of the wallpapers is busy, and home has to be drawn before anything else
        scope.launch { hosted = withContext(Dispatchers.Default) { HoleWallpaper.look(context) } }
        if (left[0]) { left[0] = false; presence.back() }
    }

    // what is behind: with a hole of its own or black, the system does not have to draw the wallpaper underneath
    LaunchedEffect(settings.backdrop, hosted) {
        val w = activity?.window ?: return@LaunchedEffect
        if (settings.backdrop == Backdrop.WALLPAPER || settings.backdrop == Backdrop.HOLE && hosted) w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER) else w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    }
    LaunchedEffect(settings.maxRefresh, settings.holePower) {
        // asking for 120 Hz and for low consumption at the same time would make no sense
        (activity as? LauncherActivity)?.preferFastest(settings.maxRefresh && settings.holePower != HolePower.SAVER)
    }

    // [SearchPane] asks for the keyboard when it is ready; leaving it, the keyboard goes
    LaunchedEffect(state.searching) { if (!state.searching) { keyboard?.hide(); focus.clearFocus() } }

    // window blur behind the drawer, in steps (a binder call per step, not per frame). Only over the wallpaper of the phone:
    // the hole is already dimmed by the box, and blurring it on every one of its frames would cost more than drawing it
    LaunchedEffect(settings.blur, settings.backdrop) {
        val w = activity?.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < 31) return@LaunchedEffect
        val wm = context.getSystemService(WindowManager::class.java)
        if (!settings.blur || settings.backdrop != Backdrop.WALLPAPER || !wm.isCrossWindowBlurEnabled) {
            runCatching { w.setBackgroundBlurRadius(0) }
            return@LaunchedEffect
        }
        snapshotFlow { (drawer.progress * 14).roundToInt() }.distinctUntilChanged().collect { step ->
            runCatching { w.setBackgroundBlurRadius(step * 6) }
        }
    }

    // warm the icon cache for what appears first
    val density = LocalDensity.current
    val everything = box.all // it is known a moment after home: without waiting for it, the first opening found the list without icons
    LaunchedEffect(loaded, home, everything, settings.iconSizeDp, settings.iconShape) {
        if (!loaded) return@LaunchedEffect
        val favs = home.favorites.flatMap { c -> when (c) { is HomeCell.AppCell -> listOf(c.entry); is HomeCell.FolderCell -> c.apps.take(4) } } + home.dock + home.floating
        with(density) {
            vm.repo.prefetch(favs, listIcon(settings).roundToPx(), settings.iconShape)
            val first = (everything as? DrawerContent.Alphabetical)?.model?.rows?.mapNotNull { (it as? AppRow)?.value }.orEmpty()
            val size = if (settings.drawerStyle == DrawerStyle.LIST) listIcon(settings) else settings.iconSizeDp.dp
            vm.repo.prefetch(first.take(40), size.roundToPx(), settings.iconShape)
            // the rest of the list, unhurried: scrolling fast must not find empty places
            delay(900)
            vm.repo.prefetch(first.drop(40).take(80), size.roundToPx(), settings.iconShape)
        }
    }

    /** It is ours now. Some ask for something before showing anything. */
    fun arrived(id: Int) {
        val info = widgets.manager.getAppWidgetInfo(id)
        if (info?.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL == 0 && activity != null) runCatching { widgets.asking = id; widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, LauncherWidgets.ASKED, null) }
        if (!vm.settings.value.showWidgets) vm.updateSettings { it.copy(showWidgets = true) }
        vm.addWidget(id)
    }
    val pickWidget = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pendingWidget
        pendingWidget = -1
        if (id >= 0) { if (r.resultCode == Activity.RESULT_OK && widgets.isBound(id)) arrived(id) else widgets.release(id) }
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val p = pictureFor
        pictureFor = null
        if (p != null && uri != null) { vm.pickPicture(p.place, p.entry.key, uri); showSheet(p.back) }
    }
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { it?.let(vm::saveCopy) }
    val bringCopy = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::bringCopy) }
    fun ask(open: () -> Unit) { try { open() } catch (e: Exception) { vm.toast("Este sistema no ofrece el selector de archivos") } }

    /** Android has to let this launcher show it: it asks once for each one, or for all of them from then on if the person says so. */
    fun bring(offer: WidgetOffer) {
        closeSheet()
        val id = widgets.allocate()
        if (widgets.bind(id, offer)) { arrived(id); return }
        pendingWidget = id
        try { pickWidget.launch(widgets.ask(id, offer)) } catch (e: Exception) {
            widgets.release(id)
            pendingWidget = -1
            vm.toast("Este sistema no deja agregar widgets a otros launchers")
        }
    }

    fun addWidget() = showSheet(LauncherSheet.PickWidget)

    val launch: (AppEntry, Rect?) -> Unit = { entry, bounds -> hole.pulse(0.3f); vm.launch(entry, bounds, revealOptions(view, bounds)) }
    // light runs through the disk only if the app really opened
    val openLr: (LrSlot, Rect?) -> Unit = { slot, bounds -> if (vm.openLr(slot, bounds, revealOptions(view, bounds))) hole.pulse(0.8f) }
    val appMenu: (AppEntry) -> Unit = { showSheet(LauncherSheet.AppActions(it)) }

    fun perform(action: GestureAction, appKey: String) {
        when (action) {
            GestureAction.NONE -> Unit
            GestureAction.SEARCH -> { state.tidy(settings.boxTab); state.searching = true; drawer.animateTo(1f) }
            GestureAction.DRAWER -> drawer.animateTo(1f)
            GestureAction.NOTIFICATIONS -> if (!expandNotifications(context)) vm.toast("El sistema no permite abrir las notificaciones desde el launcher")
            GestureAction.CUSTOMIZE -> openCustomize()
            GestureAction.OPEN_APP -> vm.findApp(appKey)?.let { launch(it, null) } ?: vm.toast("Elegí la app en Personalizar › Gestos")
        }
    }

    BackHandler(enabled = true) {}
    BackHandler(enabled = editor != null) { if (vm.unsaved) showSheet(LauncherSheet.LeaveEditor) else cancelEdit() }
    BoxBack(drawer) { if (state.searching && drawer.isOpen) { state.text.clear(); state.searching = false } else drawer.animateTo(0f) }

    LauncherBackdrop(settings, hole, peek = customizing, hosted = hosted)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        drawer.heightPx = (constraints.maxHeight * REACH).coerceAtLeast(1f)
        val widthPx = constraints.maxWidth.toFloat()
        val dragState = rememberDraggableState { dy -> drawer.dragBy(dy) }
        val currentSettings by rememberUpdatedState(settings)
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val wasClosed = !drawer.isMoved
                drawer.settle(-velocity)
                if (wasClosed && velocity > SWIPE_DOWN_PX_S) perform(currentSettings.swipeDown, "")
            },
        )
        val frame = rememberFrame(maxWidth, maxHeight)
        val marks = remember(letters) { letters.map { it.first } }
        val railOnHome = settings.homeStyle != HomeStyle.GRID
        val rail = remember { RailTravel(scope) }
        rail.motion = motion
        // home has to be on screen, still and from its start: from there each piece takes the place that it has
        LaunchedEffect(arrange, customizing) {
            val select = arrange
            if (select == null || customizing) return@LaunchedEffect
            map.scroll?.scrollTo(0)
            repeat(3) { withFrameNanos { } }
            val now = vm.settings.value
            val tall = with(density) { railHeight(marks.size, screenHeight).value }
            val railAt = if (now.showAlphabetRail && railOnHome && marks.isNotEmpty()) (if (now.hand == Hand.RIGHT) Side.RIGHT else Side.LEFT) to frame.height * (1 - RailRise) - tall else null
            vm.edit(now.desk ?: map.read(frame, density, railAt), select.ifEmpty { null })
            arrange = null
        }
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

        // for when home has more than fits and scrolls by itself: what it has left over moves the box
        val leftover = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = if (drawer.isMoved) Offset(0f, drawer.dragBy(available.y)) else Offset.Zero
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (available.y < 0f && source == NestedScrollSource.UserInput) Offset(0f, drawer.dragBy(available.y)) else Offset.Zero
                override suspend fun onPreFling(available: Velocity): Velocity { if (!drawer.isMoved) return Velocity.Zero; drawer.settle(-available.y); return available }
                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (available.y > SWIPE_DOWN_PX_S) { perform(currentSettings.swipeDown, ""); return available }
                    return Velocity.Zero
                }
            }
        }

        if (!customizing) CompositionLocalProvider(LocalPresence provides presence) {
            HomeContent(
                home = home,
                settings = settings,
                lrApps = lrApps,
                repo = vm.repo,
                onOpenLr = openLr,
                overscroll = leftover,
                onOpen = launch,
                onAppMenu = appMenu,
                onOpenFolder = { id -> openFolderId = id },
                onFolderMenu = { id ->
                    val f = home.favorites.firstOrNull { it.id == id } as? HomeCell.FolderCell
                    if (f != null) showSheet(LauncherSheet.FolderActions(f.id, f.name))
                },
                widgets = { WidgetArea(widgetIds, widgets) { map.mark(Desk.WIDGET + it, sized = true) } },
                map = map,
                onAddToColumn = { showSheet(LauncherSheet.Bar(IconPlace.FLOATING)) },
                free = remember(editor, widgetIds, marks, rail) {
                    FreeParts(
                        editor = editor, letters = marks, rail = editor != null, onFound = vm::foundPlaces,
                        widgets = widgetIds.mapNotNull { id -> widgets.about(id, density.density, context.packageManager)?.let { (h, name) -> Triple(id, h, name) } }, widget = { WidgetAlone(it, widgets) },
                        onPlace = { id, p -> if (id == Desk.RAIL && rail.home != p) rail.home = p },
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // read only here (draw phase): dragging never recomposes the home page
                        val p = drawer.progress
                        val here = presence.pageAt
                        alpha = (1f - p * 1.6f).coerceAtLeast(0f) * here.coerceIn(0f, 1f)
                        // over the hole or black there is nothing that needs the page to be painted apart in order to fade
                        compositingStrategy = if (settings.backdrop == Backdrop.WALLPAPER) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
                        val s = (0.96f + 0.04f * here) * when (settings.transition) { BoxTransition.APPROACH -> 1f + 0.10f * p; BoxTransition.RISE -> 1f - 0.05f * p; BoxTransition.FADE -> 1f }
                        scaleX = s
                        scaleY = s
                    }
                    .then(if (editor == null) homeGestures.then(dragModifier) else Modifier),
            )
        }
        if (editor != null) {
            DeskSurface(editor, frame)
            DeskTools(
                editor, frame,
                ToolActions(
                    save = { vm.saveDesk(); closeSheet() }, cancel = { cancelEdit(); closeSheet() }, edit = { showSheet(LauncherSheet.Piece(it)) }, add = { showSheet(LauncherSheet.AddPiece) },
                    original = { vm.originalDesk(); closeSheet(); vm.toast("Volvió la distribución original. La tuya quedó en Personalizar › Copias") },
                    editable = { it != Desk.RAIL && !it.startsWith(Desk.WIDGET) && !it.startsWith(Desk.LR) },
                ),
            )
        }

        val boxActions = remember(settings.drawerStyle) {
            BoxActions(
                onOpen = { e, r, fromSearch ->
                    hole.pulse(0.3f)
                    if (fromSearch) vm.setQuery(state.text.now) // the history keeps what was written, up to the last letter
                    vm.launch(e, r, revealOptions(view, r), fromSearch)
                },
                onMenu = appMenu,
                onGroupMenu = { g -> showSheet(LauncherSheet.GroupActions(g, settings.drawerStyle == DrawerStyle.CUSTOM)) },
                onNewGroup = {
                    if (settings.drawerStyle == DrawerStyle.CUSTOM) showSheet(LauncherSheet.TextInput("Nueva sección", "") { n -> vm.addSection(n); closeSheet() })
                    else showSheet(LauncherSheet.TextInput("Nueva categoría", "") { n -> vm.addCategory(n); closeSheet() })
                },
                onCustomize = { openCustomize(CustomizeTab.APPS) },
                loadShortcuts = vm::shortcuts,
                shortcutIcon = { s, px -> vm.repo.shortcutIcon(s, px) },
                onShortcut = vm::startShortcut,
                onClearHistory = vm::clearSearchHistory,
                onClearRecents = vm::clearRecents,
            )
        }
        if (!customizing && editor == null) Ready(drawer, loaded) {
            // the veil does not travel with the box: scaled, it would leave the edges uncovered
            val veil = if (settings.lessTransparency) 1f else settings.boxOpacity
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Space.Void, alpha = veil * drawer.progress) })
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = drawer.progress
                        alpha = p
                        when (settings.transition) {
                            BoxTransition.APPROACH -> { val s = 0.93f + 0.07f * p; scaleX = s; scaleY = s }
                            BoxTransition.RISE -> translationY = (1f - p) * size.height * 0.10f
                            BoxTransition.FADE -> Unit
                        }
                    }
                    .then(dragModifier),
            ) {
                AppBox(
                    model = box,
                    search = { search.value },
                    settings = settings,
                    repo = vm.repo,
                    drawer = drawer,
                    state = state,
                    searchFocus = searchFocus,
                    loaded = loaded,
                    actions = boxActions,
                )
            }
        }

        // ---- the alphabet: one, shared by home and the box, so it does not move when one becomes the other
        if (settings.showAlphabetRail && !customizing && editor == null && letters.isNotEmpty()) RailPlace({ !state.searching && (railOnHome || drawer.isVisible) }) { on, light ->
            // where the person put it on home; in the box, at its edge as always: there the list leaves room for it
            val free = settings.desk != null && railOnHome
            fun away() = if (free) 1f - rail.at(drawer.progress) else 0f
            AlphabetRail(
                letters = marks, hand = settings.hand, wave = settings.railWave && !motion.reduced, screenHeight = screenHeight,
                onStar = { state.focus = null; drawer.animateTo(0f) },
                onLetter = { c -> state.tidy(settings.boxTab); state.letter(c); if (!drawer.isOpen) drawer.animateTo(1f) },
                onRelease = { state.focus = null; rail.release(drawer.progress) },
                onTouch = { rail.hold(drawer.progress) },
                toRight = { val left = settings.hand == Hand.LEFT; val h = rail.home; if (away() < 0.5f || h == null) left else h.cx < frame.width / 2 },
                modifier = if (!free) Modifier else Modifier.graphicsLayer {
                    val p = away(); val h = rail.home
                    if (p <= 0f || h == null) return@graphicsLayer
                    // from its place at the edge to the one on home. The rail is drawn RailRise above this layer: when it is scaled, so is that
                    val d = density.density; val s = 1f + (h.w * d / size.width - 1f) * p; val rise = frame.height * RailRise * d
                    val x0 = if (settings.hand == Hand.RIGHT) frame.width * d - size.width else 0f; val y0 = frame.height * d - size.height
                    transformOrigin = TransformOrigin(0f, 0f); scaleX = s; scaleY = s
                    translationX = (h.x * d - x0) * p
                    translationY = (h.y * d - (y0 - rise)) * p - rise + rise * s
                },
                enabled = on,
                alpha = { light() * presence.pageAt.coerceIn(0f, 1f) * (if (railOnHome) 1f else drawer.progress) },
            )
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
            val canUndoBring by vm.canUndoBring.collectAsStateWithLifecycle()
            val onLock = remember(hosted) { hosted && HoleWallpaper.onLock(context) }
            CustomizeScreen(
                first = customizeTab, settings = settings, home = home, apps = apps, letters = letters, hidden = hidden, lrApps = lrApps, hole = hole, box = box,
                customCategories = org.customCategories, snapshots = snapshots, widgetIds = widgetIds, widgets = widgets,
                repo = vm.repo, appLabel = { k -> vm.findApp(k)?.label },
                cb = CustomizeCallbacks(
                    update = vm::updateSettings,
                    askText = { t, i, done -> showSheet(LauncherSheet.TextInput(t, i) { v -> done(v); closeSheet() }) },
                    askApp = { t, pick -> showSheet(LauncherSheet.PickApp(t) { e -> pick(e); closeSheet() }) },
                    snapshot = vm::snapshot,
                    restore = vm::restore,
                    deleteSnapshot = vm::deleteSnapshot,
                    copies = FileCopies({ ask { saveCopy.launch(Backup.FILE) } }, { ask { bringCopy.launch(arrayOf("text/plain", "application/octet-stream")) } }, if (canUndoBring) vm::undoBring else null),
                    unhide = { e -> vm.setHidden(e, false) },
                    addCategory = { vm.addCategory(it) },
                    renameCategory = vm::renameCategory,
                    deleteCategory = vm::deleteCategory,
                    addWidget = ::addWidget,
                    removeWidget = { id -> vm.removeWidget(id); widgets.release(id) },
                    wallpaper = { safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla")) },
                    lock = LockHole(home = hosted, lock = onLock) {
                        if (HoleWallpaper.offers(context).none { i -> runCatching { context.startActivity(i) }.isSuccess }) vm.toast("Este sistema no ofrece la pantalla de fondos animados")
                    },
                    clearHistory = vm::clearSearchHistory,
                    clearRecents = vm::clearRecents,
                    reset = vm::resetSettings,
                    close = ::closeCustomize,
                    arrange = { if (vm.settings.value != settingsOnEnter) vm.snapshot("Automática"); openEditor() },
                    original = vm::originalDesk,
                    bar = { place -> barActions(place) },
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
                        isTopLevelFavorite = settings.desk == null && layout.grid.any { it is HomeItem.App && it.key == e.key },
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
                        onArrange = pieceOf(e)?.let { id -> { openEditor(id) } },
                        places = buildList {
                            if (settings.homeStyle != HomeStyle.MINIMAL && layout.grid.any { it is HomeItem.App && it.key == e.key }) add(IconPlace.HOME)
                            if (settings.showFloating && layout.isFloating(e.key)) add(IconPlace.FLOATING)
                            if (settings.showDock && layout.isInDock(e.key)) add(IconPlace.DOCK)
                        },
                        onIcon = { p -> showSheet(LauncherSheet.PickIcon(p, e)) },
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
                    onMove = if (settings.desk == null) ({ d: Int -> vm.moveFavorite(s.folderId, d) }) else null,
                    onArrange = { openEditor(s.folderId) },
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
                    PickAppContent(s.title, apps.filter { it.key !in s.without }, vm.repo, s.onPick)
                }
                LauncherSheet.HomeMenu -> HomeMenuContent(
                    onCustomize = { closeSheet(); openCustomize() },
                    onWallpaper = { closeSheet(); safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla")) },
                    onWidget = ::addWidget,
                    lrApps = lrApps, repo = vm.repo, onOpenLr = { closeSheet(); openLr(it, null) },
                    onSystemSettings = { closeSheet(); safeStart(context, Intent(Settings.ACTION_SETTINGS)) },
                    onLrSettings = { closeSheet(); if (vm.openLrSettings(it)) hole.pulse(0.8f) },
                    orphan = orphan, onRemoveOrphan = { closeSheet(); vm.uninstall(it) },
                    onArrange = { openEditor() },
                )
                is LauncherSheet.PickIcon -> {
                    val apps by vm.apps.collectAsStateWithLifecycle()
                    PickIconContent(
                        s.entry, s.place, apps, vm.repo,
                        onPick = { p -> vm.pickIcon(s.place, s.entry.key, p); showSheet(s.back) },
                        onPicture = { pictureFor = s; ask { pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
                    )
                }
                is LauncherSheet.Bar -> BarContent(s.place, if (s.place == IconPlace.DOCK) home.dock else home.floating, vm.repo, settings, vm::updateSettings, barActions(s.place, s))
                LauncherSheet.AddPiece -> AddPieceContent(
                    settings, onWidget = ::addWidget, update = { c -> vm.updateSettings(c); closeSheet() },
                    onApp = { showSheet(LauncherSheet.PickApp("Agregar al escritorio", layout.grid.mapNotNull { (it as? HomeItem.App)?.key }.toSet()) { e -> if (settings.homeStyle == HomeStyle.MINIMAL) vm.updateSettings { it.copy(homeStyle = HomeStyle.LIST) }; vm.addToHome(e); closeSheet() }) },
                )
                LauncherSheet.PickWidget -> PickWidgetContent(widgets, ::bring)
                LauncherSheet.LeaveEditor -> LeaveContent({ vm.saveDesk(); closeSheet() }, { cancelEdit(); closeSheet() }, ::closeSheet)
                is LauncherSheet.Piece -> when (s.id) {
                    Desk.COLUMN, Desk.DOCK -> { val place = if (s.id == Desk.DOCK) IconPlace.DOCK else IconPlace.FLOATING; BarContent(place, if (place == IconPlace.DOCK) home.dock else home.floating, vm.repo, settings, vm::updateSettings, barActions(place, s)) }
                    Desk.CLOCK, Desk.INFO -> PieceClockContent(s.id == Desk.CLOCK, settings, vm::updateSettings)
                    else -> {
                        val cell = home.favorites.firstOrNull { it.id == s.id }; val app = (cell as? HomeCell.AppCell)?.entry; val f = cell as? HomeCell.FolderCell
                        if (cell != null) PieceAppContent(
                            app?.label ?: f?.name ?: "", editor?.items?.get(s.id)?.name ?: NameAt.AUTO, { n -> editor?.name(s.id, n) },
                            onIcon = app?.let { e -> { showSheet(LauncherSheet.PickIcon(IconPlace.HOME, e, s)) } },
                            onRename = f?.let { { showSheet(LauncherSheet.TextInput("Renombrar carpeta", it.name) { n -> vm.renameFolder(it.id, n); closeSheet() }) } },
                            onRemove = { if (app != null) vm.removeFromHome(app) else if (f != null) vm.dissolveFolder(f.id); editor?.lose(s.id); closeSheet() },
                        )
                    }
                }
                is LauncherSheet.LrTrouble -> LrTroubleContent(
                    problem = s.problem, repo = vm.repo,
                    // the state now, not the one of the failure: it may have been installed while this was open
                    slot = lrApps.first { it.app == s.problem.app },
                    onDownloads = { closeSheet(); vm.openLrDownloads() },
                    onInfo = { closeSheet(); vm.openLrInfo(s.problem.app) },
                    onOpen = { slot -> closeSheet(); openLr(slot, null) },
                )
                LauncherSheet.None -> Unit
            }
        }
    }
}

/**
 * The box, ready behind home before it is asked for. Composing it takes several frames, and until 2.0.1 that happened in the first
 * moment of every opening, right under the finger. Closed, it is measured but not placed: it is neither drawn nor touched.
 */
@Composable
private fun Ready(drawer: DrawerController, loaded: Boolean, content: @Composable BoxScope.() -> Unit) {
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) { if (loaded) { delay(700); warm = true } } // once home has finished coming in
    if (!warm && !drawer.isVisible) return
    Box(
        Modifier.fillMaxSize().layout { what, limits ->
            val p = what.measure(limits)
            layout(p.width, p.height) { if (drawer.isVisible) p.place(0, 0) }
        },
        content = content,
    )
}

/**
 * The alphabet between its place on home and the one of the box. While a finger is on it, it does not move: the letters would go by under a finger that is still.
 */
private class RailTravel(private val scope: kotlinx.coroutines.CoroutineScope) {
    /** Where the person put it. Read while drawing. */
    var home by mutableStateOf<Plot?>(null)
    var motion: MotionSpeedSpec = MotionSpeedSpec.NORMAL
    private var held by mutableStateOf<Float?>(null)
    private val late = Animatable(0f)

    fun at(progress: Float): Float = held ?: (progress + late.value).coerceIn(0f, 1f)
    fun hold(progress: Float) { held = at(progress) }
    fun release(progress: Float) {
        val from = held ?: return
        scope.launch { late.snapTo(from - progress); held = null; late.animateTo(0f, motion.panel()) }
    }
}

/** On its own so that opening and closing does not compose the whole screen again. */
@Composable
private fun BoxBack(drawer: DrawerController, onBack: () -> Unit) = BackHandler(enabled = drawer.isVisible, onBack = onBack)

/** The alphabet leaves and comes back with the search, instead of being there in one frame and not in the next. */
@Composable
private fun BoxScope.RailPlace(wanted: () -> Boolean, rail: @Composable BoxScope.(on: Boolean, light: () -> Float) -> Unit) {
    val ask by rememberUpdatedState(wanted)
    val on by remember { derivedStateOf { ask() } }
    val light = remember { Animatable(if (on) 1f else 0f) }
    val motion = LocalMotion.current
    LaunchedEffect(on) { light.animateTo(if (on) 1f else 0f, motion.quick()) }
    val gone by remember { derivedStateOf { light.value == 0f } }
    if (on || !gone) rail(on) { light.value }
}

/** Clip-reveal from the icon's bounds; the window manager animates it, not us. */
private fun revealOptions(view: View, bounds: Rect?) = bounds?.let {
    ActivityOptions.makeClipRevealAnimation(view, it.left, it.top, it.width(), it.height()).toBundle()
}

/** StatusBarManager.expandNotificationsPanel (EXPAND_STATUS_BAR). Not public API: may be refused by the system. */
@Suppress("WrongConstant")
private fun expandNotifications(context: Context): Boolean = runCatching {
    val sb = context.getSystemService("statusbar") ?: return false
    sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
    true
}.getOrDefault(false)
