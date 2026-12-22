package dev.absolutelr.camera.ai

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Log
import dev.absolutelr.camera.process.FusionNative

/**
 * LRNet on this phone: the project's own network, included in the app, running locally with ncnn.
 *
 * GPU or CPU is not assumed. The first time, both are timed on the same tile and their results compared; the GPU is only
 * used if it gives the same picture and is faster. A driver that crashes is remembered and never tried again.
 * Nothing is loaded when the app starts: only when a photo needs it.
 */
object NeuralEngine {
    data class Report(val gpuName: String?, val gpuMsPerMp: Float?, val gpuError: Float?, val gpuOk: Boolean, val cpuMsPerMp: Float?, val chosen: String, val note: String)

    private const val TAG = "LrNeural"
    private const val CPU = 0
    private const val GPU = 1
    private val lock = Any()
    private var handle = 0L
    private var backend = -1
    @Volatile var report: Report? = null
        private set
    val loaded: Boolean get() = handle != 0L

    private fun prefs(c: Context) = c.getSharedPreferences("lr_neural", Context.MODE_PRIVATE)
    private fun stamp(c: Context): String = "${Build.FINGERPRINT.hashCode()}-${c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode}"

    /** Handle for the engine, or 0 if it is not available. Slow the first time (seconds): call from a worker thread. */
    fun acquire(c: Context): Long = synchronized(lock) {
        if (handle != 0L) return handle
        val p = prefs(c)
        if (p.getString("stamp", null) != stamp(c) || !p.contains("backend")) measure(c)
        val b = p.getInt("backend", CPU)
        handle = create(c, b).takeIf { it != 0L } ?: if (b == GPU) create(c, CPU) else 0L
        backend = b
        if (report == null) report = stored(c)
        handle
    }

    /** Frees its memory (weights, GPU buffers). It loads again by itself when needed. */
    fun release() = synchronized(lock) { if (handle != 0L) { FusionNative.netDestroy(handle); handle = 0L } }

    private fun create(c: Context, b: Int): Long = runCatching {
        val param = c.assets.open("ai/lrnet.param").use { it.readBytes().toString(Charsets.US_ASCII) }
        val weights = c.assets.open("ai/lrnet.bin").use { it.readBytes() }
        FusionNative.netCreate(param, weights, b, FusionNative.cores().coerceAtMost(4))
    }.onFailure { Log.w(TAG, "create", it) }.getOrDefault(0L)

    /** Times CPU and GPU and keeps the winner. */
    @SuppressLint("ApplySharedPref") // must be on disk before touching the GPU: a driver crash kills the process
    fun measure(c: Context): Report = synchronized(lock) {
        release()
        val p = prefs(c)
        val st = stamp(c)
        val crashed = p.getString("trying_gpu", null) == st
        val cpu = create(c, CPU)
        val cpuR = if (cpu != 0L) FusionNative.netProbe(cpu, 0) else null
        var gpuName: String? = null
        var gpuR: FloatArray? = null
        if (!crashed && cpu != 0L) {
            p.edit().putString("trying_gpu", st).commit()
            val gpu = create(c, GPU)
            if (gpu != 0L) {
                gpuName = FusionNative.netDevice(gpu)
                gpuR = FusionNative.netProbe(gpu, cpu)
                FusionNative.netDestroy(gpu)
            }
            p.edit().remove("trying_gpu").commit()
        }
        if (cpu != 0L) FusionNative.netDestroy(cpu)
        val gpuOk = gpuR != null && gpuR[0] > 0.5f
        val useGpu = gpuOk && (cpuR == null || gpuR!![1] < cpuR[1])
        val note = when {
            crashed -> "El controlador de la GPU falló antes: se usa la CPU"
            cpuR == null -> "La red no se pudo cargar"
            gpuName == null -> "Sin Vulkan utilizable"
            !gpuOk -> "La GPU dio otro resultado (diferencia ${gpuR?.get(2)}): se usa la CPU"
            useGpu -> "La GPU gana y da el mismo resultado"
            else -> "La CPU es más rápida en este teléfono"
        }
        val r = Report(gpuName, gpuR?.get(1)?.takeIf { it > 0 }, gpuR?.get(2), gpuOk, cpuR?.get(1)?.takeIf { it > 0 }, if (useGpu) "GPU (Vulkan)" else "CPU (NEON)", note)
        p.edit().putString("stamp", st).putInt("backend", if (useGpu) GPU else CPU).putString("gpu", gpuName)
            .putFloat("gpu_ms", r.gpuMsPerMp ?: -1f).putFloat("gpu_err", r.gpuError ?: -1f).putBoolean("gpu_ok", gpuOk).putFloat("cpu_ms", r.cpuMsPerMp ?: -1f)
            .putString("note", note).commit()
        report = r
        r
    }

    /** Result of the last measurement, without loading anything. */
    fun stored(c: Context): Report? {
        val p = prefs(c)
        if (!p.contains("backend")) return null
        fun f(k: String) = p.getFloat(k, -1f).takeIf { it >= 0f }
        return Report(p.getString("gpu", null), f("gpu_ms"), f("gpu_err"), p.getBoolean("gpu_ok", false), f("cpu_ms"),
            if (p.getInt("backend", CPU) == GPU) "GPU (Vulkan)" else "CPU (NEON)", p.getString("note", "").orEmpty())
    }

    /** Expected seconds for a photo of [megapixels], from the measurement. Null if it was never measured. */
    fun estimate(c: Context, megapixels: Float): Float? = stored(c)?.let { (if (it.chosen.startsWith("GPU")) it.gpuMsPerMp else it.cpuMsPerMp)?.times(megapixels)?.div(1000f) }
}
