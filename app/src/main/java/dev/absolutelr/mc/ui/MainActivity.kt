package dev.absolutelr.mc.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.mc.App
import dev.absolutelr.mc.BuildConfig
import dev.absolutelr.mc.DiagnosticsProvider
import dev.absolutelr.mc.core.Comparison
import dev.absolutelr.mc.core.Instance
import dev.absolutelr.mc.core.JvmPolicy
import dev.absolutelr.mc.core.JvmProfile
import dev.absolutelr.mc.core.LaunchPlanner
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Renderer
import dev.absolutelr.mc.core.SessionReport
import dev.absolutelr.mc.core.SurfaceMode
import dev.absolutelr.mc.core.Verdict
import dev.absolutelr.mc.core.VulkanDriver
import dev.absolutelr.mc.core.VulkanNeeds
import dev.absolutelr.mc.describe
import dev.absolutelr.mc.game.GameActivity

private enum class Screen { PLAY, NEW, INSTANCE, MEASURE, ACCOUNT }

class MainActivity : ComponentActivity() {
    private val launcher by lazy { Launcher.get(this) }
    private var leavingToPlay = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Ink.space.toArgb()), SystemBarStyle.dark(Ink.space.toArgb()))
        setContent { Root(launcher, ::play) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent) }

    override fun onResume() {
        super.onResume()
        leavingToPlay = false
        launcher.sessionEnded(intent.getStringExtra(ENDED_SESSION))
        launcher.refresh()
    }

    private fun play() = launcher.play { instance, session ->
        leavingToPlay = true
        startActivity(GameActivity.intent(this, instance.id, session))
        @Suppress("DEPRECATION") overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    /** The interface is not on screen while playing: its memory is worth more to the game. Android rebuilds it on return. */
    override fun onStop() {
        super.onStop()
        if (leavingToPlay && App.get(this).settings.load().closeWhilePlaying) window.decorView.postDelayed({ if (leavingToPlay) Process.killProcess(Process.myPid()) }, 800)
    }

    companion object { const val ENDED_SESSION = "ended" }
}

@Composable
private fun Root(launcher: Launcher, play: () -> Unit) {
    val s by launcher.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.PLAY) }
    val activity = LocalContext.current as ComponentActivity
    LaunchedEffect(s.work != null) {
        // Downloads stop if the phone sleeps.
        if (s.work != null) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    BackHandler(screen != Screen.PLAY) { screen = Screen.PLAY }
    Box(Modifier.fillMaxSize().background(Ink.space)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 1100.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
                Tab("Jugar", screen == Screen.PLAY) { screen = Screen.PLAY }
                Tab("Rendimiento", screen == Screen.MEASURE) { screen = Screen.MEASURE }
                Tab("Cuenta", screen == Screen.ACCOUNT) { screen = Screen.ACCOUNT }
            }
            AnimatedContent(
                screen, Modifier.weight(1f).widthIn(max = 1100.dp).fillMaxWidth(),
                transitionSpec = { (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 40 }) togetherWith fadeOut(tween(90)) }, label = "screen",
            ) { now ->
                when (now) {
                    Screen.PLAY -> PlayScreen(s, launcher, play, { screen = Screen.NEW }, { screen = Screen.INSTANCE }, { screen = Screen.MEASURE })
                    Screen.NEW -> NewScreen(s, launcher) { screen = Screen.PLAY }
                    Screen.INSTANCE -> s.selected?.let { InstanceScreen(s, it, launcher) { screen = Screen.PLAY } }
                    Screen.MEASURE -> MeasureScreen(s, launcher)
                    Screen.ACCOUNT -> AccountScreen(s, launcher)
                }
            }
        }
        Messages(s, launcher, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Tab(label: String, on: Boolean, onClick: () -> Unit) =
    Txt(label, Type.strong, if (on) Ink.text else Ink.faint, Modifier.press(onClick = onClick).padding(vertical = 8.dp), lines = 1)

@Composable
private fun Messages(s: State, launcher: Launcher, modifier: Modifier) {
    AnimatedVisibility(s.error != null || s.notice != null || s.ending != null, modifier, fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 6 }, fadeOut(tween(120))) {
        val context = LocalContext.current
        Card(Modifier.safeDrawingPadding().padding(16.dp).widthIn(max = 620.dp)) {
            s.ending?.let { e ->
                val first = e.diagnoses.firstOrNull()
                Txt(first?.title ?: "El juego se cerró (código ${e.session.meta.exitCode ?: "desconocido"})", Type.title)
                Txt(first?.advice ?: "El registro no muestra una causa conocida. Exportá el diagnóstico para revisarlo.", color = Ink.soft)
                if (e.shadersOff) Txt("Dejé el pack de shaders apagado para que puedas volver a entrar.", color = Ink.warn)
                first?.evidence?.let { Txt(it, Type.small, Ink.faint, lines = 4) }
                Gap(6.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Exportar diagnóstico") { context.startActivity(DiagnosticsProvider.share(context, e.session.meta.id)) }
                    Btn("Cerrar", onClick = launcher::dismiss)
                }
                return@Card
            }
            Txt(s.error ?: s.notice.orEmpty(), color = if (s.error != null) Ink.bad else Ink.text)
            Btn("Entendido", onClick = launcher::dismiss)
        }
    }
}

// ---- Play ----

@Composable
private fun PlayScreen(s: State, launcher: Launcher, play: () -> Unit, new: () -> Unit, settings: () -> Unit, measure: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth > 720.dp
    val i = s.selected
    val hero = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 14.dp)) {
            // The light fades out inside its own space, so scrolling never shows an edge.
            Canvas(Modifier.fillMaxWidth().height(if (wide) 104.dp else 200.dp)) { block(Offset(size.height * 0.4f, size.height * 0.5f), size.height * (if (wide) 0.34f else 0.3f)) }
            Txt(i?.name ?: "Minecraft Java Edition en tu teléfono", if (wide) Type.hero.copy(fontSize = 32.sp, lineHeight = 36.sp) else Type.hero, lines = 2)
            Txt(i?.describe() ?: "Creá una instancia para empezar. El juego se baja de los servidores de Mojang.", color = Ink.soft)
            when {
                i == null -> PlayButton("Crear instancia", s.work, Modifier.fillMaxWidth()) { if (s.work != null) launcher.cancel() else new() }
                s.work != null -> PlayButton("", s.work, Modifier.fillMaxWidth(), launcher::cancel)
                !s.installed -> PlayButton("Instalar", null, Modifier.fillMaxWidth()) { launcher.installSelected() }
                else -> PlayButton(if (s.player == null) "Jugar la demo" else "Jugar", null, Modifier.fillMaxWidth(), play)
            }
            if (i != null && s.player == null) Txt("Sin cuenta se abre la demo oficial de Mojang. Para el juego completo, entrá con la cuenta que lo compró.", Type.small, Ink.faint)
        }
    }
    val rest = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (i != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Ajustes de la instancia", onClick = settings); Btn("Nueva", onClick = new) }
            s.sessions.firstOrNull { it.meta.instance.id == i?.id && it.frames != null }?.let { r ->
                Card(onClick = measure) {
                    Txt("Última sesión", Type.small, Ink.faint)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Figure("%.0f".format(r.frames!!.averageFps), "FPS promedio", Modifier.weight(1f))
                        Figure("%.0f".format(r.frames!!.low1Fps), "FPS en el 1 % más lento", Modifier.weight(1f))
                        Figure(r.peakMemoryMb?.let { "%.1f".format(it / 1024.0) } ?: "–", "GB de memoria", Modifier.weight(1f))
                    }
                }
            }
            for (other in s.instances.filter { it.id != i?.id }) Card(onClick = { launcher.select(other) }) {
                Txt(other.name, Type.strong)
                Txt(other.describe(), Type.small, Ink.soft)
            }
        }
    }
    if (wide) Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(36.dp)) { hero(Modifier.weight(1f)); rest(Modifier.weight(1f)) }
    else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(20.dp)) { hero(Modifier.fillMaxWidth()); rest(Modifier.fillMaxWidth()) }
}

// ---- New instance ----

@Composable
private fun NewScreen(s: State, launcher: Launcher, done: () -> Unit) {
    LaunchedEffect(Unit) { launcher.loadVersions() }
    var version by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var fabric by rememberSaveable { mutableStateOf(false) }
    var pack by rememberSaveable { mutableStateOf(false) }
    val all = s.manifest?.versions.orEmpty()
    val shown = remember(all, s.settings.showSnapshots) { all.filter { it.type == "release" || (s.settings.showSnapshots && it.type == "snapshot") } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Txt("Nueva instancia", Type.title)
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.navy).padding(16.dp)) {
                        if (name.isEmpty()) Txt(version?.let { "Minecraft $it" } ?: "Nombre", color = Ink.faint)
                        BasicTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), textStyle = Type.body.copy(color = Ink.text), singleLine = true, cursorBrush = SolidColor(Ink.glow))
                    }
                    Choice("Mods", listOf(false to "Sin mods", true to "Fabric"), fabric, if (fabric) "Fabric carga mods como Sodium e Iris. Forge y NeoForge todavía no están." else "El juego tal como lo publica Mojang.") { fabric = it; if (!it) pack = false }
                    if (fabric) Choice("Sodium e Iris", listOf(false to "No", true to "Instalar"), pack, "Se bajan de Modrinth para esta versión. Iris permite usar shaders.") { pack = it }
                    Choice("Versiones", listOf(false to "Finales", true to "También snapshots"), s.settings.showSnapshots) { launcher.change(s.settings.copy(showSnapshots = it)) }
                }
            }
            items(shown, key = { it.id }) { v ->
                Card(onClick = { version = v.id }, selected = v.id == version) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(v.id, Type.strong, modifier = Modifier.weight(1f))
                        Txt(v.releaseTime.take(10), Type.small, Ink.faint)
                    }
                }
            }
        }
        // Always in sight: the list is long and the choice is made far from the top.
        PlayButton(version?.let { "Crear con la $it" } ?: "Elegí una versión", s.work, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
            if (s.work != null) launcher.cancel() else version?.let { launcher.create(name.ifBlank { "Minecraft $it" }, it, fabric, pack, done) }
        }
    }
}

// ---- Instance settings ----

private val rendererNames = mapOf(
    null to "Automático", Renderer.VULKAN to "Vulkan del juego", Renderer.MOBILEGLUES to "MobileGlues", Renderer.ZINK to "Zink", Renderer.NG_GL4ES to "NG-GL4ES", Renderer.GL4ES to "GL4ES",
)

private fun rendererNote(r: Renderer?, version: String) = when (r) {
    null -> "Usa " + rendererNames[LaunchPlanner.defaultRenderer(version, true)] + " en esta versión."
    Renderer.VULKAN -> "Sin traducción. Existe desde la 26.2."
    Renderer.MOBILEGLUES -> "Traduce OpenGL a OpenGL ES."
    Renderer.ZINK -> "Traduce OpenGL a Vulkan."
    Renderer.NG_GL4ES -> "Traduce OpenGL a OpenGL ES. Otra implementación, por si MobileGlues falla."
    Renderer.GL4ES -> "Para versiones viejas, hasta la 1.16."
}

@Composable
private fun InstanceScreen(s: State, i: Instance, launcher: Launcher, done: () -> Unit) {
    var folder by remember { mutableStateOf("mods") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> -> if (uris.isNotEmpty()) launcher.import(i, folder, uris) }
    fun pick(where: String) { folder = where; picker.launch(arrayOf("*/*")) }
    var sure by remember { mutableStateOf(false) }
    val heap = i.heapMb ?: launcher.suggestedHeap(i)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(26.dp)) {
        Column { Txt(i.name, Type.title); Txt(i.describe(), color = Ink.soft) }

        val renderers = rendererNames.keys.filter { it != Renderer.VULKAN || LaunchPlanner.hasVulkan(i.gameVersion) }
        Choice("Renderizador", renderers.map { it to rendererNames.getValue(it) }, i.renderer, rendererNote(i.renderer, i.gameVersion)) { launcher.change(i.copy(renderer = it)) }
        Choice("Driver Vulkan", listOf(VulkanDriver.SYSTEM to "Del teléfono", VulkanDriver.TURNIP to "Turnip"), i.driver, "Turnip es el driver abierto para GPU Adreno. Conviene probarlo si un shader cierra el juego.") { launcher.change(i.copy(driver = it)) }
        Stepper("Resolución", "${i.scalePercent} %", "100 % es la de la pantalla.", { launcher.change(i.copy(scalePercent = (i.scalePercent - 5).coerceAtLeast(40))) }, { launcher.change(i.copy(scalePercent = (i.scalePercent + 5).coerceAtMost(100))) })
        Stepper(
            "Memoria de Java", "$heap MB", if (i.heapMb == null) "Calculada para este teléfono. Más no es más rápido: le saca lugar al driver." else "Elegida por vos. La sugerida es ${launcher.suggestedHeap(i)} MB.",
            { launcher.change(i.copy(heapMb = (heap - 256).coerceAtLeast(768))) }, { launcher.change(i.copy(heapMb = (heap + 256).coerceAtMost(6144))) },
        )
        if (i.heapMb != null) Btn("Volver a la sugerida") { launcher.change(i.copy(heapMb = null)) }

        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column { Txt("En prueba", Type.title); Txt("Cambios que todavía no demostraron ser mejores en tu teléfono. Jugá tres sesiones con cada opción y comparalas en Rendimiento.", Type.small, Ink.soft) }
            Choice("Salida de imagen", listOf(SurfaceMode.TEXTURE to "De referencia", SurfaceMode.SURFACE to "Directa"), i.surface, if (i.surface == SurfaceMode.SURFACE) "El cuadro va directo a la pantalla, sin pasar por el dibujo de Android." else "La que usa Fold Craft Launcher.") { launcher.change(i.copy(surface = it)) }
            Choice(
                "Java", listOf(JvmProfile.REFERENCE to "De referencia", JvmProfile.LOW_PAUSE to "Pausas cortas"), i.jvm,
                when (i.jvm) {
                    JvmProfile.REFERENCE -> "Los valores propios de Java."
                    JvmProfile.LOW_PAUSE -> "Recolector ZGC: menos tirones a cambio de más CPU. Desde la 1.20.5."
                },
            ) { launcher.change(i.copy(jvm = it)) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Txt("Contenido", Type.title)
            if (i.loader == Loader.FABRIC) {
                Btn("Instalar o actualizar Sodium e Iris", Modifier.fillMaxWidth()) { launcher.addPerformancePackToSelected() }
                Btn("Agregar mods", Modifier.fillMaxWidth()) { pick("mods") }
                Btn("Agregar shaders", Modifier.fillMaxWidth()) { pick("shaderpacks") }
            }
            Btn("Agregar resource packs", Modifier.fillMaxWidth()) { pick("resourcepacks") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Revisar y reparar archivos", Modifier.fillMaxWidth()) { launcher.installSelected(repair = true) }
            Btn(if (sure) "Tocá otra vez para borrar la instancia y sus mundos" else "Borrar instancia", Modifier.fillMaxWidth(), Tone.DANGER) { if (sure) { launcher.delete(i); done() } else sure = true }
        }
        s.work?.let { PlayButton("", it, Modifier.fillMaxWidth(), launcher::cancel) }
    }
}

// ---- Measurements ----

/** What tells two groups of sessions apart: the settings that can change the speed. */
private fun SessionReport.setup(): String = with(meta) {
    listOfNotNull(
        rendererNames[renderer] + if (renderer == Renderer.VULKAN && graphics?.startsWith("OpenGL") == true) " → el juego pasó a OpenGL" else "", if (instance.driver == VulkanDriver.TURNIP) "Turnip" else null, "$width×$height", "$heapMb MB",
        if (instance.surface == SurfaceMode.SURFACE) "salida directa" else null,
        when (instance.jvm) { JvmProfile.REFERENCE -> null; JvmProfile.LOW_PAUSE -> "pausas cortas" },
        packs.firstOrNull { it.startsWith("shader: ") }?.removePrefix("shader: ")?.let { if (shaderProblem != null) "$it (Iris lo apagó)" else it },
    ).joinToString(" · ")
}

@Composable
private fun MeasureScreen(s: State, launcher: Launcher) {
    val context = LocalContext.current
    var before by rememberSaveable { mutableStateOf<String?>(null) }
    var after by rememberSaveable { mutableStateOf<String?>(null) }
    val valid = s.sessions.filter { it.frames != null }
    val groups = valid.groupBy { it.meta.instance.versionId + "\n" + it.setup() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Txt("Teléfono", Type.title)
                Txt(launcher.deviceSummary(), color = Ink.soft)
                val v = s.vulkan
                if (v == null) Btn("Consultar los drivers Vulkan", enabled = s.work == null, onClick = launcher::askDrivers)
                else for ((turnip, info) in v) {
                    val missing = info?.let { VulkanNeeds.missing(it, s.selected?.gameVersion ?: "26.4") }
                    Card {
                        Txt(if (turnip) "Turnip" else "Driver del teléfono", Type.strong)
                        Txt(
                            when {
                                info == null -> "No respondió: no se puede usar en este teléfono."
                                missing!!.isEmpty() -> "Vulkan ${info.version}. Declara todo lo que pide el juego; falta probarlo jugando."
                                else -> "Vulkan ${info.version}. Le falta: ${missing.joinToString()}."
                            },
                            Type.small, if (missing != null && missing.isEmpty()) Ink.good else Ink.warn,
                        )
                    }
                }
                Gap(8.dp)
                Txt("Comparar", Type.title)
                Txt(
                    if (groups.size < 2) "Acá se comparan dos configuraciones con sesiones reales. Jugá al menos tres con cada una, en el mismo mundo y empezando con el teléfono a temperatura parecida."
                    else "Tocá la configuración de antes y después la nueva.",
                    Type.small, Ink.soft,
                )
            }
        }
        items(groups.entries.toList(), key = { "g" + it.key }) { (key, list) ->
            Card(onClick = { if (before == null || after != null) { before = key; after = null } else if (key != before) after = key }, selected = key == before || key == after) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(key.substringBefore('\n'), Type.strong)
                        Txt(key.substringAfter('\n'), Type.small, Ink.soft)
                        Txt(if (list.size == 1) "1 sesión" else "${list.size} sesiones", Type.small, Ink.faint)
                    }
                    if (key == before) Txt("Antes", Type.small, Ink.glow) else if (key == after) Txt("Después", Type.small, Ink.glow)
                }
            }
        }
        val a = groups[before]; val b = groups[after]
        if (a != null && b != null) item { Result(Comparison(a, b)) }
        item { Column { Gap(8.dp); Txt("Sesiones", Type.title); if (s.sessions.isEmpty()) Txt("Todavía no hay ninguna.", color = Ink.soft) } }
        items(s.sessions, key = { it.meta.id }) { r -> SessionCard(r) { context.startActivity(DiagnosticsProvider.share(context, r.meta.id)) } }
        item { Txt("Absolute LR ${BuildConfig.VERSION_NAME} · ${BuildConfig.COMMIT.take(7)}", Type.small, Ink.faint) }
    }
}

@Composable
private fun Result(c: Comparison) = Card {
    Txt(
        when {
            c.problems.isNotEmpty() -> "No se pueden comparar: cambia ${c.problems.joinToString()}"
            !c.enough -> "Faltan sesiones: hacen falta tres de cada lado para distinguir una mejora de la casualidad"
            c.worthKeeping -> "Conviene la nueva"
            c.lines.any { it.verdict == Verdict.WORSE } -> "No conviene: algo empeoró"
            else -> "Sin diferencia comprobable"
        },
        Type.strong, if (c.problems.isEmpty() && c.enough && c.worthKeeping) Ink.good else Ink.warn,
    )
    for (l in c.lines) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        fun n(x: Double) = if (x >= 100) "%.0f".format(x) else "%.1f".format(x)
        Txt(l.name, Type.small, Ink.soft, Modifier.weight(1.4f))
        Txt(n(l.before), Type.small, modifier = Modifier.weight(0.7f))
        Txt((n(l.after) + " " + l.unit).trim(), Type.small, when (l.verdict) { Verdict.BETTER -> Ink.good; Verdict.WORSE -> Ink.bad; else -> Ink.text }, Modifier.weight(1f))
    }
}

@Composable
private fun SessionCard(r: SessionReport, export: () -> Unit) {
    var open by rememberSaveable(r.meta.id) { mutableStateOf(false) }
    Card(onClick = { open = !open }) {
        val f = r.frames
        Txt(java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(java.util.Date(r.meta.startedAt)) + " · " + r.meta.instance.name, Type.strong)
        Txt(r.setup(), Type.small, Ink.soft)
        if (f == null) Txt("Muy corta para medir.", Type.small, Ink.faint)
        else Txt("%.0f FPS · 1 %% más lento %.0f · 0,1 %% más lento %.0f · %d tirones en %.0f min".format(f.averageFps, f.low1Fps, f.low01Fps, f.stutters, f.seconds / 60), Type.small)
        if (open) {
            fun ms(k: String) = r.meta.milestones[k]?.let { "%.1f s".format(it / 1000.0) } ?: "sin dato"
            val rows = buildList {
                add("Hasta el primer cuadro" to ms("firstFrame"))
                add("Hasta cargar los recursos" to ms("resourcesLoaded"))
                if (f != null) { add("Cuadro típico, p95 y p99" to "%.1f / %.1f / %.1f ms".format(f.medianMs, f.p95Ms, f.p99Ms)); add("Peor cuadro" to "%.0f ms".format(f.worstMs)) }
                add("Pausas de Java" to (r.gc?.let { "%d, la peor de %.1f ms".format(it.pauses, it.worstMs) } ?: "sin dato"))
                add("Memoria máxima" to (r.peakMemoryMb?.let { "$it MB" } ?: "sin dato"))
                add("CPU promedio" to (r.averageCpuPercent?.let { "%.0f %% de un núcleo".format(it) } ?: "sin dato"))
                add("Batería al empezar y al terminar" to if (r.startBatteryC != null && r.endBatteryC != null) "%.1f → %.1f °C".format(r.startBatteryC, r.endBatteryC) else "sin dato")
                add("Ritmo al final frente al principio" to (r.sustained?.let { "%.0f %%".format(it * 100) } ?: "sesión de menos de 5 min"))
            }
            for ((k, v) in rows) Row { Txt(k, Type.small, Ink.faint, Modifier.weight(1f)); Txt(v, Type.small) }
            Btn("Exportar diagnóstico", onClick = export)
        }
    }
}

// ---- Account ----

@Composable
private fun AccountScreen(s: State, launcher: Launcher) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(18.dp)) {
        Txt("Cuenta de Minecraft", Type.title)
        val code = s.signIn
        when {
            s.player != null -> {
                Txt("Entraste como ${s.player}.")
                Btn("Cerrar sesión", tone = Tone.DANGER, onClick = launcher::signOut)
            }
            code != null -> {
                Txt("Escribí este código en la página de Microsoft:", color = Ink.soft)
                Txt(code.userCode, Type.hero, Ink.glow)
                Btn("Abrir la página", tone = Tone.MAIN) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.page))) }
                Btn("Cancelar", onClick = launcher::cancel)
            }
            launcher.canSignIn -> {
                Txt("Entrás en la página de Microsoft. Esta app nunca ve tu contraseña: recibe un permiso, que se guarda cifrado en el teléfono.", color = Ink.soft)
                Btn("Entrar con Microsoft", tone = Tone.MAIN, enabled = s.work == null, onClick = launcher::signIn)
            }
            else -> {
                Txt("Esta compilación todavía no puede iniciar sesión.", color = Ink.warn)
                Txt("Falta registrar Absolute LR en Microsoft y que Mojang apruebe la app. Mientras tanto se puede jugar la demo oficial.", color = Ink.soft)
            }
        }
        Gap(8.dp)
        Txt("Al jugar", Type.title)
        Choice("Cerrar el launcher mientras jugás", listOf(true to "Sí", false to "No"), s.settings.closeWhilePlaying, "Le devuelve su memoria al juego.") { launcher.change(s.settings.copy(closeWhilePlaying = it)) }
        Stepper("Sensibilidad de la vista", "${s.settings.lookSensitivity} %", "", { launcher.change(s.settings.copy(lookSensitivity = (s.settings.lookSensitivity - 10).coerceAtLeast(20))) }, { launcher.change(s.settings.copy(lookSensitivity = (s.settings.lookSensitivity + 10).coerceAtMost(300))) })
        Stepper("Opacidad de los controles", "${s.settings.controlsOpacity} %", "", { launcher.change(s.settings.copy(controlsOpacity = (s.settings.controlsOpacity - 5).coerceAtLeast(10))) }, { launcher.change(s.settings.copy(controlsOpacity = (s.settings.controlsOpacity + 5).coerceAtMost(100))) })
        Txt("Absolute LR no es un producto oficial de Minecraft y no está aprobado por Mojang ni Microsoft. El motor es de Fold Craft Launcher y Amethyst; el código es GPL-3.0.", Type.small, Ink.faint)
    }
}
