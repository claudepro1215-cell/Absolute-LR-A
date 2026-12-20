package dev.absolutelr.launcher.data

/** A row of the app drawer grid: a letter header (full width) or an app. */
sealed interface DrawerRow<out T> {
    val key: String
}

data class HeaderRow(val letter: Char) : DrawerRow<Nothing> {
    override val key: String get() = "h:$letter"
}

data class AppRow<T>(val value: T, override val key: String) : DrawerRow<T>

data class DrawerModel<T>(
    val rows: List<DrawerRow<T>>,
    /** Letters present, with the row index of their header, for the fast scroller. */
    val index: List<Pair<Char, Int>>,
)

/** Builds the sectioned drawer. Pure: unit-tested on the JVM. */
object DrawerIndex {
    fun letterOf(searchKey: String): Char =
        searchKey.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

    /** Items must already be sorted alphabetically. A letter gets one header, at its first app. */
    fun <T> sectioned(items: List<T>, searchKey: (T) -> String, key: (T) -> String): DrawerModel<T> {
        val rows = ArrayList<DrawerRow<T>>(items.size + 27)
        val index = ArrayList<Pair<Char, Int>>()
        val seen = HashSet<Char>()
        var current: Char? = null
        for (item in items) {
            val letter = letterOf(searchKey(item))
            if (letter != current && seen.add(letter)) {
                index += letter to rows.size
                rows += HeaderRow(letter)
            }
            current = letter
            rows += AppRow(item, key(item))
        }
        return DrawerModel(rows, index)
    }

    /** Search results: ranked, no headers. */
    fun <T> flat(items: List<T>, key: (T) -> String): DrawerModel<T> =
        DrawerModel(items.map { AppRow(it, key(it)) }, emptyList())

    /** Which letter a touch at [fraction] (0 = top, 1 = bottom) of the scroller points to. */
    fun letterAt(index: List<Pair<Char, Int>>, fraction: Float): Pair<Char, Int>? {
        if (index.isEmpty()) return null
        val i = (fraction.coerceIn(0f, 0.9999f) * index.size).toInt()
        return index[i]
    }
}
