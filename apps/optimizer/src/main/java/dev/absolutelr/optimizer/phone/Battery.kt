package dev.absolutelr.optimizer.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Immutable
import dev.absolutelr.sysinfo.BatteryReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What the ring of the hole shows. [watts] is worked out from the voltage and the current that the phone measures; null if it does not tell. */
@Immutable
data class Power(val level: Int, val charging: Boolean, val watts: Float?, val celsius: Float?)

/** It is read when Android says that something changed, and only while the app is in sight: there is no clock. */
class Battery(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val reader = BatteryReader(app)
    private val _now = MutableStateFlow<Power?>(null)
    val now: StateFlow<Power?> = _now
    private var on = false

    private val news = object : BroadcastReceiver() {
        override fun onReceive(context: Context, i: Intent) {
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            scope.launch(Dispatchers.IO) {
                val b = reader.read()
                val level = b.levelPercent.value ?: return@launch
                // the sign depends on the maker: whether it goes in or out is told by the cable
                _now.value = Power(level, plugged, b.powerW.value?.let(::abs)?.takeIf { it > 0.02f }, b.temperatureC.value?.takeIf { it > 0f })
            }
        }
    }

    fun start() { if (!on) { on = true; app.registerReceiver(news, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } }
    fun stop() { if (on) { on = false; app.unregisterReceiver(news) } }
}
