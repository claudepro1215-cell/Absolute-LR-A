package dev.absolutelr.launcher.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import android.app.SearchManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSearchField
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.DrawerContent
import dev.absolutelr.launcher.Group
import dev.absolutelr.launcher.SearchModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppRow
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.HeaderRow
import dev.absolutelr.launcher.data.LauncherSettings
import kotlinx.coroutines.launch

/** Everything the drawer needs to call back into the screen. */
internal class DrawerActions(
    val onQuery: (String) -> Unit,
    val onOpen: (AppEntry, Rect?, Boolean) -> Unit,
    val onMenu: (AppEntry) -> Unit,
    val onStyle: (DrawerStyle) -> Unit,
    val onGroupMenu: (Group) -> Unit,
    val onNewGroup: () -> Unit,
    val loadShortcuts: suspend (AppEntry) -> List<ShortcutInfo>,
    val shortcutIcon: suspend (ShortcutInfo, Int) -> ImageBitmap?,
    val onShortcut: (ShortcutInfo) -> Unit,
    val onClearHistory: () -> Unit,
)

@Composable
internal fun DrawerView(
    content: DrawerContent,
    search: SearchModel,
    settings: LauncherSettings,
    repo: AppRepository,
    drawer: DrawerController,
    searchFocus: FocusRequester,
    actions: DrawerActions,
    loaded: Boolean,
) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // ---- header: search + organisation style
        Row(Modifier.padding(start = LrSpacing.l, end = LrSpacing.l, top = LrSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            LrSearchField(
                value = search.query,
                onValueChange = actions.onQuery,
                placeholder = "Buscar apps y acciones",
                modifier = Modifier.weight(1f),
                onSubmit = { search.apps.firstOrNull()?.let { actions.onOpen(it, null, true) } },
                focusRequester = searchFocus,
            )
        }
        StyleChips(settings.drawerStyle, actions.onStyle)
        if (search.query.isBlank() && settings.searchHistory) SearchHints(search, repo, actions)

        val motion = LocalMotion.current
        AnimatedContent(
            targetState = search.query.isNotBlank(),
            transitionSpec = { fadeIn(motion.quick()) togetherWith fadeOut(motion.quick()) },
            label = "drawerBody",
            modifier = Modifier.weight(1f),
        ) { searching ->
            if (searching) {
                SearchResults(search, repo, settings, drawer, actions)
            } else if (!loaded) {
                Box(Modifier.fillMaxSize())
            } else {
                AnimatedContent(
                    targetState = settings.drawerStyle,
                    transitionSpec = { fadeIn(motion.soft()) togetherWith fadeOut(motion.quick()) },
                    label = "drawerStyle",
                ) { style ->
                    val recents = if (settings.showRecents) search.recents.take(settings.gridColumns.coerceAtLeast(4) + 1) else emptyList()
                    when {
                        style == DrawerStyle.LIST && content is DrawerContent.Alphabetical -> ListBody(content.model, recents, settings, repo, drawer, actions)
                        style == DrawerStyle.GRID && content is DrawerContent.Alphabetical -> GridBody(content.model, recents, settings, repo, drawer, actions)
                        content is DrawerContent.Groups -> GroupsBody(content, recents, settings, repo, drawer, actions)
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleChips(style: DrawerStyle, onStyle: (DrawerStyle) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = LrSpacing.l, vertical = LrSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DrawerStyle.entries.forEach { s ->
            val on = s == style
            LrText(
                s.label,
                style = Lr.type.label,
                color = if (on) Lr.colors.background else Lr.colors.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Lr.colors.accent else Lr.colors.surface.copy(alpha = 0.7f))
                    .lrPressable(role = Role.Tab) { onStyle(s) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun RecentsRow(recents: List<AppEntry>, repo: AppRepository, settings: LauncherSettings, actions: DrawerActions) {
    if (recents.isEmpty()) return
    Column {
        LrText("Recientes", style = Lr.type.label, color = Lr.colors.textTertiary, modifier = Modifier.padding(horizontal = LrSpacing.xl, vertical = LrSpacing.xs))
        Row(Modifier.fillMaxWidth().padding(horizontal = LrSpacing.s)) {
            recents.forEach { e -> AppTile(e, repo, (settings.iconSizeDp * 0.86f).dp, false, { a, r -> actions.onOpen(a, r, false) }, actions.onMenu, Modifier.weight(1f)) }
        }
    }
}

private fun spacingOf(settings: LauncherSettings): Dp = when (settings.gridSpacing) { 0 -> 0.dp; 1 -> 6.dp; else -> 14.dp }

// ---------------------------------------------------------------------------- list

@Composable
private fun ListBody(
    model: DrawerModel<AppEntry>, recents: List<AppEntry>, settings: LauncherSettings, repo: AppRepository,
    drawer: DrawerController, actions: DrawerActions,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val offset = if (recents.isEmpty()) 0 else 1
    val listStyle = LocalListStyle.current
    val motion = LocalMotion.current
    val iconSize = (settings.iconSizeDp * 0.78f).dp
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll),
            contentPadding = PaddingValues(end = 28.dp, bottom = 96.dp),
        ) {
            if (recents.isNotEmpty()) item(key = "recents", contentType = "recents") { RecentsRow(recents, repo, settings, actions) }
            items(model.rows.size, key = { model.rows[it].key }, contentType = { if (model.rows[it] is HeaderRow) 0 else 1 }) { i ->
                when (val r = model.rows[i]) {
                    is HeaderRow -> LrText(
                        r.letter.toString(), style = Lr.type.label, color = Lr.colors.accent,
                        textAlign = if (listStyle.iconRight) TextAlign.End else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .rowEntrance(i, state, drawer, motion.reduced)
                            .padding(start = LrSpacing.xl, end = LrSpacing.l + iconSize / 2 - 5.dp, top = LrSpacing.m, bottom = 2.dp),
                    )
                    is AppRow -> AppListRow(
                        r.value, repo, iconSize, { a, rect -> actions.onOpen(a, rect, false) }, actions.onMenu, follow = true,
                        modifier = Modifier.rowEntrance(i, state, drawer, motion.reduced),
                    )
                }
            }
        }
        FastScroller(model.index, Modifier.align(Alignment.CenterEnd)) { idx -> scope.launch { state.scrollToItem(idx + offset) } }
    }
}

// ---------------------------------------------------------------------------- grid

@Composable
private fun GridBody(
    model: DrawerModel<AppEntry>, recents: List<AppEntry>, settings: LauncherSettings, repo: AppRepository,
    drawer: DrawerController, actions: DrawerActions,
) {
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val sp = spacingOf(settings)
    val offset = if (recents.isEmpty()) 0 else 1
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(settings.gridColumns),
            state = state,
            modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll),
            contentPadding = PaddingValues(start = LrSpacing.s, end = 28.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(sp),
        ) {
            if (recents.isNotEmpty()) {
                item(key = "recents", span = { GridItemSpan(maxLineSpan) }, contentType = "recents") { RecentsRow(recents, repo, settings, actions) }
            }
            items(
                model.rows.size,
                key = { model.rows[it].key },
                span = { if (model.rows[it] is HeaderRow) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (model.rows[it] is HeaderRow) 0 else 1 },
            ) { i ->
                when (val r = model.rows[i]) {
                    is HeaderRow -> LrText(
                        r.letter.toString(), style = Lr.type.label, color = Lr.colors.accent,
                        modifier = Modifier.padding(start = LrSpacing.m, top = LrSpacing.s),
                    )
                    is AppRow -> AppTile(r.value, repo, settings.iconSizeDp.dp, settings.showLabels, { a, rect -> actions.onOpen(a, rect, false) }, actions.onMenu)
                }
            }
        }
        FastScroller(model.index, Modifier.align(Alignment.CenterEnd)) { idx -> scope.launch { state.scrollToItem(idx + offset) } }
    }
}

/** A–Z on the edge of the drawer; slide to jump. */
@Composable
private fun FastScroller(index: List<Pair<Char, Int>>, modifier: Modifier, onJump: (Int) -> Unit) {
    if (index.size < 2) return
    var selected by remember { mutableStateOf<Char?>(null) }
    AlphabetRail(
        letters = index.map { it.first },
        selected = selected,
        enabled = true,
        onTouch = { l, _ -> selected = l; index.firstOrNull { it.first == l }?.let { onJump(it.second) } },
        onRelease = { selected = null },
        modifier = modifier.padding(vertical = LrSpacing.xl).windowInsetsPadding(WindowInsets.navigationBars),
    )
}

// ---------------------------------------------------------------------------- categories / custom sections

@Composable
private fun GroupsBody(
    content: DrawerContent.Groups, recents: List<AppEntry>, settings: LauncherSettings, repo: AppRepository,
    drawer: DrawerController, actions: DrawerActions,
) {
    val state: LazyListState = rememberLazyListState()
    val cols = settings.gridColumns
    val sp = spacingOf(settings)
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll),
        contentPadding = PaddingValues(start = LrSpacing.s, end = LrSpacing.s, bottom = 96.dp),
    ) {
        if (recents.isNotEmpty()) item(key = "recents", contentType = "recents") { RecentsRow(recents, repo, settings, actions) }
        content.groups.forEach { g ->
            item(key = "g:${g.id}", contentType = "header") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = LrSpacing.l)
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
                Row(Modifier.fillMaxWidth().padding(vertical = sp / 2)) {
                    rows[ri].forEach { e ->
                        AppTile(e, repo, settings.iconSizeDp.dp, settings.showLabels, { a, r -> actions.onOpen(a, r, false) }, actions.onMenu, Modifier.weight(1f))
                    }
                    repeat(cols - rows[ri].size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (g.apps.isEmpty()) item(key = "g:${g.id}:empty") {
                LrText(
                    "Vacía · mantené presionada una app y elegí “Mover a sección”", style = Lr.type.caption, color = Lr.colors.textTertiary,
                    modifier = Modifier.padding(horizontal = LrSpacing.m, vertical = LrSpacing.s),
                )
            }
        }
        item(key = "new", contentType = "new") {
            LrText(
                if (content.editable) "+  Nueva sección" else "+  Nueva categoría",
                style = Lr.type.label, color = Lr.colors.accent,
                modifier = Modifier
                    .padding(LrSpacing.m)
                    .clip(RoundedCornerShape(50))
                    .background(Lr.colors.accent.copy(alpha = 0.10f))
                    .lrPressable(role = Role.Button, onClick = actions.onNewGroup)
                    .padding(horizontal = LrSpacing.l, vertical = LrSpacing.s),
            )
        }
    }
}

// ---------------------------------------------------------------------------- search

@Composable
private fun SearchResults(search: SearchModel, repo: AppRepository, settings: LauncherSettings, drawer: DrawerController, actions: DrawerActions) {
    val context = LocalContext.current
    val top = search.apps.firstOrNull()
    val shortcuts by produceState(emptyList<ShortcutInfo>(), top?.key) { value = top?.let { actions.loadShortcuts(it) }.orEmpty() }
    LazyColumn(
        Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll).windowInsetsPadding(WindowInsets.ime),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        if (top != null) {
            item(key = "top", contentType = "top") {
                Column(
                    Modifier.padding(horizontal = LrSpacing.s, vertical = LrSpacing.xs).clip(RoundedCornerShape(20.dp))
                        .background(Lr.colors.surface.copy(alpha = 0.6f)),
                ) {
                    AppListRow(top, repo, 44.dp, { a, r -> actions.onOpen(a, r, true) }, actions.onMenu, large = true)
                    if (shortcuts.isNotEmpty()) {
                        shortcuts.forEach { s -> ShortcutRow(s, actions) }
                        Spacer(Modifier.height(LrSpacing.xs))
                    }
                }
            }
        }
        items(search.apps.drop(1), key = { it.key }, contentType = { "app" }) { e ->
            AppListRow(e, repo, 36.dp, { a, r -> actions.onOpen(a, r, true) }, actions.onMenu)
        }
        item(key = "actions", contentType = "actions") {
            Column(Modifier.padding(top = LrSpacing.m)) {
                LrText("Acciones", style = Lr.type.label, color = Lr.colors.textTertiary, modifier = Modifier.padding(horizontal = LrSpacing.xl, vertical = LrSpacing.xs))
                QuickAction(LrIcons.Search, "Buscar “${search.query}” en la web") {
                    safeStart(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, search.query))
                }
                QuickAction(LrIcons.Grid, "Buscar en Play Store") {
                    safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(search.query))))
                }
                if (search.query.trim().all { it.isDigit() || it in "+ -()" } && search.query.count { it.isDigit() } >= 3) {
                    QuickAction(LrIcons.Pulse, "Llamar a ${search.query.trim()}") {
                        safeStart(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(search.query.trim()))))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutRow(s: ShortcutInfo, actions: DrawerActions) {
    val px = with(LocalDensity.current) { 24.dp.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, s.id) { value = actions.shortcutIcon(s, px) }
    Row(
        Modifier.fillMaxWidth().lrPressable(role = Role.Button) { actions.onShortcut(s) }.padding(start = 76.dp, end = LrSpacing.l, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(it, null, Modifier.size(22.dp)) } ?: Spacer(Modifier.size(22.dp))
        Spacer(Modifier.width(LrSpacing.m))
        LrText((s.shortLabel ?: s.longLabel ?: "").toString(), style = Lr.type.body, color = Lr.colors.textSecondary, maxLines = 1)
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lrPressable(role = Role.Button, onClick = onClick).padding(horizontal = LrSpacing.xl, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrIcon(icon, tint = Lr.colors.accent, size = 20.dp)
        Spacer(Modifier.width(LrSpacing.l))
        LrText(label, style = Lr.type.body, maxLines = 1)
    }
}

/** Shown when the search field is focused but empty: recent searches and recent apps. */
@Composable
internal fun SearchHints(search: SearchModel, repo: AppRepository, actions: DrawerActions) {
    if (search.history.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = LrSpacing.l),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        search.history.forEach { q ->
            LrText(
                q, style = Lr.type.label, color = Lr.colors.textSecondary,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Lr.colors.surface.copy(alpha = 0.6f))
                    .lrPressable(role = Role.Button) { actions.onQuery(q) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        LrText("Borrar", style = Lr.type.label, color = Lr.colors.textTertiary,
            modifier = Modifier.lrPressable(role = Role.Button, onClick = actions.onClearHistory).padding(8.dp))
    }
}

/**
 * Rows cascade in as the drawer opens: each visible row trails the one above it by a few percent of
 * the drawer's travel. Read in the draw phase only (graphicsLayer), so opening never recomposes rows.
 */
private fun Modifier.rowEntrance(index: Int, state: LazyListState, drawer: DrawerController, reduced: Boolean): Modifier =
    if (reduced) this else graphicsLayer {
        val j = (index - state.firstVisibleItemIndex).coerceIn(0, 12)
        val t = ((drawer.progress - j * 0.03f) / 0.64f).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) * (1f - t)
        alpha = 0.3f + 0.7f * e
        translationY = (1f - e) * 26.dp.toPx()
    }
