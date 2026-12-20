package dev.absolutelr.launcher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ordered list of apps pinned to the home page.
 *
 * Pins of apps that are temporarily missing (work profile paused, app being updated)
 * are kept; the UI just skips them, so they come back by themselves.
 */
class PinnedStore(context: Context) {
    private val prefs = context.getSharedPreferences("lr_launcher", Context.MODE_PRIVATE)
    private val _keys = MutableStateFlow(load())
    val keys: StateFlow<List<String>> = _keys.asStateFlow()

    /** @return false if the home page is full. */
    fun toggle(key: String): Boolean {
        val next = toggled(_keys.value, key, MAX_PINNED) ?: return false
        save(next)
        return true
    }

    private fun load(): List<String> =
        prefs.getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    private fun save(list: List<String>) {
        _keys.value = list
        prefs.edit().putString(KEY, list.joinToString("\n")).apply()
    }

    companion object {
        const val MAX_PINNED = 20 // 5 rows × 4 columns

        /** Pure toggle: removes if present, appends if room, null if full. */
        fun toggled(current: List<String>, key: String, max: Int): List<String>? = when {
            key in current -> current - key
            current.size >= max -> null
            else -> current + key
        }
        private const val KEY = "pinned"
    }
}
