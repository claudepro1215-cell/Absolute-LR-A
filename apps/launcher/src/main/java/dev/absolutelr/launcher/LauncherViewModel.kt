package dev.absolutelr.launcher

import android.app.Application
import android.graphics.Rect
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppSearch
import dev.absolutelr.launcher.data.PinnedStore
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
    /** Home button pressed while already home: animate the drawer closed. */
    data object CloseDrawer : LauncherEvent

    /** Launcher left the screen: reset instantly, without animation. */
    data object Reset : LauncherEvent
}

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    val repo = AppRepository(app)
    private val pins = PinnedStore(app)

    private val apps = MutableStateFlow<List<AppEntry>>(emptyList())
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val pinnedKeys: StateFlow<List<String>> = pins.keys

    /** Drawer contents: all apps, or ranked search results. Ranked off the main thread. */
    val results: StateFlow<List<AppEntry>> = combine(apps, _query) { list, q ->
        AppSearch.rank(q, list) { it.searchKey }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pinned: StateFlow<List<AppEntry>> = combine(apps, pins.keys) { list, keys ->
        val byKey = list.associateBy { it.key }
        keys.mapNotNull { byKey[it] }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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

    fun launch(entry: AppEntry, bounds: Rect?, options: Bundle?) {
        if (!repo.launch(entry, bounds, options)) toast("No se pudo abrir ${entry.label}")
    }

    fun openAppInfo(entry: AppEntry) {
        if (!repo.openAppInfo(entry)) toast("No se pudo abrir la información de ${entry.label}")
    }

    fun togglePin(entry: AppEntry) {
        if (!pins.toggle(entry.key)) toast("Inicio lleno (${PinnedStore.MAX_PINNED} apps)")
    }

    fun onHomePressed() {
        _events.tryEmit(LauncherEvent.CloseDrawer)
    }

    fun onLeave() {
        _events.tryEmit(LauncherEvent.Reset)
    }

    private fun toast(msg: String) = Toast.makeText(getApplication<Application>(), msg, Toast.LENGTH_SHORT).show()
}
