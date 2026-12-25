package dev.absolutelr.engine

import java.text.Normalizer
import java.util.Locale

/**
 * Finds a setting by its name or by another word for it, with no accents and forgiving a typo. It is the ranking of the search of LR Launcher
 * (AppSearch) for things that have more than one name. Everything is prepared once, so each letter only compares text.
 */
class Finder(items: List<Item>) {
    private class Entry(val item: Item, val title: String, val words: List<String>, val place: String)

    private val all = items.map { Entry(it, normalize(it.title), it.words.map(::normalize), normalize(it.place.title)) }

    fun find(query: String, limit: Int = 24): List<Item> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val parts = q.split(' ').filter { it.isNotEmpty() && it !in SMALL }.ifEmpty { listOf(q) }
        return all.mapNotNull { e -> rate(e, q, parts).takeIf { it > 0 }?.let { e.item to it + if (e.item is Setting<*>) 20 else 0 } }
            .sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun rate(e: Entry, whole: String, parts: List<String>): Int {
        val one = best(e, whole)
        if (parts.size == 1 || one >= 600) return if (parts.size == 1 && parts[0] != whole) maxOf(one, best(e, parts[0])) else one
        // several words: every one of them has to say something about it
        return parts.minOf { best(e, it) }.let { if (it <= 0) one else maxOf(one, it - 40) }
    }

    private fun best(e: Entry, q: String): Int = maxOf(score(q, e.title), (e.words.maxOfOrNull { score(q, it) } ?: 0) - 120, score(q, e.place, false) - 330, 0)

    companion object {
        private val MARKS = Regex("\\p{Mn}+")
        private val SMALL = setOf("de", "del", "la", "el", "los", "las", "al", "a", "en", "y", "mi", "un", "una")

        fun normalize(s: String): String = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").replace('‑', '-').lowercase(Locale.ROOT).trim()

        /** More is better, 0 is nothing. Both already normalised. */
        fun score(q: String, key: String, typos: Boolean = true): Int {
            if (q.isEmpty() || key.isEmpty()) return 0
            if (key == q || key.replace("-", "") == q) return 1000
            if (key.startsWith(q)) return 900 - (key.length - q.length).coerceAtMost(99)
            val words = key.split(' ', '-').filter { it.isNotEmpty() }
            if (words.any { it.startsWith(q) }) return 700
            if (q.length >= 3) { val at = key.indexOf(q); if (at >= 0) return 480 - at.coerceAtMost(99) }
            if (!typos || q.length < 4) return 0
            val most = if (q.length >= 7) 2 else 1
            var d = Int.MAX_VALUE
            for (w in words + key) for (n in q.length - 1..q.length + 1) if (n in 1..w.length) d = minOf(d, apart(q, w.substring(0, n)))
            return if (d <= most) 380 - 60 * d else 0
        }

        /** How many letters have to be put, taken, changed or swapped. */
        fun apart(a: String, b: String): Int {
            val d = Array(a.length + 1) { IntArray(b.length + 1) }
            for (i in 0..a.length) d[i][0] = i
            for (j in 0..b.length) d[0][j] = j
            for (i in 1..a.length) for (j in 1..b.length) {
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
            }
            return d[a.length][b.length]
        }
    }
}
