package dev.absolutelr.system.phone

/** Whether Android is handing over the notifications. The permission alone does not say it: HyperOS can leave it given and nothing connected. */
enum class Door {
    /** Connected: if the list is empty, there is nothing. */ OPEN,
    /** Android is being asked. */ WAITING,
    /** It was asked, it had time, and it did not connect. */ SHUT,
}

/** One of the buttons of a notification. [index]: its place among the ones that the app sent. */
data class NoticeAct(val title: String, val index: Int, val reply: Boolean)

/**
 * The button that the person touched, as it is now. An app can change its buttons between what is seen and the touch: going only by
 * the place would press another one. Null if it is no longer there; for an answer, the only one that takes text is the same one.
 */
fun stillThere(now: List<NoticeAct>, seen: NoticeAct): NoticeAct? =
    now.firstOrNull { it == seen } ?: now.singleOrNull { it.title == seen.title && it.reply == seen.reply } ?: if (seen.reply) now.singleOrNull { it.reply } else null
