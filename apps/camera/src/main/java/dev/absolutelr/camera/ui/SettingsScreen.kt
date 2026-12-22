package dev.absolutelr.camera.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.absolutelr.camera.CameraUi
import dev.absolutelr.camera.ai.NeuralEngine
import dev.absolutelr.camera.store.AiMode
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.Look
import dev.absolutelr.camera.store.PhotoAspect
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.store.PhotoEngine
import dev.absolutelr.camera.store.Profile
import dev.absolutelr.camera.store.VideoSize
import dev.absolutelr.camera.store.ViewfinderPriority
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import java.util.Locale
import kotlin.math.roundToInt

enum class Section(val title: String, val icon: ImageVector) {
    PHOTO("Fotografía", LrIcons.Camera), RESOLUTION("Resolución", LrIcons.Grid), PROCESSING("Procesamiento", LrIcons.Sliders), AI("Inteligencia artificial", LrIcons.Chip),
    COLOR("Color", LrIcons.Image), HDR("HDR", LrIcons.Display), NIGHT("Noche", LrIcons.Alarm), LIVE("Live Photos", LrIcons.Play), VIDEO("Video", LrIcons.Video),
    PERFORMANCE("Rendimiento", LrIcons.Pulse), INTERFACE("Interfaz", LrIcons.GridLines), DIAGNOSTICS("Diagnóstico", LrIcons.Info)
}

/** What a section says about itself in the list: its current value, not a description. */
fun summary(s: Section, set: CameraSettings, ui: CameraUi): String = when (s) {
    Section.PHOTO -> "${set.aspect.label} · JPEG ${set.jpegQuality} %" + if (set.ultraHdr) " · Ultra HDR" else ""
    Section.RESOLUTION -> (ui.engine.raw?.let { mp(it.megapixels) + " por cuadro" } ?: "Según la cámara") + if (ui.native200 != null) " · 200 MP comprobados" else if (ui.explored) " · 200 MP no disponible" else " · 200 MP sin comprobar"
    Section.PROCESSING -> if (set.engine != PhotoEngine.LR) set.engine.label else "${set.engine.label} · ${set.profile.label}" + if (set.profileEdited) " con cambios" else ""
    Section.AI -> set.ai.label
    Section.COLOR -> set.look.label
    Section.HDR -> "${(set.hdr * 100).roundToInt()} %" + if (set.hdrBrackets) " · tomas cortas" else ""
    Section.NIGHT -> "Hasta ${set.nightMaxSeconds} s"
    Section.LIVE -> "${set.liveSeconds} s de movimiento"
    Section.VIDEO -> "${set.videoSize.label} · ${set.videoFps} fps" + if (set.videoHdr) " · HDR" else ""
    Section.PERFORMANCE -> "Visor: ${set.viewfinder.label}"
    Section.INTERFACE -> listOfNotNull("cuadrícula".takeIf { set.grid }, "nivel".takeIf { set.level }, "vibración".takeIf { set.haptics }).joinToString(" · ").ifEmpty { "Mínima" }
    Section.DIAGNOSTICS -> "Cámara, sensor, tiempos y temperatura"
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 38.dp, bottom = 10.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        OrbButton(LrIcons.ChevronLeft, "Volver", onBack, size = 42.dp)
        LrText(title, Modifier.padding(start = 14.dp).weight(1f), style = Lr.type.title, maxLines = 1)
        trailing()
    }
}

@Composable
fun SettingsScreen(
    set: CameraSettings, ui: CameraUi, neural: NeuralEngine.Report?, measuring: Boolean, onChange: ((CameraSettings) -> CameraSettings) -> Unit, onReopen: () -> Unit,
    onMeasureAi: () -> Unit, onIntro: () -> Unit, onDiagnostics: () -> Unit, onExplore: () -> Unit, onBack: () -> Unit, start: Section? = null,
) {
    var open by remember { mutableStateOf(start) }
    BackHandler { if (open != null) open = null else onBack() }
    Box(Modifier.fillMaxSize().background(Hole.Void)) {
        AnimatedContent(
            open, label = "settings",
            transitionSpec = {
                val d = if (targetState != null) 1 else -1
                (slideInHorizontally(spring(0.92f, 520f)) { it / 5 * d } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(tween(180)) { -it / 8 * d } + fadeOut(tween(110)))
            },
        ) { s ->
            Column(Modifier.fillMaxSize()) {
                PageHeader(s?.title ?: "Ajustes", { if (s != null) open = null else onBack() })
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
                    if (s == null) for (x in Section.entries) SectionRow(x, summary(x, set, ui)) { if (x == Section.DIAGNOSTICS) onDiagnostics() else open = x }
                    else Page(s, set, ui, neural, measuring, onChange, onReopen, onMeasureAi, onIntro, onExplore)
                }
            }
        }
    }
}

@Composable
private fun SectionRow(s: Section, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(LrShapes.medium).lrPressable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(LrShapes.pill).background(Hole.Graphite).border(1.dp, Color(0x29F1F5F8), LrShapes.pill), contentAlignment = Alignment.Center) { LrIcon(s.icon, tint = Hole.Cold, size = 19.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            LrText(s.title, style = Lr.type.body, maxLines = 1)
            LrText(detail, style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
        }
        LrIcon(LrIcons.ChevronRight, tint = Lr.colors.textTertiary, size = 18.dp)
    }
}

@Composable
private fun Toggle(title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) = LrSwitchRow(title, on, onChange, detail = detail)

@Composable
private fun Percent(title: String, detail: String?, v: Float, range: ClosedFloatingPointRange<Float>, neutral: Float, onChange: (Float) -> Unit) = SettingBlock("$title  ${(v * 100).roundToInt()} %", detail) {
    HoleSlider(v, range, { onChange((it * 20).roundToInt() / 20f) }, neutral = neutral, description = title)
}

@Composable
private fun Note(t: String) = LrText(t, Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(LrShapes.medium).background(Hole.Graphite).padding(14.dp), style = Lr.type.label, color = Lr.colors.textSecondary)

@Composable
private fun Page(
    s: Section, set: CameraSettings, ui: CameraUi, neural: NeuralEngine.Report?, measuring: Boolean, change: ((CameraSettings) -> CameraSettings) -> Unit, reopen: () -> Unit, measure: () -> Unit, intro: () -> Unit, explore: () -> Unit,
) {
    when (s) {
        Section.PHOTO -> {
            SettingBlock("Formato") { RingChips(PhotoAspect.entries.map { it to it.label }, set.aspect, { v -> change { it.copy(aspect = v) } }) }
            SettingBlock("Calidad del JPEG  ${set.jpegQuality} %", "96 es indistinguible del original; más solo ocupa más") { HoleSlider(set.jpegQuality.toFloat(), 80f..100f, { v -> change { it.copy(jpegQuality = v.roundToInt()) } }, neutral = 96f) }
            Toggle("Ultra HDR", "Guarda aparte cuánto brillaban las luces: en pantallas HDR se ven más vivas, en las demás es un JPEG normal", set.ultraHdr) { v -> change { it.copy(ultraHdr = v) } }
            Toggle("Selfies como en el espejo", null, set.mirrorFront) { v -> change { it.copy(mirrorFront = v) } }
            if (PhoneCamera.available(LocalContext.current)) {
                val context = LocalContext.current
                SettingBlock("LR sobre ${PhoneCamera.brand} Camera", "Abre la cámara del teléfono, entera y sin cambios, con una barra chica de LR: Original, Realista, Máxima o Fusión. La foto original siempre queda. También está como ícono: Cámara + LR") {
                    LrButton("Abrir la cámara con LR", { context.startActivity(android.content.Intent(context, dev.absolutelr.camera.phone.EnhanceActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }, style = LrButtonStyle.Secondary)
                }
            }
            Toggle("Sonido del disparador", null, set.shutterSound) { v -> change { it.copy(shutterSound = v) } }
        }
        Section.RESOLUTION -> {
            val r = ui.engine.raw
            Note("Modo normal: ${r?.let { "${it.size.width}×${it.size.height} (${mp(it.megapixels)})" } ?: "según la cámara"}. El sensor agrupa fotodiodos para captar más luz: es el modo con mejor calidad por píxel.")
            Note(if (ui.native50 != null) "50 MP: hay un modo nativo comprobado en este teléfono (${ui.native50.width}×${ui.native50.height})." else "50 MP multicuadro: combina 14 cuadros tomados con el movimiento natural de la mano. Cada punto sale de información captada, no de ampliar una sola foto, pero no es una captura nativa y el archivo lo dice.")
            Note(when { ui.native200 != null -> "200 MP: captura nativa comprobada (${ui.native200.width}×${ui.native200.height})."; ui.explored -> "200 MP: no se consiguió ninguna captura auténtica con este sistema."; else -> "200 MP: sin comprobar." })
            LrButton(if (ui.explored) "Explorador del sensor" else "Explorar el sensor", explore, style = LrButtonStyle.Secondary)
        }
        Section.PROCESSING -> {
            SettingBlock("Quién revela la foto", set.engine.hint) { RingChips(PhotoEngine.entries.map { it to it.label }, set.engine, { v -> change { it.copy(engine = v) }; reopen() }) }
            if (set.engine != PhotoEngine.LR) Note("${set.engine.label} usa sus propios valores: el perfil, el ruido, la nitidez, el color y el HDR de Ajustes solo se aplican a «${PhotoEngine.LR.label}», Pro y 50 MP. Para comparar los motores en tu teléfono: Diagnóstico › Comparar motores.")
            SettingBlock("Perfil", if (set.profileEdited) "${set.profile.label}, con tus cambios" else set.profile.hint) { RingChips(Profile.entries.map { it to it.label }, set.profile, { v -> change { it.withProfile(v) } }) }
            Percent("Reducción de ruido", "Sigue el ruido que el sensor declara para cada ISO", set.denoise, 0f..2f, set.profile.denoise) { v -> change { it.copy(denoise = v) } }
            Percent("Nitidez", "Recupera el desenfoque de la lente; no toca zonas lisas ni el cielo", set.sharpen, 0f..2f, set.profile.sharpen) { v -> change { it.copy(sharpen = v) } }
            Percent("Contraste local", "Profundidad en texturas medianas", set.clarity, 0f..0.4f, set.profile.clarity) { v -> change { it.copy(clarity = v) } }
            Toggle("Tratamiento por zonas", "Cielo, vegetación y piel reciben ruido, nitidez y color propios", set.regions) { v -> change { it.copy(regions = v) } }
            Toggle("Copia de resguardo del RAW", "Si la app se cierra durante el revelado, la foto se termina en el próximo inicio. Se borra sola al terminar", set.keepRawCopy) { v -> change { it.copy(keepRawCopy = v) } }
            Toggle("Guardar el antes", "Una versión de un solo cuadro de las últimas 40 fotos, para compararla en la galería con la cortina", set.keepBefore) { v -> change { it.copy(keepBefore = v) } }
        }
        Section.AI -> {
            SettingBlock("Cuándo se usa", set.ai.hint) { RingChips(AiMode.entries.map { it to it.label }, set.ai, { v -> change { it.copy(ai = v) } }) }
            Note("LRNet es una red propia, incluida en la app y entrenada para este motor. Quita ruido y desenfoque de la foto ya fusionada. Trabaja en el teléfono, sin internet, y no genera contenido: las fotos donde interviene lo indican en su historial.")
            if (neural != null) Note(buildString {
                append("En este teléfono: ${neural.chosen}. ${neural.note}.")
                fun s(v: Float?) = v?.let { String.format(Locale("es", "AR"), "%.1f s", it * 12.5f / 1000) } ?: "sin dato"
                append("\nFoto de 12,5 MP, medido: GPU ${s(neural.gpuMsPerMp)}${neural.gpuName?.let { " ($it)" } ?: ""}, CPU ${s(neural.cpuMsPerMp)}.")
            }) else Note("Todavía no se midió en este teléfono. La primera foto que la use compara CPU y GPU y se queda con la más rápida que dé el mismo resultado.")
            LrButton(if (measuring) "Midiendo…" else "Medir CPU y GPU", measure, enabled = !measuring)
        }
        Section.COLOR -> {
            SettingBlock("Perfil de color", set.look.hint) { RingChips(Look.choices.map { it to it.label }, set.look, { v -> change { it.copy(look = v) } }) }
            if (set.look == Look.CUSTOM) {
                Percent("Saturación", null, set.saturation, -1f..1f, 0f) { v -> change { it.copy(saturation = v) } }
                Percent("Contraste", null, set.contrast, -1f..1f, 0f) { v -> change { it.copy(contrast = v) } }
                Percent("Temperatura", "Hacia frío o cálido", set.temperature, -1f..1f, 0f) { v -> change { it.copy(temperature = v) } }
                Percent("Matiz", "Hacia verde o magenta", set.tint, -1f..1f, 0f) { v -> change { it.copy(tint = v) } }
            }
            if (set.look == Look.PRO) Toggle("Guardar también el RAW", "Un archivo DNG por foto, si la cámara entrega RAW de 16 bits. Ocupa unos 25 MB", set.rawWithPro) { v -> change { it.copy(rawWithPro = v) } }
            Note("Las fotos se guardan en Display P3, el espacio de color de la pantalla del teléfono, con su perfil incluido.")
        }
        Section.HDR -> {
            Percent("Intensidad", "Cuánto se abren las sombras y se contienen las luces", set.hdr, 0f..1f, set.profile.hdr) { v -> change { it.copy(hdr = v) } }
            Toggle("Tomas cortas automáticas", "Agrega cuadros más oscuros solo si el RAW tiene zonas quemadas", set.hdrBrackets) { v -> change { it.copy(hdrBrackets = v) } }
            Toggle("Ultra HDR", null, set.ultraHdr) { v -> change { it.copy(ultraHdr = v) } }
        }
        Section.NIGHT -> {
            SettingBlock("Tiempo máximo de captura", "El tiempo real depende de tu pulso, que se mide con el giroscopio. Con el teléfono apoyado usa exposiciones de hasta 1 s") {
                RingChips(listOf(2, 4, 6, 10).map { it to "$it s" }, set.nightMaxSeconds, { v -> change { it.copy(nightMaxSeconds = v) } })
            }
        }
        Section.LIVE -> {
            SettingBlock("Duración", "1,5 s antes del disparo y el resto después") { RingChips(listOf(2 to "2 s", 3 to "3 s"), set.liveSeconds, { v -> change { it.copy(liveSeconds = v) } }) }
            Note("Se guardan como Motion Photo de Android, el formato que reconocen WhatsApp y Google Fotos. La foto se revela con el motor completo; no lleva Ultra HDR para no alterar esa compatibilidad.")
        }
        Section.VIDEO -> {
            val sizes = ui.videoModes?.sizes ?: ui.video.sizes.ifEmpty { listOf(VideoSize.HD, VideoSize.FHD, VideoSize.UHD) }
            val rates = ui.videoModes?.rates(set.videoSize)?.ifEmpty { null } ?: listOf(30, 60)
            SettingBlock("Resolución") { RingChips(sizes.map { it to it.label }, set.videoSize, { v -> change { it.copy(videoSize = v) }; reopen() }) }
            SettingBlock("Cuadros por segundo") { RingChips((rates + set.videoFps).distinct().sorted().map { it to "$it" }, set.videoFps, { v -> change { it.copy(videoFps = v) }; reopen() }) }
            Toggle("HEVC", "La misma calidad en casi la mitad de espacio. Apagalo si vas a editar en un programa que no lo admite", set.videoHevc) { v -> change { it.copy(videoHevc = v) }; reopen() }
            Toggle("HDR (HLG, 10 bits)", if (ui.videoModes?.hdr == false) "Esta cámara no lo publica para otras apps" else "Más margen en las luces; siempre en HEVC", set.videoHdr) { v -> change { it.copy(videoHdr = v) }; reopen() }
            Toggle("Estabilización electrónica", "Recorta un poco; a 4K puede obligar a 30 fps", set.videoStabilization) { v -> change { it.copy(videoStabilization = v) }; reopen() }
            Note("Solo aparecen los tamaños que la cámara publica y el codificador admite" + (if (ui.videoModes != null && VideoSize.UHD8K !in ui.videoModes.sizes) "; este sistema no ofrece 8K a otras apps" else "") + ". Si una combinación no se puede, se usa la más cercana, y en pantalla ves la que está activa y los cuadros que llegan de verdad.")
        }
        Section.PERFORMANCE -> {
            SettingBlock("Prioridad del visor", set.viewfinder.hint) { RingChips(ViewfinderPriority.entries.map { it to it.label }, set.viewfinder, { v -> change { it.copy(viewfinder = v) }; reopen() }) }
            Note("Con calor, el revelado usa menos núcleos y tarda más. La calidad de la foto no cambia.")
        }
        Section.INTERFACE -> {
            Toggle("Cuadrícula", null, set.grid) { v -> change { it.copy(grid = v) } }
            Toggle("Nivel", null, set.level) { v -> change { it.copy(level = v) } }
            Toggle("Histograma", null, set.histogram) { v -> change { it.copy(histogram = v) } }
            Toggle("Cebra", "Rayas sobre las zonas quemadas", set.zebra) { v -> change { it.copy(zebra = v) } }
            Toggle("Realce de foco", "Marca los bordes nítidos", set.peaking) { v -> change { it.copy(peaking = v) } }
            Toggle("Vibración", null, set.haptics) { v -> change { it.copy(haptics = v) } }
            Toggle("Animación de inicio siempre", "Se dibuja sobre la cámara, que ya está abriendo: no la demora", set.introEveryTime) { v -> change { it.copy(introEveryTime = v) } }
            Spacer(Modifier.height(8.dp))
            LrButton("Ver la animación", intro)
        }
        Section.DIAGNOSTICS -> Unit
    }
}
