package dev.absolutelr.mc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.DiagnosticsProvider
import dev.absolutelr.mc.core.Comparison
import dev.absolutelr.mc.core.JvmProfile
import dev.absolutelr.mc.core.Renderer
import dev.absolutelr.mc.core.SessionReport
import dev.absolutelr.mc.core.SurfaceMode
import dev.absolutelr.mc.core.Verdict
import dev.absolutelr.mc.core.VulkanDriver
import dev.absolutelr.mc.core.VulkanNeeds
import dev.absolutelr.mc.describe
import dev.absolutelr.mc.design.Glyphs

/** What tells two groups of sessions apart: the settings that can change the speed. */
fun SessionReport.setup(): String = with(meta) {
    listOfNotNull(
        rendererNames[renderer] + if (renderer == Renderer.VULKAN && graphics?.startsWith("OpenGL") == true) " (el juego pasó a OpenGL)" else "", if (instance.driver == VulkanDriver.TURNIP) "Turnip" else null, "$width×$height", "$heapMb MB",
        if (instance.surface == SurfaceMode.SURFACE) "salida directa" else null,
        when (instance.jvm) { JvmProfile.REFERENCE -> null; JvmProfile.LOW_PAUSE -> "pausas cortas" },
        packs.firstOrNull { it.startsWith("shader: ") }?.removePrefix("shader: ")?.let { if (shaderProblem != null) "$it (Iris lo apagó)" else it },
    ).joinToString(", ")
}

@Composable
fun MeasureScreen(s: State, launcher: Launcher) {
    val context = LocalContext.current
    var before by rememberSaveable { mutableStateOf<String?>(null) }
    var after by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = s.sessions.filter { it.frames != null }.groupBy { it.meta.instance.versionId + "\n" + it.setup() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Head("Rendimiento", launcher.deviceSummary())
                s.work?.let { WorkPanel(it, onCancel = launcher::cancel) }
                val v = s.vulkan
                if (v == null) Btn("Consultar los drivers Vulkan", enabled = s.work == null, onClick = launcher::askDrivers)
                else for ((turnip, info) in v) {
                    val missing = info?.let { VulkanNeeds.missing(it, s.selected?.gameVersion ?: "26.4") }
                    Plate {
                        Txt(if (turnip) "Turnip" else "Driver del teléfono", Type.strong)
                        Txt(
                            when {
                                info == null -> "No respondió: no se puede usar en este teléfono."
                                missing!!.isEmpty() -> "Vulkan ${info.version}. Declara todo lo que pide el juego; falta probarlo jugando."
                                else -> "Vulkan ${info.version}. Le falta: ${missing.joinToString()}."
                            },
                            Type.small, if (missing != null && missing.isEmpty()) Ink.ok else Ink.warn,
                        )
                    }
                }
                Section(
                    "Comparar",
                    if (groups.size < 2) "Se comparan dos configuraciones con sesiones reales. Jugá al menos tres con cada una, en el mismo mundo y empezando con el teléfono a temperatura parecida."
                    else "Tocá la configuración de antes y después la nueva.", Modifier.padding(top = Space.s),
                ) {}
            }
        }
        items(groups.entries.toList(), key = { "g" + it.key }) { (key, list) ->
            Line(
                list.first().meta.instance.describe(), key.substringAfter('\n') + "\n" + if (list.size == 1) "1 sesión" else "${list.size} sesiones",
                value = if (key == before) "Antes" else if (key == after) "Después" else "", valueColor = Ink.accentText, selected = key == before || key == after,
            ) { if (before == null || after != null) { before = key; after = null } else if (key != before) after = key }
        }
        val a = groups[before]; val b = groups[after]
        if (a != null && b != null) item { Result(Comparison(a, b)) }
        item { Section("Sesiones", if (s.sessions.isEmpty()) "Todavía no hay ninguna. Cada vez que jugás queda una." else "", Modifier.padding(top = Space.l)) {} }
        items(s.sessions, key = { it.meta.id }) { r -> SessionLine(r) { context.startActivity(DiagnosticsProvider.share(context, r.meta.id)) } }
    }
}

@Composable
private fun Result(c: Comparison) = Plate(Modifier.padding(top = Space.m)) {
    Txt(
        when {
            c.problems.isNotEmpty() -> "No se pueden comparar: cambia ${c.problems.joinToString()}"
            !c.enough -> "Faltan sesiones: hacen falta tres de cada lado para distinguir una mejora de la casualidad"
            c.worthKeeping -> "Conviene la nueva"
            c.lines.any { it.verdict == Verdict.WORSE } -> "No conviene: algo empeoró"
            else -> "Sin diferencia comprobable"
        },
        Type.strong, if (c.problems.isEmpty() && c.enough && c.worthKeeping) Ink.ok else Ink.warn,
    )
    for (l in c.lines) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        fun n(x: Double) = if (x >= 100) "%.0f".format(x) else "%.1f".format(x)
        Txt(l.name, Type.small, Ink.soft, Modifier.weight(1.4f))
        Txt(n(l.before), Type.small, modifier = Modifier.weight(0.7f))
        Txt((n(l.after) + " " + l.unit).trim(), Type.small, when (l.verdict) { Verdict.BETTER -> Ink.ok; Verdict.WORSE -> Ink.error; else -> Ink.text }, Modifier.weight(1f))
    }
}

@Composable
private fun SessionLine(r: SessionReport, export: () -> Unit) {
    var open by rememberSaveable(r.meta.id) { mutableStateOf(false) }
    val f = r.frames
    val date = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(java.util.Date(r.meta.startedAt))
    Line(
        r.meta.instance.name, date + "\n" + r.setup(),
        end = { if (f != null) Column(horizontalAlignment = Alignment.End) { Txt("%.0f".format(f.averageFps), Type.number); Txt("FPS", Type.small, Ink.soft) } else Txt("Muy corta", Type.small, Ink.faint) },
    ) { open = !open }
    if (open) Column(Modifier.padding(vertical = Space.m), Arrangement.spacedBy(6.dp)) {
        fun ms(k: String) = r.meta.milestones[k]?.let { "%.1f s".format(it / 1000.0) } ?: "sin dato"
        val rows = buildList {
            if (f != null) {
                add("1 % y 0,1 % más lento" to "%.0f y %.0f FPS".format(f.low1Fps, f.low01Fps))
                add("Tirones" to "%d en %.0f min".format(f.stutters, f.seconds / 60))
                add("Cuadro típico, p95 y p99" to "%.1f, %.1f y %.1f ms".format(f.medianMs, f.p95Ms, f.p99Ms)); add("Peor cuadro" to "%.0f ms".format(f.worstMs))
            }
            add("Del toque al juego" to (r.meta.touch?.let { "%.1f ms, p95 %.1f ms".format(it.medianMs, it.p95Ms) } ?: "sin dato"))
            add("Trabajo de los controles" to (r.meta.touch?.let { "%.0f µs por evento".format(it.handlerUs) } ?: "sin dato"))
            add("Hasta el primer cuadro" to ms("firstFrame"))
            add("Hasta cargar los recursos" to ms("resourcesLoaded"))
            add("Pausas de Java" to (r.gc?.let { "%d, la peor de %.1f ms".format(it.pauses, it.worstMs) } ?: "sin dato"))
            add("Memoria máxima" to (r.peakMemoryMb?.let { "$it MB" } ?: "sin dato"))
            add("CPU promedio" to (r.averageCpuPercent?.let { "%.0f %% de un núcleo".format(it) } ?: "sin dato"))
            add("Batería al empezar y al terminar" to if (r.startBatteryC != null && r.endBatteryC != null) "%.1f y %.1f °C".format(r.startBatteryC, r.endBatteryC) else "sin dato")
            add("Ritmo al final frente al principio" to (r.sustained?.let { "%.0f %%".format(it * 100) } ?: "sesión de menos de 5 min"))
        }
        for ((k, v) in rows) Row { Txt(k, Type.small, Ink.soft, Modifier.weight(1f)); Txt(v, Type.small.copy(fontFeatureSettings = "tnum")) }
        Gap(4.dp)
        Btn("Exportar diagnóstico", glyph = Glyphs.SHARE, onClick = export)
    }
}
