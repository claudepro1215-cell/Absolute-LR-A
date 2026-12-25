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
    /** The saver of Android. On HyperOS it is only half of it: see phone/Modes.kt. */
    val SAVER = pair("cmd power set-mode 1" to "cmd power set-mode 0")
    val DARK = pair("cmd uimode night yes" to "cmd uimode night no")

    // ---- the modes of HyperOS: where Xiaomi keeps them, and its own button
    private fun kept(key: String) = pair("cmd settings put system $key 1" to "cmd settings put system $key 0")
    val MI_SAVER = kept("POWER_SAVE_MODE_OPEN")
    val MI_PERFORMANCE = kept("POWER_PERFORMANCE_MODE_OPEN")
    val MI_BALANCED = kept("POWER_BALANCED_MODE_OPEN")
    /** Touches the original button of the performance mode. The same order turns it on and off. */
    val MI_BUTTON = "cmd statusbar click-tile com.miui.securitycenter/com.miui.powercenter.powersaver.PerformanceModeTileService".let { pair(it to it) }
    private fun asked(method: String, key: String) = "content call --uri content://com.miui.powercenter.powersaver --method $method --extra $key:b:".let { pair(it + "true" to it + "false") }
    /** The door that the panel of Xiaomi itself uses. It only opens to the system and to root. */
    val MI_ROOT_SAVER = asked("changePowerMode", "POWER_SAVE_MODE_OPEN")
    val MI_ROOT_PERFORMANCE = asked("changePerformanceMode", "POWER_PERFORMANCE_MODE_OPEN")

    /** The recorder of Xiaomi. Its button is touched, the same one of its panel; the name of the button is the one that this phone declares. */
    const val RECORDER = "com.miui.screenrecorder"
    private val RECORDER_BUTTON = Regex("cmd statusbar click-tile com\\.miui\\.screenrecorder/[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    fun recorder(button: String): String? = "cmd statusbar click-tile $RECORDER/$button".takeIf { RECORDER_BUTTON.matches(it) }

    /** As Android writes a part of the recorder: without repeating the name of the app. */
    fun short(name: String) = "$RECORDER/" + name.removePrefix(RECORDER)

    /** Its own screen, the one of its icon. Opened from here, HyperOS does not stop it for coming from an app that is not in front. */
    private val RECORDER_SCREEN = Regex("cmd activity start-activity -a android\\.intent\\.action\\.MAIN -c android\\.intent\\.category\\.LAUNCHER -f 0x10000000 -n com\\.miui\\.screenrecorder/[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    fun recorderScreen(activity: String): String? =
        "cmd activity start-activity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10000000 -n $RECORDER/$activity".takeIf { RECORDER_SCREEN.matches(it) }

    /** The panel of the system. Android only hands over a touch on somebody's button while it is open. */
    const val PANEL_OPEN = "cmd statusbar expand-settings"
    const val PANEL_CLOSE = "cmd statusbar collapse"

    /** What the process with shell permissions agrees to run. */
    fun accepts(order: String) = order in ALL || RECORDER_BUTTON.matches(order) || RECORDER_SCREEN.matches(order)

    val ALL: Set<String> = listOf(WIFI, DATA, BLUETOOTH, NFC, LOCATION, PLANE, SAVER, DARK, MI_SAVER, MI_PERFORMANCE, MI_BALANCED, MI_BUTTON, MI_ROOT_SAVER, MI_ROOT_PERFORMANCE).flatMap { it.on + it.off }.toSet() + PANEL_OPEN + PANEL_CLOSE
}
