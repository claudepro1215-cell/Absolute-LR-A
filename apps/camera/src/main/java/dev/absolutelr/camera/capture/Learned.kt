package dev.absolutelr.camera.capture

/**
 * What this phone showed that it cannot do, so it is not tried again every time the camera opens.
 *
 * Giving up something costs quality (without RAW there is no LR Fusion), so one bad moment is not enough: a refusal is final, but
 * something that did not answer in time is only avoided for a while, and given up after failing on several occasions. A new
 * version of the system or of the app starts over.
 */
class Learned(private val store: Store, system: String, private val now: () -> Long) {
    /** Strings that survive the process. */
    interface Store {
        operator fun get(key: String): String?
        operator fun set(key: String, value: String?)
        fun clear()
    }

    private val resting = HashMap<String, Long>()

    init { if (store["system"] != system) { store.clear(); store["system"] = system } }

    private fun failures(what: String) = store[what]?.toIntOrNull() ?: 0

    /** False if it is known not to work, or if it has just failed. */
    fun worthTrying(what: String): Boolean = !givenUp(what) && (resting[what]?.let { now() >= it } ?: true)
    fun givenUp(what: String): Boolean = failures(what) >= ENOUGH

    /** The system said no: asking again will not change the answer. */
    fun refused(what: String) { store[what] = "$ENOUGH" }

    /** It was accepted but did not work this time. */
    fun failed(what: String) {
        // several failures in a row are the same bad moment
        if (resting[what]?.let { now() < it } != true) store[what] = "${failures(what) + 1}"
        resting[what] = now() + REST_MS
    }

    fun worked(what: String) { resting.remove(what); if (store[what] != null) store[what] = null }

    companion object {
        const val ENOUGH = 3
        const val REST_MS = 120_000L
    }
}
