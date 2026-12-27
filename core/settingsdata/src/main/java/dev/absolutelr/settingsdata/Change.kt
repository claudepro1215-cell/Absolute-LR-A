package dev.absolutelr.settingsdata

/**
 * One change made from LR. [before] and [after] are the values as they are kept, to be able to put them back; [was] and [now] are the same
 * two as a person reads them. [ok]: Android was asked again after the change and said the new value.
 */
data class Change(
    val id: Long,
    /** The id of the setting: it never changes between versions. */
    val setting: String,
    val title: String,
    val before: String,
    val after: String,
    val was: String,
    val now: String,
    val at: Long,
    val ok: Boolean,
    /** Why it did not work, if it did not. */
    val why: String? = null,
    /** This change put another one back. */
    val undoes: Long? = null,
    /** Another one put this change back. */
    val undone: Boolean = false,
    /** Who asked for it, if it was not the person: a profile, or the engine and why. */
    val by: String = "",
    /** The changes that were made together have the same one. 0: it was alone. */
    val group: Long = 0,
)

/** One line for each change, the newest at the end. No dependency to read it, and a broken line only loses itself. */
internal object Lines {
    /** The first version had two less: they are still read. */
    private const val PARTS = 14
    private const val OLD = 12

    fun write(all: List<Change>): String = all.joinToString("\n") { c ->
        listOf(c.id.toString(), c.setting, c.title, c.before, c.after, c.was, c.now, c.at.toString(), if (c.ok) "1" else "0", c.why.orEmpty(), c.undoes?.toString().orEmpty(), if (c.undone) "1" else "0", c.by, c.group.toString())
            .joinToString("\t", transform = ::escape)
    }

    fun read(text: String?): List<Change> = text?.split('\n')?.mapNotNull(::line).orEmpty()

    private fun line(l: String): Change? {
        val p = l.split('\t').map(::plain)
        if (p.size != PARTS && p.size != OLD) return null
        return Change(
            id = p[0].toLongOrNull() ?: return null, setting = p[1].ifEmpty { return null }, title = p[2], before = p[3], after = p[4], was = p[5], now = p[6],
            at = p[7].toLongOrNull() ?: return null, ok = p[8] == "1", why = p[9].ifEmpty { null }, undoes = p[10].toLongOrNull(), undone = p[11] == "1",
            by = p.getOrNull(12).orEmpty(), group = p.getOrNull(13)?.toLongOrNull() ?: 0,
        )
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")
    private fun plain(s: String): String {
        if ('\\' !in s) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\' || i == s.length) { out.append(c); continue }
            when (val n = s[i++]) { 't' -> out.append('\t'); 'n' -> out.append('\n'); 'r' -> out.append('\r'); else -> out.append(n) }
        }
        return out.toString()
    }
}
