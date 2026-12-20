package dev.absolutelr.launcher

import android.app.Application
import android.graphics.Rect
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppSearch
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.HomeStore
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.SettingsStore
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
import kotlinx.coroutines.flow.flowOn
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
data class HomeModel(val grid: List<HomeCell> = emptyList(), val dock: List<AppEntry> = emptyList())

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    val repo = AppRepository(app)
    private val homeStore = HomeStore(app)
    private val settingsStore = SettingsStore(app)

    private val apps = MutableStateFlow<List<AppEntry>>(emptyList())
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val settings: StateFlow<LauncherSettings> = settingsStore.settings
    val layout: StateFlow<HomeLayout> = homeStore.layout

    val home: StateFlow<HomeModel> = combine(apps, homeStore.layout) { list, l ->
        val byKey = list.associateBy { it.key }
        HomeModel(
            grid = l.grid.mapNotNull { item ->
                when (item) {
                    is HomeItem.App -> byKey[item.key]?.let { HomeCell.AppCell(it) }
                    is HomeItem.Folder -> item.keys.mapNotNull { byKey[it] }
                        .takeIf { it.isNotEmpty() }
                        ?.let { HomeCell.FolderCell(item.id, item.name, it) }
                }
            },
            dock = l.dock.mapNotNull { byKey[it] },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeModel())

    /** Sectioned A–Z list, or ranked results while searching. Built off the main thread. */
    val drawer: StateFlow<DrawerModel<AppEntry>> = combine(apps, _query) { list, q ->
        if (q.isBlank()) {
            DrawerIndex.sectioned(list, { it.searchKey }, { it.key })
        } else {
            DrawerIndex.flat(AppSearch.rank(q, list) { it.searchKey }) { it.key }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, DrawerModel(emptyList(), emptyList()))

    private val _events = MutableSharedFlow<LauncherEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LauncherEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repo.changes.collectLatest {
                apps.value = repo.loadApps()
                _loaded.value = true
            }
        }
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    // ---------------------------------------------------------- launching

    fun launch(entry: AppEntry, bounds: Rect?, options: Bundle?) {
        if (!repo.launch(entry, bounds, options)) toast("No se pudo abrir ${entry.label}")
    }

    fun openAppInfo(entry: AppEntry) {
        if (!repo.openAppInfo(entry)) toast("No se pudo abrir la información de ${entry.label}")
    }

    // ---------------------------------------------------------- home editing

    fun addToHome(e: AppEntry) = edit("Inicio lleno (${HomeLayout.MAX_GRID})") { it.addToGrid(e.key) }

    fun removeFromHome(e: AppEntry) = edit(null) { it.remove(e.key) }

    fun toggleDock(e: AppEntry) = edit("Dock lleno (${HomeLayout.MAX_DOCK})") { it.toggleDock(e.key) }

    /** @return the new folder id, or null if it couldn't be created. */
    fun createFolder(e: AppEntry): String? {
        val id = "f" + System.currentTimeMillis().toString(36)
        return if (edit("Inicio lleno") { it.createFolder(e.key, HomeLayout.DEFAULT_FOLDER_NAME, id) }) id else null
    }

    fun addToFolder(e: AppEntry, folderId: String) = edit("Carpeta llena (${HomeLayout.MAX_FOLDER})") { it.addToFolder(e.key, folderId) }

    fun takeOutOfFolder(e: AppEntry) = edit(null) { it.takeOutOfFolder(e.key) }

    fun renameFolder(id: String, name: String) = edit(null) { it.renameFolder(id, name.trim()) }

    fun dissolveFolder(id: String) = edit(null) { it.dissolveFolder(id) }

    fun updateSettings(change: (LauncherSettings) -> LauncherSettings) = settingsStore.update(change)

    private fun edit(refusedMessage: String?, change: (HomeLayout) -> HomeLayout?): Boolean {
        val ok = homeStore.edit(change)
        if (!ok && refusedMessage != null) toast(refusedMessage)
        return ok
    }

    // ---------------------------------------------------------- lifecycle

    fun onHomePressed() {
        _events.tryEmit(LauncherEvent.CloseAll)
    }

    fun onLeave() {
        _events.tryEmit(LauncherEvent.Reset)
    }

    private fun toast(msg: String) = Toast.makeText(getApplication<Application>(), msg, Toast.LENGTH_SHORT).show()
}
