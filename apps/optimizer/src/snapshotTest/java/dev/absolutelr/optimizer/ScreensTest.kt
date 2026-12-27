package dev.absolutelr.optimizer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.NightMode
import dev.absolutelr.capabilities.Grants
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.Proofs
import dev.absolutelr.design.space.HoleArt
import dev.absolutelr.design.space.SpaceTheme
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Curve
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Fact
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Option
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal
import dev.absolutelr.optimizer.phone.Power
import dev.absolutelr.optimizer.ui.Layer
import dev.absolutelr.optimizer.ui.Page
import dev.absolutelr.optimizer.ui.Shell
import dev.absolutelr.optimizer.ui.Spin
import dev.absolutelr.optimizer.ui.Stage
import dev.absolutelr.settingsdata.Change
import dev.absolutelr.settingsdata.Disk
import dev.absolutelr.settingsdata.Journal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test

/** Draws the real screens with an invented phone (-Psnapshots :apps:settings:recordPaparazziDebug). */
class ScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(
        // the Xiaomi 12T Pro: 1220 × 2712 at 480 dpi
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenWidth = 1220, screenHeight = 2712, xdpi = 446, ydpi = 446, density = Density.XXHIGH, nightMode = NightMode.NIGHT, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 100.0,
    )

    private val scope = CoroutineScope(Dispatchers.Default)
    private val here = listOf(Route("x"))
    private val minute = 60_000L

    private fun flag(id: String, t: String, p: Place, on: Boolean, need: Permit? = Permit.WRITE): Item =
        Setting(id, t, p, emptyList(), Control.Switch, setOf(Signal.TOUCH), Code.FLAG, { on }, { }, text = { if (it) "Activado" else "Desactivado" }, always = need, official = here)
    private fun volume(id: String, t: String, v: Int, top: Int): Item =
        Setting(id, t, Place.SOUND, listOf("volumen"), Control.Slide({ 0..top }, true, { x, r -> x / r.last.toFloat() }, { x, r -> Math.round(x * r.last) }), setOf(Signal.VOLUME), Code.WHOLE, { v }, { }, text = { "$it de $top" }, official = here)
    private fun <T : Any> pick(id: String, t: String, p: Place, ordered: Boolean, now: T, code: Code<T>, need: Permit?, vararg o: Pair<T, String>): Item =
        Setting(id, t, p, emptyList(), Control.Pick(ordered) { o.map { Option(it.first, it.second) } }, setOf(Signal.TIMEOUT), code, { now }, { }, text = { v -> o.first { it.first == v }.second }, always = need, official = here,
            note = if (id == "sound.mode") "Silencio también prende No molestar: es como lo hace Android." else null)
    private fun tone(id: String, t: String, v: String): Item =
        Setting(id, t, Place.SOUND, emptyList(), Control.Tone { emptyList() }, setOf(Signal.TONES), Code.TEXT, { v }, { }, text = { it }, always = Permit.WRITE, official = here)
    private fun door(id: String, t: String, p: Place, vararg words: String, state: String? = null): Item = Door(id, t, p, words.toList(), here, setOf(Signal.DISPLAY), state?.let { { it } })

    private val items = listOf(
        Setting("screen.brightness", "Brillo", Place.SCREEN, listOf("luz"), Control.Slide({ 1..255 }, false, Curve::toPlace, Curve::toValue), setOf(Signal.BRIGHTNESS), Code.WHOLE, { 92 }, { }, text = { "${Math.round(Curve.toPlace(it, 1..255) * 100)} %" }, always = Permit.WRITE, official = here),
        flag("screen.auto", "Brillo automático", Place.SCREEN, true),
        pick("screen.timeout", "Apagar la pantalla", Place.SCREEN, true, 60, Code.WHOLE, Permit.WRITE, 15 to "15 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min", 600 to "10 min"),
        flag("screen.rotation", "Girar la pantalla", Place.SCREEN, false),
        pick("screen.font", "Tamaño de letra", Place.SCREEN, true, 1f, Code.REAL, Permit.WRITE, 0.85f to "Chica", 1f to "Normal", 1.15f to "Grande", 1.3f to "Muy grande", 1.5f to "Enorme"),
        door("screen.dark", "Modo oscuro", Place.SCREEN, state = "Activado"), door("screen.rate", "Frecuencia de actualización", Place.SCREEN, state = "120 Hz ahora · admite 60, 90, 120"),
        door("screen.night", "Luz nocturna", Place.SCREEN), door("screen.more", "Todo lo demás de Pantalla", Place.SCREEN),
        Fact("screen.size", "Resolución", Place.SCREEN, emptyList(), setOf(Signal.DISPLAY), { "1220 × 2712" }), Fact("screen.hdr", "HDR", Place.SCREEN, emptyList(), setOf(Signal.DISPLAY), { "Dolby Vision · HDR10+ · HDR10 · HLG" }),
        volume("sound.media", "Multimedia", 9, 15), volume("sound.ring", "Llamadas entrantes", 11, 15), volume("sound.notice", "Notificaciones", 6, 15), volume("sound.alarm", "Alarmas", 12, 15), volume("sound.call", "En llamada", 7, 11),
        pick("sound.mode", "Modo", Place.SOUND, false, 1, Code.WHOLE, null, 2 to "Sonido", 1 to "Vibrar", 0 to "Silencio"), flag("sound.quiet", "No molestar", Place.SOUND, false, Permit.QUIET),
        tone("sound.tone.ring", "Tono de llamada", "Mi"), tone("sound.tone.notice", "Tono de notificación", "Gota"), tone("sound.tone.alarm", "Tono de alarma", "Amanecer"), flag("sound.touch", "Sonidos al tocar", Place.SOUND, true),
        door("sound.more", "Todo lo demás de Sonido", Place.SOUND), Fact("sound.output", "Salida de audio", Place.SOUND, emptyList(), setOf(Signal.OUTPUT), { "Parlantes" }),
        door("network", "Conectividad", Place.NETWORK), door("battery", "Batería", Place.BATTERY), door("apps", "Aplicaciones", Place.APPS), door("privacy", "Privacidad y seguridad", Place.PRIVACY), door("system", "Sistema", Place.SYSTEM), door("settings", "Ajustes del teléfono", Place.SYSTEM),
    )

    private class Memory : Disk { override fun read(): String? = null; override fun write(text: String) = Unit }
    private val now = System.currentTimeMillis()
    private fun change(id: String, t: String, was: String, now: String, ago: Long, ok: Boolean = true, undone: Boolean = false, undoes: Long? = null) =
        Change(0, id, t, was, now, was, now, this.now - ago, ok, if (ok) null else "El teléfono no aceptó el cambio: sigue como estaba.", undoes, undone)
    private fun engine(given: Boolean = true, past: Boolean = true): Engine {
        val j = Journal(Memory())
        if (past) listOf(
            change("sound.tone.alarm", "Tono de alarma", "Cristal", "Amanecer", 1500 * minute), change("screen.font", "Tamaño de letra", "Grande", "Normal", 1480 * minute),
            change("sound.quiet", "No molestar", "Desactivado", "Activado", 50 * minute, ok = false), change("sound.media", "Multimedia", "4 de 15", "9 de 15", 34 * minute),
            change("screen.timeout", "Apagar la pantalla", "1 min", "10 min", 20 * minute, undone = true), change("screen.timeout", "Apagar la pantalla", "10 min", "1 min", 12 * minute, undoes = 5), change("screen.brightness", "Brillo", "38 %", "79 %", 2 * minute),
        ).forEach(j::add) else j.load()
        val proofs = Proofs("x", { null }, { }).apply { note("screen.brightness", true, now - 2 * minute); note("sound.media", true, now - 34 * minute); note("sound.quiet", false, now - 50 * minute) }
        val e = Engine(items, Grants { given }, proofs, j, scope, Dispatchers.IO, { it.firstOrNull() })
        e.refresh()
        val end = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < end && (e.routes.value == null || items.any { it is Setting<*> && e.live(it).value.text == null } || e.said(items[6]).value == null)) Thread.sleep(5)
        return e
    }

    private val handset = Handset("Xiaomi 22081212UG", "diting", "15 (API 35)", "2026-09-01", "OS3.0.7.0.VLFMIXM", true, "x")
    private val art by lazy { HoleArt.make() }
    private val spin = Spin()

    @Composable
    private fun Phone(e: Engine, stage: Stage = Stage(scope, true), scroll: Int = 0, level: Int = 72) = SpaceTheme {
        Box(Modifier.fillMaxSize()) { Shell(e, null, null, handset, art, Power(level, false, 2.4f, 31.2f), null, null, stage, LazyListState(0, scroll), spin, born = true) }
    }
    private fun at(p: Page, depth: Float = 1f, from: Rect? = null, focus: String? = null) = Stage(scope, true).apply { layers += Layer(p, from, focus, depth) }

    @Test fun home() = engine().let { e -> paparazzi.snapshot { Phone(e) } }
    @Test fun home_low_battery() = engine(past = false).let { e -> paparazzi.snapshot { Phone(e, level = 9) } }
    @Test fun home_down() = engine().let { e -> paparazzi.snapshot { Phone(e, scroll = 714) } }
    @Test fun screen() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SCREEN)) } }
    @Test fun screen_without_permission() = engine(given = false).let { e -> paparazzi.snapshot { Phone(e, at(Page.SCREEN)) } }
    @Test fun sound() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SOUND)) } }
    @Test fun history() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.HISTORY)) } }
    @Test fun history_empty() = engine(past = false).let { e -> paparazzi.snapshot { Phone(e, at(Page.HISTORY)) } }
    @Test fun search() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SEARCH)) } }
    @Test fun phone() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.PHONE)) } }

    /** The two movements, picture by picture: going down, and going into Pantalla and coming back. */
    @Test fun film_scroll() { val e = engine(); for (i in 0..36) { spin.nudge(0.03f); paparazzi.snapshot("%02d".format(i)) { Phone(e, scroll = 714 * i / 36) } } }
    @Test fun film_fall() { val e = engine(); val from = Rect(42f, 924f, 1178f, 1200f); for (i in 0..36) { spin.nudge(0.03f); paparazzi.snapshot("%02d".format(i)) { Phone(e, at(Page.SCREEN, i / 36f, from)) } } }
}
