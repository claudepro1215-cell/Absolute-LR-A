package dev.absolutelr.sysinfo

/** Pure parsing helpers, unit-tested on the JVM (no Android needed). */
object Parsers {

    /** Parses kernel CPU lists: "0-3", "4 5 6", "0-2,7", "" → sorted unique ids. */
    fun parseCpuList(text: String): List<Int> {
        val out = sortedSetOf<Int>()
        text.trim().split(',', ' ', '\t', '\n').filter { it.isNotBlank() }.forEach { token ->
            val dash = token.indexOf('-')
            if (dash > 0) {
                val a = token.substring(0, dash).toIntOrNull()
                val b = token.substring(dash + 1).toIntOrNull()
                if (a != null && b != null && a <= b) for (i in a..b) out += i
            } else {
                token.toIntOrNull()?.let { out += it }
            }
        }
        return out.toList()
    }

    /** /proc/meminfo → key to kB. Lines look like "MemTotal:  7812345 kB". */
    fun parseMeminfo(text: String): Map<String, Long> =
        text.lineSequence().mapNotNull { line ->
            val colon = line.indexOf(':')
            if (colon <= 0) return@mapNotNull null
            val key = line.substring(0, colon).trim()
            val number = line.substring(colon + 1).trim().substringBefore(' ').toLongOrNull()
            number?.let { key to it }
        }.toMap()

    /** Thermal zone temps come as milli-°C on Qualcomm ("41300") but some drivers report °C. */
    fun parseZoneTempC(raw: String): Float? {
        val v = raw.trim().toLongOrNull() ?: return null
        return when {
            v > 1000 || v < -1000 -> v / 1000f
            else -> v.toFloat()
        }
    }

    fun khzToMhz(khz: Long): Int = (khz / 1000L).toInt()

    fun formatBytes(bytes: Long, locale: java.util.Locale = java.util.Locale.getDefault()): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes.toDouble() / 1024.0
        var i = 0
        while (v >= 1024.0 && i < units.lastIndex) {
            v /= 1024.0; i++
        }
        val pattern = if (v >= 100) "%.0f %s" else "%.1f %s"
        return String.format(locale, pattern, v, units[i])
    }
}
