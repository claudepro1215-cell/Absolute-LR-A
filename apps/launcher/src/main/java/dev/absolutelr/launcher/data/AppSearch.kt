package dev.absolutelr.launcher.data

import java.text.Normalizer
import java.util.Locale

/**
 * App search ranking. Pure Kotlin so it is unit-tested on the JVM.
 *
 * Keys are normalised once when the app list loads (accents stripped, lowercase),
 * so each keystroke only does string comparisons: O(apps × label length), well
 * under a millisecond for a few hundred apps.
 */
object AppSearch {
    private val COMBINING_MARKS = Regex("\\p{Mn}+")

    fun normalize(s: String): String =
        COMBINING_MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")
            .lowercase(Locale.ROOT)
            .trim()

    /** Higher is better; negative means no match. Both arguments must be normalised. */
    fun score(query: String, key: String): Int {
        if (query.isEmpty()) return 0
        if (key == query) return 1000
        if (key.startsWith(query)) return 900 - (key.length - query.length).coerceAtMost(99)
        val words = key.split(' ', '-', '_', '.', '&').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(query) }) return 700
        if (query.length >= 2 && words.joinToString("") { it.take(1) }.startsWith(query)) return 600
        val idx = key.indexOf(query)
        if (idx >= 0) return 500 - idx.coerceAtMost(99)
        if (query.length >= 3 && isSubsequence(query, key)) return 100
        return -1
    }

    /** Stable: apps with equal scores keep their incoming (alphabetical) order. */
    fun <T> rank(query: String, items: List<T>, key: (T) -> String): List<T> {
        val q = normalize(query)
        if (q.isEmpty()) return items
        return items
            .mapNotNull { item -> score(q, key(item)).takeIf { it >= 0 }?.let { item to it } }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun isSubsequence(q: String, s: String): Boolean {
        var i = 0
        for (c in s) if (i < q.length && c == q[i]) i++
        return i == q.length
    }
}
