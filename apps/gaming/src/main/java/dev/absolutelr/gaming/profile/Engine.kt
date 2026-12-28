package dev.absolutelr.gaming.profile

import android.app.NotificationManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import dev.absolutelr.gaming.ai.Tune
import dev.absolutelr.gaming.ai.Captain
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.Orders
import dev.absolutelr.gaming.memory.Cleared
import dev.absolutelr.gaming.memory.Keeper
import dev.absolutelr.gaming.overlay.Anchor
import dev.absolutelr.gaming.perf.GameModes
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.vivid.Vivid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Turns a profile into real changes, checks each one, and undoes them all. Before touching a setting that would outlive the
 * app, its previous value is written down on disk: if the phone runs out of battery in the middle of a game, the next time the
 * app starts it is put back.
 */
class Engine(private val app: Context, private val keeper: Keeper, private val vivid: Vivid) {
    private val journal = app.getSharedPreferences("lr-restore", Context.MODE_PRIVATE)
    private val quiet = app.getSystemService(NotificationManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val display get() = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    /** Changing and putting back never cross. */ private val one = Mutex()
    /** Something was left changed by a session that ended badly, and is still waiting for the link. */
    val pending: Boolean get() = journal.all.isNotEmpty()

    fun maxHz(): Float = display.let { d -> val m = d.mode; d.supportedModes.filter { it.physicalWidth == m.physicalWidth }.maxOfOrNull { it.refreshRate } ?: d.refreshRate }

    private fun note(key: String, before: String) { if (!journal.contains(key)) journal.edit().putString(key, before).commit() }

    private var wifi: WifiManager.WifiLock? = null

    /** [running]: the game was already open, so what needs a fresh start will wait for the next one. [also]: apps that only this game leaves alone. */
    suspend fun apply(p: Profile, pkg: String, have: Set<Need>, anchor: Anchor, running: Boolean, also: Set<String> = emptySet()): List<Outcome> = one.withLock { put(p, pkg, have, anchor, running, also) }

    /** Another mode in the middle of a game: puts back the one before and applies this one, with nobody in between. null = the session ended meanwhile, and nothing was touched. */
    suspend fun swap(l: Live, p: Profile, have: Set<Need>, anchor: Anchor, also: Set<String>): List<Outcome>? = one.withLock {
        fun on() = SessionService.live.value.let { it != null && it.start == l.start && !it.over }
        if (!on()) return@withLock null
        undo(anchor)
        if (on()) put(p, l.pkg, have, anchor, running = true, also) else null
    }

    private suspend fun put(p: Profile, pkg: String, have: Set<Need>, anchor: Anchor, running: Boolean, also: Set<String>): List<Outcome> = Plan.of(p).map { s ->
        if (s.need !in have) return@map Outcome(s, Result.MISSING, s.need.missing)
        val done = when (s.change) {
            Change.GAME_MODE -> withContext(Dispatchers.IO) { gameMode(s, pkg, if (p.mode == ModeWish.PERFORMANCE) "performance" else "battery") }
            Change.SCALE, Change.CAP -> withContext(Dispatchers.IO) { custom(s, p, pkg) }.let { o -> if (s.change == Change.CAP && o.result == Result.DONE && Captain.limitPossible() == false) Outcome(s, Result.ABSENT, "Android lo anotó, pero Xiaomi apagó este límite en tu sistema: no frena nada") else o }
            Change.REFRESH -> refresh(s, p.refresh, anchor)
            Change.QUIET -> quiet(s, p.quiet)
            Change.BRIGHTNESS -> withContext(Dispatchers.Main) { anchor.brightness = p.brightness!! / 100f; Outcome(s, Result.DONE, "Solo durante la sesión") }
            Change.ORIENTATION -> withContext(Dispatchers.Main) { anchor.landscape = true; Outcome(s, Result.DONE, "Solo durante la sesión") }
            Change.SWEEP -> withContext(Dispatchers.IO) { sweep(s, p.sweep, pkg, also) }
            Change.HOLD -> withContext(Dispatchers.IO) { hold(s, pkg, also) }
            Change.FREE -> withContext(Dispatchers.IO) { free(s) }
            Change.FAST -> withContext(Dispatchers.IO) { fast(s) }
            Change.SCANS -> withContext(Dispatchers.IO) { scans(s) }
            Change.GESTURES -> withContext(Dispatchers.IO) { gestures(s) }
            Change.ANGLE -> withContext(Dispatchers.IO) { angle(s, pkg) }
            Change.WIFI -> wifi(s)
            Change.VIVID -> { note("vivid", "1"); vivid.on(p.vivid!!, simple).let { why -> Outcome(s, if (why == null) Result.DONE else if (why.startsWith("Este sistema")) Result.ABSENT else Result.REFUSED, why ?: "En toda la pantalla, hasta terminar") } }
            Change.SAVER -> withContext(Dispatchers.IO) { saver(s) }
            Change.SUSTAINED -> withContext(Dispatchers.IO) { sustained(s) }
        }
        if (s.reopen && running && done.result == Result.DONE) Outcome(s, Result.REOPEN, "El juego ya estaba abierto: cerralo y abrilo de nuevo para verlo") else done
    }

    private fun gameMode(s: Step, pkg: String, mode: String): Outcome {
        val before = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
        note("mode:$pkg", before.current ?: "standard")
        val r = Link.run("cmd", "game", "mode", mode, pkg)
        val now = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
        return when {
            now.current == mode -> Outcome(s, Result.DONE, "Activo, comprobado con Android")
            now.available.isNotEmpty() && mode !in now.available -> Outcome(s, Result.REFUSED, "Este juego no trae un modo de ${if (mode == "battery") "batería" else "rendimiento"}")
            else -> Outcome(s, Result.REFUSED, "Android lo rechazó" + r.text.lineSequence().firstOrNull { it.isNotBlank() }?.let { ": ${it.take(90)}" }.orEmpty())
        }
    }

    /** Frame limit and resolution go together: they are the "custom" game mode, which exists since Android 14. */
    private fun custom(s: Step, p: Profile, pkg: String): Outcome {
        // the first of the two sends both
        val first = Plan.of(p).first { it.change == Change.CAP || it.change == Change.SCALE }.change
        if (s.change == first) {
            val before = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
            note("mode:$pkg", before.current ?: "standard")
            note("custom:$pkg", GameModes.custom(Link.run("cmd", "game", "list-configs", pkg).text))
            val scale = if (p.scale < 1f) String.format(java.util.Locale.US, "%.2f", p.scale) else "disable"
            val mode = if (Build.VERSION.SDK_INT >= 34) emptyArray() else arrayOf("--mode", "2")
            Link.run("cmd", "game", "set", *mode, "--downscale", scale, "--fps", p.cap.toString(), pkg)
            Link.run("cmd", "game", "mode", if (mode.isEmpty()) "custom" else "performance", pkg)
        }
        val now = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
        val on = now.current == "custom" || (Build.VERSION.SDK_INT < 34 && now.current == "performance")
        val config = Link.run("cmd", "game", "list-configs", pkg).text
        return when {
            on -> Outcome(s, Result.DONE, if (s.change == Change.CAP) "Aceptado por Android" else "Se aplica al abrir el juego")
            now.current == null -> Outcome(s, Result.REFUSED, "Este sistema no permite cambiar el modo de juego" + (if (config.isNotBlank()) " (${config.lineSequence().first().take(60)})" else ""))
            else -> Outcome(s, Result.REFUSED, "Android solo acepta esto en apps declaradas como juego, y esta no lo está")
        }
    }

    /** Refresh rates of this screen at the resolution it has now. */
    fun rates(): List<Int> = display.let { d -> val m = d.mode; d.supportedModes.filter { it.physicalWidth == m.physicalWidth }.map { it.refreshRate.roundToInt() }.filter { it >= 60 }.distinct().sorted() }.ifEmpty { listOf(60) }

    /**
     * An adjustment of LR AI in the middle of a game, over the profile [p]. The limit of FPS is changed with the game open: Android
     * applies it at once and the game does not notice (checked on Android 15: same process before and after). Says what Android
     * answered; whether the game really keeps it is measured later.
     */
    suspend fun tune(p: Profile, pkg: String, from: Tune, to: Tune, anchor: Anchor): Pair<Boolean, String> {
        if (to.cap != from.cap) {
            if (!Link.ready(1500)) return false to "Se cortó Shizuku."
            val (ok, why) = withContext(Dispatchers.IO) { limit(p, pkg, to.cap) }
            if (!ok) return false to why
        }
        if (to.hz != from.hz) withContext(Dispatchers.Main) { anchor.refresh = if (to.hz > 0) to.hz.toFloat() else when (p.refresh) { Refresh.SYSTEM -> 0f; Refresh.MAX -> maxHz(); Refresh.HZ60 -> 60f } }
        if (to.light != from.light) withContext(Dispatchers.Main) {
            val own = lightBefore ?: anchor.brightness
            if (own == null) return@withContext
            if (to.light > 0) { lightBefore = own; anchor.brightness = own * to.light / 100f } else { anchor.brightness = own; lightBefore = null }
        }
        return true to "Aplicado"
    }
    private var lightBefore: Float? = null

    private fun limit(p: Profile, pkg: String, cap: Int): Pair<Boolean, String> {
        val before = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
        note("mode:$pkg", before.current ?: "standard")
        note("custom:$pkg", GameModes.custom(Link.run("cmd", "game", "list-configs", pkg).text))
        val old = Build.VERSION.SDK_INT < 34
        val scale = if (p.scale < 1f) String.format(java.util.Locale.US, "%.2f", p.scale) else "disable"
        Link.run("cmd", "game", "set", *(if (old) arrayOf("--mode", "2") else emptyArray()), "--downscale", scale, "--fps", cap.toString(), pkg)
        // with nothing left to limit, the game goes back to the mode that the profile (or the person) had
        val mode = if (cap > 0 || p.scale < 1f) (if (old) "performance" else "custom") else when (p.mode) { ModeWish.PERFORMANCE -> "performance"; ModeWish.BATTERY -> "battery"; ModeWish.NONE -> journal.getString("mode:$pkg", null) ?: "standard" }
        val r = Link.run("cmd", "game", "mode", mode, pkg)
        val now = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text)
        if (now.current != mode) return false to if (now.current == null) "Este sistema no permite cambiar el modo de juego." else "Android no lo aceptó: solo limita apps declaradas como juegos." + r.text.lineSequence().firstOrNull { it.contains("not", true) }?.let { " (${it.take(80)})" }.orEmpty()
        val told = if (old) cap else GameModes.fps(Link.run("cmd", "game", "list-configs", pkg).text) ?: 0
        return if (told == cap) true to "Aceptado por Android" else false to "Android anotó $told FPS en vez de $cap."
    }

    /** What Android has written down for this game now, to notice if somebody else changed it. null = it could not be asked. */
    fun limitNow(pkg: String): Pair<String, Int>? {
        val mode = GameModes.parse(Link.run("cmd", "game", "list-modes", pkg).text).current ?: return null
        return mode to (GameModes.fps(Link.run("cmd", "game", "list-configs", pkg).text) ?: 0)
    }

    private suspend fun refresh(s: Step, wish: Refresh, anchor: Anchor): Outcome {
        val hz = if (wish == Refresh.MAX) maxHz() else 60f
        withContext(Dispatchers.Main) { anchor.refresh = hz }
        if (Link.usable && Link.ready(1500)) withContext(Dispatchers.IO) {
            val value = hz.roundToInt().toString()
            // Android's own keys, and Xiaomi's only if this phone has them
            for ((table, key, own) in listOf(Triple("system", "peak_refresh_rate", true), Triple("system", "min_refresh_rate", true), Triple("system", "user_refresh_rate", false), Triple("secure", "user_refresh_rate", false), Triple("secure", "miui_refresh_rate", false))) {
                val before = Link.run("settings", "get", table, key)
                if (!before.ok || (!own && before.text == "null")) continue
                note("set:$table:$key", before.text)
                Link.run("settings", "put", table, key, value)
            }
        }
        delay(650)
        val now = display.refreshRate
        val good = if (wish == Refresh.MAX) now >= hz - 2 else now <= 62f
        return Outcome(s, if (good) Result.DONE else Result.REFUSED, if (good) "La pantalla está a ${now.roundToInt()} Hz" else "La pantalla sigue a ${now.roundToInt()} Hz: la decide HyperOS")
    }

    private suspend fun quiet(s: Step, q: Quiet): Outcome = try {
        when {
            !quiet.isNotificationPolicyAccessGranted -> Outcome(s, Result.MISSING, "Falta: acceso a No molestar")
            quiet.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL && !journal.contains("quiet") -> Outcome(s, Result.DONE, "Ya lo tenías activado: no se toca")
            else -> { note("quiet", "1"); quiet.setInterruptionFilter(if (q == Quiet.TOTAL) NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                for (i in 0 until 8) { if (isQuiet) break; delay(80) } // Android takes a moment
                if (isQuiet) Outcome(s, Result.DONE, "Activo") else Outcome(s, Result.REFUSED, "Android no lo activó")
            }
        }
    } catch (e: SecurityException) { Outcome(s, Result.REFUSED, "Android lo rechazó") }

    /** For the panel: on or off in the middle of a game. */
    fun setQuiet(on: Boolean): Boolean {
        if (!quiet.isNotificationPolicyAccessGranted) return false
        return try {
            if (on) { note("quiet", "1"); quiet.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) } else { quiet.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL); journal.edit().remove("quiet").apply() }
            true
        } catch (_: SecurityException) { false }
    }
    val isQuiet: Boolean get() = quiet.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    /** Vivid changed in the middle of a game: it is of this session, and goes away with it. */
    suspend fun vividNow(level: Int?): String? = one.withLock { if (SessionService.live.value.let { it == null || it.over }) return@withLock null; note("vivid", "1"); if (level == null) { if (vivid.off()) null else "Falta Shizuku" } else vivid.on(level, simple) }

    /** Vivid with HyperOS's «Saturado» instead of the sliders. */ var simple = false

    // ---------------------------------------------------------------- memory

    /** Protected in the middle of a game: they stop being held back at once, and not only when it ends. */
    suspend fun release(pkgs: Collection<String>) = one.withLock {
        val l = pkgs.filter { journal.contains("hold:$it") }
        if (l.isNotEmpty() && Link.ready()) withContext(Dispatchers.IO) { for (p in l) if (keeper.behind(p, journal.getString("hold:$p", null) ?: "default")) journal.edit().remove("hold:$p").commit() }
    }

    private fun names(l: List<String>) = l.size.let { if (it == 1) "1 app" else "$it apps" }

    fun told(r: Cleared): String = when { r.closed.isEmpty() -> "No hacía falta: quedan ${r.after} MB libres"; r.gained >= 30 -> "Cerró ${names(r.closed)} y liberó ${r.gained} MB: de ${r.before} a ${r.after}"; else -> "Cerró ${names(r.closed)}. Libre casi no cambió: ${r.after} MB" }

    private fun sweep(s: Step, level: Sweep, pkg: String, also: Set<String>): Outcome {
        val r = keeper.clear(level, pkg, also) ?: return Outcome(s, Result.REFUSED, "No se pudo leer qué hay abierto")
        return Outcome(s, if (r.closed.isEmpty()) Result.IDLE else Result.DONE, told(r))
    }

    /** From now on, and until the end, what is not protected cannot start anything behind. What each app had is written down first. */
    private fun hold(s: Step, pkg: String, also: Set<String>): Outcome {
        val l = keeper.loose(pkg, also)
        var n = 0; var no = 0
        for (p in l) {
            val was = keeper.behind(p) ?: continue
            if (was == "ignore") continue // the person, or HyperOS, already did it: it is not ours to undo
            note("hold:$p", was)
            if (keeper.behind(p, "ignore") && keeper.behind(p) == "ignore") n++ else no++
        }
        return when { n > 0 -> Outcome(s, Result.DONE, "${names(List(n) { "" })} en pausa hasta que termines"); no > 0 -> Outcome(s, Result.REFUSED, "HyperOS no lo permitió"); else -> Outcome(s, Result.IDLE, "No había nada suelto que frenar") }
    }

    // ---------------------------------------------------------------- the rest of the phone

    private fun setting(table: String, key: String): String? = Link.run("settings", "get", table, key).let { if (it.ok && it.text != "null") it.text else null }
    /** Writes a setting that this phone already has, and checks it. null = it does not have it. */
    private fun swap(table: String, key: String, to: String): Boolean? {
        val was = setting(table, key) ?: return null
        if (was == to) return true
        note("set:$table:$key", was)
        Link.run("settings", "put", table, key, to)
        return setting(table, key) == to
    }

    /** Android 15 can hold every game at 60 FPS unless the game asks for more. It is its own switch of the developer options. */
    private suspend fun free(s: Step): Outcome {
        val top = Captain.defaultLimit() ?: return Outcome(s, Result.ABSENT, "Este sistema no les pone tope a los juegos")
        val was = Link.run("getprop", Orders.FREE_RATE).text.trim()
        if (was == "true") return Outcome(s, Result.DONE, "Ya estaba sacado")
        note("free", "false")
        Link.run("setprop", Orders.FREE_RATE, "true")
        return if (Link.run("getprop", Orders.FREE_RATE).text.trim() == "true") Outcome(s, Result.DONE, "Sin el tope de $top FPS que trae Android 15") else Outcome(s, Result.REFUSED, "Android no lo permitió. Está en Opciones de desarrollador")
    }

    /** HyperOS keeps three switches that exclude each other: saver, balanced and performance. */
    private fun fast(s: Step): Outcome {
        val saving = power.isPowerSaveMode
        if (setting("system", FAST) != null) {
            if (setting("system", SAVE) == "1") swap("system", SAVE, "0")
            val ok = swap("system", FAST, "1") == true
            if (setting("system", EVEN) == "1") swap("system", EVEN, "0")
            Thread.sleep(300)
            return if (ok && setting("system", FAST) == "1") Outcome(s, Result.DONE, if (saving && !power.isPowerSaveMode) "HyperOS lo anotó, y apagó el ahorro de batería" else if (saving) "HyperOS lo anotó, pero el ahorro de batería sigue" else "HyperOS lo anotó como encendido") else Outcome(s, Result.REFUSED, "HyperOS lo volvió a apagar")
        }
        if (!saving) return Outcome(s, Result.ABSENT, "Tu sistema no tiene este modo. El ahorro de batería ya estaba apagado")
        note("saver", "1"); Link.run("settings", "put", "global", "low_power", "0"); Thread.sleep(200)
        return if (!power.isPowerSaveMode) Outcome(s, Result.DONE, "Se apagó el ahorro de batería") else Outcome(s, Result.REFUSED, "HyperOS mantiene el ahorro de batería")
    }

    fun saverOff(): Boolean { if (setting("system", SAVE) == "1") Link.run("settings", "put", "system", SAVE, "0"); Link.run("cmd", "power", "set-mode", "0"); Link.run("settings", "put", "global", "low_power", "0"); Thread.sleep(400); return !power.isPowerSaveMode }

    private fun scans(s: Step): Outcome {
        var n = 0
        val w = app.getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION") val always = try { w.isScanAlwaysAvailable } catch (_: Exception) { false }
        if (always) { note("scan", "enabled"); Link.run("cmd", "wifi", "set-scan-always-available", "disabled"); Thread.sleep(120); @Suppress("DEPRECATION") if (!w.isScanAlwaysAvailable) n++ }
        val ble = setting("global", "ble_scan_always_enabled")
        if (ble == "1" && swap("global", "ble_scan_always_enabled", "0") == true) n++
        return when { n > 0 -> Outcome(s, Result.DONE, "Pausada hasta que termines"); always || ble == "1" -> Outcome(s, Result.REFUSED, "El sistema no lo permitió"); else -> Outcome(s, Result.IDLE, "Ya estaba apagada") }
    }

    private fun gestures(s: Step): Outcome {
        val all = listOf("three_gesture_down", "three_gesture_long_press").mapNotNull { k -> setting("system", k)?.let { k to it } }.filter { it.second.isNotBlank() }
        if (all.isEmpty()) return Outcome(s, Result.ABSENT, "Tu sistema no tiene estos gestos, o no los muestra")
        if (all.all { it.second == "none" }) return Outcome(s, Result.IDLE, "Ya estaban apagados")
        val ok = all.map { (k, _) -> swap("system", k, "none") == true }
        return if (ok.all { it }) Outcome(s, Result.DONE, "Apagados hasta que termines. La captura con botones sigue andando") else Outcome(s, Result.REFUSED, "HyperOS no lo permitió")
    }

    /** Which driver draws the OpenGL of this game: the switch that Android has for developers, only for this app. */
    private fun angle(s: Step, pkg: String): Outcome {
        if (Link.run("getprop", "ro.gfx.angle.supported").text.trim() != "true") return Outcome(s, Result.ABSENT, "Este sistema no trae ANGLE")
        val was = setting("global", ANGLE_WHO).orEmpty()
        if (was.isNotBlank() && was != pkg) return Outcome(s, Result.REFUSED, "Ya hay una elección tuya en las opciones de desarrollador: no se toca")
        note("set:global:$ANGLE_WHO", was.ifBlank { "null" }); note("set:global:$ANGLE_WHAT", setting("global", ANGLE_WHAT) ?: "null")
        Link.run("settings", "put", "global", ANGLE_WHO, pkg); Link.run("settings", "put", "global", ANGLE_WHAT, "angle")
        return if (setting("global", ANGLE_WHO) == pkg) Outcome(s, Result.DONE, "Se usa al abrir el juego") else Outcome(s, Result.REFUSED, "Android no lo permitió")
    }

    /** Any app may ask for this one. It works while LR Gaming is measuring, and Android lets it go by itself if the app dies. */
    private fun wifi(s: Step): Outcome = try {
        val net = app.getSystemService(ConnectivityManager::class.java).let { it.getNetworkCapabilities(it.activeNetwork) }
        val on = net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        if (wifi == null) wifi = app.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "lr-gaming").apply { setReferenceCounted(false) }
        wifi?.acquire()
        when { !on -> Outcome(s, Result.IDLE, "No estás por Wi-Fi: se activa solo si te conectás"); wifi?.isHeld == true -> Outcome(s, Result.DONE, "Pedido a Android hasta que termines"); else -> Outcome(s, Result.REFUSED, "Android no lo aceptó") }
    } catch (e: Exception) { Outcome(s, Result.REFUSED, "Android no lo aceptó") }

    /**
     * Translates all the code of the game to the language of the processor beforehand, instead of while it is played. It helps the ones made in Java or
     * Kotlin; for the ones that bring their own engine already translated there is little to win. It takes from seconds to minutes.
     */
    suspend fun prepare(pkg: String, on: Boolean): Boolean = withContext(Dispatchers.IO) {
        Link.hold("prepare")
        try { Link.ready() && (if (on) Link.run("cmd", "package", "compile", "-m", "speed", "-f", pkg, timeoutMs = 240_000) else Link.run("cmd", "package", "compile", "--reset", pkg, timeoutMs = 60_000)).let { it.ok && it.text.contains("Success", true) } } finally { Link.drop("prepare") }
    }

    /** Android's colour correction for the whole screen. [code] as in its accessibility settings, or -1 for none. */
    suspend fun color(code: Int): Boolean {
        if (!Link.ready()) return false
        return withContext(Dispatchers.IO) {
            for (key in listOf("accessibility_display_daltonizer_enabled", "accessibility_display_daltonizer")) note("set:secure:$key", Link.run("settings", "get", "secure", key).text)
            if (code >= 0) Link.run("settings", "put", "secure", "accessibility_display_daltonizer", code.toString())
            Link.run("settings", "put", "secure", "accessibility_display_daltonizer_enabled", if (code >= 0) "1" else "0")
            Link.run("settings", "get", "secure", "accessibility_display_daltonizer_enabled").text == (if (code >= 0) "1" else "0")
        }
    }

    private fun saver(s: Step): Outcome {
        if (power.isPowerSaveMode) return Outcome(s, Result.DONE, "Ya estaba activado")
        note("saver", "0")
        Link.run("settings", "put", "global", "low_power", "1")
        Thread.sleep(200)
        return if (power.isPowerSaveMode) Outcome(s, Result.DONE, "Activo") else Outcome(s, Result.REFUSED, "Android no lo activa mientras carga la batería o HyperOS lo impide")
    }

    private fun sustained(s: Step): Outcome {
        note("fixed", "0")
        val r = Link.run("cmd", "power", "set-fixed-performance-mode-enabled", "true")
        val no = !r.ok || r.text.contains("Failed", true) || r.text.contains("Exception")
        if (no) journal.edit().remove("fixed").apply()
        return if (no) Outcome(s, Result.ABSENT, "Xiaomi no incluye este modo en tu sistema") else Outcome(s, Result.DONE, "Aceptado por Android")
    }

    /** Puts everything back. What needs the link and cannot be done now stays written down for the next time. */
    suspend fun restore(anchor: Anchor?) = one.withLock { undo(anchor) }

    /** The same for what a session of before left behind, unless there is another one now: its changes are not leftovers. */
    suspend fun heal() = one.withLock { if (SessionService.live.value == null && pending) undo(null) }

    private suspend fun undo(anchor: Anchor?) {
        lightBefore = null
        try { wifi?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }; wifi = null
        if (anchor != null) withContext(Dispatchers.Main) { anchor.close() }
        if (journal.contains("quiet")) { try { if (quiet.isNotificationPolicyAccessGranted) quiet.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) } catch (_: SecurityException) { }; journal.edit().remove("quiet").apply() }
        if (!pending || !Link.usable) return
        Link.hold("restore")
        try {
            if (!Link.ready()) return
            withContext(Dispatchers.IO) {
                // the mode goes last: clearing the limits of a game puts it in the custom mode again
                for ((key, value) in journal.all.mapValues { it.value.toString() }.toList().sortedBy { it.first.startsWith("mode:") }) {
                    val part = key.split(':', limit = 3)
                    val ok = when (part[0]) {
                        "custom" -> value.split('|').let { v -> Link.run("cmd", "game", "set", *(if (Build.VERSION.SDK_INT >= 34) emptyArray() else arrayOf("--mode", "2")), "--downscale", v[0].takeIf { it.toFloatOrNull() != null && v.size == 2 } ?: "disable", "--fps", v.getOrNull(1) ?: "0", part[1]).code != -1 }
                        "mode" -> { Link.run("cmd", "game", "mode", value, part[1]); GameModes.parse(Link.run("cmd", "game", "list-modes", part[1]).text).current.let { it == null || it == value } }
                        "set" -> (if (value == "null") Link.run("settings", "delete", part[1], part[2]) else Link.run("settings", "put", part[1], part[2], value)).ok
                        "saver" -> Link.run("settings", "put", "global", "low_power", value).ok
                        "hold" -> keeper.behind(part[1], value) || !keeper.known(part[1])
                        "free" -> Link.run("setprop", Orders.FREE_RATE, "false").code != -1
                        "scan" -> Link.run("cmd", "wifi", "set-scan-always-available", value).code != -1
                        "vivid" -> vivid.off()
                        "fixed" -> Link.run("cmd", "power", "set-fixed-performance-mode-enabled", "false").code != -1
                        else -> true
                    }
                    if (ok) journal.edit().remove(key).commit()
                }
            }
        } finally { Link.drop("restore") }
    }

    private companion object {
        const val FAST = "POWER_PERFORMANCE_MODE_OPEN"; const val SAVE = "POWER_SAVE_MODE_OPEN"; const val EVEN = "POWER_BALANCED_MODE_OPEN"
        const val ANGLE_WHO = "angle_gl_driver_selection_pkgs"; const val ANGLE_WHAT = "angle_gl_driver_selection_values"
    }
}
