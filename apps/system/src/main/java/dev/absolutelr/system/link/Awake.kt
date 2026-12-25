package dev.absolutelr.system.link

/**
 * What the recorder of Xiaomi has running, told by Android itself: it is the only way of knowing whether a touch on its button did
 * anything, because Android answers "well" to the order even when nobody attends it. It is read; nothing here changes the phone.
 */
data class Awake(
    /** Its button is among the ones that the person has in the panel of HyperOS. */
    val listed: Boolean,
    /** Its services that are working and its windows. If it changes, the recorder reacted: it started, or it stopped. */
    val parts: List<String>,
) {
    fun write() = (listOf(if (listed) "1" else "0") + parts).joinToString("\n")

    companion object {
        fun read(text: String?): Awake? = text?.split('\n')?.takeIf { it[0] == "0" || it[0] == "1" }?.let { Awake(it[0] == "1", it.drop(1)) }

        private val SERVICE = Regex("""\* ServiceRecord\{\S+ u\d+ ([^ }]+).*""")
        private val WINDOW = Regex("""Window #\d+ Window\{\S+ u\d+ (.*?)\}?:""")
        private val OWNER = Regex("""(^| )package=(\S+)""")

        /** From `dumpsys activity services`. The ones that are only connected do not count: the button itself is, each time that the panel opens. */
        fun services(lines: Sequence<String>, pkg: String = Orders.RECORDER): List<String> {
            val all = mutableListOf<String>()
            var name: String? = null
            var how = ""
            fun close() { name?.let { if (how.isNotEmpty()) all += "$it $how" }; name = null; how = "" }
            for (l in lines) {
                val t = l.trim()
                if (t.startsWith("* ServiceRecord{")) { close(); name = SERVICE.matchEntire(t)?.groupValues?.get(1)?.takeIf { it.startsWith("$pkg/") } }
                else if (name != null) { if ("startRequested=true" in t) how += "s"; if ("isForeground=true" in t) how += "f" }
            }
            close()
            return all.sorted()
        }

        /** From `dumpsys window windows`. */
        fun windows(lines: Sequence<String>, pkg: String = Orders.RECORDER): List<String> {
            val all = mutableListOf<String>()
            var title: String? = null
            for (l in lines) {
                val t = l.trim()
                val w = if (t.startsWith("Window #")) WINDOW.matchEntire(t) else null
                if (w != null) title = w.groupValues[1]
                else if (title != null) OWNER.find(t)?.let { if (it.groupValues[2] == pkg) all += "w $title"; title = null }
            }
            return all.sorted()
        }
    }
}
