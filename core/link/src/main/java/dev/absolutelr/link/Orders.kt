package dev.absolutelr.link

/**
 * Everything that the process with ADB permissions agrees to do. It is checked on that side: an order that does not have one of these exact shapes is not run,
 * whoever asks for it. There are no frequencies, voltages, thermal limits, data of other apps, nor anything that cannot be undone.
 */
object Orders {
    private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val NUMBER = Regex("-?[0-9]{1,9}(\\.[0-9]{1,4})?")
    private val PART = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+/[A-Za-z0-9_.$]+")
    private val SELF = Regex("dev\\.absolutelr\\.optimizer(\\.prueba)?")
    private val HOME = Regex("dev\\.absolutelr\\.optimizer(\\.prueba)?/dev\\.absolutelr\\.optimizer\\.MainActivity")
    private val PROP = Regex("[a-z][A-Za-z0-9_.]{2,80}")

    /** The settings that can be written, by table. Any other one is refused. */
    val WRITES: Map<String, Set<String>> = mapOf(
        "global" to setOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale", "disable_window_blurs", "low_power", "adaptive_battery_management_enabled", "app_standby_enabled", "ble_scan_always_enabled", "mobile_data_always_on"),
        "secure" to setOf("long_press_timeout", "miui_refresh_rate", "user_refresh_rate"),
        "system" to setOf("peak_refresh_rate", "min_refresh_rate", "user_refresh_rate", "POWER_SAVE_MODE_OPEN", "POWER_PERFORMANCE_MODE_OPEN", "POWER_BALANCED_MODE_OPEN"),
    )

    /** What LR may be given so as not to need the bridge every time. They are permissions that Android reserves for whoever has ADB. */
    val GRANTS = setOf("android.permission.WRITE_SECURE_SETTINGS", "android.permission.DUMP", "android.permission.PACKAGE_USAGE_STATS")

    /** Limit how an app works behind: Android's own switch, and number 10008, which on HyperOS is «Inicio automático». */
    val OPS = setOf("RUN_ANY_IN_BACKGROUND", "10008")

    /**
     * Without these the phone stops being one. They are never closed, restricted nor turned off from here, and it does not depend on what the interface
     * thinks. The interface adds the ones of each phone: its keyboard, its launcher, its messages.
     */
    private val VITAL = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server.telecom", "com.android.providers.telephony", "com.android.providers.settings", "com.android.providers.media", "com.android.providers.media.module",
        "com.google.android.providers.media.module", "com.android.bluetooth", "com.google.android.bluetooth", "com.android.nfc", "com.android.shell", "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.miui.packageinstaller", "com.miui.global.packageinstaller", "com.android.networkstack", "com.google.android.networkstack", "com.android.camera", "com.android.webview", "com.google.android.webview", "com.google.android.gms", "com.google.android.gsf",
        "com.miui.securitycenter", "com.miui.guardprovider", "com.miui.powerkeeper", "com.xiaomi.xmsf", "com.miui.home", "com.mi.android.globallauncher", "com.miui.core", "com.miui.system", "miui.systemui.plugin", "com.xiaomi.finddevice", "com.android.updater", "com.miui.daemon", "com.xiaomi.misettings",
        "com.lbe.security.miui", "com.qualcomm.qti.telephonyservice", "com.android.incallui", "com.android.keychain", "com.android.emergency", "moe.shizuku.privileged.api",
    )
    fun vital(pkg: String): Boolean = pkg in VITAL || pkg.startsWith("com.android.providers.") || pkg.startsWith("com.qualcomm.") || pkg.startsWith("vendor.") || pkg.startsWith("com.android.networkstack") || pkg.startsWith("com.google.android.networkstack") || !PKG.matches(pkg)

    fun accepts(o: List<String>): Boolean {
        fun p(i: Int) = o.getOrNull(i).orEmpty()
        fun app(i: Int) = PKG.matches(p(i))
        fun free(i: Int) = app(i) && !vital(p(i))
        return when (p(0)) {
            "settings" -> when (p(1)) {
                "get" -> o.size == 4 && WRITES[p(2)]?.contains(p(3)) == true
                "put" -> o.size == 5 && WRITES[p(2)]?.contains(p(3)) == true && NUMBER.matches(p(4))
                "delete" -> o.size == 4 && WRITES[p(2)]?.contains(p(3)) == true
                else -> false
            }
            "cmd" -> when (p(1)) {
                "appops" -> when (p(2)) {
                    "set" -> o.size == 8 && p(3) == "--user" && p(4) == "0" && (free(5) || app(5) && p(7) == "allow") && p(6) in OPS && p(7) in setOf("allow", "ignore") || o == listOf("cmd", "appops", "set", p(3), "GET_USAGE_STATS", "allow") && SELF.matches(p(3))
                    "query-op" -> o.size == 5 && p(3) in OPS && p(4) in setOf("allow", "ignore")
                    else -> false
                }
                "deviceidle" -> p(2) == "whitelist" && (o.size == 3 || o.size == 4 && p(3).length > 1 && p(3)[0] in "+-" && PKG.matches(p(3).drop(1)))
                // where Android keeps this one is not a setting any more
                "wifi" -> o.size == 4 && p(2) == "set-scan-always-available" && p(3) in setOf("enabled", "disabled")
                "power" -> o.size == 4 && p(2) == "set-mode" && p(3) in setOf("0", "1")
                "package" -> p(2) == "compile" && (o.size == 6 && p(3) == "-m" && p(4) in setOf("speed-profile", "speed") && app(5) || o.size == 5 && p(3) == "--reset" && app(4))
                else -> false
            }
            "am" -> when (p(1)) {
                "kill", "force-stop" -> o.size == 5 && p(2) == "--user" && p(3) == "0" && free(4)
                "compact" -> o.size == 4 && p(2) == "full" && Regex("[1-9][0-9]{1,8}").matches(p(3))
                "get-standby-bucket" -> o.size == 2 || o.size == 3 && app(2)
                "start" -> o.size == 6 && p(2) == "-W" && p(3) == "-S" && p(4) == "-n" && PART.matches(p(5)) && !vital(p(5).substringBefore('/')) || o.size == 5 && p(2) == "--activity-reorder-to-front" && p(3) == "-n" && HOME.matches(p(4))
                else -> false
            }
            "pm" -> when (p(1)) {
                "disable-user", "enable" -> o.size == 5 && p(2) == "--user" && p(3) == "0" && (if (p(1) == "enable") app(4) else free(4))
                "grant" -> o.size == 4 && SELF.matches(p(2)) && p(3) in GRANTS
                "trim-caches" -> o.size == 3 && Regex("[0-9]{1,5}G").matches(p(2))
                else -> false
            }
            "getprop" -> o.size == 1 || o.size == 2 && PROP.matches(p(1))
            "dumpsys" -> dump(o.drop(1))
            else -> false
        }
    }

    /** What is read. None of these lets anybody see what an app holds: they are lists, sizes and times. */
    private fun dump(o: List<String>): Boolean {
        val a = if (o.getOrNull(0) == "-t" && Regex("[0-9]{1,2}").matches(o.getOrNull(1).orEmpty())) o.drop(2) else o
        return a in DUMPS || a.size == 2 && a[0] == "gfxinfo" && PKG.matches(a[1]) || a.size == 3 && a[0] == "gfxinfo" && PKG.matches(a[1]) && a[2] == "reset" || a.size == 3 && a[0] == "activity" && a[1] in setOf("exit-info", "services") && PKG.matches(a[2])
    }
    private val DUMPS = setOf(
        listOf("activity", "exit-info"), listOf("activity", "services"), listOf("activity", "settings"), listOf("package", "dexopt"), listOf("batterystats", "--usage"), listOf("thermalservice"), listOf("meminfo", "-c"),
        listOf("SurfaceFlinger", "--timestats", "-enable", "-clear"), listOf("SurfaceFlinger", "--timestats", "-dump", "-maxlayers", "1"), listOf("SurfaceFlinger", "--timestats", "-disable"),
    )

    /** Files with numbers of the core. */
    fun reads(path: String): Boolean = ".." !in path && (path in setOf("/proc/stat", "/proc/vmstat", "/proc/meminfo") || path.startsWith("/sys/class/kgsl/kgsl-3d0/") && Regex("[a-z0-9_/-]+").matches(path.removePrefix("/sys/class/kgsl/kgsl-3d0/")))
}
