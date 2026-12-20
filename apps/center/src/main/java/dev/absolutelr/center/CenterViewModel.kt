package dev.absolutelr.center

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.sysinfo.DeviceInfo
import dev.absolutelr.sysinfo.DeviceSnapshot
import dev.absolutelr.sysinfo.SystemReader
import dev.absolutelr.sysinfo.SystemSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Rolling buffers of the values worth seeing as a trend. NaN = no reading for that sample. */
data class History(
    val currentMa: List<Float> = emptyList(),
    val batteryTempC: List<Float> = emptyList(),
    val headroom: List<Float> = emptyList(),
    val primeCoreMhz: List<Float> = emptyList(),
) {
    fun append(s: SystemSnapshot): History = append(
        currentMa = s.battery.currentMa.value?.toFloat(),
        batteryTempC = s.battery.temperatureC.value,
        headroom = s.thermal.headroom.value,
        primeCoreMhz = s.cpu.clusters.value?.lastOrNull()?.curMhz?.toFloat(),
    )

    /** Missing readings become NaN so every series keeps the same time axis. */
    fun append(currentMa: Float?, batteryTempC: Float?, headroom: Float?, primeCoreMhz: Float?): History = History(
        currentMa = this.currentMa.push(currentMa),
        batteryTempC = this.batteryTempC.push(batteryTempC),
        headroom = this.headroom.push(headroom),
        primeCoreMhz = this.primeCoreMhz.push(primeCoreMhz),
    )

    private fun List<Float>.push(v: Float?): List<Float> = (this + (v ?: Float.NaN)).takeLast(MAX_SAMPLES)

    companion object {
        const val MAX_SAMPLES = 150 // 5 min at 2 s
    }
}

data class CenterState(
    val device: DeviceSnapshot,
    val snapshot: SystemSnapshot? = null,
    val history: History = History(),
)

class CenterViewModel(app: Application) : AndroidViewModel(app) {
    private val reader = SystemReader(app)
    private val device = DeviceInfo.read()

    // Survives the screen going away and coming back while the process lives.
    private var history = History()

    /**
     * Sampling runs only while the UI is collecting (WhileSubscribed): LR Center
     * costs nothing when it is not on screen.
     */
    val state: StateFlow<CenterState> = flow {
        while (true) {
            emit(reader.snapshot())
            delay(SAMPLE_MS)
        }
    }
        .flowOn(Dispatchers.IO)
        .map { s ->
            history = history.append(s)
            CenterState(device, s, history)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CenterState(device))

    companion object {
        const val SAMPLE_MS = 2_000L
    }
}
