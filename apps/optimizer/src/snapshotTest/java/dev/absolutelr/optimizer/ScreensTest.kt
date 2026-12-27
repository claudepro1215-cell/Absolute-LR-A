package dev.absolutelr.optimizer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import dev.absolutelr.optimizer.ui.Access
import dev.absolutelr.optimizer.ui.Asks
import dev.absolutelr.optimizer.ui.Deck
import dev.absolutelr.optimizer.ui.Layer
import dev.absolutelr.optimizer.ui.LocalPeek
import dev.absolutelr.optimizer.ui.Outcome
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

/** Draws the real screens with an invented phone (-Psnapshots :apps:optimizer:recordPaparazziDebug). */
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
        pick("flow.window", "Ventanas", Place.FLOW, true, 0.5f, Code.REAL, Permit.DEEP, 0f to "Sin animación", 0.5f to "0,5×", 0.75f to "0,75×", 1f to "1×"), pick("flow.transition", "Cambios de pantalla", Place.FLOW, true, 0.5f, Code.REAL, Permit.DEEP, 0f to "Sin animación", 0.5f to "0,5×", 0.75f to "0,75×", 1f to "1×"),
        pick("flow.animator", "Dentro de las apps", Place.FLOW, true, 0.75f, Code.REAL, Permit.DEEP, 0f to "Sin animación", 0.5f to "0,5×", 0.75f to "0,75×", 1f to "1×"), pick("flow.hold", "Mantener apretado", Place.FLOW, true, 350, Code.WHOLE, Permit.DEEP, 250 to "250 ms", 350 to "350 ms", 400 to "400 ms", 500 to "500 ms"),
        pick("flow.rate", "Frecuencia máxima", Place.FLOW, true, 120, Code.WHOLE, Permit.LINK, 60 to "60 Hz", 90 to "90 Hz", 120 to "120 Hz"), flag("flow.blur", "Desenfoque de fondo", Place.FLOW, true, Permit.DEEP), Fact("flow.blurred", "Desenfoque ahora", Place.FLOW, emptyList(), setOf(Signal.FLOW), { "Funcionando" }),
        flag("power.saver", "Ahorro de batería", Place.BATTERY, false, Permit.LINK), flag("power.fast", "Modo rendimiento de HyperOS", Place.BATTERY, false, Permit.LINK), flag("power.adaptive", "Batería adaptable", Place.BATTERY, true, Permit.DEEP), flag("power.standby", "Espera de apps", Place.BATTERY, true, Permit.DEEP),
        flag("radio.wifi", "Buscar Wi‑Fi estando apagado", Place.NETWORK, false, Permit.LINK), flag("radio.ble", "Buscar Bluetooth estando apagado", Place.NETWORK, false, Permit.DEEP), flag("radio.data", "Datos móviles siempre listos", Place.NETWORK, false, Permit.DEEP),
        door("network", "Conectividad", Place.NETWORK), door("network.wifi", "Wi‑Fi", Place.NETWORK), door("network.bluetooth", "Bluetooth", Place.NETWORK), door("network.data", "Datos móviles", Place.NETWORK), door("network.nfc", "NFC", Place.NETWORK), door("apps.notices", "Notificaciones", Place.APPS), door("privacy.location", "Ubicación", Place.PRIVACY), door("system.language", "Idioma", Place.SYSTEM), door("system.date", "Fecha y hora", Place.SYSTEM), door("battery.saver", "Ahorro de batería", Place.BATTERY), door("battery", "Batería", Place.BATTERY), door("apps", "Aplicaciones", Place.APPS), door("privacy", "Privacidad y seguridad", Place.PRIVACY), door("system", "Sistema", Place.SYSTEM), door("settings", "Ajustes del teléfono", Place.SYSTEM),
    )

    private class Memory : Disk { override fun read(): String? = null; override fun write(text: String) = Unit }
    private val now = System.currentTimeMillis()
    private fun change(id: String, t: String, was: String, now: String, ago: Long, ok: Boolean = true, undone: Boolean = false, undoes: Long? = null) =
        Change(0, id, t, was, now, was, now, this.now - ago, ok, if (ok) null else "El teléfono no aceptó el cambio: sigue como estaba.", undoes, undone)
    /** Settings of one app, as the real catalogue makes them when they are asked for. */
    private val made = java.util.concurrent.ConcurrentHashMap<String, Item>()
    private fun app(id: String): Item? = if (!id.startsWith("app:")) null else made.getOrPut(id) {
        val (t, on) = when (id.substringAfterLast(':')) { "back" -> "segundo plano" to true; "auto" -> "inicio automático" to false; "doze" -> "batería sin restricciones" to false; else -> "app activada" to true }
        Setting(id, "Instagram · $t", Place.APPS, emptyList(), Control.Switch, setOf(Signal.APPS), Code.FLAG, { on }, { }, text = { if (it) "Permitido" else "No permitido" }, always = Permit.LINK, official = here, note = if (id.endsWith("back")) "Restringida, no trabaja hasta que la abras: puede retrasar sus avisos" else null)
    }
    private fun engine(given: Boolean = true, past: Boolean = true): Engine {
        val j = Journal(Memory())
        if (past) listOf(
            change("sound.tone.alarm", "Tono de alarma", "Cristal", "Amanecer", 1500 * minute), change("screen.font", "Tamaño de letra", "Grande", "Normal", 1480 * minute),
            change("sound.quiet", "No molestar", "Desactivado", "Activado", 50 * minute, ok = false), change("sound.media", "Multimedia", "4 de 15", "9 de 15", 34 * minute),
            change("screen.timeout", "Apagar la pantalla", "1 min", "10 min", 20 * minute, undone = true), change("screen.timeout", "Apagar la pantalla", "10 min", "1 min", 12 * minute, undoes = 5), change("screen.brightness", "Brillo", "38 %", "79 %", 2 * minute),
        ).forEach(j::add) else j.load()
        val proofs = Proofs("x", { null }, { }).apply { note("screen.brightness", true, now - 2 * minute); note("sound.media", true, now - 34 * minute); note("sound.quiet", false, now - 50 * minute) }
        val e = Engine(items, Grants { given }, proofs, j, scope, Dispatchers.IO, { it.firstOrNull() }, dynamic = ::app)
        e.refresh()
        for (w in listOf("back", "auto", "doze", "live")) (e.item("app:com.instagram.android:$w") as? Setting<*>)?.let(e::refresh)
        val end = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < end && (e.routes.value == null || items.any { it is Setting<*> && e.live(it).value.text == null } || e.said(items[6]).value == null)) Thread.sleep(5)
        return e
    }

    private val handset = Handset("Xiaomi 22081212UG", "diting", "15 (API 35)", "2026-09-01", "OS3.0.7.0.VLFMIXM", true, "x")
    private val art by lazy { HoleArt.make() }
    private val spin = Spin()

    @Composable
    private fun Phone(e: Engine, stage: Stage = Stage(scope, true), scroll: Int = 0, deck: Deck = Invented.deck(), asks: Asks = Invented.asks) = SpaceTheme {
        Box(Modifier.fillMaxSize()) { Shell(e, null, null, handset, art, deck, asks, null, null, stage, LazyListState(0, scroll), spin, born = true) }
    }
    private fun at(p: Page, depth: Float = 1f, from: Rect? = null, focus: String? = null) = Stage(scope, true).apply { layers += Layer(p, from, focus, depth) }
    /** A page from its beginning to its end, one picture for each screen of it. */
    private fun long(p: Page, focus: String? = null, deck: Deck = Invented.deck(), e: Engine = engine(), screens: Int = 3) {
        for (i in 0 until screens) paparazzi.snapshot("$i") { CompositionLocalProvider(LocalPeek provides i * 2250) { Phone(e, at(p, focus = focus), deck = deck) } }
    }
    /** Nothing was given yet: no Shizuku, no permissions. */
    private val bare = Access()

    @Test fun home() = engine().let { e -> paparazzi.snapshot { Phone(e) } }
    @Test fun home_bare() = engine(false, false).let { e -> paparazzi.snapshot { Phone(e, deck = Invented.deck(bare, null)) } }
    @Test fun home_hot() = engine().let { e -> paparazzi.snapshot { Phone(e, scroll = 714, deck = Invented.deck(hot = true, level = 9)) } }
    @Test fun home_down() = engine().let { e -> for (i in 1..2) paparazzi.snapshot("$i") { Phone(e, scroll = 714 + i * 2000) } }
    @Test fun optimize() = long(Page.OPTIMIZE)
    @Test fun ram() = long(Page.RAM)
    @Test fun ram_bare() = long(screens = 2, p = Page.RAM, deck = Invented.deck(bare, null))
    @Test fun processes() = long(Page.PROCESSES)
    @Test fun processes_bare() = long(screens = 1, p = Page.PROCESSES, deck = Invented.deck(bare, null))
    @Test fun services() = long(Page.SERVICES)
    @Test fun app() = long(Page.APP, "com.instagram.android")
    @Test fun cpu() = long(screens = 2, p = Page.CPU)
    @Test fun gpu() = long(screens = 2, p = Page.GPU)
    @Test fun flow() = long(screens = 2, p = Page.FLOW)
    @Test fun battery() = long(Page.BATTERY)
    @Test fun storage() = long(Page.STORAGE)
    @Test fun storage_bare() = long(screens = 1, p = Page.STORAGE, deck = Invented.deck(bare, null))
    @Test fun auto() = long(Page.AUTO)
    @Test fun diagnosis() = long(Page.DIAGNOSIS)
    @Test fun compare() = long(screens = 2, p = Page.COMPARE)
    @Test fun advanced() = long(Page.ADVANCED)
    @Test fun advanced_bare() = long(screens = 2, p = Page.ADVANCED, deck = Invented.deck(bare, null))
    @Test fun settings() = long(Page.SETTINGS, screens = 2)
    @Test fun settings_without_permission() = engine(given = false).let { e -> paparazzi.snapshot { Phone(e, at(Page.SETTINGS)) } }
    @Test fun history() = long(Page.HISTORY)
    @Test fun phone() = long(Page.PHONE)
    @Test fun screen() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SCREEN)) } }
    @Test fun screen_without_permission() = engine(given = false).let { e -> paparazzi.snapshot { Phone(e, at(Page.SCREEN)) } }
    @Test fun sound() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SOUND)) } }
    @Test fun search() = engine().let { e -> paparazzi.snapshot { Phone(e, at(Page.SEARCH)) } }
    @Test fun outcome() = engine().let { e -> val d = Invented.deck().apply { outcome.value = Outcome("3 apps cerradas", "Disponible: 1,92 GB → 2,31 GB (+399 MB).", listOf(Triple("Antes", "1,92 GB", true), Triple("Después", "2,31 GB", true))) }; paparazzi.snapshot { Phone(e, at(Page.RAM), deck = d) } }

    /** The two movements, picture by picture: going down, and going into a page and coming back. */
    @Test fun film_scroll() { val e = engine(); val d = Invented.deck(); for (i in 0..12) { spin.nudge(0.03f); paparazzi.snapshot("%02d".format(i)) { Phone(e, scroll = 714 * i / 12, deck = d) } } }
    @Test fun film_fall() { val e = engine(); val d = Invented.deck(); val from = Rect(42f, 924f, 1178f, 1200f); for (i in 0..12) { spin.nudge(0.03f); paparazzi.snapshot("%02d".format(i)) { Phone(e, at(Page.RAM, i / 12f, from), deck = d) } } }
}
