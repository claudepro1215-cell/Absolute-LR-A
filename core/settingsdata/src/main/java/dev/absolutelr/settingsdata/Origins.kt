package dev.absolutelr.settingsdata

/**
 * How each thing was before LR moved it for the first time. The history has an end and this does not: it is what makes it possible to leave the phone as if
 * LR had never been there. One line for each setting: its id and its value.
 */
class Origins(private val disk: Disk) {
    private var kept: LinkedHashMap<String, String>? = null

    @Synchronized
    fun all(): Map<String, String> = load().toMap()

    /** Only the first time counts. */
    @Synchronized
    fun note(setting: String, value: String) { val k = load(); if (setting !in k && '\t' !in setting) { k[setting] = value; save(k) } }

    /** It went back to how it was: there is nothing left to remember. */
    @Synchronized
    fun forget(setting: String) { val k = load(); if (k.remove(setting) != null) save(k) }

    private fun load() = kept ?: LinkedHashMap<String, String>().also { m ->
        disk.read()?.split('\n')?.forEach { l -> val cut = l.indexOf('\t'); if (cut > 0) m[l.substring(0, cut)] = l.substring(cut + 1).replace("\\n", "\n") }
        kept = m
    }
    private fun save(m: Map<String, String>) = disk.write(m.entries.joinToString("\n") { "${it.key}\t${it.value.replace("\n", "\\n")}" })
}
