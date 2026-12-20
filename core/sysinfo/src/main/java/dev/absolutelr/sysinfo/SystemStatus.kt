package dev.absolutelr.sysinfo

enum class Severity { OK, NOTICE, WARNING, CRITICAL }

data class Finding(val severity: Severity, val title: String, val detail: String)

data class StatusReport(val overall: Severity, val findings: List<Finding>) {
    val headline: String
        get() = when (overall) {
            Severity.OK -> "Todo en orden"
            Severity.NOTICE -> "Funcionando con observaciones"
            Severity.WARNING -> "Requiere atención"
            Severity.CRITICAL -> "Atención inmediata"
        }
}

/**
 * Turns real readings into a short status. Only values the device actually reported
 * are judged: an unavailable reading never produces a finding.
 * Thresholds are conservative and documented next to each rule.
 */
object SystemStatus {

    fun evaluate(s: SystemSnapshot): StatusReport {
        val f = ArrayList<Finding>()

        // Thermal HAL status is the platform's own judgement: trust it first.
        s.thermal.level.value?.let { level ->
            when {
                level >= ThermalLevel.SEVERE -> f += Finding(Severity.CRITICAL, "Temperatura crítica", "El sistema reporta estado térmico ${level.label.lowercase()}: el rendimiento se está limitando.")
                level == ThermalLevel.MODERATE -> f += Finding(Severity.WARNING, "Temperatura elevada", "Estado térmico moderado: puede haber reducción de rendimiento.")
                level == ThermalLevel.LIGHT -> f += Finding(Severity.NOTICE, "Algo de calor", "Estado térmico leve. Normal bajo carga.")
                else -> Unit
            }
        }

        // Li-ion: charging is usually limited above ~45 °C; > 50 °C is abnormal.
        s.battery.temperatureC.value?.let { t ->
            when {
                t >= 50f -> f += Finding(Severity.CRITICAL, "Batería muy caliente", "${fmt(t)} °C.")
                t >= 43f -> f += Finding(Severity.WARNING, "Batería caliente", "${fmt(t)} °C: la carga rápida puede limitarse.")
                else -> Unit
            }
        }

        s.battery.health.value?.let { h ->
            if (h != "Buena") f += Finding(Severity.WARNING, "Salud de batería: $h", "Según el HAL de batería.")
        }

        val total = s.memory.totalBytes.value
        val avail = s.memory.availableBytes.value
        if (s.memory.lowMemory.value == true) {
            f += Finding(Severity.WARNING, "Memoria baja", "Android está cerrando apps en segundo plano para liberar RAM.")
        } else if (total != null && avail != null && total > 0 && avail.toDouble() / total < 0.10) {
            f += Finding(Severity.NOTICE, "RAM casi llena", "Queda menos del 10 % disponible.")
        }

        val sTotal = s.storage.totalBytes.value
        val sFree = s.storage.availableBytes.value
        if (sTotal != null && sFree != null && sTotal > 0) {
            val free = sFree.toDouble() / sTotal
            when {
                free < 0.05 -> f += Finding(Severity.CRITICAL, "Almacenamiento casi lleno", "Queda menos del 5 %: el sistema puede volverse lento.")
                free < 0.10 -> f += Finding(Severity.WARNING, "Poco almacenamiento", "Queda menos del 10 % libre.")
                else -> Unit
            }
        }

        val overall = f.maxOfOrNull { it.severity } ?: Severity.OK
        return StatusReport(overall, f.sortedByDescending { it.severity })
    }

    private fun fmt(v: Float) = String.format(java.util.Locale.ROOT, "%.1f", v)
}
