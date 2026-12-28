package dev.absolutelr.gaming

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.auto.Pick
import dev.absolutelr.gaming.bench.Bench
import dev.absolutelr.gaming.bench.Ranking
import dev.absolutelr.gaming.bench.Run
import dev.absolutelr.gaming.check.Checkup
import dev.absolutelr.gaming.check.Scene
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.memory.AppCard
import dev.absolutelr.gaming.memory.AppLoad
import dev.absolutelr.gaming.memory.Kind
import dev.absolutelr.gaming.memory.Proc
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Tweaks
import dev.absolutelr.gaming.ui.GameEditor
import dev.absolutelr.gaming.ui.Past
import dev.absolutelr.gaming.vivid.Paint as Colours
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.NightMode
import com.android.resources.ScreenOrientation
import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.ai.FakeGame
import dev.absolutelr.gaming.ai.FakePhone
import dev.absolutelr.gaming.ai.Finding
import dev.absolutelr.gaming.ai.GameMemory
import dev.absolutelr.gaming.ai.Lever
import dev.absolutelr.gaming.ai.Match
import dev.absolutelr.gaming.ai.PhoneMemory
import dev.absolutelr.gaming.ai.Pilot
import dev.absolutelr.gaming.ai.PilotView
import dev.absolutelr.gaming.ai.Source
import dev.absolutelr.gaming.ai.Tune
import dev.absolutelr.gaming.data.GameConfig
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.HudItem
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.lab.LabResult
import dev.absolutelr.gaming.lab.LabState
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.overlay.ColorHelp
import dev.absolutelr.gaming.overlay.Deck
import dev.absolutelr.gaming.overlay.Panel
import dev.absolutelr.gaming.perf.Analysis
import dev.absolutelr.gaming.perf.FrameHistogram
import dev.absolutelr.gaming.perf.Metric
import dev.absolutelr.gaming.perf.Summary
import dev.absolutelr.gaming.perf.Track
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Outcome
import dev.absolutelr.gaming.profile.Plan
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.SessionData
import dev.absolutelr.gaming.session.SessionHead
import dev.absolutelr.gaming.session.Vitals
import dev.absolutelr.gaming.ui.AiTab
import dev.absolutelr.gaming.ui.Allowed
import dev.absolutelr.gaming.ui.Cockpit
import dev.absolutelr.gaming.ui.HorizonTheme
import dev.absolutelr.gaming.ui.Icons
import dev.absolutelr.gaming.ui.LocalIcons
import dev.absolutelr.gaming.ui.Opened
import dev.absolutelr.gaming.ui.Orders
import dev.absolutelr.gaming.ui.Place
import dev.absolutelr.gaming.ui.Ui
import dev.absolutelr.sysinfo.Quality
import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.ThermalLevel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import kotlin.math.sin

/**
 * Draws the real screens for visual review (-Psnapshots :apps:gaming:recordPaparazziDebug). OpenGL does not exist here: the
 * hole is a picture made with the same shaders. Every number and every game is an EXAMPLE; nothing was measured.
 */
class GamingScreensTest {
    // 986 × 443 dp, like the Xiaomi 12T Pro lying down
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = device(2588, 1164, 420), theme = "android:Theme.Material.NoActionBar", maxPercentDifference = 100.0)

    private fun device(w: Int, h: Int, dpi: Int) = DeviceConfig.PIXEL_6.copy(screenWidth = w, screenHeight = h, density = Density(dpi), orientation = ScreenOrientation.LANDSCAPE, nightMode = NightMode.NIGHT, softButtons = false)

    private fun hole(ui: Ui): Bitmap = javaClass.getResourceAsStream("/hole_${ui.place.name.lowercase()}${if (ui.place == Place.AI && ui.aiTab != AiTab.NOW) "_away" else ""}.jpg")!!.use { BitmapFactory.decodeStream(it) }

    /** Icons that belong to nobody. */
    private fun icon(pkg: String): Bitmap {
        val b = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val hue = (pkg.hashCode() * 97 and 0xFFFF) % 360
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 144f, 144f, android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.6f, 0.85f)), android.graphics.Color.HSVToColor(floatArrayOf((hue + 40f) % 360, 0.8f, 0.35f)), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 144f, 144f, p)
        p.shader = null; p.color = 0xE6FFFFFF.toInt()
        when (hue % 3) { 0 -> c.drawCircle(72f, 72f, 30f, p); 1 -> c.drawRoundRect(44f, 44f, 100f, 100f, 14f, 14f, p); else -> { p.strokeWidth = 16f; c.drawLine(44f, 100f, 100f, 44f, p); c.drawLine(44f, 60f, 60f, 44f, p) } }
        return b
    }

    private val now = System.currentTimeMillis()
    private val games = listOf("Minecraft" to 14.2, "Carrera Nocturna" to 6.1, "Torre Arcana" to 3.4, "Balón Total" to 1.2, "Ajedrez" to 0.6, "Colonia Marte" to 0.0).mapIndexed { i, (n, h) -> Game("ej.$i", n, true, (h * 3_600_000).toLong().takeIf { it > 0 }, if (h > 0) now - (i * 26 + 2) * 3_600_000L else null) }
    private val vitals = Vitals(
        cpu = Reading.measured(18f), core = Reading.measured(41f), cpuMhz = Reading.measured(1804), gpu = Reading.measured(7f), gpuMhz = Reading.measured(220), tCpu = Reading.measured(46f), tGpu = Reading.measured(42f), tSkin = Reading.measured(33.8f), tBattery = Reading.measured(31.2f),
        ramTotal = Reading.measured(7_900_000_000L), ramFree = Reading.measured(3_100_000_000L), level = Reading.measured(87), power = Reading.estimated(1.8f), thermal = Reading.measured(ThermalLevel.NONE), hz = Reading.measured(120f),
    )
    private val all = Allowed(true, true, true, true, true, true, true, LinkState.CONNECTED)

    private fun data(id: String, profile: Profile, base: Float, dips: List<Int>): SessionData {
        val t = Track()
        val f = FrameHistogram()
        repeat(1500) { i ->
            val bad = dips.any { i in it..it + 6 }
            val fps = if (i in 700..740) 0f else if (bad) base * 0.55f else base + 1.5f * sin(i * 0.31f) - (if (i > 900) 2f else 0f)
            t.add(mapOf(Metric.FPS to fps, Metric.GPU to (if (bad) 98f else 78f + 6 * sin(i * 0.05f)), Metric.CPU to 41f + 8 * sin(i * 0.07f), Metric.CPU_PEAK to 72f, Metric.T_SKIN to 33f + 8f * (1 - 1f / (1 + i / 400f)), Metric.T_BATTERY to 31f + i / 260f, Metric.LEVEL to 90f - i / 200, Metric.POWER to 5.2f, Metric.THERMAL to 0f, Metric.RAM_USED to 5200f, Metric.RAM_FREE to 2300f))
            if (fps > 1) repeat((fps / 4).toInt()) { k -> f.add(1000f / fps + if (k == 0 && i % 9 == 0) 9f else 0f) }
        }
        val pkg = games[0]
        return SessionData(SessionHead(id, pkg.pkg, pkg.label, now - id.toLong() * 86_400_000L - 7_200_000, 1500, profile.id, profile.name, Summary.of(t, f, Analysis.drops(t).size)), t, f)
    }
    private val first = data("0", Profile.MAX, 58f, listOf(300, 860, 1210))
    private val second = data("1", Profile.STEADY, 59.6f, listOf(1000))
    private fun opened(d: SessionData) = Opened(d, Analysis.report(d.track, d.frames))
    private val heads = listOf(first.head, second.head) + (2..6).map { i -> first.head.copy(id = "$i", label = games[i % 4].label, pkg = if (i % 2 == 0) games[0].pkg else games[1].pkg, start = now - i * 90_000_000L, seconds = 900 * i, summary = first.head.summary.copy(avgFps = 50f + i * 1.7f)) }

    private val apps = listOf("Mensajes Verdes" to Kind.CHAT, "Voz y Chat" to Kind.CHAT, "Música Plus" to Kind.MUSIC, "Tienda Grande" to Kind.OTHER, "Reloj Deportivo" to Kind.OTHER, "Mapas" to Kind.OTHER, "Noticias" to Kind.OTHER, "Banco" to Kind.OTHER, "Fotos" to Kind.OTHER, "Teclado" to Kind.OTHER).mapIndexed { i, (n, k) -> AppCard("ap.$i", n, k, i == 5, i == 9) }
    private val loads = listOf(260 to 900, 340 to 200, 210 to 920, 420 to 905, 96 to 500, 310 to 940).mapIndexed { i, (mb, adj) -> AppLoad("ap.$i", listOf(Proc(100 + i, 10_100 + i, adj, mb * 1024L, 0, 0, 1, "ap.$i")), if (i == 4) 46f else i * 0.7f) }.associateBy { it.pkg }

    private val base = Ui(games = games, chosen = games[0], configs = mapOf("ej.0" to GameConfig("ej.0", "steady"), "ej.1" to GameConfig("ej.1", "max", tweaks = Tweaks(cap = 90, vivid = 60))), allowed = all, vitals = vitals, heads = heads, settings = Settings(handle = true, timer = 60),
        apps = apps, keep = setOf("ap.0", "ap.1", "ap.4"), locked = setOf("ap.0", "ap.2"), loads = loads, pick = Pick(Profile.BALANCED, "Ya sostiene 116 FPS: no hace falta gastar más"), paint = Colours.EXPERT)

    @Composable
    private fun Frame(ui: Ui) = CompositionLocalProvider(LocalInspectionMode provides true, LocalIcons provides Icons(::icon) { icon(it) }) {
        HorizonTheme(calm = true) { Cockpit(ui, Orders.None) { _ -> Image(hole(ui).asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
    }

    private fun shoot(name: String, ui: Ui) = paparazzi.snapshot(name) { Frame(ui) }

    @Test fun core() = shoot("core", base)

    @Test fun coreWithoutPermissions() = shoot("core-sin-permisos", base.copy(allowed = Allowed(xiaomi = true), vitals = Vitals(cpuMhz = Reading.measured(1804), tBattery = Reading.measured(31.2f), ramTotal = vitals.ramTotal, ramFree = vitals.ramFree, level = Reading.measured(87), hz = Reading.measured(120f), thermal = Reading.measured(ThermalLevel.NONE)), heads = emptyList(), settings = Settings()))

    private val live = Live("ej.0", "Minecraft", now, Profile.STEADY, 1512, true, Plan.of(Profile.STEADY).map { Outcome(it, if (it.reopen) Result.REOPEN else Result.DONE, if (it.reopen) "El juego ya estaba abierto" else "Activo") },
        vitals.copy(fps = Reading.measured(59.7f), cpu = Reading.measured(43f), gpu = Reading.measured(81f), tSkin = Reading.measured(38.4f)), 58.9f, 31f, 60.3f, 47f, 0.94f, 16.7f, FloatArray(150) { 16.6f + 1.4f * sin(it * 0.8f) + if (it % 53 == 9) 17f else 0f }, FloatArray(90) { 59f + sin(it * 0.6f) - if (it in 50..53) 22f else 0f }, 2)

    // Sessions played by the simulator of the tests: the numbers come from the real engine, over a phone that does not exist
    private val taught by lazy {
        val g = FakeGame("ej.0", 6f, 11.5f)
        var m = GameMemory("ej.0"); var ph = PhoneMemory()
        for (i in 1..4) { val p = Match.play(g, 24, i, AiSettings(), m, ph, body = FakePhone(g, i, 27f + i), at = now - (5 - i) * 26 * 3_600_000L); m = p.memory; ph = p.phone }
        m.copy(thread = "UnityMain", picture = "2400 × 1080, directo a la pantalla", ram = 2480) to ph
    }
    private fun flying(seconds: Int, air: Float, ai: AiSettings = AiSettings(), seed: Int = 7): PilotView {
        val g = FakeGame("ej.0", 6f, 11.5f); val body = FakePhone(g, seed, air)
        val pilot = Pilot(ai, taught.first.copy(decisions = emptyList()), taught.second, Tune(), listOf(60, 90, 120), setOf(Lever.LIMIT, Lever.SCREEN), Source.SKIN) { now }
        repeat(seconds) { pilot.beat(body.second())?.let { o -> body.tune = o.tune; pilot.done(true) } }
        return pilot.view()
    }
    private fun ai(tab: AiTab, p: PilotView? = null) = base.copy(place = Place.AI, aiTab = tab, memories = mapOf("ej.0" to taught.first), phone = taught.second, live = p?.let { live.copy(pilot = it) }, survey = found)
    private val found = listOf(
        Finding("Temperaturas", "Batería", "Temperatura de la batería", "36,4 °C", Quality.MEASURED, "La informa el cargador de la batería a cualquier app. Atrasa varios minutos respecto del chip.", 36.4f, Source.BATTERY),
        Finding("Temperaturas", "skin_ejemplo", "Carcasa", "39,8 °C", Quality.MEASURED, "Sensor «carcasa» del fabricante: no es la superficie, es un cálculo con termistores internos. Android recorta fuerte a los 48,0 °C.", 39.8f, Source.SKIN),
        Finding("Temperaturas", "cpu_ejemplo", "CPU", "71,2 °C", Quality.MEASURED, "Temperatura interna del chip: 70 u 80 °C son normales jugando. No se compara con los 43 °C.", 71.2f),
        Finding("Temperaturas", "Superficie", "Lo que toca la mano", null, Quality.UNAVAILABLE, "Ningún teléfono la mide: solo se puede saber con un termómetro externo."),
        Finding("Android", "Margen térmico", "Cuánto falta para un recorte severo", "0,73 de 1", Quality.ESTIMATED, "Cálculo de Android: cada 0,10 son unos 3 °C del sensor de carcasa. En un minuto: 0,76.", 0.73f),
    )

    @Test fun aiTrying() = shoot("ai-probando", ai(AiTab.NOW, flying(200, 31f)))
    @Test fun aiHeating() = shoot("ai-subiendo", ai(AiTab.NOW, flying(330, 34f, AiSettings(Autonomy.ADVISE))))
    @Test fun aiHolding() = shoot("ai-sosteniendo", ai(AiTab.NOW, flying(1100, 31f)))
    @Test fun aiWaiting() = shoot("ai-esperando", ai(AiTab.NOW))
    @Test fun aiFirstTime() = shoot("ai-primera-vez", ai(AiTab.GAME).copy(memories = emptyMap()))
    @Test fun aiGame() = shoot("ai-juego", ai(AiTab.GAME))
    @Test fun aiLog() = shoot("ai-decisiones", ai(AiTab.LOG))
    @Test fun aiSensors() = shoot("ai-sensores", ai(AiTab.SENSORS))
    @Test fun aiControl() = shoot("ai-control", ai(AiTab.CONTROL).copy(rival = true))

    @Test fun session() = shoot("sesion-en-curso", base.copy(live = live))
    @Test fun library() = shoot("biblioteca", base.copy(place = Place.LIBRARY))
    @Test fun manual() = shoot("core-manual", base.copy(settings = Settings(command = Command.MANUAL, general = "steady"), configs = emptyMap()))
    @Test fun automatic() = shoot("core-auto", base.copy(configs = emptyMap()))
    @Test fun extreme() = shoot("core-extreme", base.copy(configs = mapOf("ej.0" to GameConfig("ej.0", "extreme"))))
    @Test fun extremeAsks() = shoot("extreme-aviso", base.copy(asking = Profile.EXTREME))
    @Test fun performance() = shoot("performance", base.copy(place = Place.PROFILES, configs = emptyMap()))
    @Test fun performanceExtreme() = shoot("performance-extreme", base.copy(place = Place.PROFILES, configs = mapOf("ej.0" to GameConfig("ej.0", "extreme")), allowed = Allowed(xiaomi = true)))
    @Test fun exceptions() = shoot("exceptions", base.copy(place = Place.MEMORY))
    @Test fun exceptionsWithoutLink() = shoot("exceptions-sin-shizuku", base.copy(place = Place.MEMORY, keep = emptySet(), loads = emptyMap(), locked = emptySet(), allowed = all.copy(link = LinkState.STOPPED)))
    @Test fun display() = shoot("display", base.copy(place = Place.DISPLAY, settings = Settings(vivid = VividConfig(true, 60))))
    @Test fun displayScheme() = shoot("display-esquema", base.copy(place = Place.DISPLAY, paint = Colours.SCHEME))
    @Test fun displayNone() = shoot("display-no-compatible", base.copy(place = Place.DISPLAY, paint = Colours.NONE))
    private val past = Past(FloatArray(120) { Float.NaN }, FloatArray(120) { 30f + 14 * sin(it * 0.2f) }, FloatArray(120) { 55f + 20 * sin(it * 0.11f) }, FloatArray(120) { 5.0f + 0.3f * sin(it * 0.05f) }, FloatArray(120) { 34f + it * 0.03f })
    @Test fun monitor() = shoot("monitor", base.copy(place = Place.MONITOR, past = past, issues = Checkup.of(Scene(true, saver = true, freeShare = 0.17f, load = loads.values.toList(), protected = base.keep), { p -> apps.first { it.pkg == p }.label })))
    @Test fun monitorPlaying() = shoot("monitor-jugando", base.copy(place = Place.MONITOR, past = past, live = live.copy(pilot = flying(400, 31f), room = "Cerró 3 apps y liberó 412 MB: de 1180 a 1592")))
    @Test fun monitorWithoutLink() = shoot("monitor-sin-shizuku", base.copy(place = Place.MONITOR, allowed = Allowed(xiaomi = true), vitals = Vitals(cpuMhz = Reading.measured(1804), tBattery = Reading.measured(31.2f), ramTotal = vitals.ramTotal, ramFree = vitals.ramFree, level = Reading.measured(87), hz = Reading.measured(120f), thermal = Reading.measured(ThermalLevel.NONE)), loads = emptyMap(), issues = Checkup.of(Scene(false), { it })))
    private val bench = (listOf(Profile.NONE) + Profile.MODES).foldIndexed(Bench("ej.0", 5)) { i, b, p -> b.with(Run(p.id, "$i", now + i * 900_000L, if (i == 3) 37f else 32f + i * 0.2f, 80 - i * 4)) }
    private val ranked by lazy { val d = listOf(58f, 58.6f, 59.6f, 71f, 78f).mapIndexed { i, f -> "$i" to data("$i", Profile.MAX, f, if (i == 2) emptyList() else listOf(300)).let { it.head.summary to it.track } }.toMap(); Ranking.rows(bench) { d[it] } }
    @Test fun comparison() = shoot("comparativa", base.copy(place = Place.BENCH, benches = mapOf("ej.0" to bench), ranking = ranked))
    @Test fun comparisonStart() = shoot("comparativa-vacia", base.copy(place = Place.BENCH))
    @Test fun comparisonCooling() = shoot("comparativa-enfriar", base.copy(place = Place.BENCH, benches = mapOf("ej.0" to bench.copy(runs = bench.runs.take(2))), ranking = ranked.take(2), vitals = vitals.copy(tBattery = Reading.measured(38.4f))))
    @Test fun features() = shoot("funciones", base.copy(place = Place.FEATURES, answers = mapOf(Change.SUSTAINED to (Result.ABSENT to "Xiaomi no incluye este modo en tu sistema"), Change.ANGLE to (Result.ABSENT to "Este sistema no trae ANGLE"), Change.REFRESH to (Result.REFUSED to "La pantalla sigue a 60 Hz: la decide HyperOS"), Change.FAST to (Result.DONE to "Encendido"))))
    @Test fun editor() = paparazzi.snapshot("editor-de-juego") { CompositionLocalProvider(LocalInspectionMode provides true, LocalIcons provides Icons(::icon) { icon(it) }) { HorizonTheme(calm = true) { Box(Modifier.fillMaxSize().background(Color(0xFF080405)).padding(20.dp)) { GameEditor(base, Orders.None, games[1]) } } } }
    @Test fun hud() = shoot("hud", base.copy(place = Place.HUD, settings = Settings(hud = HudConfig(items = listOf(HudItem.FPS, HudItem.GRAPH, HudItem.GPU, HudItem.TEMP, HudItem.BATTERY)))))
    @Test fun sessions() = shoot("sesiones", base.copy(place = Place.SESSIONS, opened = opened(first)))
    @Test fun compare() = shoot("comparar", base.copy(place = Place.SESSIONS, opened = opened(second), against = opened(first)))
    @Test fun noSessions() = shoot("sesiones-vacio", base.copy(place = Place.SESSIONS, heads = emptyList()))
    @Test fun lab() = shoot("laboratorio", base.copy(place = Place.LAB, lab = LabState(series = FloatArray(180) { 62f - 11f * (1 - 1f / (1 + it / 60f)) + sin(it * 0.7f) * 0.6f }, result = LabResult(LabKind.GPU, now, 180, 61.4f, 53.2f, 32.1f, 39.4f), history = listOf(LabResult(LabKind.GPU, now, 180, 61.4f, 53.2f, 32.1f, 39.4f), LabResult(LabKind.CPU, now - 90_000_000, 60, 4100f, 4010f, 31f, 34f)))))
    @Test fun systemOwes() = shoot("sistema-sin-reponer", base.copy(place = Place.SYSTEM, allowed = all.copy(link = LinkState.STOPPED, owed = true, kin = setOf(dev.absolutelr.gaming.system.Kin.OPTIMIZER))))
    @Test fun system() = shoot("sistema", base.copy(place = Place.SYSTEM, allowed = Allowed(overlay = true, usage = true, xiaomi = true, popup = null, link = LinkState.STOPPED)))

    @Test fun otherScreens() {
        for ((name, w, h, dpi) in listOf(Quad("16x9-chico", 1920, 1080, 480), Quad("tableta", 2560, 1600, 320), Quad("plegable", 2208, 1840, 420), Quad("angosto", 2400, 1080, 440), Quad("12t-pro-480", 2712, 1220, 480))) {
            paparazzi.unsafeUpdateConfig(device(w, h, dpi))
            shoot("$name-nucleo", base.copy(live = if (name == "tableta") live else null))
            shoot("$name-biblioteca", base.copy(place = Place.LIBRARY))
            shoot("$name-ai", ai(AiTab.NOW, flying(200, 31f)))
            shoot("$name-sesiones", base.copy(place = Place.SESSIONS, opened = opened(first)))
            shoot("$name-exceptions", base.copy(place = Place.MEMORY))
            shoot("$name-monitor", base.copy(place = Place.MONITOR, past = past))
        }
    }

    private data class Quad(val name: String, val w: Int, val h: Int, val dpi: Int)

    private class Example(l: Live) : Deck {
        override val live = MutableStateFlow<Live?>(l)
        override val have = MutableStateFlow(setOf(Need.NOTHING, Need.OVERLAY, Need.QUIET, Need.LINK))
        override val quiet = MutableStateFlow(true)
        override val landscape = MutableStateFlow(false)
        override val edges = MutableStateFlow(true)
        override val hud = MutableStateFlow(true)
        override val dot = MutableStateFlow(false)
        override val timer = MutableStateFlow(60)
        override val color = MutableStateFlow(ColorHelp.NONE)
        override val brightness = MutableStateFlow<Float?>(0.7f)
        override val recording = MutableStateFlow<Int?>(null)
        override val busy = MutableStateFlow(false)
        override val message = MutableStateFlow<String?>(null)
        override val sure = MutableStateFlow<Profile?>(null)
        override val closing = MutableStateFlow(false)
        override val profiles = MutableStateFlow(Profile.DEFAULTS)
        override fun toggleQuiet() = Unit
        override fun setBrightness(v: Float?) = Unit
        override fun toggleLandscape() = Unit
        override fun toggleEdges() = Unit
        override fun toggleHud() = Unit
        override fun toggleDot() = Unit
        override fun lock() = Unit
        override fun nextTimer() = Unit
        override fun nextColor() = Unit
        override fun closeCached() = Unit
        override fun shot() = Unit
        override fun record() = Unit
        override fun use(p: Profile) = Unit
        override fun aiSwitch() = Unit
        override fun aiAccept() = Unit
        override fun end() = Unit
    }

    /** The panel over something that looks like a game. */
    @Test fun panel() = paparazzi.snapshot("panel") {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            HorizonTheme(calm = true) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF7FB6E6), Color(0xFFCFE3C8), Color(0xFF4E7A3A))))) { Panel(Example(live.copy(pilot = flying(1100, 31f)))) { } }
            }
        }
    }
}
