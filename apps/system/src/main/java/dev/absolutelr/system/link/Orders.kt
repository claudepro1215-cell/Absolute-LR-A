package dev.absolutelr.system.link

/**
 * Something that Android only lets ADB turn on and off. Each side has its orders by preference: the second is another name
 * that some versions use for the same thing, and it is only tried if the first changed nothing.
 */
class Order(val on: List<String>, val off: List<String>) {
    fun of(want: Boolean) = if (want) on else off
}

/** Everything that the process with shell permissions accepts, word for word. It has no way of running anything else. */
object Orders {
    private fun pair(vararg forms: Pair<String, String>) = Order(forms.map { it.first }, forms.map { it.second })

    val WIFI = pair("svc wifi enable" to "svc wifi disable", "cmd wifi set-wifi-enabled enabled" to "cmd wifi set-wifi-enabled disabled")
    val DATA = pair("svc data enable" to "svc data disable", "cmd phone data enable" to "cmd phone data disable")
    val BLUETOOTH = pair("svc bluetooth enable" to "svc bluetooth disable", "cmd bluetooth_manager enable" to "cmd bluetooth_manager disable")
    val NFC = pair("svc nfc enable" to "svc nfc disable", "cmd nfc enable-nfc" to "cmd nfc disable-nfc")
    val LOCATION = pair("cmd location set-location-enabled true" to "cmd location set-location-enabled false")
    val PLANE = pair("cmd connectivity airplane-mode enable" to "cmd connectivity airplane-mode disable")
    val SAVER = pair("cmd power set-mode 1" to "cmd power set-mode 0")
    val DARK = pair("cmd uimode night yes" to "cmd uimode night no")

    val ALL: Set<String> = listOf(WIFI, DATA, BLUETOOTH, NFC, LOCATION, PLANE, SAVER, DARK).flatMap { it.on + it.off }.toSet()
}
