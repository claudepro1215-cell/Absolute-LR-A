package dev.absolutelr.camera.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.camera.CameraUi
import dev.absolutelr.camera.LrMode
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.capture.Lens
import dev.absolutelr.camera.diag.Health
import dev.absolutelr.camera.diag.Perf
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import java.util.Locale

/** One group of readings. The same data draws the screen and writes the report that can be shared. */
class DiagGroup(val title: String, val rows: List<Pair<String, String>>)

private fun n(v: Float?, unit: String, digits: Int = 0) = if (v == null) "sin medir" else String.format(Locale("es", "AR"), "%.${digits}f", v) + unit

fun diagnostics(ui: CameraUi, h: Health.Now?, uiFps: Pair<Float, Float>?, lenses: List<Lens>, queue: Int, failed: Int, planLog: List<String>, motion: Boolean, focusMs: Float?, videoLog: List<String> = emptyList()): List<DiagGroup> {
    val e = ui.engine
    val l = e.lens
    return buildList {
        add(DiagGroup("Cámara activa", buildList {
            if (l == null) add("Estado" to "cerrada") else {
                add("Cámara" to "${l.id} · ${if (l.isFront) "frontal" else "trasera"} · ${l.focal35 ?: "?"} mm f/${l.aperture ?: "?"}")
                add("Nivel" to l.levelName)
                add("Combinación de flujos" to (e.plan?.label ?: "–"))
                add("Estabilizador óptico" to if (l.stabilized) "sí" else "no publicado")
                add("Enfoque" to if (l.minFocusDiopters > 0) "desde ${n(100 / l.minFocusDiopters, " cm")}, ${l.afRegions} zonas" else "fijo")
                add("Lectura ahora" to "ISO ${e.iso ?: "–"} · ${e.exposureNs?.let { ShotPlanner.label(it) } ?: "–"} · ganancia ×${n(e.boost, "", 2)} · ${e.afLabel}")
            }
        }))
        add(DiagGroup("Sensor", buildList {
            if (l != null) {
                add("RAW" to if (l.raws.isEmpty()) "no disponible para apps" else l.raws.joinToString("\n") { "${it.label} ${it.size.width}×${it.size.height} (${n(it.megapixels, " MP", 1)}), hasta ${if (it.frameNs > 0) (1e9 / it.frameNs).toInt() else "?"} fps" })
                add("En uso" to (e.raw?.let { "${it.label} · negro ${l.black.joinToString("/") { b -> b.toInt().toString() }} · blanco ${l.white}" } ?: "–"))
                add("JPEG máximo del sistema" to (l.jpegSize?.let { "${it.width}×${it.height}" } ?: "–"))
                add("Ultra alta resolución (Android 12)" to if (l.ultraHighResolution) "publicada" else "no publicada")
                add("50 MP nativo" to (ui.native50?.label ?: if (ui.explored) "no conseguido" else "sin comprobar"))
                add("200 MP nativo" to (ui.native200?.label ?: if (ui.explored) "no conseguido" else "sin comprobar"))
                add("ISO" to "${l.isoRange.first}–${l.isoRange.last}")
                add("Tiempo máximo" to n(l.exposureRange.last / 1e9f, " s", 1))
            }
            for (o in lenses.filter { it !== l }) add("Otra cámara (${o.id})" to "${if (o.isFront) "frontal" else "trasera"} ${o.focal35 ?: "?"} mm · ${o.raws.firstOrNull()?.let { "RAW ${n(it.megapixels, " MP", 1)}" } ?: "sin RAW"}")
        }))
        add(DiagGroup("Visor", listOf(
            "Cámara" to (e.fps?.let { "${n(it.fps, " fps", 1)} (pedido ${e.fpsTarget ?: "–"})" } ?: "sin datos"),
            "Cuadros perdidos" to (e.fps?.let { "${it.dropped} de ${it.frames}" } ?: "–"),
            "Peor intervalo" to n(e.fps?.worstMs, " ms", 1),
            "Pantalla" to (uiFps?.let { "${n(it.first, " Hz")} · ${n(it.second, " % de cuadros tardíos", 1)}" } ?: "sin datos"),
            "Tamaño" to (l?.viewfinder?.let { "${it.width}×${it.height}" } ?: "–"),
        )))
        add(DiagGroup("Modo automático", listOf(
            "Lo que ve ahora" to (ui.situation?.label ?: if (ui.mode == LrMode.PHOTO) "Luz suficiente: el instante del toque" else "–"),
            "Luz de la escena" to if (e.iso == null) "–" else "${n(ShotPlanner.ev100(e.need, l?.aperture ?: 1.8f), " EV", 1)} (ISO·s ${n(e.need.toFloat(), "", 1)})",
            "Tiempo de la foto" to if (ui.holdS > 0) n(ui.holdS, " s", 1) else "instantánea",
            "Colores de la última foto" to (ui.colour ?: "todavía no hay"),
        )))
        add(DiagGroup("Captura", listOf(
            "Últimos RAW en memoria" to if (e.ringOn) "${e.ringReady} cuadros (el disparo usa los más cercanos al toque)" else "no se guardan",
            "Instante de la foto respecto del toque" to n(Perf.lagMs.median, " ms"),
            "Toque → cámara libre" to n(Perf.shotMs.median, " ms"),
            "Enfoque al tocar" to n(focusMs, " ms"),
            "HDR" to if (l?.manualSensor == true) "tomas con exposición propia" else "sin control manual",
            "Giroscopio" to if (motion) "sí, mide el pulso" else "no hay",
        )))
        ui.videoModes?.let { v -> add(DiagGroup("Video (cámara ${v.cameraId})", v.describe() + listOfNotNull(ui.video.measuredFps?.let { "Medido en el visor" to n(it, " fps", 1) }, ui.video.path?.let { "Conexión con la cámara" to it }, ui.video.lastTake?.let { "Último video" to it }) + videoLog.distinct().takeLast(5).map { "Rechazado" to it })) }
        add(DiagGroup("Revelado", listOf(
            "En cola" to "$queue" + if (failed > 0) " · $failed sin terminar" else "",
            "Tiempo del motor" to n(Perf.developMs.median, " ms"),
            "Abrir la app → visor" to n(Perf.coldStartMs?.toFloat(), " ms"),
            "Abrir la cámara" to n(Perf.openMs.median, " ms"),
            "Cambiar a video u otra cámara" to n(Perf.switchMs.median, " ms"),
        )))
        add(DiagGroup("Aceleración", listOf(
            "Motor RAW" to "CPU, ${runCatching { dev.absolutelr.camera.process.FusionNative.cores() }.getOrDefault(0)} núcleos con NEON",
            "Redes neuronales" to "ninguna: la foto sale solo de lo que captó el sensor",
            "Codificador de Live" to if (l?.liveSize != null) "H.264 ${l.liveSize.width}×${l.liveSize.height}" + (e.liveCodec?.let { " · $it" } ?: "") else "no disponible",
        )))
        if (h != null) add(DiagGroup("Memoria y temperatura", listOf(
            "Memoria de la app" to "${h.pssMb} MB",
            "Libre en el teléfono" to "${h.availableMb} MB",
            "CPU de la app" to n(h.cpuPct, " % de un núcleo"),
            "Temperatura de la batería" to n(h.batteryC, " °C", 1),
            "Estado térmico" to h.thermalLabel + (h.headroom?.let { " · margen ${n(it, "", 2)}" } ?: ""),
            "Corriente" to (h.currentMa?.let { "$it mA" } ?: "no publicada"),
        )))
        if (planLog.isNotEmpty()) add(DiagGroup("Combinaciones rechazadas", planLog.distinct().takeLast(6).map { it.substringBefore(':') to it.substringAfter(':').trim() }))
    }
}

fun report(groups: List<DiagGroup>, head: String): String = buildString {
    append(head).append('\n')
    for (g in groups) { append("\n— ").append(g.title).append(" —\n"); for ((k, v) in g.rows) append(k).append(": ").append(v.replace("\n", " | ")).append('\n') }
}

@Composable
fun DiagnosticsScreen(
    groups: List<DiagGroup>, failed: Int, sample: Boolean, onSample: (Boolean) -> Unit, onExplorer: () -> Unit, onBench: () -> Unit, onShare: () -> Unit, onRetry: () -> Unit, onDiscard: () -> Unit, onBack: () -> Unit, onDuel: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Hole.Void)) {
        PageHeader("Diagnóstico", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LrText("Todo lo que ves acá se lee del sistema o se mide en este teléfono. Lo que no se midió lo dice.", style = Lr.type.label, color = Lr.colors.textTertiary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LrButton("Explorar sensor", onExplorer, Modifier.weight(1f))
                LrButton("Medir todo", onBench, Modifier.weight(1f))
            }
            LrButton("Comparar con ${PhoneCamera.brand}", onDuel, Modifier.fillMaxWidth())
            LrSwitchRow("Guardar RAW y etapas del revelado", sample, onSample, detail = "Cada foto deja además, en Descargas › LR Camera, el centro de todos sus cuadros del sensor y una imagen de cada etapa del revelado, del RAW a la foto (unos 25 MB). Sirve para estudiar una foto que salió mal. Se apaga al cerrar la app")
            if (failed > 0) Panel {
                LrText("$failed ${if (failed == 1) "foto no se pudo" else "fotos no se pudieron"} revelar. Su RAW está a salvo.", style = Lr.type.label)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { LrButton("Reintentar", onRetry); LrButton("Descartar", onDiscard, style = LrButtonStyle.Quiet) }
            }
            for (g in groups) Panel {
                SmallTitle(g.title)
                Spacer(Modifier.height(6.dp))
                for ((k, v) in g.rows) Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    LrText(k, Modifier.weight(0.44f), style = Lr.type.label, color = Lr.colors.textSecondary)
                    LrText(v, Modifier.weight(0.56f).padding(start = 10.dp), style = Lr.type.label.copy(fontFeatureSettings = "tnum"), color = Hole.Cold)
                }
            }
            LrButton("Compartir informe completo", onShare, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(LrShapes.medium).background(Hole.Graphite).border(1.dp, Color(0x1AF1F5F8), LrShapes.medium).padding(14.dp), content = content)

/** A long task that writes a report: the sensor explorer and the benchmark share this page. */
@Composable
fun TaskScreen(
    title: String, intro: String, running: Boolean, line: String, report: String?, startLabel: String, onStart: () -> Unit, onShare: () -> Unit, onBack: () -> Unit,
    option: Pair<String, String>? = null, optionOn: Boolean = false, onOption: (Boolean) -> Unit = {},
) {
    BackHandler { if (!running) onBack() }
    Column(Modifier.fillMaxSize().background(Hole.Void)) {
        PageHeader(title, { if (!running) onBack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LrText(intro, style = Lr.type.label, color = Lr.colors.textSecondary)
            if (option != null && !running) LrSwitchRow(option.first, optionOn, onOption, detail = option.second)
            if (running) Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ProgressHole({ null }, size = 120.dp)
                Spacer(Modifier.height(10.dp))
                LrText(line, style = Lr.type.label, color = Hole.Cold)
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LrButton(if (report == null) startLabel else "Repetir", onStart, style = if (report == null) LrButtonStyle.Primary else LrButtonStyle.Secondary)
                if (report != null) LrButton("Compartir", onShare, style = LrButtonStyle.Primary)
            }
            if (report != null && !running) Box(Modifier.fillMaxWidth().clip(LrShapes.medium).background(Hole.Graphite).padding(12.dp)) {
                SelectionContainer { LrText(report, style = Lr.type.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, lineHeight = 15.sp), color = Lr.colors.textSecondary) }
            }
        }
    }
}
