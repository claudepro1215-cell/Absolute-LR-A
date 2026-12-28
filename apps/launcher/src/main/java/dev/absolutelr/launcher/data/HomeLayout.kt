package dev.absolutelr.launcher.data

import java.net.URLDecoder
import java.net.URLEncoder

/** One cell of the home grid. */
sealed interface HomeItem {
    val id: String

    data class App(val key: String) : HomeItem {
        override val id: String get() = "a:$key"
    }

    data class Folder(override val id: String, val name: String, val keys: List<String>) : HomeItem
}

/**
 * Home page content: a grid of apps and folders, plus a dock of up to [MAX_DOCK] apps.
 * Immutable and pure (no Android), so every editing rule is unit-tested.
 * An app lives in exactly one place: grid, one folder, or the dock.
 */
data class HomeLayout(
    val grid: List<HomeItem> = emptyList(),
    val dock: List<String> = emptyList(),
    /** Optional second column of floating apps. Independent: an app may also be a favourite. */
    val floating: List<String> = emptyList(),
) {
    /** Nothing was put on home, in any of its places. */
    val isEmpty: Boolean get() = grid.isEmpty() && dock.isEmpty() && floating.isEmpty()

    fun isFloating(key: String) = key in floating

    /** Adds to / removes from the floating column. Null if it is full. */
    fun toggleFloating(key: String): HomeLayout? = when {
        key in floating -> copy(floating = floating - key)
        floating.size >= MAX_FLOATING -> null
        else -> copy(floating = floating + key)
    }

    /** Moves a floating app one place up (-1) or down (+1). */
    fun moveFloating(key: String, delta: Int): HomeLayout {
        val i = floating.indexOf(key)
        val j = i + delta
        if (i < 0 || j !in floating.indices) return this
        val l = floating.toMutableList(); l[i] = l[j].also { l[j] = l[i] }
        return copy(floating = l)
    }

    /** Another order for the floating column, or other apps. What [shown] does not have because its app is not there now stays, at the end. */
    fun arrangeFloating(shown: List<String>, order: List<String>): HomeLayout = copy(floating = (order + floating.filter { it !in shown }).distinct().take(MAX_FLOATING))

    /** The same for the bottom bar. An app lives in one place of home only: the ones that come in leave the one where they were. */
    fun arrangeDock(shown: List<String>, order: List<String>): HomeLayout {
        val next = (order + dock.filter { it !in shown }).distinct().take(MAX_DOCK)
        return (next - dock.toSet()).fold(this) { l, k -> l.remove(k) }.copy(dock = next)
    }

    fun isOnHome(key: String): Boolean = key in dock || grid.any {
        (it is HomeItem.App && it.key == key) || (it is HomeItem.Folder && key in it.keys)
    }

    fun isInDock(key: String) = key in dock

    fun folders(): List<HomeItem.Folder> = grid.filterIsInstance<HomeItem.Folder>()

    fun folderOf(key: String): HomeItem.Folder? = folders().firstOrNull { key in it.keys }

    /** Adds to the end of the grid. Null if already on home or the grid is full. */
    fun addToGrid(key: String): HomeLayout? {
        if (isOnHome(key) || grid.size >= MAX_GRID) return null
        return copy(grid = grid + HomeItem.App(key))
    }

    /** Removes the app from wherever it is. A folder left with one app turns back into that app. */
    fun remove(key: String): HomeLayout {
        val newGrid = grid.mapNotNull { item ->
            when (item) {
                is HomeItem.App -> item.takeIf { it.key != key }
                // Only the folder that held the app is reshaped; other one-app folders stay folders.
                is HomeItem.Folder -> if (key in item.keys) normalize(item.copy(keys = item.keys - key)) else item
            }
        }
        return copy(grid = newGrid, dock = dock - key)
    }

    /** Moves to the dock (or back to the grid if it is already there). Null if there is no room. */
    fun toggleDock(key: String): HomeLayout? {
        if (key in dock) {
            if (grid.size >= MAX_GRID) return null
            return copy(dock = dock - key, grid = grid + HomeItem.App(key))
        }
        if (dock.size >= MAX_DOCK) return null
        return remove(key).let { it.copy(dock = it.dock + key) }
    }

    /** Wraps a grid app into a new folder, in the same position. */
    fun createFolder(key: String, name: String, id: String): HomeLayout? {
        val index = grid.indexOfFirst { it is HomeItem.App && it.key == key }
        val base = if (index >= 0) this else (remove(key).takeIf { it.grid.size < MAX_GRID } ?: return null)
        val at = if (index >= 0) index else base.grid.size
        val folder = HomeItem.Folder(id, name.ifBlank { DEFAULT_FOLDER_NAME }, listOf(key))
        val g = base.grid.toMutableList()
        if (index >= 0) g[at] = folder else g.add(folder)
        return base.copy(grid = g)
    }

    /** Moves the app into an existing folder. Null if the folder doesn't exist or is full. */
    fun addToFolder(key: String, folderId: String): HomeLayout? {
        val target = folders().firstOrNull { it.id == folderId } ?: return null
        if (key in target.keys) return this
        if (target.keys.size >= MAX_FOLDER) return null
        val cleared = remove(key)
        return cleared.copy(grid = cleared.grid.map { if (it.id == folderId && it is HomeItem.Folder) it.copy(keys = it.keys + key) else it })
    }

    /** Takes the app out of its folder and places it right after the folder. */
    fun takeOutOfFolder(key: String): HomeLayout {
        val folder = folderOf(key) ?: return this
        val g = ArrayList<HomeItem>()
        for (item in grid) {
            if (item.id == folder.id) {
                normalize(folder.copy(keys = folder.keys - key))?.let { g += it }
                g += HomeItem.App(key)
            } else {
                g += item
            }
        }
        return copy(grid = g)
    }

    fun renameFolder(id: String, name: String): HomeLayout =
        copy(grid = grid.map { if (it is HomeItem.Folder && it.id == id) it.copy(name = name.ifBlank { DEFAULT_FOLDER_NAME }) else it })

    /** Replaces the folder with its apps, in order. */
    fun dissolveFolder(id: String): HomeLayout =
        copy(grid = grid.flatMap { if (it is HomeItem.Folder && it.id == id) it.keys.map { k -> HomeItem.App(k) } else listOf(it) })

    /** An app took the place of another one: wherever [old] was, there is [new], and only once. */
    fun replace(old: (String) -> Boolean, new: String): HomeLayout {
        if (grid.none { (it is HomeItem.App && old(it.key)) || (it is HomeItem.Folder && it.keys.any(old)) } && dock.none(old) && floating.none(old)) return this
        // it lives in one place of home only: if it was already there, the old one just goes away
        var placed = isOnHome(new)
        fun one(key: String): String? = if (!old(key)) key else if (placed) null else new.also { placed = true }
        val newGrid = grid.mapNotNull { item ->
            when (item) {
                is HomeItem.App -> one(item.key)?.let { HomeItem.App(it) }
                is HomeItem.Folder -> if (item.keys.any(old)) normalize(item.copy(keys = item.keys.mapNotNull(::one))) else item
            }
        }
        return copy(grid = newGrid, dock = dock.mapNotNull(::one), floating = floating.map { if (old(it)) new else it }.distinct())
    }

    // ------------------------------------------------------------ persistence

    /** Line format, URL-encoded fields: "A|key", "F|id|name|k1,k2", "D|key". */
    fun encode(): String = buildString {
        grid.forEach { item ->
            when (item) {
                is HomeItem.App -> append("A|").append(enc(item.key))
                is HomeItem.Folder -> append("F|").append(enc(item.id)).append('|').append(enc(item.name)).append('|')
                    .append(item.keys.joinToString(",") { enc(it) })
            }
            append('\n')
        }
        dock.forEach { append("D|").append(enc(it)).append('\n') }
        floating.forEach { append("L|").append(enc(it)).append('\n') }
    }

    companion object {
        const val MAX_GRID = 24
        const val MAX_DOCK = 4
        const val MAX_FOLDER = 16
        const val MAX_FLOATING = 7
        const val DEFAULT_FOLDER_NAME = "Carpeta"

        fun decode(text: String): HomeLayout {
            val grid = ArrayList<HomeItem>()
            val dock = ArrayList<String>()
            val floating = ArrayList<String>()
            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val p = line.split('|')
                when (p[0]) {
                    "A" -> if (p.size >= 2) grid += HomeItem.App(dec(p[1]))
                    "F" -> if (p.size >= 4) {
                        val keys = p[3].split(',').filter { it.isNotEmpty() }.map(::dec)
                        if (keys.isNotEmpty()) grid += HomeItem.Folder(dec(p[1]), dec(p[2]), keys)
                    }
                    "D" -> if (p.size >= 2 && dock.size < MAX_DOCK) dock += dec(p[1])
                    "L" -> if (p.size >= 2 && floating.size < MAX_FLOATING) dec(p[1]).let { if (it !in floating) floating += it }
                }
            }
            return HomeLayout(grid.take(MAX_GRID), dock, floating)
        }

        /** v0.1 stored a plain ordered list of pinned keys. */
        fun fromLegacyPins(keys: List<String>) = HomeLayout(grid = keys.distinct().take(MAX_GRID).map { HomeItem.App(it) })

        private fun normalize(folder: HomeItem.Folder): HomeItem? = when (folder.keys.size) {
            0 -> null
            1 -> HomeItem.App(folder.keys.single())
            else -> folder
        }

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
        private fun dec(s: String) = URLDecoder.decode(s, Charsets.UTF_8)
    }
}
