package dev.absolutelr.launcher

import android.app.Application
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppSearch
import dev.absolutelr.launcher.data.Category
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.HomeStore
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.Organization
import dev.absolutelr.launcher.data.Section
import dev.absolutelr.launcher.data.SettingsSnapshot
import dev.absolutelr.launcher.data.SettingsStore
import dev.absolutelr.launcher.data.Usage
import dev.absolutelr.launcher.data.organizationStore
import dev.absolutelr.launcher.data.usageStore
import dev.absolutelr.launcher.data.widgetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
)

/** The drawer, already shaped for the chosen style (built off the main thread). */
sealed interface DrawerContent {
    @Immutable data class Alphabetical(val model: DrawerModel<AppEntry>) : DrawerContent
    @Immutable data class Groups(val groups: List<Group>, val editable: Boolean) : DrawerContent
}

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
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeModel())

    /** Letter → apps, for the home alphabet rail. */
    val letters: StateFlow<List<Pair<Char, List<AppEntry>>>> = apps.map { list ->
        list.groupBy { DrawerIndex.letterOf(it.searchKey) }.toList().sortedBy { if (it.first == '#') '~' else it.first }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val drawer: StateFlow<DrawerContent> = combine(
        apps, orgStore.value, settingsStore.settings.map { it.drawerStyle }.distinctUntilChanged(),
    ) { list, org, style ->
        when (style) {
            DrawerStyle.LIST, DrawerStyle.GRID -> DrawerContent.Alphabetical(DrawerIndex.sectioned(list, { it.searchKey }, { it.key }))
            DrawerStyle.CATEGORIES -> DrawerContent.Groups(
                org.byCategory(list, { it.key }, { it.autoCategory }).map { (c, a) ->
                    Group(c.id, c.name, a, org.customCategories.any { it.id == c.id })
                },
                editable = false,
            )
            DrawerStyle.CUSTOM -> DrawerContent.Groups(
                org.bySections(list) { it.key }.map { (s, a) -> Group(s.id, s.name, a, s.id != Organization.UNSORTED_ID) },
                editable = true,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, DrawerContent.Alphabetical(DrawerModel(emptyList(), emptyList())))

    val search: StateFlow<SearchModel> = combine(apps, _query, usageStore.value) { list, q, u ->
        val byKey = list.associateBy { it.key }
        SearchModel(
            query = q,
            apps = if (q.isBlank()) emptyList() else AppSearch.rank(q, list, { it.searchKey }) { u.count(it.key) }.take(24),
            history = u.queries,
            recents = u.recent.mapNotNull { byKey[it] },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, SearchModel())

    private val _events = MutableSharedFlow<LauncherEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LauncherEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repo.changes.collectLatest {
                allApps.value = repo.loadApps()
                _loaded.value = true
            }
        }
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

    // ---------------------------------------------------------- favourites / folders / dock

    fun isFavorite(e: AppEntry) = layout.value.isOnHome(e.key)

    fun addToHome(e: AppEntry) = edit("Favoritos llenos (${HomeLayout.MAX_GRID})") { it.addToGrid(e.key) }

    fun removeFromHome(e: AppEntry) = edit(null) { it.remove(e.key) }

    fun toggleDock(e: AppEntry) = edit("Barra inferior llena (${HomeLayout.MAX_DOCK})") { it.toggleDock(e.key) }

    fun toggleFloating(e: AppEntry) = edit("Columna flotante llena (${HomeLayout.MAX_FLOATING})") { it.toggleFloating(e.key) }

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

    // ---------------------------------------------------------- widgets

    fun addWidget(id: Int) = widgets.update { it + id }
    fun removeWidget(id: Int) = widgets.update { it - id }

    // ---------------------------------------------------------- lifecycle

    fun onHomePressed() {
        _events.tryEmit(LauncherEvent.CloseAll)
    }

    fun onLeave() {
        _events.tryEmit(LauncherEvent.Reset)
    }

    fun toast(msg: String) = Toast.makeText(getApplication<Application>(), msg, Toast.LENGTH_SHORT).show()
}
