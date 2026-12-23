package dev.absolutelr.launcher.data

/** Order and filter of the app box. Pure, so that it is tested without Android. */
object AppOrder {
    /** [items] arrive in alphabetical order. Ties keep that order. */
    fun <T> sort(items: List<T>, by: AppSort, uses: (T) -> Int, installedAt: (T) -> Long): List<T> = when (by) {
        AppSort.AZ -> items
        AppSort.ZA -> items.asReversed()
        AppSort.MOST_USED -> items.sortedByDescending(uses)
        AppSort.NEWEST -> items.sortedByDescending(installedAt)
    }

    fun <T> filter(items: List<T>, which: AppFilter, isSystem: (T) -> Boolean): List<T> = when (which) {
        AppFilter.ALL -> items
        AppFilter.MINE -> items.filterNot(isSystem)
        AppFilter.SYSTEM -> items.filter(isSystem)
    }

    /** Letters only make sense over an alphabetical list, in either direction. */
    fun hasLetters(by: AppSort) = by == AppSort.AZ || by == AppSort.ZA
}
