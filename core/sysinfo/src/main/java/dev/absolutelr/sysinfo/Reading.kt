package dev.absolutelr.sysinfo

/**
 * Every value LR shows carries where it came from. The UI must render the
 * quality next to the number; there is no way to get a bare value out.
 */
enum class Quality {
    /** Read from the kernel, a HAL or a framework API that reports a real sensor/counter. */
    MEASURED,

    /** Computed or forecast (e.g. power = V × I, thermal headroom). */
    ESTIMATED,

    /** Not readable on this build/permission level. [Reading.note] says why. */
    UNAVAILABLE,
}

data class Reading<out T>(
    val value: T?,
    val quality: Quality,
    val note: String? = null,
) {
    val isAvailable: Boolean get() = value != null && quality != Quality.UNAVAILABLE

    companion object {
        fun <T> measured(value: T, note: String? = null) = Reading(value, Quality.MEASURED, note)
        fun <T> estimated(value: T, note: String? = null) = Reading(value, Quality.ESTIMATED, note)
        fun <T> unavailable(note: String) = Reading<T>(null, Quality.UNAVAILABLE, note)
    }
}
