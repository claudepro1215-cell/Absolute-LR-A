package dev.absolutelr.gaming.session

import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.ThermalLevel

/** One look at the phone. Every value says whether it was measured, worked out, or could not be had and why. */
data class Vitals(
    val fps: Reading<Float> = none("Se mide durante el juego"),
    /** Frame times (ms) since the last look. */ val frames: FloatArray = FloatArray(0),
    val cpu: Reading<Float> = none(LINK),
    val core: Reading<Float> = none(LINK),
    val cpuMhz: Reading<Int> = none("No legible en este sistema"),
    val gpu: Reading<Float> = none(LINK),
    val gpuMhz: Reading<Int> = none(LINK),
    val tCpu: Reading<Float> = none(LINK),
    val tGpu: Reading<Float> = none(LINK),
    val tSkin: Reading<Float> = none(LINK),
    val tBattery: Reading<Float> = none("Sin datos de la batería"),
    val ramTotal: Reading<Long> = none("Sin datos de memoria"),
    val ramFree: Reading<Long> = none("Sin datos de memoria"),
    val level: Reading<Int> = none("Sin datos de la batería"),
    val charging: Boolean = false,
    val power: Reading<Float> = none("Se calcula con la batería descargando"),
    val thermal: Reading<ThermalLevel> = none("Sin datos térmicos"),
    val hz: Reading<Float> = none("Sin datos de la pantalla"),
    /** Busiest thread of the game. */ val thread: Reading<Float> = none(LINK), val threadName: String? = null,
    val gameRam: Reading<Long> = none(LINK),
    /** Android's own margin before a severe cut: 0 far, 1 there. */ val margin: Reading<Float> = none("Este teléfono no informa su margen térmico"), val marginSoon: Reading<Float> = none("Este teléfono no informa su margen térmico"),
    /** ms */ val tail: Reading<Float> = none(LINK),
) {
    val ramUsed: Reading<Long> get() { val t = ramTotal.value; val f = ramFree.value; return if (t != null && f != null) Reading.measured(t - f, ramFree.note) else none("Sin datos de memoria") }

    /** The temperature that says the most about how the game feels in the hand, and where it comes from. */
    val temperature: Pair<Reading<Float>, String> get() = when {
        tSkin.isAvailable -> tSkin to "carcasa"
        else -> tBattery to "batería"
    }

    companion object {
        const val LINK = "Android solo lo muestra con el enlace avanzado"
        private fun <T> none(why: String) = Reading.unavailable<T>(why)
    }
}
