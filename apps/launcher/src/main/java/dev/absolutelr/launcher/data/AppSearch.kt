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
    fun score(query: String, key: String, fuzzy: Boolean = true): Int {
        if (query.isEmpty()) return 0
        if (key == query) return 1000
        if (key.startsWith(query)) return 900 - (key.length - query.length).coerceAtMost(99)
        val words = key.split(' ', '-', '_', '.', '&').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(query) }) return 700
        if (query.length >= 2 && words.joinToString("") { it.take(1) }.startsWith(query)) return 600
        val idx = key.indexOf(query)
        if (idx >= 0) return 500 - idx.coerceAtMost(99)
        if (!fuzzy) return -1
        // typos: one edit (two for long queries) against the start of the name or of a word
        if (query.length >= 4) {
            val maxD = if (query.length >= 7) 2 else 1
            val cands = listOf(key) + words
            var best = Int.MAX_VALUE
            for (c in cands) for (len in (query.length - 1)..(query.length + 1)) {
                if (len <= 0 || len > c.length) continue
                best = minOf(best, damerau(query, c.substring(0, len)))
            }
            if (best <= maxD) return 300 - 60 * best
        }
        if (query.length >= 3 && isSubsequence(query, key)) return 100
        return -1
    }

    /** Ranked with usage: among matches, apps used more often move up (never above a better kind of match). */
    fun <T> rank(query: String, items: List<T>, key: (T) -> String, usage: (T) -> Int): List<T> = rank(query, items, key, usage, true)

    /** Without [fuzzy], only what is written as such: start of the name, of a word, initials, or inside. */
    fun <T> rank(query: String, items: List<T>, key: (T) -> String, usage: (T) -> Int, fuzzy: Boolean): List<T> {
        val q = normalize(query)
        if (q.isEmpty()) return items
        return items
            .mapNotNull { item -> score(q, key(item), fuzzy).takeIf { it >= 0 }?.let { item to it + minOf(usage(item), 40) * 2 } }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** Optimal string alignment distance (insert, delete, substitute, swap neighbours). */
    fun damerau(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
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
