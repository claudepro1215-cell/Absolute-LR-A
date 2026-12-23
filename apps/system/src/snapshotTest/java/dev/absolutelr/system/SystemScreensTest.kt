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
import dev.absolutelr.system.panel.PanelActions
import dev.absolutelr.system.phone.Face
import dev.absolutelr.system.phone.Fact
import dev.absolutelr.system.phone.Facts
import dev.absolutelr.system.phone.How
import dev.absolutelr.system.phone.Now
import dev.absolutelr.system.phone.Playing
import dev.absolutelr.system.ui.Clock
import dev.absolutelr.system.ui.Pages
import dev.absolutelr.system.ui.PanelScreen
import dev.absolutelr.system.ui.Step
import dev.absolutelr.system.ui.SystemTheme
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
    }

    private val bars = PaddingValues(top = 36.dp, bottom = 48.dp)
    private val clock = Clock("19:42", "Miércoles 23 de diciembre")
    private fun now(how: How, ask: How = How.DIRECT) = Now(
        wifi = Face(true, how, "Wi‑Fi 6 · 5 GHz"), data = Face(false, how, "Desactivado"),
        tiles = Tile.entries.associateWith {
            when (it) {
                Tile.BLUETOOTH -> Face(true, how, "Activado")
                Tile.LOCATION, Tile.PLANE, Tile.NFC, Tile.SAVER, Tile.DARK -> Face(it == Tile.LOCATION, how, "Activado")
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

    @Test fun panel() = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), Playing("Interstellar Main Theme", "Hans Zimmer", true, null, "Spotify", ""), Look(), emptySet(), null, clock, true, bars, { 1f }, Nothing) } } }

    @Test fun panel_without_permissions() = paparazzi.snapshot {
        Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.OPENS, How.ASKS).copy(battery = 9, charging = false), null, Look(), setOf("wifi"), "HyperOS no aceptó el cambio. Mantené apretado el botón para hacerlo en su pantalla.", clock, false, bars, { 1f }, Nothing) } }
    }

    @Test fun panel_half_way() = paparazzi.snapshot { Behind { SystemTheme(Accent.ULTRAMARINE) { PanelScreen(now(How.DIRECT), null, Look(), emptySet(), null, clock, true, bars, { 0.55f }, Nothing) } } }

    @Test fun panel_all_buttons_marine() = paparazzi.snapshot { Behind { SystemTheme(Accent.MARINE) { PanelScreen(now(How.DIRECT), null, Look(accent = Accent.MARINE, tiles = Tile.entries, labels = false, hole = 0.9f, solid = 0.4f), emptySet(), null, clock, true, bars, { 1f }, Nothing) } } }

    private val steps = listOf(
        Step("Accesibilidad", "Es lo único que Android acepta para dibujar sobre la barra de estado. El servicio no lee la pantalla.", false, true, "Activar") { },
        Step("Modificar ajustes del sistema", "Brillo y giro de pantalla.", true, true, "Permitir") { },
        Step("No molestar", "No molestar y modo silencio.", true, false, "Permitir") { },
        Step("Acceso a notificaciones", "Muestra el título y la tapa de lo que suena. El panel no recibe tus notificaciones.", false, false, "Permitir") { },
        Step("Shizuku", "Para prender y apagar Wi‑Fi, datos, Bluetooth, ubicación, NFC, avión y ahorro desde el panel. Sin él, esos botones abren la pantalla de Android.", false, false, "Conseguir") { },
    )
    private val facts = listOf(Facts("Teléfono", listOf(Fact("Modelo", "22081212UG (diting)", "Qualcomm SM8475"), Fact("Android", "15 (API 35)", "Parche de seguridad 2026-08-01"))), Facts("Acceso al sistema", listOf(Fact("Bootloader", "No visible para una app", "Se ve en Ajustes › Opciones de desarrollador › Estado de Mi Unlock"))))

    private fun page(n: Int) = paparazzi.snapshot { SystemTheme(Accent.ULTRAMARINE) { Box(Modifier.fillMaxSize().background(Color(0xFF050819))) { Pages(n, { }, n == 1, steps, Look(), { }, facts, { }, { }, { }) } } }

    @Test fun app_permits() = page(0)
    @Test fun app_panel() = page(1)
    @Test fun app_phone() = page(2)
}
