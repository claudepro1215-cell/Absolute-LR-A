package dev.absolutelr.camera.capture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import kotlin.math.sqrt

/** How much the hand moves, from the gyroscope: decides exposure times and when a focus lock no longer applies. */
class MotionMeter(context: Context, private val handler: Handler) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val gyro: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val available: Boolean get() = gyro != null

    private val speed = FloatArray(64)
    private var n = 0
    private var lastNs = 0L
    /** Total rotation since start, rad (never decreases). */
    @Volatile var travelled = 0f
        private set

    fun start() { gyro?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, handler) } }
    fun stop() { manager.unregisterListener(this); synchronized(speed) { n = 0 }; lastNs = 0 }

    override fun onSensorChanged(e: SensorEvent) {
        val w = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        synchronized(speed) { speed[n % speed.size] = w; n++ }
        if (lastNs != 0L) { val dt = (e.timestamp - lastNs) / 1e9f; if (dt in 0f..0.2f && w > 0.02f) travelled += w * dt }
        lastNs = e.timestamp
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit

    /** RMS of the last ~0.4 s in rad/s; a cautious default without gyroscope. */
    fun shake(): Float = synchronized(speed) {
        val k = minOf(n, 20)
        if (k < 4) return 0.02f
        var s = 0f
        for (i in 1..k) { val v = speed[(n - i).mod(speed.size)]; s += v * v }
        sqrt(s / k)
    }
}
