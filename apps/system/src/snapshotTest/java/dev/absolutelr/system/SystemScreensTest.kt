package dev.absolutelr.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.NightMode
import dev.absolutelr.system.data.Accent
import dev.absolutelr.system.data.Look
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.panel.Cause
import dev.absolutelr.system.panel.Ending
import dev.absolutelr.system.panel.Exit
import dev.absolutelr.system.panel.Flowing
import dev.absolutelr.system.panel.Health
import dev.absolutelr.system.panel.Motion
import dev.absolutelr.system.panel.PanelActions
import dev.absolutelr.system.panel.Stage
import dev.absolutelr.system.phone.Door
import dev.absolutelr.system.phone.Face
import dev.absolutelr.system.phone.Fact
import dev.absolutelr.system.phone.Facts
import dev.absolutelr.system.phone.How
import dev.absolutelr.system.phone.Notice
import dev.absolutelr.system.phone.NoticeAct
import dev.absolutelr.system.phone.Now
import dev.absolutelr.system.phone.Playing
import dev.absolutelr.system.phone.Stack
import dev.absolutelr.system.ui.Clock
import dev.absolutelr.system.ui.Pages
import dev.absolutelr.system.ui.PanelScreen
import dev.absolutelr.system.ui.Step
import dev.absolutelr.system.ui.SystemTheme
import dev.absolutelr.system.ui.Trouble
import org.junit.Rule
import org.junit.Test

/** Draws the real screens with invented data (-Psnapshots :apps:system:recordPaparazziDebug). */
class SystemScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(
        // the Xiaomi 12T Pro: 1220 × 2712 at 480 dpi
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenWidth = 1220, screenHeight = 2712, xdpi = 446, ydpi = 446, density = Density.XXHIGH, nightMode = NightMode.NIGHT, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 100.0,
    )

    private object Nothing : PanelActions {
        override fun close() = Unit; override fun global(action: Int) = false; override fun drag(dy: Float) = 0f; override fun release(velocity: Float) = Unit
        override fun wifi() = Unit; override fun wifiHold() = Unit; override fun data() = Unit; override fun dataHold() = Unit
        override fun tile(t: Tile) = Unit; override fun tileHold(t: Tile) = Unit
        override fun brightness(v: Float) = Unit; override fun auto() = Unit; override fun volume(v: Float) = Unit; override fun soundHold() = Unit; override fun displayHold() = Unit
        override fun play() = Unit; override fun next() = Unit; override fun previous() = Unit; override fun openPlayer() = Unit
        override fun original() = Unit; override fun customize() = Unit; override fun settings() = Unit
        override fun slide(dx: Float, width: Float) = Unit; override fun turn(notices: Boolean, velocity: Float) = Unit; override fun origin() = null
        override fun notice(key: String) = Unit; override fun noticeAct(key: String, act: NoticeAct) = Unit; override fun dismiss(keys: List<String>) = Unit; override fun clearNotices() = Unit; override fun moveNotice(kind: String, away: Boolean) = Unit; override fun originalNotices() = Unit
        override fun noticeSettings(packageName: String) = Unit; override fun noticeApps() = Unit; override fun noticeAccess() = Unit; override fun unlock() = Unit
    }

    /** The movement stopped at one moment: the real springs, so many milliseconds after letting go. */
    private class At(ms: Int, opening: Boolean = true, private val side: Float = 0f, private val wave: Float = -1f) : Flowing {
        private val closing = !opening
        private val m = Motion(Stage.PIECES).apply { if (!opening) jump(1f); send(if (opening) 1f else 0f, 0f); repeat(ms * 240 / 1000) { step(1 / 240f) } }
        override fun lead() = m.lead; override fun at(piece: Int) = m.at(piece); override fun side() = side; override fun wave() = wave
        override fun fall() = if (closing) Motion.fallen(m.lead) else Motion.unborn(m.lead)
    }
    private val open = At(3000)

    private val bars = PaddingValues(top = 36.dp, bottom = 48.dp)
    private val clock = Clock("19:42", "Miércoles 23 de diciembre")
    private fun now(how: How, ask: How = How.DIRECT) = Now(
        wifi = Face(true, how, "Wi‑Fi 6 · 5 GHz"), data = Face(false, how, "Desactivado"),
        tiles = Tile.entries.associateWith {
            when (it) {
                Tile.BLUETOOTH -> Face(true, how, "Activado")
                Tile.LOCATION, Tile.PLANE, Tile.NFC, Tile.SAVER, Tile.DARK, Tile.PERFORMANCE -> Face(it == Tile.LOCATION || it == Tile.PERFORMANCE, how, "Activado")
                Tile.ROTATION, Tile.QUIET -> Face(it == Tile.QUIET, ask, "Fijo")
                Tile.SOUND -> Face(true, ask, "Silencio")
                Tile.HOTSPOT -> Face(false, How.OPENS)
                else -> Face()
            }
        },
        brightness = 0.6f, auto = true, canBrightness = ask == How.DIRECT, volume = 0.42f, battery = 82, charging = true,
    )

    /** Something with light behind, as a home screen would be. */
    @Composable
    private fun Behind(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF6A4638), Color(0xFF3B4650), Color(0xFF6E7F8A))))) { content() }

    @Test fun panel() = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), Playing("Interstellar Main Theme", "Hans Zimmer", true, null, "Spotify", ""), Look(), emptySet(), null, clock, true, bars, open, Nothing) } } }

    @Test fun panel_without_permissions() = paparazzi.snapshot {
        Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.OPENS, How.ASKS).copy(battery = 9, charging = false), null, Look(), setOf("wifi"), "HyperOS no aceptó el cambio. Mantené apretado el botón para hacerlo en su pantalla.", clock, false, bars, open, Nothing) } }
    }

    @Test fun panel_half_way() = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), null, Look(), emptySet(), null, clock, true, bars, At(90, wave = 0.1f), Nothing) } } }

    /** One picture for each moment of the way in and out. */
    private fun moment(ms: Int, opening: Boolean) = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), Playing("Interstellar Main Theme", "Hans Zimmer", true, null, "Spotify", ""), Look(), emptySet(), null, clock, true, bars, At(ms, opening, wave = if (opening) ms / 1100f else -1f), Nothing) } } }
    @Test fun move_open_050() = moment(50, true)
    @Test fun move_open_130() = moment(130, true)
    @Test fun move_open_200() = moment(200, true)
    @Test fun move_open_300() = moment(300, true)
    @Test fun move_open_420() = moment(420, true)
    @Test fun move_close_080() = moment(80, false)
    @Test fun move_close_150() = moment(150, false)

    private val minute = 60_000L
    private fun some(): List<Stack> { val t = System.currentTimeMillis(); return listOf(
        Stack("WhatsApp", "a", listOf(
            Notice("a1", "WhatsApp", "a", "Cátedra Análisis II", "Sofi: ¿Alguien tiene resuelto el 4 del parcial viejo?", "Sofi: ¿Alguien tiene resuelto el 4 del parcial viejo?", t - 4 * minute, null, null, acts = listOf(NoticeAct("Responder", 0, true), NoticeAct("Marcar como leído", 1, false))),
            Notice("a2", "WhatsApp", "a", "Mamá", "Traé pan cuando vengas", "Traé pan cuando vengas", t - 20 * minute, null, null),
        )),
        Stack("Descargas", "b", listOf(Notice("b1", "Descargas", "b", "LR-System-0.2.apk", "Descargando", "Descargando", t, null, null, clearable = false, progress = 0.62f))),
        Stack("Gmail", "c", listOf(Notice("c1", "Gmail", "c", "Facultad de Ingeniería", "Inscripción a finales: el sistema abre el lunes a las 8 y cierra el jueves a las 20. Revisá las correlativas antes.", "Inscripción a finales: el sistema abre el lunes a las 8 y cierra el jueves a las 20. Revisá las correlativas antes.", t - 200 * minute, null, null, silent = true))),
    ) }
    private fun notices(all: List<Stack>, flow: Flowing, door: Door = Door.OPEN) = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), null, Look(), setOf("saver", "wifi"), null, clock, true, bars, flow, Nothing, notices = all, door = door) } } }
    @Test fun notices() = notices(some(), At(3000, side = 1f))
    /** What HyperOS hands over besides: it is kept at the end. */
    private fun behind() = listOf("Mi Connect" to "Networking", "Xiaomi Earbuds" to "Xiaomi Earbuds se está ejecutando", "Sistema Android" to "LR System se muestra sobre otras apps").mapIndexed { i, (a, t) ->
        Stack(a, "s$i", listOf(Notice("s$i", a, "s$i", t, "", "", System.currentTimeMillis() - 300 * minute, null, null, clearable = false, quiet = true)), quiet = true)
    }
    @Test fun notices_and_the_system() = notices(some() + behind(), At(3000, side = 1f))
    @Test fun notices_only_the_system() = notices(behind(), At(3000, side = 1f))
    @Test fun notices_none() = notices(emptyList(), At(3000, side = 1f))
    @Test fun notices_not_connected() = notices(emptyList(), At(3000, side = 1f), Door.SHUT)
    /** With the phone locked, and Android told not to show what they say. */
    @Test fun notices_locked() = notices(some().map { s -> s.copy(all = s.all.map { it.copy(title = "Notificación", text = "Desbloqueá para verla", more = "", acts = emptyList(), progress = null, hidden = true) }) }, At(3000, side = 1f))
    @Test fun notices_loading() = notices(emptyList(), At(3000, side = 1f), Door.WAITING)
    @Test fun notices_between() = notices(some(), At(3000, side = 0.45f))
    @Test fun waiting_for_the_phone() = notices(some(), open)

    @Test fun panel_all_buttons_marine() = paparazzi.snapshot { Behind { SystemTheme(Accent.MARINE) { PanelScreen(now(How.DIRECT), null, Look(accent = Accent.MARINE, tiles = Tile.entries, labels = false, hole = 0.9f, solid = 0.4f), emptySet(), null, clock, true, bars, open, Nothing) } } }

    private val steps = listOf(
        Step("Accesibilidad", "Es lo único que Android acepta para dibujar sobre la barra de estado. El servicio no lee la pantalla.", false, true, "Activar") { },
        Step("Modificar ajustes del sistema", "Brillo y giro de pantalla.", true, true, "Permitir") { },
        Step("No molestar", "No molestar y modo silencio.", true, false, "Permitir") { },
        Step("Acceso a notificaciones", "Muestra el título y la tapa de lo que suena.", false, false, "Permitir") { },
        Step("Shizuku", "Para prender y apagar Wi‑Fi, datos, Bluetooth, ubicación, NFC, avión y ahorro desde el panel. Sin él, esos botones abren la pantalla de Android.", false, false, "Conseguir") { },
    )
    private val facts = listOf(Facts("Teléfono", listOf(Fact("Modelo", "22081212UG (diting)", "Qualcomm SM8475"), Fact("Android", "15 (API 35)", "Parche de seguridad 2026-08-01"))), Facts("Acceso al sistema", listOf(Fact("Bootloader", "No visible para una app", "Se ve en Ajustes › Opciones de desarrollador › Estado de Mi Unlock"))))

    private fun page(n: Int) = paparazzi.snapshot { SystemTheme(Accent.ULTRAMARINE) { Box(Modifier.fillMaxSize().background(Color(0xFF050819))) { Pages(n, { }, n == 1, steps, Look(), { }, facts, { }, { }, { }) } } }

    @Test fun app_permits() = page(0)
    @Test fun app_trouble() = paparazzi.snapshot {
        val ending = Ending.Closed(Exit(1_798_000_000_000, Cause.SWIPED, 13, "SwipeUpClean", true))
        val broken = listOf(Step("Accesibilidad", "El permiso está dado, pero el servicio no está conectado. Apagalo y volvé a prenderlo.", false, true, "Abrir") { }) + steps.drop(1)
        SystemTheme(Accent.ULTRAMARINE) { Box(Modifier.fillMaxSize().background(Color(0xFF050819))) { Pages(0, { }, false, broken, Look(), { }, facts, { }, { }, { }, health = Health.STUCK, trouble = Trouble.of(Health.STUCK, ending, null, true, false, { }, { })) } }
    }
    @Test fun app_panel() = page(1)
    @Test fun app_phone() = page(2)
}
