package dev.absolutelr.gaming.link

/**
 * Everything that the process with ADB permissions agrees to do for LR Gaming. It is checked on that side: an order that does not have one of these exact
 * shapes is not run, whoever asks for it. No frequencies, voltages or thermal limits, no data of other apps, and nothing that cannot be undone.
 */
object Orders {
    private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val VALUE = Regex("[A-Za-z0-9_.,:-]{0,120}")
    /** The colour sliders of HyperOS: names and numbers, and nothing else. */
    private val SLIDERS = Regex("\\{(\"[a-z_]{2,20}\":-?[0-9]{1,4},?){1,16}\\}")
    private val PROP = Regex("[a-z][A-Za-z0-9_.]{2,80}")

    /** The settings that can be read, written and put back, by table. */
    val KEYS: Map<String, Set<String>> = mapOf(
        "global" to setOf("low_power", "ble_scan_always_enabled", "wifi_scan_always_enabled", "angle_gl_driver_selection_pkgs", "angle_gl_driver_selection_values"),
        "secure" to setOf("miui_refresh_rate", "user_refresh_rate", "accessibility_display_daltonizer_enabled", "accessibility_display_daltonizer"),
        "system" to setOf("peak_refresh_rate", "min_refresh_rate", "user_refresh_rate", "POWER_PERFORMANCE_MODE_OPEN", "POWER_SAVE_MODE_OPEN", "POWER_BALANCED_MODE_OPEN", "screen_optimize_mode", "expert_data", "three_gesture_down", "three_gesture_long_press"),
    )
    /** Only to be read: HyperOS's list of apps locked in recents, and whether Game Turbo is at work. */
    private val READS = mapOf("system" to setOf("locked_apps"), "secure" to setOf("gb_boosting", "enabled_accessibility_services", "default_input_method"), "global" to emptySet())

    /** The only property that is written: Android 15's own switch «Disable default frame rate for games». */
    const val FREE_RATE = "debug.graphics.game_default_frame_rate.disabled"

    /** Without these the phone stops being one. They are never closed nor held back, whatever the interface thinks. */
    private val VITAL = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server.telecom", "com.android.bluetooth", "com.google.android.bluetooth", "com.android.nfc", "com.android.shell", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller", "com.miui.packageinstaller", "com.miui.global.packageinstaller", "com.android.webview", "com.google.android.webview", "com.google.android.gms", "com.google.android.gsf", "com.android.incallui", "com.android.keychain", "com.android.emergency",
        "com.miui.securitycenter", "com.miui.guardprovider", "com.miui.powerkeeper", "com.xiaomi.xmsf", "com.miui.home", "com.mi.android.globallauncher", "com.miui.core", "com.miui.system", "miui.systemui.plugin", "com.xiaomi.finddevice", "com.android.updater", "com.miui.daemon", "com.xiaomi.misettings", "com.lbe.security.miui", "com.xiaomi.joyose",
        "moe.shizuku.privileged.api",
    )
    fun vital(pkg: String): Boolean = pkg in VITAL || pkg.startsWith("dev.absolutelr.") && !pkg.endsWith("testgame") || pkg.startsWith("com.android.providers.") || pkg.startsWith("com.google.android.providers.") || pkg.startsWith("com.qualcomm.") || pkg.startsWith("com.qti.") || pkg.startsWith("vendor.") || pkg.contains(".networkstack") || !PKG.matches(pkg)

    fun accepts(o: List<String>): Boolean {
        fun p(i: Int) = o.getOrNull(i).orEmpty()
        fun app(i: Int) = PKG.matches(p(i))
        fun free(i: Int) = !vital(p(i))
        fun key(t: Int, k: Int) = KEYS[p(t)]?.contains(p(k)) == true
        return when (p(0)) {
            "settings" -> when (p(1)) { "get" -> o.size == 4 && (key(2, 3) || READS[p(2)]?.contains(p(3)) == true); "put" -> o.size == 5 && key(2, 3) && (if (p(3) == "expert_data") SLIDERS else VALUE).matches(p(4)); "delete" -> o.size == 4 && key(2, 3); else -> false }
            "cmd" -> when (p(1)) {
                "game" -> when (p(2)) { "mode" -> o.size == 5 && p(3) in setOf("performance", "battery", "standard", "custom") && app(4); "list-modes", "list-configs" -> o.size == 4 && app(3); "set" -> app(o.size - 1) && o.subList(3, o.size - 1).all { it in setOf("--mode", "2", "--downscale", "--fps", "disable") || Regex("[0-9.]{1,5}").matches(it) }; else -> false }
                "power" -> o.size == 4 && (p(2) == "set-fixed-performance-mode-enabled" && p(3) in setOf("true", "false") || p(2) == "set-mode" && p(3) in setOf("0", "1"))
                "appops" -> o.size == 7 && p(2) == "get" && p(3) == "--user" && p(4) == "0" && app(5) && p(6) == OP || o.size == 8 && p(2) == "set" && p(3) == "--user" && p(4) == "0" && p(6) == OP && p(7) in setOf("allow", "ignore", "default") && (free(5) || app(5) && p(7) != "ignore")
                "wifi" -> o.size == 4 && p(2) == "set-scan-always-available" && p(3) in setOf("enabled", "disabled")
                "package" -> p(2) == "compile" && (o.size == 7 && p(3) == "-m" && p(4) == "speed" && p(5) == "-f" && app(6) || o.size == 5 && p(3) == "--reset" && app(4))
                else -> false
            }
            // `stop-app` is what the «Stop» button of Android's active apps does: it ends the services too, and does not cancel the alarms of the app
            "am" -> p(1) in setOf("kill", "stop-app") && o.size == 5 && p(2) == "--user" && p(3) == "0" && free(4)
            "input" -> o == listOf("input", "keyevent", "120")
            "pidof" -> o.size == 2 && app(1)
            "getprop" -> o.size == 2 && PROP.matches(p(1))
            "setprop" -> o.size == 3 && p(1) == FREE_RATE && p(2) in setOf("true", "false")
            "dumpsys" -> o == listOf("dumpsys", "package", "dexopt") || o == listOf("dumpsys", "wifi")
            else -> false
        }
    }
    const val OP = "RUN_ANY_IN_BACKGROUND"
}
