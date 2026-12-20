package dev.absolutelr.center

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrCard
import dev.absolutelr.design.LrMetricRow
import dev.absolutelr.design.LrProgressBar
import dev.absolutelr.design.LrSectionHeader
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSparkline
import dev.absolutelr.design.LrTag
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.design.color
import dev.absolutelr.sysinfo.Parsers
import dev.absolutelr.sysinfo.Quality
import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.SystemSnapshot
import dev.absolutelr.sysinfo.ThermalLevel
import java.util.Locale

@Composable
fun CenterScreen(vm: CenterViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val bars = WindowInsets.systemBars.asPaddingValues()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Lr.colors.background),
        contentPadding = PaddingValues(
            start = LrSpacing.l,
            end = LrSpacing.l,
            top = bars.calculateTopPadding() + LrSpacing.l,
            bottom = bars.calculateBottomPadding() + LrSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(LrSpacing.m),
    ) {
        item { Header(state) }
        item { Legend() }
        val s = state.snapshot
        if (s == null) {
            item { LrText("Leyendo sensores…", color = Lr.colors.textTertiary) }
        } else {
            item { ThermalCard(s, state.history) }
            item { BatteryCard(s, state.history) }
            item { CpuGpuCard(s, state.history) }
            item { MemoryCard(s) }
            item { DisplayCard(s) }
        }
        item { DeviceCard(state) }
        item {
            LrText(
                "Muestreo cada 2 s solo con LR Center en pantalla. El historial cubre los últimos 5 min de esta sesión.",
                style = Lr.type.caption,
                color = Lr.colors.textTertiary,
            )
        }
    }
}

// ------------------------------------------------------------------ sections

@Composable
private fun Header(state: CenterState) {
    Column(Modifier.padding(bottom = LrSpacing.s)) {
        LrText("LR Center", style = Lr.type.title)
        LrText(
            "${state.device.model} · ${state.device.codename}",
            style = Lr.type.caption,
            color = Lr.colors.textSecondary,
        )
    }
}

@Composable
private fun Legend() {
    Row(horizontalArrangement = Arrangement.spacedBy(LrSpacing.s)) {
        QualityTag(Quality.MEASURED)
        QualityTag(Quality.ESTIMATED)
        QualityTag(Quality.UNAVAILABLE)
    }
}

@Composable
private fun ThermalCard(s: SystemSnapshot, h: History) {
    LrCard(Modifier.fillMaxWidth()) {
        LrSectionHeader("Térmico")
        val level = s.thermal.level.value
        Row(verticalAlignment = Alignment.CenterVertically) {
            LrText(
                level?.label ?: "—",
                style = Lr.type.numericLarge,
                color = (level?.tone() ?: LrTone.Muted).color(),
                modifier = Modifier.weight(1f),
            )
            QualityTag(s.thermal.level.quality)
        }
        ReadingRow("Margen térmico (headroom)", s.thermal.headroom) { fmt1(it) }
        if (s.thermal.headroom.isAvailable) LrSparkline(h.headroom, Modifier.padding(vertical = LrSpacing.xs))
        val zones = s.thermal.zones
        if (zones.isAvailable) {
            zones.value!!.forEach { z -> LrMetricRow(z.name, "${fmt1(z.tempC)} °C", tag = { QualityTag(zones.quality) }) }
        } else {
            ReadingRow("Zonas térmicas", zones) { "" }
        }
    }
}

@Composable
private fun BatteryCard(s: SystemSnapshot, h: History) {
    val b = s.battery
    LrCard(Modifier.fillMaxWidth()) {
        LrSectionHeader("Batería")
        Row(verticalAlignment = Alignment.Bottom) {
            LrText(b.levelPercent.value?.let { "$it %" } ?: "—", style = Lr.type.numericLarge)
            Spacer(Modifier.width(LrSpacing.m))
            LrText(
                listOfNotNull(b.status.value, b.source.value).joinToString(" · "),
                color = Lr.colors.textSecondary,
                modifier = Modifier.padding(bottom = LrSpacing.xs),
            )
        }
        Spacer(Modifier.height(LrSpacing.s))
        ReadingRow("Corriente", b.currentMa, showNote = true) { "$it mA" }
        if (b.currentMa.isAvailable) LrSparkline(h.currentMa, Modifier.padding(vertical = LrSpacing.xs))
        ReadingRow("Potencia", b.powerW) { "${fmt2(it)} W" }
        ReadingRow("Temperatura", b.temperatureC) { "${fmt1(it)} °C" }
        if (b.temperatureC.isAvailable) {
            LrSparkline(h.batteryTempC, Modifier.padding(vertical = LrSpacing.xs), color = Lr.colors.textSecondary)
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
        LrSectionHeader("CPU · GPU")
        LrText(s.cpu.soc, style = Lr.type.label, color = Lr.colors.textSecondary)
        Spacer(Modifier.height(LrSpacing.s))
        val clusters = s.cpu.clusters
        if (clusters.isAvailable) {
            clusters.value!!.forEach { c ->
                val name = if (c.cpus.isEmpty()) "Clúster" else "CPU ${c.cpus.first()}–${c.cpus.last()}"
                val freq = "${c.curMhz ?: "—"} / ${c.maxMhz ?: "—"} MHz"
                LrMetricRow(
                    label = if (c.governor != null) "$name · ${c.governor}" else name,
                    value = freq,
                    tag = { QualityTag(clusters.quality) },
                )
            }
            LrSparkline(h.primeCoreMhz, Modifier.padding(vertical = LrSpacing.xs))
            LrText("Frecuencia del núcleo principal", style = Lr.type.caption, color = Lr.colors.textTertiary)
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
        LrSectionHeader("Memoria y almacenamiento")
        val total = m.totalBytes.value
        val avail = m.availableBytes.value
        if (total != null && avail != null && total > 0) {
            UsageBlock("RAM", total - avail, total, m.totalBytes.quality)
        } else {
            ReadingRow("RAM", m.totalBytes) { "" }
        }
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
        if (sT != null && sA != null && sT > 0) {
            UsageBlock("Almacenamiento", sT - sA, sT, st.totalBytes.quality)
        } else {
            ReadingRow("Almacenamiento", st.totalBytes) { "" }
        }
    }
}

@Composable
private fun DisplayCard(s: SystemSnapshot) {
    val d = s.display
    LrCard(Modifier.fillMaxWidth()) {
        LrSectionHeader("Pantalla")
        ReadingRow("Frecuencia actual", d.currentHz, showNote = true) { "${fmt0(it)} Hz" }
        ReadingRow("Frecuencias soportadas", d.supportedHz) { list -> list.joinToString(" · ") { fmt0(it) } + " Hz" }
        ReadingRow("Resolución", d.resolution) { it }
    }
}

@Composable
private fun DeviceCard(state: CenterState) {
    val d = state.device
    LrCard(Modifier.fillMaxWidth()) {
        LrSectionHeader("Sistema")
        LrMetricRow("Android", d.android)
        LrMetricRow("Parche de seguridad", d.securityPatch)
        LrMetricRow("SoC", d.soc)
        LrMetricRow("Kernel", d.kernel)
        LrText(d.build, style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 2)
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun UsageBlock(label: String, used: Long, total: Long, quality: Quality) {
    LrMetricRow(
        label = label,
        value = "${Parsers.formatBytes(used)} / ${Parsers.formatBytes(total)}",
        tag = { QualityTag(quality) },
    )
    val f = used.toFloat() / total
    LrProgressBar(
        f,
        Modifier.padding(bottom = LrSpacing.s),
        color = if (f > 0.9f) Lr.colors.warning else Lr.colors.textPrimary,
    )
}

/** A metric row that always shows provenance, and the reason when a value is missing. */
@Composable
private fun <T> ReadingRow(
    label: String,
    reading: Reading<T>,
    showNote: Boolean = false,
    format: (T) -> String,
) {
    val v = reading.value
    LrMetricRow(
        label = label,
        value = if (v != null && reading.quality != Quality.UNAVAILABLE) format(v) else "—",
        tag = { QualityTag(reading.quality) },
    )
    val note = reading.note
    if (note != null && (showNote || reading.quality == Quality.UNAVAILABLE)) {
        LrText(
            note,
            style = Lr.type.caption,
            color = Lr.colors.textTertiary,
            modifier = Modifier.padding(bottom = LrSpacing.xs),
        )
    }
}

@Composable
private fun QualityTag(q: Quality) = when (q) {
    Quality.MEASURED -> LrTag("Medido", LrTone.Neutral)
    Quality.ESTIMATED -> LrTag("Estimado", LrTone.Accent)
    Quality.UNAVAILABLE -> LrTag("No disponible", LrTone.Muted)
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
