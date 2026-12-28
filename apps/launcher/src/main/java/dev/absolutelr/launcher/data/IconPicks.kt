package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable
import java.net.URLDecoder
import java.net.URLEncoder

/** Where an icon is seen. Each place has its own: the one of the floating column does not change the one of the app box. */
enum class IconPlace(val code: Char) { HOME('H'), FLOATING('L'), DOCK('D') }

/** What the person chose instead of the icon of the app. */
sealed interface IconPick {
    /** The one of another installed app. */
    data class OfApp(val key: String) : IconPick
    /** A picture of theirs, already copied into the launcher ([IconFiles]). */
    data class Picture(val file: String) : IconPick
    /** One of the drawings of LR. */
    data class Drawing(val name: String) : IconPick

    fun encode(): String = when (this) { is OfApp -> "a$key"; is Picture -> "p$file"; is Drawing -> "d$name" }

    companion object {
        fun decode(s: String): IconPick? = if (s.length < 2) null else s.substring(1).let { when (s[0]) { 'a' -> OfApp(it); 'p' -> Picture(it); 'd' -> Drawing(it); else -> null } }
    }
}

/** Every icon that was changed, by place and app. What is not here has the icon that its app declares. */
@Immutable
data class IconPicks(private val all: Map<String, IconPick> = emptyMap()) {
    fun of(place: IconPlace, key: String): IconPick? = all[place.code + key]
    fun set(place: IconPlace, key: String, pick: IconPick?) = IconPicks(if (pick == null) all - (place.code + key) else all + (place.code + key to pick))
    fun without(place: IconPlace) = IconPicks(all.filterKeys { it[0] != place.code })
    fun any(place: IconPlace) = all.keys.any { it[0] == place.code }
    val pictures: Set<String> get() = all.values.mapNotNullTo(HashSet()) { (it as? IconPick.Picture)?.file }

    fun replace(old: (String) -> Boolean, new: String): IconPicks {
        if (all.keys.none { old(it.substring(1)) }) return this
        val out = LinkedHashMap(all.filterKeys { !old(it.substring(1)) })
        all.forEach { (k, v) -> if (old(k.substring(1))) out.putIfAbsent(k[0] + new, v) }
        return IconPicks(out)
    }

    fun encode(): String = all.entries.joinToString(";") { (k, v) -> enc(k) + "," + enc(v.encode()) }

    companion object {
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        fun decode(text: String): IconPicks = IconPicks(
            text.split(';').mapNotNull { e ->
                runCatching {
                    val (k, v) = e.split(',').map { URLDecoder.decode(it, "UTF-8") }
                    val pick = IconPick.decode(v)
                    if (pick == null || k.length < 2 || IconPlace.entries.none { it.code == k[0] }) null else k to pick
                }.getOrNull()
            }.toMap(),
        )
    }
}
