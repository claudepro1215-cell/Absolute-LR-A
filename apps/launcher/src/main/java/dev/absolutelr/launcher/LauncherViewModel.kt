package dev.absolutelr.launcher

import android.app.Application
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.launcher.data.AppCategories
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppOrder
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppSearch
import dev.absolutelr.launcher.data.AppSort
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.Backup
import dev.absolutelr.launcher.data.Category
import dev.absolutelr.launcher.data.Desk
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.HomeStore
import dev.absolutelr.launcher.data.IconPick
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.LrApp
import dev.absolutelr.launcher.data.LrAppState
import dev.absolutelr.launcher.data.LrSlot
import dev.absolutelr.launcher.data.Organization
import dev.absolutelr.launcher.data.Section
import dev.absolutelr.launcher.data.SettingsSnapshot
import dev.absolutelr.launcher.data.SettingsStore
import dev.absolutelr.launcher.data.Spot
import dev.absolutelr.launcher.data.StartGuard
import dev.absolutelr.launcher.data.Usage
import dev.absolutelr.launcher.data.organizationStore
import dev.absolutelr.launcher.data.usageStore
import dev.absolutelr.launcher.data.widgetStore
import dev.absolutelr.launcher.ui.Before
import dev.absolutelr.launcher.ui.DeskEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface LauncherEvent {
    /** Home pressed while already home: animate everything closed. */
    data object CloseAll : LauncherEvent

    /** Launcher left the screen: reset instantly. */
    data object Reset : LauncherEvent
}

/** Home content resolved against installed apps (missing apps are skipped, not deleted). */
sealed interface HomeCell {
    val id: String

    @Immutable
    data class AppCell(val entry: AppEntry) : HomeCell {
        override val id: String get() = "a:${entry.key}"
    }

    @Immutable
    data class FolderCell(override val id: String, val name: String, val apps: List<AppEntry>) : HomeCell
}

@Immutable
data class HomeModel(
    val favorites: List<HomeCell> = emptyList(),
    val dock: List<AppEntry> = emptyList(),
    val floating: List<AppEntry> = emptyList(),
    /** The installed apps are known. Before that, an empty home does not mean anything. */
    val ready: Boolean = false,
    /** The person has not put any app on home, in any of its places: the only case where it has to be explained how. */
    val untouched: Boolean = false,
)

/** The drawer, already shaped for the chosen style (built off the main thread). */
sealed interface DrawerContent {
    @Immutable data class Alphabetical(val model: DrawerModel<AppEntry>) : DrawerContent
    @Immutable data class Groups(val groups: List<Group>, val editable: Boolean) : DrawerContent
}

/** The app box: everything in the chosen view and order, plus the three short sections. */
@Immutable
data class BoxModel(
    val all: DrawerContent = DrawerContent.Alphabetical(DrawerModel(emptyList(), emptyList())),
    /** A–Z with headers whatever the chosen order: what the letters at the edge lead to. */
    val letters: DrawerModel<AppEntry> = DrawerModel(emptyList(), emptyList()),
    val favorites: List<AppEntry> = emptyList(),
    val recents: List<AppEntry> = emptyList(),
    val games: List<AppEntry> = emptyList(),
    val total: Int = 0,
)

@Immutable
data class Group(val id: String, val title: String, val apps: List<AppEntry>, val isUserGroup: Boolean)

@Immutable
data class SearchModel(
    val query: String = "",
    val apps: List<AppEntry> = emptyList(),
    val history: List<String> = emptyList(),
    val recents: List<AppEntry> = emptyList(),
)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    val repo = AppRepository(app)
    private val homeStore = HomeStore(app)
    private val settingsStore = SettingsStore(app)
    private val orgStore = organizationStore(app)
    private val usageStore = usageStore(app)
    private val widgets = widgetStore(app)

    private val allApps = MutableStateFlow<List<AppEntry>>(emptyList())
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val settings: StateFlow<LauncherSettings> = settingsStore.settings
    val snapshots: StateFlow<List<SettingsSnapshot>> = settingsStore.snapshots
    val layout: StateFlow<HomeLayout> = homeStore.layout

    /** An LR app could not be opened: what to tell the person. */
    private val _lrProblem = MutableSharedFlow<LrProblem>(extraBufferCapacity = 1)
    val lrProblem: SharedFlow<LrProblem> = _lrProblem.asSharedFlow()
    val organization: StateFlow<Organization> = orgStore.value
    val usage: StateFlow<Usage> = usageStore.value
    val widgetIds: StateFlow<List<Int>> = widgets.value

    /** Installed apps minus hidden ones. */
    val apps: StateFlow<List<AppEntry>> = combine(allApps, orgStore.value) { list, org ->
        if (org.hidden.isEmpty()) list else list.filter { it.key !in org.hidden }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val hiddenApps: StateFlow<List<AppEntry>> = combine(allApps, orgStore.value) { list, org -> list.filter { it.key in org.hidden } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val home: StateFlow<HomeModel> = combine(allApps, homeStore.layout) { list, l ->
        val byKey = list.associateBy { it.key }
        HomeModel(
            favorites = l.grid.mapNotNull { item ->
                when (item) {
                    is HomeItem.App -> byKey[item.key]?.let { HomeCell.AppCell(it) }
                    is HomeItem.Folder -> item.keys.mapNotNull { byKey[it] }
                        .takeIf { it.isNotEmpty() }
                        ?.let { HomeCell.FolderCell(item.id, item.name, it) }
                }
            },
            dock = l.dock.mapNotNull { byKey[it] },
            floating = l.floating.mapNotNull { byKey[it] },
            ready = list.isNotEmpty(), untouched = list.isNotEmpty() && l.isEmpty,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeModel())

    /** Letter → apps, for the home alphabet rail. */
    val letters: StateFlow<List<Pair<Char, List<AppEntry>>>> = apps.map { list ->
        list.groupBy { DrawerIndex.letterOf(it.searchKey) }.toList().sortedBy { if (it.first == '#') '~' else it.first }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The settings that change the app box; the rest (sizes, colours…) must not rebuild it. */
    private val boxSettings = settingsStore.settings.map { Triple(it.drawerStyle, it.sort, it.filter) }.distinctUntilChanged()

    /** Uses only matter for one order: with any other, opening an app must not rebuild the list. */
    private val usesForOrder: Flow<Map<String, Int>> =
        combine(usageStore.value, boxSettings) { u, b -> if (b.second == AppSort.MOST_USED) u.counts else emptyMap() }.distinctUntilChanged()

    private val everything: Flow<Everything> = combine(apps, orgStore.value, boxSettings, usesForOrder) { list, org, (style, sort, filter), uses ->
        val shown = AppOrder.filter(list, filter) { it.isSystem }
        val az = DrawerIndex.sectioned(shown, { it.searchKey }, { it.key })
        val content = when (style) {
            DrawerStyle.LIST, DrawerStyle.GRID -> DrawerContent.Alphabetical(
                if (sort == AppSort.AZ) az else {
                    val o = AppOrder.sort(shown, sort, { uses[it.key] ?: 0 }, { it.installedAt })
                    if (AppOrder.hasLetters(sort)) DrawerIndex.sectioned(o, { it.searchKey }, { it.key }) else DrawerIndex.flat(o) { it.key }
                },
            )
            DrawerStyle.CATEGORIES -> DrawerContent.Groups(
                org.byCategory(shown, { it.key }, { it.autoCategory }).map { (c, a) ->
                    Group(c.id, c.name, a, org.customCategories.any { it.id == c.id })
                },
                editable = false,
            )
            DrawerStyle.CUSTOM -> DrawerContent.Groups(
                org.bySections(shown) { it.key }.map { (s, a) -> Group(s.id, s.name, a, s.id != Organization.UNSORTED_ID) },
                editable = true,
            )
        }
        Everything(content, az, shown.size)
    }

    private class Everything(val content: DrawerContent, val az: DrawerModel<AppEntry>, val total: Int)

    val box: StateFlow<BoxModel> = combine(
        everything, apps, home, usageStore.value.map { it.recent }.distinctUntilChanged(), orgStore.value,
    ) { all, list, h, recent, org ->
        val byKey = list.associateBy { it.key }
        BoxModel(
            all = all.content, letters = all.az, total = all.total,
            favorites = h.favorites.flatMap { c -> when (c) { is HomeCell.AppCell -> listOf(c.entry); is HomeCell.FolderCell -> c.apps } }.distinctBy { it.key },
            recents = recent.mapNotNull { byKey[it] },
            games = list.filter { org.categoryOf(it.key, it.autoCategory) == AppCategories.GAMES },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, BoxModel())

    /** Everything that a search needs and that no letter changes: prepared once, not with each of them. */
    private class Pool(val apps: List<AppEntry>, val uses: Usage, val recents: List<AppEntry>, val fuzzy: Boolean)

    private val pool: Flow<Pool> = combine(
        allApps, orgStore.value, usageStore.value, settingsStore.settings.map { it.searchFuzzy to it.searchHidden }.distinctUntilChanged(),
    ) { every, org, u, (fuzzy, withHidden) ->
        val list = if (withHidden) every else every.filter { it.key !in org.hidden }
        val byKey = list.associateBy { it.key }
        Pool(list, u, u.recent.mapNotNull { byKey[it] }, fuzzy)
    }

    /** The answer to what is written. Its [SearchModel.query] says to which text it answers; it is never shown as the text. */
    val search: StateFlow<SearchModel> = combine(pool, _query) { p, q -> p to q }.conflate().map { (p, q) ->
        SearchModel(
            query = q,
            apps = if (q.isBlank()) emptyList() else AppSearch.rank(q, p.apps, { it.searchKey }, { p.uses.count(it.key) }, p.fuzzy).take(24),
            history = p.uses.queries,
            recents = p.recents,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, SearchModel())

    /** LR Gaming and LR Optimizer as they are right now. Android says when something is installed, updated or removed. */
    val lrApps: StateFlow<List<LrSlot>> = combine(allApps, _loaded) { list, loaded ->
        LrApp.entries.map { app ->
            val entry = app.among(list) { e -> e.packageName.takeIf { !e.isWorkProfile } }
            LrSlot(app, LrAppState.of(loaded, entry, if (entry == null && loaded) repo.enabled(app.packageName) else true))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, LrApp.entries.map { LrSlot(it, LrAppState.Reading) })

    /** The trial of before, while it is still there. */
    val orphan: StateFlow<AppEntry?> = allApps.map { l -> l.firstOrNull { it.packageName in LrApp.ORPHANS && it.packageName != app.packageName } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _events = MutableSharedFlow<LauncherEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LauncherEvent> = _events.asSharedFlow()

    private val guard = StartGuard(app)

    init {
        if (guard.begin() && settings.value.backdrop == Backdrop.HOLE) {
            settingsStore.snapshot("Antes del arranque seguro")
            settingsStore.update { it.copy(backdrop = Backdrop.BLACK) }
            Toast.makeText(app, "El Launcher se cerró dos veces al arrancar. Apagué el agujero negro; podés volver a activarlo en Personalizar › Fondo", Toast.LENGTH_LONG).show()
        }
        viewModelScope.launch { delay(6_000); guard.lasted() }
        // the pictures that no icon uses any more, once nothing else is going on. The copies of the settings count: going back to one of them brings its icons
        viewModelScope.launch {
            delay(40_000)
            val used = settings.value.icons.pictures + snapshots.value.flatMap { it.settings.icons.pictures } + settingsStore.before?.let(Backup::decode)?.settings?.icons?.pictures.orEmpty()
            if (editor == null) withContext(Dispatchers.IO) { repo.pictures.sweep(used) }
        }
        viewModelScope.launch {
            repo.changes.collectLatest {
                var now = repo.loadApps()
                // a phone always has apps: an empty answer is Android not being ready yet, typical right after turning it on
                for (wait in RETRY_MS) { if (now.isNotEmpty()) break; delay(wait); now = repo.loadApps() }
                if (now.isNotEmpty() || allApps.value.isEmpty()) allApps.value = now
                inherit(now)
                _loaded.value = true
            }
        }
    }

    /** Once LR Optimizer is installed, the places where LR Center was pinned are its places; and the ones of a trial version, once its final one is there. */
    private fun inherit(now: List<AppEntry>) = LrApp.entries.forEach { app ->
        val heir = app.among(now) { e -> e.packageName.takeIf { !e.isWorkProfile } }?.key ?: return@forEach
        val old = { key: String -> LrApp.isPast(key.substringBefore('/'), heir.substringBefore('/')) }
        homeStore.edit { it.replace(old, heir).takeIf { new -> new != it } }
        orgStore.update { it.replace(old, heir) }
        settingsStore.update { it.copy(desk = it.desk?.replace(old, heir), icons = it.icons.replace(old, heir)) }
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun findApp(key: String): AppEntry? = allApps.value.firstOrNull { it.key == key }

    // ---------------------------------------------------------- launching

    fun launch(entry: AppEntry, bounds: Rect?, options: Bundle?, fromSearch: Boolean = false) {
        if (!repo.launch(entry, bounds, options)) {
            toast("No se pudo abrir ${entry.label}")
            return
        }
        usageStore.update { u ->
            val q = _query.value
            val withQuery = if (fromSearch && settings.value.searchHistory && q.isNotBlank()) u.searched(q) else u
            withQuery.launched(entry.key)
        }
    }

    /**
     * Opens an LR app, or says exactly why not. Returns true if Android accepted to open it: only then the interface
     * answers with its animation.
     */
    fun openLr(slot: LrSlot, bounds: Rect?, options: Bundle?): Boolean {
        val pkg = slot.packageName
        val opened = when (val s = slot.state) {
            is LrAppState.Ready -> repo.launch(s.entry, bounds, options) || repo.launchPackage(pkg, options)
            LrAppState.Reading -> repo.launchPackage(pkg, options)
            else -> false
        }
        if (opened) {
            (slot.state as? LrAppState.Ready)?.let { r -> usageStore.update { it.launched(r.entry.key) } }
            return true
        }
        // asked again now: it may have been removed or turned off a moment ago
        _lrProblem.tryEmit(LrProblem(slot.app, when (repo.enabled(pkg)) { null -> LrAppState.Missing; false -> LrAppState.Off; true -> slot.state }))
        return false
    }

    /** LR Settings: a page of LR Optimizer. With an LR Optimizer of before, that does not know it, its start opens. */
    fun openLrSettings(slot: LrSlot): Boolean =
        repo.start(Intent(LrApp.OPEN_OPTIMIZER).setPackage(slot.packageName).putExtra("page", LrApp.SETTINGS_PAGE)) || openLr(slot, null, null)

    fun openLrInfo(app: LrApp) { if (!repo.openPackageInfo(app.packageName)) toast("No se pudo abrir la información de ${app.title}") }

    fun openLrDownloads() {
        if (!repo.start(Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOADS)))) toast("No hay un navegador para abrir las descargas")
    }

    fun openAppInfo(entry: AppEntry) {
        if (!repo.openAppInfo(entry)) toast("No se pudo abrir la información de ${entry.label}")
    }

    fun uninstall(entry: AppEntry) {
        if (!repo.uninstall(entry)) toast("No se pudo desinstalar ${entry.label}")
    }

    suspend fun shortcuts(entry: AppEntry): List<ShortcutInfo> = repo.shortcuts(entry)

    fun startShortcut(s: ShortcutInfo) {
        if (!repo.startShortcut(s)) toast("No se pudo abrir el acceso directo")
    }

    fun clearSearchHistory() = usageStore.update { it.clearHistory() }
    fun clearRecents() = usageStore.update { it.clearRecents() }

    // ---------------------------------------------------------- favourites / folders / dock

    fun isFavorite(e: AppEntry) = layout.value.isOnHome(e.key)

    fun addToHome(e: AppEntry) = edit("Favoritos llenos (${HomeLayout.MAX_GRID})") { it.addToGrid(e.key) }

    fun removeFromHome(e: AppEntry): Boolean = edit(null) { it.remove(e.key) }.also { settingsStore.update { it.copy(desk = it.desk?.without(Desk.APP + e.key)) } }

    fun toggleDock(e: AppEntry) = edit("Barra inferior llena (${HomeLayout.MAX_DOCK})") { it.toggleDock(e.key) }

    // ---------------------------------------------------------- the bars, and their icons

    /** What the column had before the first change stays noted, to be able to go back to it. */
    fun toggleFloating(e: AppEntry): Boolean { homeStore.keepColumn(); return toggle(e) }

    /** The order that is seen, and with it what was added or taken out. */
    fun arrange(place: IconPlace, keys: List<String>) {
        if (place == IconPlace.FLOATING) { homeStore.keepColumn(); edit(null) { it.arrangeFloating(home.value.floating.map { e -> e.key }, keys) } }
        else edit(null) { it.arrangeDock(home.value.dock.map { e -> e.key }, keys) }
    }

    private fun shown(place: IconPlace) = (if (place == IconPlace.FLOATING) home.value.floating else home.value.dock).map { it.key }
    fun addTo(place: IconPlace, e: AppEntry) { if (e.key !in shown(place)) arrange(place, shown(place) + e.key) }
    fun takeOut(place: IconPlace, e: AppEntry) {
        if (place == IconPlace.FLOATING) homeStore.keepColumn()
        edit(null) { if (place == IconPlace.FLOATING) it.copy(floating = it.floating - e.key) else it.copy(dock = it.dock - e.key) }
        settingsStore.update { it.copy(icons = it.icons.set(place, e.key, null)) }
    }

    fun pickIcon(place: IconPlace, key: String, pick: IconPick?) { if (place == IconPlace.FLOATING) homeStore.keepColumn(); settingsStore.update { it.copy(icons = it.icons.set(place, key, pick)) } }

    /** Copies the picture and uses it. */
    fun pickPicture(place: IconPlace, key: String, from: Uri) {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { repo.pictures.take(from) }
            if (name == null) toast("Esa imagen no se pudo leer") else pickIcon(place, key, IconPick.Picture(name))
        }
    }

    /** The column as it was before it was changed: its apps, its order, their icons and its size. Where it is on the desktop is something else. */
    fun restoreColumn() {
        settingsStore.snapshot("Antes de restaurar la barra")
        homeStore.originalColumn()?.let { was -> edit(null) { it.copy(floating = was) } }
        val d = LauncherSettings()
        settingsStore.update { it.copy(icons = it.icons.without(IconPlace.FLOATING), floatingIconDp = d.floatingIconDp, floatingLabels = d.floatingLabels) }
        homeStore.forgetColumn()
        toast("La barra flotante quedó como al principio")
    }

    // ---------------------------------------------------------- the free desktop

    /** The desktop while it is being arranged. It lives here so that turning the screen or changing its resolution does not lose it. */
    internal var editor by mutableStateOf<DeskEditor?>(null)
        private set

    fun edit(from: Desk, select: String?) { if (editor == null) editor = DeskEditor(from, Before(layout.value, settings.value, widgetIds.value), select) }

    /** Whether there is something that would be lost by leaving now. */
    val unsaved: Boolean get() = editor?.let { it.changed || layout.value != it.before.layout || settings.value != it.before.settings || widgetIds.value != it.before.widgets } ?: false

    fun saveDesk() {
        val e = editor ?: return
        if (unsaved) {
            settingsStore.snapshot("Antes de editar el escritorio", e.before.settings)
            settingsStore.update { it.copy(desk = e.toDesk()) }
        }
        editor = null
    }

    fun leaveDesk() {
        val e = editor ?: return
        if (layout.value != e.before.layout) homeStore.edit { e.before.layout }
        settingsStore.update { e.before.settings }
        editor = null
    }

    /** Home lays itself out again, as it came. The one that the person made stays among the copies. */
    fun originalDesk() {
        editor?.let { e -> settingsStore.update { it.copy(desk = e.before.settings.desk) } }
        if (settings.value.desk != null) settingsStore.snapshot("Antes de la distribución original")
        settingsStore.update { it.copy(desk = null) }
        editor = null
    }

    fun foundPlaces(all: Map<String, Spot>) = settingsStore.update { s -> s.copy(desk = s.desk?.let { d -> d.copy(spots = d.spots + all.filterKeys { it !in d.spots }) }) }

    private fun toggle(e: AppEntry) = edit("Barra flotante llena (${HomeLayout.MAX_FLOATING})") { it.toggleFloating(e.key) }

    fun moveFloating(e: AppEntry, delta: Int) = edit(null) { it.moveFloating(e.key, delta) }

    /** @return the new folder id, or null if it couldn't be created. */
    fun createFolder(e: AppEntry): String? {
        val id = "f" + System.currentTimeMillis().toString(36)
        return if (edit("Favoritos llenos") { it.createFolder(e.key, HomeLayout.DEFAULT_FOLDER_NAME, id) }) id else null
    }

    fun addToFolder(e: AppEntry, folderId: String) = edit("Carpeta llena (${HomeLayout.MAX_FOLDER})") { it.addToFolder(e.key, folderId) }

    fun takeOutOfFolder(e: AppEntry) = edit(null) { it.takeOutOfFolder(e.key) }

    fun renameFolder(id: String, name: String) = edit(null) { it.renameFolder(id, name.trim()) }

    fun dissolveFolder(id: String) = edit(null) { it.dissolveFolder(id) }

    /** Reorders favourites (manual order on home). */
    fun moveFavorite(id: String, delta: Int) = edit(null) { l ->
        val i = l.grid.indexOfFirst { it.id == id }
        if (i < 0) return@edit l
        val j = (i + delta).coerceIn(0, l.grid.size - 1)
        if (i == j) l else l.copy(grid = l.grid.toMutableList().apply { val it = removeAt(i); add(j, it) })
    }

    private fun edit(refusedMessage: String?, change: (HomeLayout) -> HomeLayout?): Boolean {
        val ok = homeStore.edit(change)
        if (!ok && refusedMessage != null) toast(refusedMessage)
        return ok
    }

    // ---------------------------------------------------------- organisation

    fun setCategory(e: AppEntry, categoryId: String) = orgStore.update { it.setCategory(e.key, categoryId) }

    fun addCategory(name: String): String {
        val id = "c" + System.currentTimeMillis().toString(36)
        orgStore.update { it.addCategory(id, name) }
        return id
    }

    fun renameCategory(id: String, name: String) = orgStore.update { it.renameCategory(id, name) }
    fun deleteCategory(id: String) = orgStore.update { it.deleteCategory(id) }
    val categories: List<Category> get() = organization.value.allCategories

    fun addSection(name: String): String {
        val id = "s" + System.currentTimeMillis().toString(36)
        orgStore.update { it.addSection(id, name) }
        return id
    }

    fun renameSection(id: String, name: String) = orgStore.update { it.renameSection(id, name) }
    fun deleteSection(id: String) = orgStore.update { it.deleteSection(id) }
    fun moveSection(id: String, delta: Int) = orgStore.update { it.moveSection(id, delta) }
    fun moveToSection(e: AppEntry, sectionId: String) = orgStore.update {
        if (sectionId == Organization.UNSORTED_ID) it.removeFromSections(e.key) else it.moveToSection(e.key, sectionId)
    }
    fun moveWithinSection(e: AppEntry, delta: Int) = orgStore.update { it.moveWithinSection(e.key, delta) }
    val sections: List<Section> get() = organization.value.sections

    fun setHidden(e: AppEntry, hide: Boolean) {
        orgStore.update { it.setHidden(e.key, hide) }
        if (hide) toast("${e.label} oculta. Volvé a mostrarla desde Personalizar › Apps ocultas")
    }

    // ---------------------------------------------------------- settings

    fun updateSettings(change: (LauncherSettings) -> LauncherSettings) = settingsStore.update(change)
    fun snapshot(name: String) = settingsStore.snapshot(name)
    fun restore(s: SettingsSnapshot) = settingsStore.restore(s)
    fun deleteSnapshot(s: SettingsSnapshot) = settingsStore.deleteSnapshot(s)

    // ---------------------------------------------------------- a copy in a file

    private val _canUndoBring = MutableStateFlow(settingsStore.before != null)
    val canUndoBring: StateFlow<Boolean> = _canUndoBring.asStateFlow()

    private fun backup() = Backup(settings.value, layout.value, organization.value, usage.value, snapshots.value, repo.pictures.pack(settings.value.icons.pictures))

    private fun put(b: Backup) {
        repo.pictures.unpack(b.pictures) // before the settings that name them
        settingsStore.bring(b.settings, b.snapshots)
        homeStore.edit { b.layout }
        orgStore.update { b.organization }
        usageStore.update { b.usage }
        inherit(allApps.value) // the copy may be from when LR Center was pinned
    }

    fun saveCopy(to: Uri) {
        val text = backup().encode()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { try { getApplication<Application>().contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) }; true } catch (e: Exception) { false } }
            toast(if (ok) "Copia guardada" else "No se pudo guardar en ese lugar")
        }
    }

    fun bringCopy(from: Uri) {
        viewModelScope.launch {
            val b = withContext(Dispatchers.IO) {
                try { getApplication<Application>().contentResolver.openInputStream(from)!!.use { s -> val all = s.readNBytes(Backup.LIMIT + 1); if (all.size > Backup.LIMIT) null else Backup.decode(String(all)) } } catch (e: Exception) { null }
            }
            if (b == null) { toast("Ese archivo no es una copia de LR Launcher, o está cortado"); return@launch }
            settingsStore.before = backup().encode()
            _canUndoBring.value = true
            put(b)
            toast("Listo: quedó como en la copia")
        }
    }

    fun undoBring() {
        settingsStore.before?.let(Backup::decode)?.let(::put)
        settingsStore.before = null
        _canUndoBring.value = false
        toast("Quedó como estaba")
    }

    // ---------------------------------------------------------- widgets

    fun addWidget(id: Int) = widgets.update { it + id }
    fun removeWidget(id: Int) = widgets.update { it - id }

    // ---------------------------------------------------------- lifecycle

    fun onHomePressed() {
        _events.tryEmit(LauncherEvent.CloseAll)
    }

    fun onLeave() {
        guard.lasted() // it got as far as being left on purpose
        _events.tryEmit(LauncherEvent.Reset)
    }

    fun resetSettings() {
        settingsStore.snapshot("Antes de restablecer")
        settingsStore.update { LauncherSettings() }
    }

    fun toast(msg: String) = Toast.makeText(getApplication<Application>(), msg, Toast.LENGTH_SHORT).show()

    private companion object {
        val RETRY_MS = longArrayOf(400, 1_200, 3_000)

        /** Where the builds of the project are published. The repository is private: it asks to sign in to GitHub. */
        const val DOWNLOADS = "https://github.com/lunoproyt-design/Absolute-LR-M/releases"
    }
}

/** [state]: what Android said when it was asked again. */
data class LrProblem(val app: LrApp, val state: LrAppState)
