package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable
import java.net.URLDecoder
import java.net.URLEncoder

@Immutable
data class Category(val id: String, val name: String)

@Immutable
data class Section(val id: String, val name: String, val keys: List<String>)

/**
 * Everything the user decided about how apps are organised, independent of the drawer style:
 * category overrides and user categories, custom sections with manual order, hidden apps.
 * Pure and immutable (unit-tested); favourites and folders live in [HomeLayout].
 */
@Immutable
data class Organization(
    val customCategories: List<Category> = emptyList(),
    val categoryOverride: Map<String, String> = emptyMap(),
    val sections: List<Section> = emptyList(),
    val hidden: Set<String> = emptySet(),
) {
    val allCategories: List<Category> get() = AppCategories.defaults + customCategories

    fun categoryOf(key: String, auto: String): String =
        categoryOverride[key]?.takeIf { id -> allCategories.any { it.id == id } } ?: auto

    fun setCategory(key: String, categoryId: String) = copy(categoryOverride = categoryOverride + (key to categoryId))

    fun addCategory(id: String, name: String): Organization =
        if (name.isBlank()) this else copy(customCategories = customCategories + Category(id, name.trim()))

    fun renameCategory(id: String, name: String) =
        copy(customCategories = customCategories.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it })

    /** Apps in a deleted category go back to their automatic category. */
    fun deleteCategory(id: String) = copy(
        customCategories = customCategories.filterNot { it.id == id },
        categoryOverride = categoryOverride.filterValues { it != id },
    )

    // ---- custom sections (manual order)

    fun addSection(id: String, name: String) =
        if (name.isBlank()) this else copy(sections = sections + Section(id, name.trim(), emptyList()))

    fun renameSection(id: String, name: String) =
        copy(sections = sections.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it })

    /** Apps of a deleted section become unsorted again. */
    fun deleteSection(id: String) = copy(sections = sections.filterNot { it.id == id })

    fun sectionOf(key: String): Section? = sections.firstOrNull { key in it.keys }

    /** Moves the app to the end of a section (out of any other). */
    fun moveToSection(key: String, sectionId: String): Organization {
        if (sections.none { it.id == sectionId }) return this
        return copy(sections = sections.map { s ->
            when {
                s.id == sectionId -> s.copy(keys = (s.keys - key) + key)
                key in s.keys -> s.copy(keys = s.keys - key)
                else -> s
            }
        })
    }

    /** An app took the place of another one, in its section and in its category. Hidden is not inherited: the new one has to be seen. */
    fun replace(old: (String) -> Boolean, new: String): Organization {
        if (sections.none { s -> s.keys.any(old) } && categoryOverride.keys.none(old)) return this
        val there = sectionOf(new) != null
        return copy(
            sections = sections.map { s -> s.copy(keys = s.keys.mapNotNull { if (!old(it)) it else if (there) null else new }.distinct()) },
            categoryOverride = categoryOverride.filterKeys { !old(it) } + (if (new in categoryOverride) emptyMap() else categoryOverride.filterKeys(old).values.take(1).associateBy { new }),
        )
    }

    fun removeFromSections(key: String) = copy(sections = sections.map { it.copy(keys = it.keys - key) })

    /** Moves the app one place up (-1) or down (+1) inside its section. */
    fun moveWithinSection(key: String, delta: Int): Organization = copy(sections = sections.map { s ->
        val i = s.keys.indexOf(key)
        if (i < 0) return@map s
        val j = (i + delta).coerceIn(0, s.keys.size - 1)
        if (i == j) s else s.copy(keys = s.keys.toMutableList().apply { removeAt(i); add(j, key) })
    })

    fun moveSection(id: String, delta: Int): Organization {
        val i = sections.indexOfFirst { it.id == id }
        if (i < 0) return this
        val j = (i + delta).coerceIn(0, sections.size - 1)
        if (i == j) return this
        return copy(sections = sections.toMutableList().apply { val s = removeAt(i); add(j, s) })
    }

    // ---- hidden

    fun setHidden(key: String, hide: Boolean) = copy(hidden = if (hide) hidden + key else hidden - key)

    // ---- builders (generic so the logic is tested without Android)

    /** Category groups in a stable order; empty categories are skipped. */
    fun <T> byCategory(items: List<T>, key: (T) -> String, auto: (T) -> String): List<Pair<Category, List<T>>> {
        val groups = items.groupBy { categoryOf(key(it), auto(it)) }
        return allCategories.mapNotNull { c -> groups[c.id]?.takeIf { it.isNotEmpty() }?.let { c to it } }
    }

    /** User sections in their order, then the remaining apps (alphabetical) under "Sin ordenar". */
    fun <T> bySections(items: List<T>, key: (T) -> String): List<Pair<Section, List<T>>> {
        val byKey = items.associateBy(key)
        val placed = HashSet<String>()
        val out = ArrayList<Pair<Section, List<T>>>()
        for (s in sections) {
            val list = s.keys.mapNotNull { k -> byKey[k]?.also { placed += k } }
            out += s to list
        }
        val rest = items.filter { key(it) !in placed }
        if (rest.isNotEmpty()) out += Section(UNSORTED_ID, "Sin ordenar", emptyList()) to rest
        return out
    }

    // ---- persistence: one line per fact, URL-encoded fields

    fun encode(): String = buildString {
        customCategories.forEach { append("C|").append(enc(it.id)).append('|').append(enc(it.name)).append('\n') }
        categoryOverride.forEach { (k, v) -> append("O|").append(enc(k)).append('|').append(enc(v)).append('\n') }
        sections.forEach { s ->
            append("S|").append(enc(s.id)).append('|').append(enc(s.name)).append('|').append(s.keys.joinToString(",") { enc(it) }).append('\n')
        }
        hidden.forEach { append("H|").append(enc(it)).append('\n') }
    }

    companion object {
        const val UNSORTED_ID = "__unsorted"

        fun decode(text: String): Organization {
            val cats = ArrayList<Category>()
            val over = LinkedHashMap<String, String>()
            val secs = ArrayList<Section>()
            val hid = LinkedHashSet<String>()
            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val p = line.split('|')
                when (p[0]) {
                    "C" -> if (p.size >= 3) cats += Category(dec(p[1]), dec(p[2]))
                    "O" -> if (p.size >= 3) over[dec(p[1])] = dec(p[2])
                    "S" -> if (p.size >= 4) secs += Section(dec(p[1]), dec(p[2]), p[3].split(',').filter { it.isNotEmpty() }.map(::dec))
                    "H" -> if (p.size >= 2) hid += dec(p[1])
                }
            }
            return Organization(cats, over, secs, hid)
        }

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
        private fun dec(s: String) = URLDecoder.decode(s, Charsets.UTF_8)
    }
}

/** Automatic categories from the manifest category, with a small package table for apps that declare none. */
object AppCategories {
    const val GAMES = "games"
    const val SOCIAL = "social"
    const val MEDIA = "media"
    const val PRODUCTIVITY = "productivity"
    const val TOOLS = "tools"
    const val OTHER = "other"

    val defaults = listOf(
        Category(SOCIAL, "Redes sociales"), Category(GAMES, "Juegos"), Category(MEDIA, "Multimedia"),
        Category(PRODUCTIVITY, "Productividad"), Category(TOOLS, "Herramientas"), Category(OTHER, "Otras"),
    )

    private val social = listOf("whatsapp", "instagram", "facebook", "telegram", "twitter", "com.x.", "tiktok", "musically", "snapchat",
        "discord", "reddit", "threads", "messenger", "linkedin", "pinterest", "signal", "bereal", "tumblr", "viber", "wechat", "mastodon")
    private val media = listOf("youtube", "spotify", "netflix", "music", "video", "gallery", "photos", "camera", "player", "twitch",
        "primevideo", "disney", "deezer", "soundcloud", "podcast", "vlc", "mxtech", "capcut", "lightroom", "snapseed", "absolutelr.camera")
    private val productivity = listOf("docs", "sheets", "slides", "office", "word", "excel", "powerpoint", "notion", "calendar", "gm",
        "outlook", "drive", "keep", "notes", "todo", "tasks", "evernote", "trello", "slack", "teams", "zoom", "meet", "classroom", "pdf",
        "claude", "chatgpt", "openai", "gemini")
    private val tools = listOf("settings", "calculator", "clock", "filemanager", "files", "contacts", "dialer", "phone", "mms", "messaging",
        "browser", "chrome", "firefox", "maps", "weather", "compass", "recorder", "scanner", "security", "cleaner", "vpn", "authenticator",
        "wallet", "bank", "mercadopago", "uber", "absolutelr")

    /** [appCategory]: ApplicationInfo.category (−1 when undefined). */
    fun auto(packageName: String, appCategory: Int): String {
        when (appCategory) {
            0 -> return GAMES               // CATEGORY_GAME
            1, 2, 3 -> return MEDIA         // AUDIO, VIDEO, IMAGE
            4, 5 -> return SOCIAL           // SOCIAL, NEWS
            7 -> return PRODUCTIVITY        // PRODUCTIVITY
            6, 8 -> return TOOLS            // MAPS, ACCESSIBILITY
        }
        val p = packageName.lowercase()
        return when {
            social.any { it in p } -> SOCIAL
            media.any { it in p } -> MEDIA
            productivity.any { it in p } -> PRODUCTIVITY
            tools.any { it in p } || p.startsWith("com.android.") || p.startsWith("com.miui.") || p.startsWith("com.xiaomi.") -> TOOLS
            else -> OTHER
        }
    }
}
