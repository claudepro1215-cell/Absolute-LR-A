package dev.absolutelr.launcher.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Everything that the person arranged, in one text for a file of their own. Android takes the data of an app away with it, and only installs a new version over
 * another one that has the same signature: this is what can cross from one installation to another. The widgets stay out: Android ties them to the installation.
 */
data class Backup(val settings: LauncherSettings, val layout: HomeLayout, val organization: Organization, val usage: Usage, val snapshots: List<SettingsSnapshot> = emptyList(),
    /** The pictures chosen as icons: name → what is inside, as text. */
    val pictures: Map<String, String> = emptyMap()) {
    fun encode(): String = buildString {
        append(HEAD).append('\n')
        fun put(name: String, text: String) { append(name).append('=').append(URLEncoder.encode(text, "UTF-8")).append('\n') }
        put("ajustes", settings.encode()); put("inicio", layout.encode()); put("orden", organization.encode()); put("uso", usage.encode()); put("copias", SettingsSnapshot.encodeAll(snapshots))
        // apart and only if there are any: an earlier version reads the rest and ignores it
        if (pictures.isNotEmpty()) put("imagenes", pictures.entries.joinToString(";") { "${it.key}:${it.value}" })
    }

    companion object {
        private const val HEAD = "LR Launcher · copia 1"
        const val FILE = "LR-Launcher-copia.txt"
        /** Longer than this it is not one of these. */
        const val LIMIT = 8_000_000

        /** Null when [text] is something else, or is cut: nothing is brought by halves. */
        fun decode(text: String): Backup? = try {
            val lines = text.removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() }
            val m = lines.drop(1).associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            if (lines.firstOrNull() != HEAD || !m.keys.containsAll(listOf("ajustes", "inicio", "orden", "uso", "copias"))) null
            else Backup(LauncherSettings.decode(m.getValue("ajustes")), HomeLayout.decode(m.getValue("inicio")), Organization.decode(m.getValue("orden")), Usage.decode(m.getValue("uso")), SettingsSnapshot.decodeAll(m.getValue("copias")),
                m["imagenes"].orEmpty().split(';').filter { ':' in it }.associate { it.substringBefore(':') to it.substringAfter(':') })
        } catch (_: Exception) { null }
    }
}
