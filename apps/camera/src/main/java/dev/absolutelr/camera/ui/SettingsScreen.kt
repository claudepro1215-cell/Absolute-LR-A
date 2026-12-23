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
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.PhotoAspect
import dev.absolutelr.camera.phone.PhoneCamera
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
    PHOTO("Foto", LrIcons.Camera), COLOR("Color", LrIcons.Image), RESOLUTION("Resolución", LrIcons.Grid), VIDEO("Video", LrIcons.Video),
    VIEW("Visor y controles", LrIcons.GridLines), ADVANCED("Avanzado", LrIcons.Pulse), DIAGNOSTICS("Diagnóstico", LrIcons.Info)
}

/** What a section says about itself in the list: its current value, not a description. */
fun summary(s: Section, set: CameraSettings, ui: CameraUi): String = when (s) {
    Section.PHOTO -> "${set.aspect.label} · Live de ${set.liveSeconds} s" + if (set.ultraHdr) " · Ultra HDR" else ""
    Section.COLOR -> if (set.saturation == 0f && set.contrast == 0f && set.temperature == 0f) "Automático" else "Automático, con tus retoques"
    Section.RESOLUTION -> (ui.engine.raw?.let { mp(it.megapixels) } ?: "Según la cámara") + if (ui.native200 != null) " · 200 MP comprobados" else if (set.dense) " · más si hay detalle" else ""
    Section.VIDEO -> "${set.videoSize.label} · ${set.videoFps} fps" + if (set.videoHdr) " · HDR" else ""
    Section.VIEW -> listOfNotNull("cuadrícula".takeIf { set.grid }, "nivel".takeIf { set.level }, "vibración".takeIf { set.haptics }).joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { "Mínimo" }
    Section.ADVANCED -> "Visor: ${set.viewfinder.label.lowercase()}" + if (set.keepRawCopy) " · resguardo del RAW" else ""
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
    set: CameraSettings, ui: CameraUi, onChange: ((CameraSettings) -> CameraSettings) -> Unit, onReopen: () -> Unit, onIntro: () -> Unit, onDiagnostics: () -> Unit, onExplore: () -> Unit, onPhoneCamera: (() -> Unit)?, onBack: () -> Unit, start: Section? = null,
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
                    else Page(s, set, ui, onChange, onReopen, onIntro, onExplore, onPhoneCamera)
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
    s: Section, set: CameraSettings, ui: CameraUi, change: ((CameraSettings) -> CameraSettings) -> Unit, reopen: () -> Unit, intro: () -> Unit, explore: () -> Unit, phoneCamera: (() -> Unit)?,
) {
    when (s) {
        Section.PHOTO -> {
            Note("Cuadros, exposición, HDR, ruido, nitidez y noche los decide la app en cada foto, según la luz, el pulso y lo que se mueve.")
            SettingBlock("Formato") { RingChips(PhotoAspect.entries.map { it to it.label }, set.aspect, { v -> change { it.copy(aspect = v) } }) }
            SettingBlock("Duración de Live", "1,5 s antes del disparo y el resto después. Se prende con el botón de arriba; WhatsApp y Google Fotos la reconocen") { RingChips(listOf(2 to "2 s", 3 to "3 s"), set.liveSeconds, { v -> change { it.copy(liveSeconds = v) } }) }
            Toggle("Selfies como en el espejo", null, set.mirrorFront) { v -> change { it.copy(mirrorFront = v) } }
            Toggle("Ultra HDR", "Guarda aparte cuánto brillaban las luces: en pantallas HDR se ven más vivas, en las demás es un JPEG normal", set.ultraHdr) { v -> change { it.copy(ultraHdr = v) } }
            Toggle("Sonido del disparador", null, set.shutterSound) { v -> change { it.copy(shutterSound = v) } }
        }
        Section.COLOR -> {
            Note("El color sale de la calibración del sensor y de la luz de la escena. Esto suma tu gusto encima, en todas las fotos.")
            Percent("Color", "Menos o más intensidad", set.saturation, -1f..1f, 0f) { v -> change { it.copy(saturation = v) } }
            Percent("Contraste", null, set.contrast, -1f..1f, 0f) { v -> change { it.copy(contrast = v) } }
            Percent("Calidez", "Hacia frío o hacia cálido", set.temperature, -1f..1f, 0f) { v -> change { it.copy(temperature = v) } }
            if (set.saturation != 0f || set.contrast != 0f || set.temperature != 0f) { LrButton("Volver a automático", { change { it.copy(saturation = 0f, contrast = 0f, temperature = 0f) } }, style = LrButtonStyle.Secondary); Spacer(Modifier.height(8.dp)) }
            Toggle("Gama amplia (Display P3)", "Colores más allá de sRGB, para pantallas que los muestran. Algunas apps no leen el perfil y la foto se ve lavada: por eso viene apagado", set.wideColour) { v -> change { it.copy(wideColour = v) } }
        }
        Section.RESOLUTION -> {
            val r = ui.engine.raw
            Note("La foto sale a ${r?.let { "${it.size.width}×${it.size.height} (${mp(it.megapixels)})" } ?: "la resolución que da la cámara"}. El sensor agrupa fotodiodos para captar más luz: es el modo con mejor calidad por píxel.")
            Toggle("Más megapíxeles si hay detalle", "Con buena luz guarda cuatro veces los píxeles, solo si la ráfaga demuestra que hay detalle real para llenarlos. Tarda y ocupa unas cuatro veces más", set.dense) { v -> change { it.copy(dense = v) } }
            Note(when { ui.native200 != null -> "200 MP: captura nativa comprobada (${ui.native200.width}×${ui.native200.height}). Está entre los modos."; ui.native50 != null -> "50 MP: captura nativa comprobada (${ui.native50.width}×${ui.native50.height}). Está entre los modos."; ui.explored -> "200 MP: no se consiguió ninguna captura auténtica con este sistema. No vas a ver una foto ampliada con ese nombre."; else -> "200 MP: sin comprobar. El explorador prueba si este sistema se los entrega a esta app; si lo logra, el modo aparece." })
            LrButton(if (ui.explored) "Explorador del sensor" else "Explorar el sensor", explore, style = LrButtonStyle.Secondary)
            if (phoneCamera != null) { Spacer(Modifier.height(8.dp)); LrButton("Abrir ${PhoneCamera.brand} Camera", phoneCamera, style = LrButtonStyle.Secondary) }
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
        Section.ADVANCED -> {
            SettingBlock("Prioridad del visor", set.viewfinder.hint) { RingChips(ViewfinderPriority.entries.map { it to it.label }, set.viewfinder, { v -> change { it.copy(viewfinder = v) }; reopen() }) }
            SettingBlock("Calidad del JPEG  ${set.jpegQuality} %", "96 es indistinguible del original; más solo ocupa más") { HoleSlider(set.jpegQuality.toFloat(), 80f..100f, { v -> change { it.copy(jpegQuality = v.roundToInt()) } }, neutral = 96f) }
            Toggle("Copia de resguardo del RAW", "Si la app se cierra durante el revelado, la foto se termina en el próximo inicio. Se borra sola al terminar", set.keepRawCopy) { v -> change { it.copy(keepRawCopy = v) } }
            Toggle("Guardar el antes", "Una versión de un solo cuadro de las últimas 40 fotos, para compararla en la galería con la cortina", set.keepBefore) { v -> change { it.copy(keepBefore = v) } }
            Note("Con calor, el revelado usa menos núcleos y tarda más. La calidad de la foto no cambia.")
        }
        Section.VIEW -> {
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
