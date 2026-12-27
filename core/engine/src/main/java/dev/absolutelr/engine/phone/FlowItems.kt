package dev.absolutelr.engine.phone

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Fact
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Option
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the phone moves. Everything here is read without any permission; writing it is what Android reserves. */
class FlowItems(private val app: Context, private val hands: Hands) {
    private val r = app.contentResolver
    private val developer = listOf(Route(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Route(Settings.ACTION_SETTINGS))
    private val xiaomi = Build.MANUFACTURER.equals("Xiaomi", true)
    private fun times(v: Float) = if (v == 0f) "Sin animación" else String.format(Locale("es", "AR"), if (abs(v * 10 - (v * 10).roundToInt()) < 0.01f) "%.1f×" else "%.2f×", v).replace(",0×", "×")

    // ------------------------------------------------------------ animations

    private fun scale(id: String, title: String, key: String, note: String, vararg words: String): Setting<Float> {
        fun now() = Settings.Global.getString(r, key)?.toFloatOrNull() ?: 1f
        return Setting(
            id = id, title = title, place = Place.FLOW, words = listOf("animación", "velocidad", "movimiento") + words,
            control = Control.Pick(true) { (STEPS + now()).distinct().sorted().map { Option(it, times(it)) } },
            signals = setOf(Signal.FLOW), code = Code.REAL, read = ::now, write = { hands.put(Hands.Table.GLOBAL, key, it.toString()) },
            same = { a, b -> abs(a - b) < 0.005f }, text = ::times, always = Permit.DEEP, note = note, official = developer,
        )
    }

    private val window = scale("flow.window", "Ventanas", Settings.Global.WINDOW_ANIMATION_SCALE, "Abrir y cerrar apps, menús y avisos", "abrir", "cerrar")
    private val transition = scale("flow.transition", "Cambios de pantalla", Settings.Global.TRANSITION_ANIMATION_SCALE, "Pasar de una pantalla a otra", "transición")
    private val animator = scale("flow.animator", "Dentro de las apps", Settings.Global.ANIMATOR_DURATION_SCALE, "Lo que cada app mueve por su cuenta. En las pruebas, por debajo de 1× algunas apps tardaron más en abrir", "duración")

    // ------------------------------------------------------------ touch

    private val hold = Setting(
        id = "flow.hold", title = "Mantener apretado", place = Place.FLOW, words = listOf("toque largo", "pulsación", "demora", "respuesta"),
        control = Control.Pick(true) { (HOLDS + held()).distinct().sorted().map { Option(it, "$it ms") } },
        signals = setOf(Signal.FLOW), code = Code.WHOLE, read = ::held, write = { hands.put(Hands.Table.SECURE, HOLD, it.toString()) }, text = { "$it ms" }, always = Permit.DEEP,
        note = "Cuánto espera el teléfono para tomarlo como un toque largo", official = listOf(Route(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
    )
    private fun held() = Settings.Secure.getString(r, HOLD)?.toIntOrNull() ?: 400

    // ------------------------------------------------------------ the screen

    private fun screen(): Display? = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private fun rates(): List<Int> = screen()?.let { d -> d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth }.map { it.refreshRate.roundToInt() }.filter { it >= 60 }.distinct().sorted() }.orEmpty()

    /** Where each maker keeps it. The ones of Xiaomi are only used if this phone has them: writing a key that nobody reads would be pretending. */
    private class Key(val table: Hands.Table, val name: String)
    private val keys = if (xiaomi) listOf(Key(Hands.Table.SECURE, "miui_refresh_rate"), Key(Hands.Table.SECURE, "user_refresh_rate"), Key(Hands.Table.SYSTEM, "user_refresh_rate"), Key(Hands.Table.SYSTEM, PEAK)) else listOf(Key(Hands.Table.SYSTEM, PEAK))
    private fun of(k: Key): Int? = try { (if (k.table == Hands.Table.SECURE) Settings.Secure.getString(r, k.name) else Settings.System.getString(r, k.name))?.toFloatOrNull()?.takeIf { it.isFinite() }?.roundToInt() } catch (_: Exception) { null }
    /** 0: nobody limits it. */
    private fun limit(): Int = keys.firstNotNullOfOrNull(::of) ?: 0

    private val rate = Setting(
        id = "flow.rate", title = "Frecuencia máxima", place = Place.FLOW, words = listOf("hz", "hercios", "refresco", "120", "90", "60", "tasa"),
        control = Control.Pick(true) { (rates() + limit()).distinct().sorted().map { Option(it, hz(it)) } },
        signals = setOf(Signal.FLOW, Signal.DISPLAY), code = Code.WHOLE, read = ::limit,
        write = { v ->
            val there = keys.filter { of(it) != null }.ifEmpty { keys.takeLast(1) }
            for (k in there) hands.put(k.table, k.name, if (v == 0) null else v.toString())
        },
        text = ::hz, always = Permit.LINK, here = { rates().size > 1 },
        note = "Hasta dónde puede llegar cuando hay movimiento. Quieta, baja sola", official = listOf(Route(Settings.ACTION_DISPLAY_SETTINGS)),
    )
    private fun hz(v: Int) = if (v == 0) "La del teléfono" else "$v Hz"

    private val blur = Setting(
        id = "flow.blur", title = "Desenfoque de fondo", place = Place.FLOW, words = listOf("blur", "transparencia", "vidrio"), control = Control.Switch, signals = setOf(Signal.FLOW), code = Code.FLAG,
        read = { Settings.Global.getString(r, BLUR) != "1" }, write = { hands.put(Hands.Table.GLOBAL, BLUR, if (it) null else "1") }, text = { if (it) "Permitido" else "Apagado" }, always = Permit.DEEP,
        note = "Lo usan algunas ventanas y el panel de LR System. Apagarlo le ahorra trabajo a la placa de video", official = developer,
    )
    private val blurred = Fact("flow.blurred", "Desenfoque ahora", Place.FLOW, listOf("blur"), setOf(Signal.FLOW, Signal.POWER), { if (app.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled) "Funcionando" else "Apagado por Android" })

    val all: List<Item> = listOf(window, transition, animator, hold, rate, blur, blurred)

    /** The highest that this screen gives. */
    fun top(): Int = rates().lastOrNull() ?: 60

    private companion object {
        val STEPS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f, 1.5f)
        val HOLDS = listOf(250, 300, 350, 400, 500, 1000)
        const val HOLD = "long_press_timeout"; const val PEAK = "peak_refresh_rate"; const val BLUR = "disable_window_blurs"
    }
}
