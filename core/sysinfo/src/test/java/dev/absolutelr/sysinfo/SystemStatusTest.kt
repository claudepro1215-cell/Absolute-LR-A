package dev.absolutelr.sysinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemStatusTest {
    private fun <T> m(v: T) = Reading.measured(v)
    private fun <T> na() = Reading.unavailable<T>("n/a")

    private fun snapshot(
        thermal: ThermalLevel? = ThermalLevel.NONE,
        battTemp: Float? = 30f,
        health: String? = "Buena",
        lowMem: Boolean = false,
        memAvail: Long = 4_000,
        storageFree: Long = 100_000,
    ) = SystemSnapshot(
        atMillis = 0,
        battery = BatterySnapshot(m(80), m("Descargando"), m("Batería"), battTemp?.let { m(it) } ?: na(), m(4000), m(-300), na(), na(), na(), health?.let { m(it) } ?: na()),
        thermal = ThermalSnapshot(thermal?.let { m(it) } ?: na(), na(), na()),
        memory = MemorySnapshot(m(8_000L), m(memAvail), m(lowMem), na(), na()),
        storage = StorageSnapshot(m(1_000_000L), m(storageFree)),
        cpu = CpuSnapshot("SM8475", na(), na()),
        gpu = GpuSnapshot(na(), na(), na()),
        display = DisplaySnapshot(na(), na(), na()),
    )

    @Test fun healthyDevice() {
        val r = SystemStatus.evaluate(snapshot())
        assertEquals(Severity.OK, r.overall)
        assertTrue(r.findings.isEmpty())
        assertEquals("Todo en orden", r.headline)
    }

    @Test fun thermalSevereIsCritical() = assertEquals(Severity.CRITICAL, SystemStatus.evaluate(snapshot(thermal = ThermalLevel.SEVERE)).overall)

    @Test fun moderateIsWarning() = assertEquals(Severity.WARNING, SystemStatus.evaluate(snapshot(thermal = ThermalLevel.MODERATE)).overall)

    @Test fun hotBattery() = assertEquals(Severity.WARNING, SystemStatus.evaluate(snapshot(battTemp = 44f)).overall)

    @Test fun lowStorageCritical() = assertEquals(Severity.CRITICAL, SystemStatus.evaluate(snapshot(storageFree = 40_000)).overall)

    @Test fun lowMemoryFlag() = assertEquals(Severity.WARNING, SystemStatus.evaluate(snapshot(lowMem = true)).overall)

    @Test fun unavailableReadingsNeverProduceFindings() {
        val r = SystemStatus.evaluate(snapshot(thermal = null, battTemp = null, health = null))
        assertEquals(Severity.OK, r.overall)
    }

    @Test fun worstFindingFirst() {
        val r = SystemStatus.evaluate(snapshot(thermal = ThermalLevel.LIGHT, storageFree = 40_000))
        assertEquals(Severity.CRITICAL, r.findings.first().severity)
        assertEquals(2, r.findings.size)
    }
}
