package dev.absolutelr.engine.phone

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Curve
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Fact
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Option
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal
import kotlin.math.abs
import kotlin.math.roundToInt

/** The screen. What is changed here are public settings of Android (`Settings.System`), which any app may write with the permission of the person. */
internal class ScreenItems(private val app: Context) {
    private val r = app.contentResolver
    private val display = listOf(Route(Settings.ACTION_DISPLAY_SETTINGS), Route(Settings.ACTION_SETTINGS))
    private fun screen(): Display? = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    private fun int(name: String): Int? = Settings.System.getString(r, name)?.toDoubleOrNull()?.toInt()
    private fun put(name: String, v: String) { if (!Settings.System.putString(r, name, v)) throw IllegalStateException(name) }

    // ------------------------------------------------------------ brightness

    private fun platform(name: String, or: Int) = try { Resources.getSystem().run { getInteger(getIdentifier(name, "integer", "android")) } } catch (_: Exception) { or }

    /**
     * From 1, which is safe: the panel has a floor of its own and Android never goes under it; 0 means off. Up to what the phone declares, or to
     * the highest value that was ever seen, because some keep more steps than they declare. It is how LR System does it.
     */
    @Volatile private var top = platform("config_screenBrightnessSettingMaximum", 255).coerceAtLeast(255)
    private fun range() = 1..top

    private val brightness = Setting(
        id = "screen.brightness", title = "Brillo", place = Place.SCREEN, words = listOf("luz", "luminosidad", "oscuro", "claro"),
        control = Control.Slide(::range, false, Curve::toPlace, Curve::toValue),
        signals = setOf(Signal.BRIGHTNESS), code = Code.WHOLE,
        read = { int(Settings.System.SCREEN_BRIGHTNESS)?.also { if (it > top) top = it } },
        write = { put(Settings.System.SCREEN_BRIGHTNESS, it.toString()) },
        text = { "${(Curve.toPlace(it, range()) * 100).roundToInt()} %" },
        always = Permit.WRITE, beside = { if (it < top) it + 1 else it - 1 }, official = display,
    )

    private val auto = flag("screen.auto", "Brillo automático", listOf("adaptable", "sensor", "luz ambiente"), Settings.System.SCREEN_BRIGHTNESS_MODE, Signal.BRIGHTNESS, display)

    // ------------------------------------------------------------ the rest

    private val times = listOf(15 to "15 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min", 600 to "10 min").map { Option(it.first * 1000, it.second) }

    private val timeout = Setting(
        id = "screen.timeout", title = "Apagar la pantalla", place = Place.SCREEN, words = listOf("tiempo de espera", "suspender", "bloqueo automático", "inactividad", "tiempo de pantalla"),
        control = Control.Pick(true) { withNow(times, int(Settings.System.SCREEN_OFF_TIMEOUT)) { Option(it, time(it)) }.sortedBy { it.value } },
        signals = setOf(Signal.TIMEOUT), code = Code.WHOLE,
        read = { int(Settings.System.SCREEN_OFF_TIMEOUT) }, write = { put(Settings.System.SCREEN_OFF_TIMEOUT, it.toString()) },
        text = ::time, always = Permit.WRITE, beside = { it + 1 }, official = display,
    )

    private fun time(ms: Int): String = when {
        ms >= 24 * 3_600_000 -> "Nunca"
        ms % 60_000 == 0 -> "${ms / 60_000} min"
        else -> "${ms / 1000} s"
    }

    private val rotation = flag(
        "screen.rotation", "Girar la pantalla", listOf("rotación automática", "horizontal", "vertical", "orientación"), Settings.System.ACCELEROMETER_ROTATION, Signal.ROTATION,
        listOf(Route("android.settings.AUTO_ROTATE_SETTINGS")) + display,
    )

    private val sizes = listOf(0.85f to "Chica", 1f to "Normal", 1.15f to "Grande", 1.3f to "Muy grande", 1.5f to "Enorme").map { Option(it.first, it.second) }

    private val font = Setting(
        id = "screen.font", title = "Tamaño de letra", place = Place.SCREEN, words = listOf("texto", "fuente", "tipografía", "agrandar"),
        control = Control.Pick(true) { withNow(sizes, scale()) { Option(it, size(it)) }.sortedBy { it.value } },
        signals = setOf(Signal.FONT), code = Code.REAL,
        read = ::scale, write = { put(Settings.System.FONT_SCALE, it.toString()) },
        // nobody wrote it yet on a new phone: that is the normal size
        same = { a, b -> abs(a - b) < 0.005f }, text = ::size, always = Permit.WRITE, official = display,
    )

    private fun scale(): Float = Settings.System.getString(r, Settings.System.FONT_SCALE)?.toFloatOrNull() ?: 1f
    private fun size(v: Float) = sizes.firstOrNull { abs(it.value - v) < 0.005f }?.title ?: "${(v * 100).roundToInt()} %"

    private fun <T : Any> withNow(all: List<Option<T>>, now: T?, name: (T) -> Option<T>) = if (now == null || all.any { it.value == now }) all else all + name(now)

    private fun flag(id: String, title: String, words: List<String>, key: String, signal: Signal, official: List<Route>) = Setting(
        id = id, title = title, place = Place.SCREEN, words = words, control = Control.Switch, signals = setOf(signal), code = Code.FLAG,
        read = { int(key)?.let { it == 1 } ?: false }, write = { put(key, if (it) "1" else "0") },
        text = { if (it) "Activado" else "Desactivado" }, always = Permit.WRITE, beside = { !it }, official = official,
    )

    // ------------------------------------------------------------ only read

    private fun rates(): List<Int> = screen()?.let { d -> d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth }.map { it.refreshRate.roundToInt() }.distinct().sorted() }.orEmpty()

    private val dark = Door(
        "screen.dark", "Modo oscuro", Place.SCREEN, listOf("tema", "negro", "noche", "claro"), listOf(Route("android.settings.DARK_THEME_SETTINGS")) + display, setOf(Signal.DISPLAY),
        { if (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) "Activado" else "Desactivado" },
    )
    private val rate = Door(
        "screen.rate", "Frecuencia de actualización", Place.SCREEN, listOf("hz", "hercios", "120", "90", "fluidez", "refresco"), display, setOf(Signal.DISPLAY),
        { screen()?.let { d -> "${d.refreshRate.roundToInt()} Hz ahora" + rates().let { if (it.size > 1) " · admite ${it.joinToString(", ")}" else "" } } },
    )
    private val night = Door("screen.night", "Luz nocturna", Place.SCREEN, listOf("filtro azul", "modo lectura", "cálido", "descanso"), listOf(Route(Settings.ACTION_NIGHT_DISPLAY_SETTINGS)))
    private val saver = Door("screen.saver", "Protector de pantalla", Place.SCREEN, listOf("reposo", "daydream"), listOf(Route(Settings.ACTION_DREAM_SETTINGS)))
    private val more = Door("screen.more", "Todo lo demás de Pantalla", Place.SCREEN, listOf("colores", "fondo", "display", "avanzado"), display)

    private val size = Fact("screen.size", "Resolución", Place.SCREEN, listOf("píxeles", "tamaño", "densidad"), setOf(Signal.DISPLAY), {
        screen()?.mode?.let { m -> "${minOf(m.physicalWidth, m.physicalHeight)} × ${maxOf(m.physicalWidth, m.physicalHeight)}" }
    })
    private val hdr = Fact("screen.hdr", "HDR", Place.SCREEN, listOf("dolby vision", "alto rango dinámico", "colores"), setOf(Signal.DISPLAY), { screen()?.let(::ranges) })

    private fun ranges(d: Display): String {
        @Suppress("DEPRECATION") // from Android 14 on, each mode of the screen says its own
        val types = (if (Build.VERSION.SDK_INT >= 34) d.mode.supportedHdrTypes else d.hdrCapabilities?.supportedHdrTypes)?.toList().orEmpty()
        return listOfNotNull(
            "Dolby Vision".takeIf { Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in types }, "HDR10+".takeIf { Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS in types },
            "HDR10".takeIf { Display.HdrCapabilities.HDR_TYPE_HDR10 in types }, "HLG".takeIf { Display.HdrCapabilities.HDR_TYPE_HLG in types },
        ).joinToString("\u00A0· ").ifEmpty { "La pantalla no lo declara" }
    }

    val all: List<Item> = listOf(brightness, auto, timeout, rotation, font, dark, rate, night, saver, more, size, hdr)
}
