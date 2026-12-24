package dev.absolutelr.system.phone

/**
 * What was dismissed a moment ago. Android takes its time to take a notice away, and if the list is read in between, the notice is still
 * there: it would come back to the page and leave again. If the app sends it anew after that, it is news and it is shown.
 */
class Leaving(private val hold: Long = 2_500) {
    private val gone = HashMap<String, Long>()

    @Synchronized fun go(keys: Collection<String>, now: Long) { gone.values.removeAll { now - it > hold }; keys.forEach { gone[it] = now } }
    @Synchronized fun hides(key: String, posted: Long, now: Long): Boolean { val at = gone[key] ?: return false; return now - at in 0..hold && posted <= at }
}

/** Where a notice is in the list of Android. [head]: the heading of its group. */
data class Slot(val key: String, val group: String, val head: Boolean, val clearable: Boolean)

/**
 * What has to be dismissed so that [keys] really go. When the last notice of a group leaves, its heading stays behind on its own and
 * would appear in the place of what was just dismissed («3 mensajes de 2 chats»).
 */
fun withHeads(keys: Set<String>, slots: List<Slot>): Set<String> = keys + slots.filter { h ->
    h.head && h.clearable && slots.filter { !it.head && it.group == h.group }.let { m -> m.isNotEmpty() && m.all { it.key in keys } }
}.map { it.key }
