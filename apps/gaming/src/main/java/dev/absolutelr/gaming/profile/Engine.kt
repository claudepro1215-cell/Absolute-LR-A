package dev.absolutelr.gaming.profile

import android.app.NotificationManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import dev.absolutelr.gaming.ai.Tune
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.overlay.Anchor
import dev.absolutelr.gaming.perf.GameModes
import dev.absolutelr.sysinfo.MemoryReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Turns a profile into real changes, checks each one, and undoes them all. Before touching a setting that would outlive the
 * app, its previous value is written down on disk: if the phone runs out of battery in the middle of a game, the next time the
 * app starts it is put back.
 */
class Engine(private val app: Context) {
    private val journal = app.getSharedPreferences("lr-restore", Context.MODE_PRIVATE)
    private val quiet = app.getSystemService(NotificationManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val display get() = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    val pending: Boolean get() = journal.all.isNotEmpty()

    fun maxHz(): Float = display.let { d -> val m = d.mode; d.supportedModes.filter { it.physicalWidth == m.physicalWidth }.maxOfOrNull { it.refreshRate } ?: d.refreshRate }

    private fun note(key: String, before: String) { if (!journal.contains(key)) journal.edit().putString(key, before).commit() }

    /** [running]: the game was already open, so what needs a fresh start will wait for the next one. */
    suspend fun apply(p: Profile, pkg: String, have: Set<Need>, anchor: Anchor, running: Boolean): List<Outcome> = Plan.of(p).map { s ->
        if (s.need !in have) return@map Outcome(s, Result.MISSING, "Falta: ${s.need.label.lowercase()}")
        val done = when (s.change) {
            Change.GAME_MODE -> withContext(Dispatchers.IO) { gameMode(s, pkg, if (p.mode == ModeWish.PERFORMANCE) "performance" else "battery") }
            Change.SCALE, Change.CAP -> withContext(Dispatchers.IO) { custom(s, p, pkg) }
            Change.REFRESH -> refresh(s, p.refresh, anchor)
            Change.QUIET -> quiet(s, p.quiet)
            Change.BRIGHTNESS -> withContext(Dispatchers.Main) { anchor.brightness = p.brightness!! / 100f; Outcome(s, Result.DONE, "Solo durante la sesión") }
            Change.ORIENTATION -> withContext(Dispatchers.Main) { anchor.landscape = true; Outcome(s, Result.DONE, "Solo durante la sesión") }
            Change.CACHED -> withContext(Dispatchers.IO) { closeCached().let { (ok, text) -> Outcome(s, if (ok) Result.DONE else Result.REFUSED, text) } }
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
            note("custom:$pkg", "1")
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
            else -> Outcome(s, Result.REFUSED, "Android no lo reconoce como juego: solo acepta estos cambios en apps declaradas como tales")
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
            if (!Link.ready(1500)) return false to "Se cortó el enlace avanzado."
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
        note("custom:$pkg", "1")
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

    private fun quiet(s: Step, q: Quiet): Outcome = try {
        when {
            !quiet.isNotificationPolicyAccessGranted -> Outcome(s, Result.MISSING, "Falta: acceso a No molestar")
            quiet.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL && !journal.contains("quiet") -> Outcome(s, Result.DONE, "Ya lo tenías activado: no se toca")
            else -> { note("quiet", "1"); quiet.setInterruptionFilter(if (q == Quiet.TOTAL) NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_PRIORITY); Outcome(s, Result.DONE, "Activo") }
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

    /** Closes only what Android itself considers safe to close, and says how much memory it really gave back. */
    fun closeCached(): Pair<Boolean, String> {
        val memory = MemoryReader(app)
        fun free() = memory.read().availableBytes.value ?: 0L
        val before = free()
        val r = Link.run("am", "kill-all")
        if (!r.ok) return false to "Android lo rechazó"
        Thread.sleep(350)
        val mb = (free() - before) / 1_048_576
        return true to if (mb >= 30) "Se liberaron $mb MB" else "No había casi nada que cerrar"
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
        val r = Link.run("cmd", "power", "set-fixed-performance-mode-enabled", "true")
        val no = !r.ok || r.text.contains("Failed", true) || r.text.contains("Exception")
        if (!no) note("fixed", "0")
        return if (no) Outcome(s, Result.REFUSED, "Xiaomi no incluye este modo en tu sistema") else Outcome(s, Result.DONE, "Aceptado por Android")
    }

    /** Puts everything back. What needs the link and cannot be done now stays written down for the next time. */
    suspend fun restore(anchor: Anchor?) {
        lightBefore = null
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
                        "custom" -> Link.run("cmd", "game", "set", *(if (Build.VERSION.SDK_INT >= 34) emptyArray() else arrayOf("--mode", "2")), "--downscale", "disable", "--fps", "0", part[1]).code != -1
                        "mode" -> { Link.run("cmd", "game", "mode", value, part[1]); GameModes.parse(Link.run("cmd", "game", "list-modes", part[1]).text).current.let { it == null || it == value } }
                        "set" -> (if (value == "null") Link.run("settings", "delete", part[1], part[2]) else Link.run("settings", "put", part[1], part[2], value)).code != -1
                        "saver" -> Link.run("settings", "put", "global", "low_power", value).code != -1
                        "fixed" -> Link.run("cmd", "power", "set-fixed-performance-mode-enabled", "false").code != -1
                        else -> true
                    }
                    if (ok) journal.edit().remove(key).commit()
                }
            }
        } finally { Link.drop("restore") }
    }
}
