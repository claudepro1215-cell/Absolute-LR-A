package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.BoxModel
import dev.absolutelr.launcher.DrawerContent
import dev.absolutelr.launcher.Group
import dev.absolutelr.launcher.SearchModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppFilter
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppRow
import dev.absolutelr.launcher.data.AppSort
import dev.absolutelr.launcher.data.BoxTab
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.HeaderRow
import dev.absolutelr.launcher.data.LauncherSettings
import android.content.pm.ShortcutInfo

/** Everything the app box needs to call back into the screen. */
internal class BoxActions(
    val onOpen: (AppEntry, Rect?, Boolean) -> Unit = { _, _, _ -> },
    val onMenu: (AppEntry) -> Unit = {},
    val onGroupMenu: (Group) -> Unit = {},
    val onNewGroup: () -> Unit = {},
    val onCustomize: () -> Unit = {},
    val loadShortcuts: suspend (AppEntry) -> List<ShortcutInfo> = { emptyList() },
    val shortcutIcon: suspend (ShortcutInfo, Int) -> ImageBitmap? = { _, _ -> null },
    val onShortcut: (ShortcutInfo) -> Unit = {},
    val onClearHistory: () -> Unit = {},
    val onClearRecents: () -> Unit = {},
)

/** What the app box is showing. Outlives the box itself. */
@Stable
internal class BoxState(first: BoxTab) {
    var tab by mutableStateOf(first)
    var searching by mutableStateOf(false)

    /** Letter under the finger: the rest of the list dims. */
    var focus by mutableStateOf<Char?>(null)

    /** Letter the list has to go to; it goes back to null when it gets there. */
    var target by mutableStateOf<Char?>(null)

    /** The letters lead to the A–Z list, also when the chosen view or order has none. */
    var byLetter by mutableStateOf(false)

    /** Opened from the alphabet: the person already knows where they are going, no keyboard. */
    var fromRail = false

    /** Goes up each time that the box closes. It stays ready behind home, so the lists have to be told to go back to the start. */
    var round by mutableIntStateOf(0)

    fun letter(c: Char) {
        searching = false
        tab = BoxTab.ALL
        focus = c
        target = c
        fromRail = true
        byLetter = true
    }

    /** What is written in the search. */
    val text = SearchText()

    /** It was closed and nobody has tidied it up yet. */
    var stale = false

    fun reset(first: BoxTab) { tab = first; searching = false; focus = null; target = null; byLetter = false; fromRail = false; stale = false; text.clear(); round++ }

    /** To be called before anything that opens the box: it always starts from the beginning. */
    fun tidy(first: BoxTab) { if (stale) reset(first) }
}

/** Part of the height left free above the first letter: the list starts where the thumb reaches, as in the reference. */
private const val HEAD = 0.215f
private const val TAIL = 0.42f

/**
 * The app box. One column with icon and name, sections at the bottom next to the search button, and everything reachable with
 * one thumb: letters at the edge, sections and search below, and the results of a search growing from the keyboard up.
 */
@Composable
internal fun AppBox(
    model: BoxModel,
    /** Read only by the search itself: a letter does not compose the rest again. */
    search: () -> SearchModel,
    settings: LauncherSettings,
    repo: AppRepository,
    drawer: DrawerController,
    state: BoxState,
    searchFocus: FocusRequester,
    actions: BoxActions,
    loaded: Boolean,
) {
    val motion = LocalMotion.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val head = maxHeight * HEAD
        val tail = maxHeight * TAIL
        AnimatedContent(
            targetState = if (state.searching) null else state.tab,
            transitionSpec = {
                val a = initialState; val b = targetState
                if (a == null || b == null) fadeIn(motion.quick()) togetherWith fadeOut(motion.quick())
                else {
                    val way = if (b.ordinal > a.ordinal) 1 else -1
                    (slideInHorizontally(motion.panel()) { way * it / 5 } + fadeIn(motion.quick())) togetherWith
                        (slideOutHorizontally(motion.panel()) { -way * it / 5 } + fadeOut(motion.quick()))
                }
            },
            label = "box",
        ) { tab ->
            when {
                tab == null -> SearchPane(search, state.text, settings, repo, drawer, searchFocus, actions) { state.text.clear(); state.searching = false }
                !loaded -> Box(Modifier.fillMaxSize())
                tab == BoxTab.ALL -> {
                    val content = model.all
                    val list = settings.drawerStyle == DrawerStyle.LIST
                    when {
                        // letters lead to the A–Z list; if that is what is already there, nothing changes under the finger
                        state.byLetter && !(list && settings.sort == AppSort.AZ) -> AppList(model.letters, "A–Z", count(model, settings), emptyList(), settings, repo, drawer, state, actions, head, tail)
                        content is DrawerContent.Groups -> GroupsBody(content, model, settings, repo, drawer, state, actions, head, tail)
                        content is DrawerContent.Alphabetical && !list -> GridBody(content.model, model, settings, repo, drawer, state, actions, head, tail)
                        content is DrawerContent.Alphabetical -> AppList(content.model, "Aplicaciones", count(model, settings), strip(model, settings), settings, repo, drawer, state, actions, head, tail, footer = true)
                    }
                }
                tab == BoxTab.FAVORITES -> ShortList(model.favorites, "Favoritas", "Mantené presionada una app y elegí «Agregar a favoritos»", settings, repo, drawer, state, actions, head, tail)
                tab == BoxTab.RECENTS -> ShortList(model.recents, "Recientes", "Acá aparecen las últimas apps que abriste desde el Launcher", settings, repo, drawer, state, actions, head, tail, "Borrar" to actions.onClearRecents)
                else -> ShortList(model.games, "Juegos", "No hay juegos. Si falta uno, mantenelo presionado y cambiá su categoría", settings, repo, drawer, state, actions, head, tail)
            }
        }
        // on narrow screens or with large text, the sections keep only their icon
        val labels = maxWidth >= 380.dp && settings.textScale <= 1.2f
        AnimatedVisibility(!state.searching, Modifier.align(Alignment.BottomCenter), enter = fadeIn(motion.quick()) + slideInVertically(motion.panel()) { it / 4 }, exit = fadeOut(motion.quick()) + slideOutVertically(motion.quick()) { it / 4 }) {
            BottomBar(state, settings, labels, Modifier)
        }
    }
}

private fun count(model: BoxModel, s: LauncherSettings): String = when (s.filter) {
    AppFilter.ALL -> "${model.total} apps"
    AppFilter.MINE -> "${model.total} que instalaste"
    AppFilter.SYSTEM -> "${model.total} del teléfono"
} + when (s.sort) { AppSort.AZ -> ""; AppSort.ZA -> " · Z–A"; AppSort.MOST_USED -> " · más usadas primero"; AppSort.NEWEST -> " · más nuevas primero" }

private fun strip(model: BoxModel, s: LauncherSettings): List<AppEntry> = if (s.showRecents) model.recents.take(5) else emptyList()

// ---------------------------------------------------------------------------- head of every section

@Composable
private fun Head(title: String, detail: String, recents: List<AppEntry>, settings: LauncherSettings, repo: AppRepository, actions: BoxActions, height: Dp, action: Pair<String, () -> Unit>? = null, wide: Boolean = false) {
    // in grids the margins belong to the grid itself
    val m = if (wide) Margins(LrSpacing.m - 16.dp, 0.dp) else marginsFor(settings)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(Modifier.fillMaxWidth().heightIn(min = height).padding(start = m.start + 16.dp, end = m.end, top = top + 24.dp, bottom = 10.dp), verticalArrangement = Arrangement.Bottom) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                LrText(title, style = Lr.type.numericLarge, maxLines = 1, modifier = Modifier.semantics { heading() })
                if (detail.isNotEmpty()) LrText(detail, style = Lr.type.label, color = Lr.colors.textTertiary, maxLines = 1)
            }
            if (action != null) LrText(
                action.first, style = Lr.type.label, color = Lr.colors.accent,
                modifier = Modifier.clip(CircleShape).lrPressable(role = Role.Button, onClick = action.second).padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
        if (recents.isNotEmpty()) {
            Row(Modifier.padding(top = 10.dp).graphicsLayer { translationX = -8.dp.toPx() }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                recents.forEach { e -> AppTile(e, repo, listIcon(settings), false, { a, r -> actions.onOpen(a, r, false) }, actions.onMenu, Modifier.width(listIcon(settings) + 16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------- list

@Composable
private fun AppList(
    model: DrawerModel<AppEntry>, title: String, detail: String, recents: List<AppEntry>, settings: LauncherSettings, repo: AppRepository,
    drawer: DrawerController, state: BoxState, actions: BoxActions, head: Dp, tail: Dp, footer: Boolean = false,
) {
    val list = rememberLazyListState()
    LaunchedEffect(state.round) { list.scrollToItem(0) }
    val headPx = with(LocalDensity.current) { head.roundToPx() }
    LaunchedEffect(state.target, model) {
        val c = state.target ?: return@LaunchedEffect
        // the letter lands where the list starts, always at the same height: the eye does not have to look for it
        model.index.firstOrNull { it.first == c }?.let { list.scrollToItem(it.second + 1, -headPx) }
        if (model.index.isNotEmpty()) state.target = null
    }
    val style = LocalListStyle.current
    val motion = LocalMotion.current
    val icon = listIcon(settings)
    val m = marginsFor(settings)
    val cascade = settings.cascade && !motion.reduced
    val open: (AppEntry, Rect?) -> Unit = { a, r -> actions.onOpen(a, r, false) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll), contentPadding = PaddingValues(bottom = tail)) {
        item(key = "head", contentType = "head") { Head(title, detail, recents, settings, repo, actions, head) }
        items(model.rows.size, key = { model.rows[it].key }, contentType = { if (model.rows[it] is HeaderRow) 0 else 1 }) { i ->
            when (val r = model.rows[i]) {
                is HeaderRow -> LrText(
                    if (r.letter == '#') "0–9 #" else r.letter.toString(),
                    style = rowStyle().copy(fontWeight = FontWeight.SemiBold), color = Lr.colors.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .rowLayer(i, list, drawer, cascade, state, r.letter)
                        .padding(start = m.start + 16.dp, end = m.end + 16.dp, top = if (i == 0) 4.dp else 18.dp, bottom = 2.dp)
                        .semantics { heading() },
                    textAlign = if (style.iconRight) androidx.compose.ui.text.style.TextAlign.End else null,
                )
                is AppRow -> AppListRow(
                    r.value, repo, icon, open, actions.onMenu, follow = true, shadow = false,
                    modifier = Modifier
                        .rowLayer(i, list, drawer, cascade, state, DrawerIndex.letterOf(r.value.searchKey))
                        .padding(start = m.start, end = m.end),
                )
            }
        }
        if (footer) item(key = "footer", contentType = "footer") {
            Row(
                Modifier.padding(start = m.start + 8.dp, top = 18.dp).clip(CircleShape).lrPressable(role = Role.Button, onClick = actions.onCustomize).padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LrIcon(LrIcons.Sliders, tint = Lr.colors.accent, size = 20.dp)
                Spacer(Modifier.width(12.dp))
                LrText("Orden, filtros y aspecto", style = Lr.type.body, color = Lr.colors.accent)
            }
        }
    }
}

/** Favourites, recents and games: a short list without letters. */
@Composable
private fun ShortList(
    apps: List<AppEntry>, title: String, empty: String, settings: LauncherSettings, repo: AppRepository, drawer: DrawerController, state: BoxState,
    actions: BoxActions, head: Dp, tail: Dp, action: Pair<String, () -> Unit>? = null,
) {
    val list = rememberLazyListState()
    LaunchedEffect(state.round) { list.scrollToItem(0) }
    val m = marginsFor(settings)
    val cascade = settings.cascade && !LocalMotion.current.reduced
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll), contentPadding = PaddingValues(bottom = tail)) {
        item(key = "head", contentType = "head") { Head(title, when (apps.size) { 0 -> ""; 1 -> "1 app"; else -> "${apps.size} apps" }, emptyList(), settings, repo, actions, head, action.takeIf { apps.isNotEmpty() }) }
        if (apps.isEmpty()) item(key = "empty") {
            LrText(empty, style = Lr.type.body, color = Lr.colors.textSecondary, modifier = Modifier.padding(start = m.start + 16.dp, end = m.end + 24.dp, top = 6.dp))
        }
        items(apps.size, key = { apps[it].key }, contentType = { 1 }) { i ->
            AppListRow(
                apps[i], repo, listIcon(settings), { a, r -> actions.onOpen(a, r, false) }, actions.onMenu, follow = true,
                modifier = Modifier.animateItem().rowLayer(i, list, drawer, cascade, state, null).padding(start = m.start, end = m.end),
            )
        }
    }
}

// ---------------------------------------------------------------------------- grid

private fun spacingOf(settings: LauncherSettings): Dp = when (settings.gridSpacing) { 0 -> 0.dp; 1 -> 6.dp; else -> 14.dp }

@Composable
private fun GridBody(
    grid: DrawerModel<AppEntry>, model: BoxModel, settings: LauncherSettings, repo: AppRepository, drawer: DrawerController,
    state: BoxState, actions: BoxActions, head: Dp, tail: Dp,
) {
    val cells = rememberLazyGridState()
    LaunchedEffect(state.round) { cells.scrollToItem(0) }
    val m = marginsFor(settings)
    LazyVerticalGrid(
        columns = GridCells.Fixed(settings.gridColumns),
        state = cells,
        modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll),
        contentPadding = PaddingValues(start = if (settings.hand == Hand.LEFT) m.start else LrSpacing.m, end = if (settings.hand == Hand.LEFT) LrSpacing.m else m.end, bottom = tail),
        verticalArrangement = Arrangement.spacedBy(spacingOf(settings)),
    ) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }, contentType = "head") { Head("Aplicaciones", count(model, settings), strip(model, settings), settings, repo, actions, head, wide = true) }
        items(
            grid.rows.size,
            key = { grid.rows[it].key },
            span = { if (grid.rows[it] is HeaderRow) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
            contentType = { if (grid.rows[it] is HeaderRow) 0 else 1 },
        ) { i ->
            when (val r = grid.rows[i]) {
                is HeaderRow -> LrText(
                    r.letter.toString(), style = Lr.type.headline, color = Lr.colors.accent,
                    modifier = Modifier.padding(start = LrSpacing.m, top = LrSpacing.s),
                )
                is AppRow -> AppTile(r.value, repo, settings.iconSizeDp.dp, settings.showLabels, { a, rect -> actions.onOpen(a, rect, false) }, actions.onMenu)
            }
        }
    }
}

// ---------------------------------------------------------------------------- categories / custom sections

@Composable
private fun GroupsBody(
    content: DrawerContent.Groups, model: BoxModel, settings: LauncherSettings, repo: AppRepository,
    drawer: DrawerController, state: BoxState, actions: BoxActions, head: Dp, tail: Dp,
) {
    val list = rememberLazyListState()
    LaunchedEffect(state.round) { list.scrollToItem(0) }
    val cols = settings.gridColumns
    val sp = spacingOf(settings)
    val m = marginsFor(settings)
    val left = if (settings.hand == Hand.LEFT) m.start else LrSpacing.m
    val right = if (settings.hand == Hand.LEFT) LrSpacing.m else m.end
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll), contentPadding = PaddingValues(bottom = tail)) {
        item(key = "head", contentType = "head") {
            Box(Modifier.padding(start = left, end = right)) { Head("Aplicaciones", count(model, settings), strip(model, settings), settings, repo, actions, head, wide = true) }
        }
        content.groups.forEach { g ->
            item(key = "g:${g.id}", contentType = "header") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = left, end = right, top = LrSpacing.l)
                        .clip(RoundedCornerShape(14.dp))
                        .lrPressable(role = Role.Button, enabled = g.isUserGroup || !content.editable, onClick = { actions.onGroupMenu(g) })
                        .padding(horizontal = LrSpacing.m, vertical = LrSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LrText(g.title, style = Lr.type.headline, modifier = Modifier.weight(1f))
                    LrText("${g.apps.size}", style = Lr.type.caption, color = Lr.colors.textTertiary)
                    if (g.isUserGroup || !content.editable) {
                        Spacer(Modifier.width(LrSpacing.s))
                        LrIcon(LrIcons.Sliders, tint = Lr.colors.textTertiary, size = 16.dp)
                    }
                }
            }
            val rows = g.apps.chunked(cols)
            items(rows.size, key = { "g:${g.id}:$it" }, contentType = { "row" }) { ri ->
                Row(Modifier.fillMaxWidth().padding(start = left, end = right).padding(vertical = sp / 2)) {
                    rows[ri].forEach { e ->
                        AppTile(e, repo, settings.iconSizeDp.dp, settings.showLabels, { a, r -> actions.onOpen(a, r, false) }, actions.onMenu, Modifier.weight(1f))
                    }
                    repeat(cols - rows[ri].size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (g.apps.isEmpty()) item(key = "g:${g.id}:empty") {
                LrText(
                    "Vacía · mantené presionada una app y elegí “Mover a sección”", style = Lr.type.caption, color = Lr.colors.textTertiary,
                    modifier = Modifier.padding(start = left + LrSpacing.m, end = right, top = LrSpacing.s, bottom = LrSpacing.s),
                )
            }
        }
        item(key = "new", contentType = "new") {
            LrText(
                if (content.editable) "+  Nueva sección" else "+  Nueva categoría",
                style = Lr.type.label, color = Lr.colors.accent,
                modifier = Modifier
                    .padding(start = left + LrSpacing.m, top = LrSpacing.m)
                    .clip(RoundedCornerShape(50))
                    .background(Lr.colors.accent.copy(alpha = 0.10f))
                    .lrPressable(role = Role.Button, onClick = actions.onNewGroup)
                    .padding(horizontal = LrSpacing.l, vertical = LrSpacing.m),
            )
        }
    }
}

// ---------------------------------------------------------------------------- bottom: sections and search

private val BoxTab.icon: ImageVector
    get() = when (this) { BoxTab.ALL -> LrIcons.List; BoxTab.FAVORITES -> LrIcons.Star; BoxTab.RECENTS -> LrIcons.Clock; BoxTab.GAMES -> LrIcons.Gamepad }

@Composable
private fun BottomBar(state: BoxState, settings: LauncherSettings, labels: Boolean, modifier: Modifier) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val solid = LocalFeel.current.solid
    val panel = Lr.colors.surface.copy(alpha = if (solid) 1f else 0.97f)
    val right = settings.hand == Hand.RIGHT
    val beside = if (settings.showAlphabetRail) RailWidth + 6.dp else 16.dp
    val fade = Lr.colors.background
    Box(
        modifier
            .fillMaxWidth()
            // the list goes out under the bar instead of ending against it
            .background(Brush.verticalGradient(listOf(fade.copy(alpha = 0f), fade.copy(alpha = 0.72f), fade.copy(alpha = 0.94f))))
            // the search button goes next to the alphabet, not under it
            .padding(top = 44.dp, bottom = nav + 16.dp, start = if (right) 16.dp else beside, end = if (right) beside else 16.dp),
    ) {
        val sections = @Composable {
            Row(Modifier.clip(CircleShape).background(panel).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                BoxTab.entries.forEach { t -> SectionButton(t, t == state.tab, labels) { state.tab = t; state.byLetter = false } }
            }
        }
        val find = @Composable {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(panel).lrPressable(role = Role.Button) { state.searching = true }.semantics { contentDescription = "Buscar" },
                contentAlignment = Alignment.Center,
            ) { LrIcon(LrIcons.Search, tint = Lr.colors.accent, size = 24.dp) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (right) { sections(); find() } else { find(); sections() }
        }
    }
}

@Composable
private fun SectionButton(tab: BoxTab, on: Boolean, label: Boolean, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val ground by animateColorAsState(if (on) Lr.colors.accent.copy(alpha = 0.18f) else Color.Transparent, motion.quick(), label = "section")
    Row(
        Modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(ground)
            .lrPressable(role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = on; contentDescription = tab.label }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrIcon(tab.icon, tint = if (on) Lr.colors.accent else Lr.colors.textSecondary, size = 22.dp)
        AnimatedVisibility(on && label, enter = expandHorizontally(motion.panel()) + fadeIn(motion.quick()), exit = shrinkHorizontally(motion.panel()) + fadeOut(motion.quick())) {
            LrText(tab.label, style = Lr.type.label, color = Lr.colors.accent, maxLines = 1, modifier = Modifier.padding(start = 8.dp, end = 2.dp))
        }
    }
}

// ---------------------------------------------------------------------------- per-row effects

/**
 * Two effects in one layer, both read in the draw phase only, so that neither recomposes the rows:
 *  - as the box opens, each visible row trails the one above it by a few percent of the travel;
 *  - while a [letter] is under the finger, only its apps stay lit.
 */
private fun Modifier.rowLayer(index: Int, list: LazyListState, drawer: DrawerController, cascade: Boolean, state: BoxState, letter: Char?): Modifier = graphicsLayer {
    var light = 1f
    val p = drawer.progress
    if (cascade && p < 1f) {
        val j = (index - list.firstVisibleItemIndex).coerceIn(0, 12)
        val t = ((p - j * 0.03f) / 0.64f).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) * (1f - t)
        light = 0.3f + 0.7f * e
        translationY = (1f - e) * 26.dp.toPx()
    }
    val f = state.focus
    if (f != null && letter != null && f != letter) light *= 0.26f
    alpha = light
    compositingStrategy = CompositingStrategy.ModulateAlpha // a row has nothing on top of anything: no copy of it to one side
}
