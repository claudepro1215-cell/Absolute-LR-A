package dev.absolutelr.center

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrCard
import dev.absolutelr.design.LrCardHeader
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrMetricRow
import dev.absolutelr.design.LrProgressBar
import dev.absolutelr.design.LrRing
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSkeleton
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrTag
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.design.LrTrend
import dev.absolutelr.design.color
import dev.absolutelr.sysinfo.Parsers
import dev.absolutelr.sysinfo.Quality
import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.Severity
import dev.absolutelr.sysinfo.SystemSnapshot
import dev.absolutelr.sysinfo.SystemStatus
import dev.absolutelr.sysinfo.ThermalLevel
import java.util.Locale

@Composable
fun CenterScreen(vm: CenterViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val bars = WindowInsets.systemBars.asPaddingValues()

    Box(Modifier.fillMaxSize().background(Lr.colors.background), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            // Phones use the full width; tablets and landscape keep a readable column.
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = LrSpacing.l,
                end = LrSpacing.l,
                top = bars.calculateTopPadding() + LrSpacing.l,
                bottom = bars.calculateBottomPadding() + LrSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(LrSpacing.m),
        ) {
            item(key = "header") { Header(state) }
            val s = state.snapshot
            if (s == null) {
                item(key = "loading") { LoadingState() }
            } else {
                item(key = "status") { StatusCard(s) }
                item(key = "rings") { RingsCard(s) }
                item(key = "thermal") { ThermalCard(s, state.history) }
                item(key = "battery") { BatteryCard(s, state.history) }
                item(key = "cpu") { CpuGpuCard(s, state.history) }
                item(key = "memory") { MemoryCard(s) }
                item(key = "display") { DisplayCard(s) }
            }
            item(key = "device") { DeviceCard(state) }
            item(key = "legend") { Legend() }
        }
    }
}

// ------------------------------------------------------------------ header & status

@Composable
private fun Header(state: CenterState) {
    Column(Modifier.padding(horizontal = LrSpacing.xs, vertical = LrSpacing.s)) {
        LrText("LR Center", style = Lr.type.title)
        LrText(
            "${state.device.model} · ${state.device.android}",
            style = Lr.type.caption,
            color = Lr.colors.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatusCard(s: SystemSnapshot) {
    val report = SystemStatus.evaluate(s)
    val tone = report.overall.tone()
    LrCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(LrShapes.pill).background(tone.color()))
            Spacer(Modifier.width(LrSpacing.m))
            AnimatedContent(
                targetState = report.headline,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "status",
            ) { headline -> LrText(headline, style = Lr.type.headline) }
        }
        if (report.findings.isEmpty()) {
            Spacer(Modifier.height(LrSpacing.xs))
            LrText(
                "Temperatura, batería, memoria y almacenamiento dentro de lo normal.",
                style = Lr.type.caption,
                color = Lr.colors.textSecondary,
                modifier = Modifier.padding(start = 22.dp),
            )
        } else {
            report.findings.forEach { f ->
                Spacer(Modifier.height(LrSpacing.s))
                Column(Modifier.padding(start = 22.dp)) {
                    LrText(f.title, style = Lr.type.label, color = f.severity.tone().color())
                    LrText(f.detail, style = Lr.type.caption, color = Lr.colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun RingsCard(s: SystemSnapshot) {
    val b = s.battery
    val ramTotal = s.memory.totalBytes.value
    val ramAvail = s.memory.availableBytes.value
    val stTotal = s.storage.totalBytes.value
    val stAvail = s.storage.availableBytes.value
    val ramUsed = if (ramTotal != null && ramAvail != null && ramTotal > 0) (ramTotal - ramAvail).toFloat() / ramTotal else null
    val stUsed = if (stTotal != null && stAvail != null && stTotal > 0) (stTotal - stAvail).toFloat() / stTotal else null
    val level = b.levelPercent.value

    LrCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LrRing(
                fraction = level?.let { it / 100f },
                label = level?.let { "$it %" } ?: "—",
                caption = b.status.value ?: "Batería",
                icon = if (b.status.value == "Cargando") LrIcons.Bolt else LrIcons.Battery,
                color = when {
                    level == null -> Lr.colors.textTertiary
                    level <= 15 -> Lr.colors.critical
                    level <= 30 -> Lr.colors.warning
                    else -> Lr.colors.textPrimary
                },
            )
            LrRing(
                fraction = ramUsed,
                label = ramUsed?.let { "${(it * 100).toInt()} %" } ?: "—",
                caption = if (ramTotal != null && ramAvail != null) "RAM ${Parsers.formatBytes(ramTotal - ramAvail)}" else "RAM",
                icon = LrIcons.Memory,
            )
            LrRing(
                fraction = stUsed,
                label = stUsed?.let { "${(it * 100).toInt()} %" } ?: "—",
                caption = stAvail?.let { "${Parsers.formatBytes(it)} libres" } ?: "Almacenamiento",
                icon = LrIcons.Grid,
                color = if (stUsed != null && stUsed > 0.9f) Lr.colors.warning else Lr.colors.textPrimary,
            )
        }
    }
}

// ------------------------------------------------------------------ detail cards

@Composable
private fun ThermalCard(s: SystemSnapshot, h: History) {
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("Térmico", LrIcons.Thermometer) { QualityTag(s.thermal.level.quality) }
        val level = s.thermal.level.value
        LrText(level?.label ?: "—", style = Lr.type.numericLarge, color = (level?.tone() ?: LrTone.Muted).color())
        val headroom = s.thermal.headroom
        if (headroom.isAvailable) {
            LrTrend(
                title = "Margen térmico",
                value = fmt2(headroom.value!!),
                samples = h.headroom,
                unit = "",
                format = ::fmt2,
            )
            LrText("Pronóstico del sistema a 10 s · 1,00 = inicio de limitación severa", style = Lr.type.caption, color = Lr.colors.textTertiary)
        } else {
            ReadingRow("Margen térmico", headroom) { fmt2(it) }
        }
        val zones = s.thermal.zones
        Spacer(Modifier.height(LrSpacing.s))
        if (zones.isAvailable) {
            zones.value!!.forEach { z -> LrMetricRow(z.name, "${fmt1(z.tempC)} °C", tag = { QualityTag(zones.quality) }) }
        } else {
            ReadingRow("Sensores por zona", zones) { "" }
        }
    }
}

@Composable
private fun BatteryCard(s: SystemSnapshot, h: History) {
    val b = s.battery
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("Batería", LrIcons.Battery) { b.source.value?.let { LrTag(it, LrTone.Neutral) } }
        if (b.currentMa.isAvailable) {
            LrTrend("Corriente", "${b.currentMa.value} mA", h.currentMa, "mA")
            b.currentMa.note?.let { LrText(it, style = Lr.type.caption, color = Lr.colors.textTertiary) }
        } else {
            ReadingRow("Corriente", b.currentMa) { "$it mA" }
        }
        Spacer(Modifier.height(LrSpacing.s))
        ReadingRow("Potencia", b.powerW) { "${fmt2(it)} W" }
        if (b.temperatureC.isAvailable) {
            LrTrend("Temperatura", "${fmt1(b.temperatureC.value!!)} °C", h.batteryTempC, "°C", color = Lr.colors.textSecondary, format = ::fmt1)
        } else {
            ReadingRow("Temperatura", b.temperatureC) { "${fmt1(it)} °C" }
        }
        ReadingRow("Tensión", b.voltageMv) { "$it mV" }
        ReadingRow("Carga restante", b.chargeMah) { "$it mAh" }
        ReadingRow("Ciclos", b.cycleCount) { "$it" }
        ReadingRow("Salud (HAL)", b.health) { it }
    }
}

@Composable
private fun CpuGpuCard(s: SystemSnapshot, h: History) {
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("CPU · GPU", LrIcons.Chip)
        LrText(s.cpu.soc, style = Lr.type.label, color = Lr.colors.textSecondary)
        Spacer(Modifier.height(LrSpacing.s))
        val clusters = s.cpu.clusters
        if (clusters.isAvailable) {
            clusters.value!!.forEach { c ->
                val name = if (c.cpus.isEmpty()) "Clúster" else if (c.cpus.size == 1) "Núcleo ${c.cpus.first()}" else "Núcleos ${c.cpus.first()}–${c.cpus.last()}"
                LrMetricRow(name, "${c.curMhz ?: "—"} / ${c.maxMhz ?: "—"} MHz", tag = { QualityTag(clusters.quality) })
                val cur = c.curMhz
                val max = c.maxMhz
                if (cur != null && max != null && max > 0) LrProgressBar(cur.toFloat() / max, Modifier.padding(bottom = LrSpacing.s))
            }
            LrTrend("Núcleo principal", "${clusters.value!!.lastOrNull()?.curMhz ?: "—"} MHz", h.primeCoreMhz, "MHz", color = Lr.colors.textSecondary)
        } else {
            ReadingRow("Frecuencias", clusters) { "" }
        }
        ReadingRow("Uso de CPU", s.cpu.usagePercent) { "${fmt1(it)} %" }
        Spacer(Modifier.height(LrSpacing.s))
        ReadingRow("GPU", s.gpu.model) { it }
        ReadingRow("Frecuencia GPU", s.gpu.curMhz) { "$it MHz" }
        ReadingRow("Carga GPU", s.gpu.busyPercent) { "$it %" }
    }
}

@Composable
private fun MemoryCard(s: SystemSnapshot) {
    val m = s.memory
    val st = s.storage
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("Memoria y almacenamiento", LrIcons.Memory)
        val total = m.totalBytes.value
        val avail = m.availableBytes.value
        if (total != null && avail != null && total > 0) UsageBlock("RAM", total - avail, total, m.totalBytes.quality) else ReadingRow("RAM", m.totalBytes) { "" }
        ReadingRow("Presión de memoria", m.lowMemory) { if (it) "Alta" else "Normal" }
        val swapT = m.swapTotalBytes.value
        val swapF = m.swapFreeBytes.value
        if (swapT != null && swapF != null && swapT > 0) {
            UsageBlock("ZRAM (swap)", swapT - swapF, swapT, m.swapTotalBytes.quality)
        } else {
            ReadingRow("ZRAM (swap)", m.swapTotalBytes) { Parsers.formatBytes(it) }
        }
        Spacer(Modifier.height(LrSpacing.s))
        val sT = st.totalBytes.value
        val sA = st.availableBytes.value
        if (sT != null && sA != null && sT > 0) UsageBlock("Almacenamiento", sT - sA, sT, st.totalBytes.quality) else ReadingRow("Almacenamiento", st.totalBytes) { "" }
    }
}

@Composable
private fun DisplayCard(s: SystemSnapshot) {
    val d = s.display
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("Pantalla", LrIcons.Display)
        ReadingRow("Frecuencia actual", d.currentHz, showNote = true) { "${fmt0(it)} Hz" }
        ReadingRow("Frecuencias soportadas", d.supportedHz) { list -> list.joinToString(" · ") { fmt0(it) } + " Hz" }
        ReadingRow("Resolución", d.resolution) { it }
    }
}

@Composable
private fun DeviceCard(state: CenterState) {
    val d = state.device
    LrCard(Modifier.fillMaxWidth()) {
        LrCardHeader("Sistema", LrIcons.Info)
        LrMetricRow("Modelo", d.model)
        LrMetricRow("Código", d.codename)
        LrMetricRow("SoC", d.soc)
        LrMetricRow("Android", d.android)
        LrMetricRow("Parche de seguridad", d.securityPatch)
        LrMetricRow("Kernel", d.kernel)
        Spacer(Modifier.height(LrSpacing.xs))
        LrText(d.build, style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 2)
    }
}

@Composable
private fun Legend() {
    Column(Modifier.padding(horizontal = LrSpacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(LrSpacing.s)) {
            QualityTag(Quality.MEASURED)
            QualityTag(Quality.ESTIMATED)
            QualityTag(Quality.UNAVAILABLE)
        }
        Spacer(Modifier.height(LrSpacing.s))
        LrText(
            "Cada valor indica si lo midió el sistema, si es una estimación o si Android no lo permite leer. " +
                "Muestreo cada 2 s solo con LR Center en pantalla; historial de los últimos 5 minutos.",
            style = Lr.type.caption,
            color = Lr.colors.textTertiary,
        )
    }
}

@Composable
private fun LoadingState() {
    LrCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LrIcon(LrIcons.Pulse, tint = Lr.colors.textTertiary, size = 18.dp)
            Spacer(Modifier.width(LrSpacing.s))
            LrText("Leyendo sensores…", color = Lr.colors.textSecondary)
        }
        Spacer(Modifier.height(LrSpacing.l))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            repeat(3) { LrSkeleton(Modifier.size(84.dp), height = 84.dp, shape = LrShapes.pill) }
        }
        Spacer(Modifier.height(LrSpacing.l))
        LrSkeleton(Modifier.fillMaxWidth())
        Spacer(Modifier.height(LrSpacing.s))
        LrSkeleton(Modifier.fillMaxWidth(0.7f))
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun UsageBlock(label: String, used: Long, total: Long, quality: Quality) {
    LrMetricRow(label, "${Parsers.formatBytes(used)} / ${Parsers.formatBytes(total)}", tag = { QualityTag(quality) })
    val f = used.toFloat() / total
    LrProgressBar(f, Modifier.padding(bottom = LrSpacing.s), color = if (f > 0.9f) Lr.colors.warning else Lr.colors.textPrimary)
}

/** A metric row that always shows provenance, and the reason when a value is missing. */
@Composable
private fun <T> ReadingRow(label: String, reading: Reading<T>, showNote: Boolean = false, format: (T) -> String) {
    val v = reading.value
    LrMetricRow(
        label = label,
        value = if (v != null && reading.quality != Quality.UNAVAILABLE) format(v) else "—",
        tag = { QualityTag(reading.quality) },
    )
    val note = reading.note
    if (note != null && (showNote || reading.quality == Quality.UNAVAILABLE)) {
        LrText(note, style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.padding(bottom = LrSpacing.xs))
    }
}

@Composable
private fun QualityTag(q: Quality) = when (q) {
    Quality.MEASURED -> LrTag("Medido", LrTone.Neutral)
    Quality.ESTIMATED -> LrTag("Estimado", LrTone.Accent)
    Quality.UNAVAILABLE -> LrTag("No disponible", LrTone.Muted)
}

private fun Severity.tone(): LrTone = when (this) {
    Severity.OK -> LrTone.Positive
    Severity.NOTICE -> LrTone.Neutral
    Severity.WARNING -> LrTone.Warning
    Severity.CRITICAL -> LrTone.Critical
}

private fun ThermalLevel.tone(): LrTone = when (this) {
    ThermalLevel.NONE -> LrTone.Positive
    ThermalLevel.LIGHT -> LrTone.Neutral
    ThermalLevel.MODERATE -> LrTone.Warning
    else -> LrTone.Critical
}

private fun fmt0(v: Float) = String.format(Locale.getDefault(), "%.0f", v)
private fun fmt1(v: Float) = String.format(Locale.getDefault(), "%.1f", v)
private fun fmt2(v: Float) = String.format(Locale.getDefault(), "%.2f", v)

