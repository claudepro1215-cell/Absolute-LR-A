package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What the user opens from the launcher (kept on the device, nothing else is read):
 * launch counts with decay, recent apps and recent searches. Pure and unit-tested.
 */
@Immutable
data class Usage(
    val counts: Map<String, Int> = emptyMap(),
    val recent: List<String> = emptyList(),
    val queries: List<String> = emptyList(),
) {
    fun count(key: String): Int = counts[key] ?: 0

    /** Every 200 launches all counts halve, so habits can change. */
    fun launched(key: String): Usage {
        var c = counts + (key to (count(key) + 1))
        if (c.values.sum() > 200) c = c.mapValues { it.value / 2 }.filterValues { it > 0 }
        return copy(counts = c, recent = (listOf(key) + (recent - key)).take(MAX_RECENT))
    }

    fun searched(query: String): Usage {
        val q = query.trim()
        if (q.length < 2) return this
        return copy(queries = (listOf(q) + queries.filterNot { it.equals(q, true) }).take(MAX_QUERIES))
    }

    fun clearHistory() = copy(queries = emptyList())

    fun clearRecents() = copy(recent = emptyList())

    fun forget(key: String) = copy(counts = counts - key, recent = recent - key)

    fun encode(): String = buildString {
        counts.forEach { (k, v) -> append("N|").append(enc(k)).append('|').append(v).append('\n') }
        recent.forEach { append("R|").append(enc(it)).append('\n') }
        queries.forEach { append("Q|").append(enc(it)).append('\n') }
    }

    companion object {
        const val MAX_RECENT = 24
        const val MAX_QUERIES = 8

        fun decode(text: String): Usage {
            val c = LinkedHashMap<String, Int>()
            val r = ArrayList<String>()
            val q = ArrayList<String>()
            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val p = line.split('|')
                when (p[0]) {
                    "N" -> if (p.size >= 3) p[2].toIntOrNull()?.let { c[dec(p[1])] = it }
                    "R" -> if (p.size >= 2) r += dec(p[1])
                    "Q" -> if (p.size >= 2) q += dec(p[1])
                }
            }
            return Usage(c, r.take(MAX_RECENT), q.take(MAX_QUERIES))
        }

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
        private fun dec(s: String) = URLDecoder.decode(s, Charsets.UTF_8)
    }
}
