package dev.absolutelr.camera.diag

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import dev.absolutelr.camera.BuildConfig
import dev.absolutelr.camera.CameraController
import dev.absolutelr.camera.ai.NeuralEngine
import dev.absolutelr.camera.capture.ShotKind
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.process.EngineParams
import dev.absolutelr.camera.process.EngineStats
import dev.absolutelr.camera.process.FusionNative
import dev.absolutelr.camera.process.SensorInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Measurements on this phone, one after another, with the camera running. It takes no photos: the bursts it captures are
 * thrown away and the developing is timed on a synthetic one, so the numbers can be compared between versions.
 */
class Bench(private val context: Context, private val c: CameraController) {
    private fun f(v: Float?, unit: String = "", d: Int = 0) = if (v == null) "sin medir" else String.format(Locale("es", "AR"), "%.${d}f", v) + unit

    suspend fun run(say: (String) -> Unit): String {
        val sb = StringBuilder()
        val health = Health(context)
        fun line(s: String) { sb.append(s).append('\n') }
        line("LR Camera ${BuildConfig.VERSION_NAME} · Banco de pruebas")
        line("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} · ${Build.DISPLAY}")
        val h0 = withContext(Dispatchers.Default) { health.read(true) }
        line("Al empezar: batería ${h0.batteryPct} % a ${f(h0.batteryC, " °C", 1)}, estado térmico ${h0.thermalLabel}")

        line("\n— Inicio —")
        line("Proceso → visor: ${f(Perf.coldStartMs?.toFloat(), " ms")}")
        line("Abrir la cámara: ${f(Perf.openMs.median, " ms")} (mediana de ${Perf.openMs.size})")
        line("Cambio de modo: ${f(Perf.modeMs.median, " ms")} (mediana de ${Perf.modeMs.size})")

        val e = c.engine
        if (e.state.value.open) {
            say("Visor: 8 segundos")
            e.clock.reset()
            health.read(false)
            delay(8000)
            val r = e.clock.report()
            val h = withContext(Dispatchers.Default) { health.read(true) }
            val st = e.state.value
            line("\n— Visor —")
            line("Combinación: ${st.plan?.label} · ${st.raw?.let { "${it.label} ${it.size}" } ?: "sin RAW"} · anillo ${if (st.ringOn) "activo (${st.ringReady} cuadros)" else "apagado"}")
            line("Cámara: ${f(r?.fps, " fps", 1)} (pedido ${st.fpsTarget}) · peor intervalo ${f(r?.worstMs, " ms", 1)} · variación ${f(r?.jitterMs, " ms", 2)} · perdidos ${r?.dropped ?: "?"} de ${r?.frames ?: "?"}")
            line("Con el visor abierto: CPU ${f(h.cpuPct, " %")} de un núcleo · memoria ${h.pssMb} MB · corriente ${h.currentMa ?: "?"} mA")
            if (st.ringOn) {
                say("Visor sin guardar RAW")
                e.allowRing(false)
                delay(700)
                e.clock.reset()
                delay(4000)
                line("Sin guardar RAW recientes: ${f(e.clock.report()?.fps, " fps", 1)}")
                e.allowRing(true)
                delay(900)
            }
            say("Enfoque")
            val before = e.focusMs.size
            repeat(3) { i -> e.focusAt(0.5f, 0.42f + 0.08f * i, false); delay(1300); e.releaseFocus(); delay(700) }
            line("\n— Enfoque —")
            line("Tiempo hasta foco fijo: ${f(e.focusMs.median, " ms")} (${e.focusMs.size - before} de 3 logrados ahora)")

            if (st.raw != null) {
                say("Disparo: 5 ráfagas que no se guardan")
                line("\n— Disparo —")
                val lag = ArrayList<Float>()
                val total = ArrayList<Float>()
                repeat(5) {
                    delay(500)
                    val press = SystemClock.elapsedRealtimeNanos()
                    val plan = ShotPlanner.plan(ShotKind.AUTO, e.scene(), e.limits!!, e.ringReady, 8)
                    val shot = e.shoot(plan, press) ?: return@repeat
                    lag += shot.lagMs
                    total += shot.captureMs
                    FusionNative.destroy(shot.handle)
                }
                line("Instante de la foto respecto del toque: ${lag.joinToString { f(it) }} ms (negativo = anterior al toque)")
                line("Toque → cámara libre: ${total.joinToString { f(it) }} ms")
                Perf.lagMs.median?.let { line("En tus fotos: ${f(it, " ms")} (mediana de ${Perf.lagMs.size})") }
            }
        } else line("\nVisor: la cámara no estaba abierta")

        line("\n— Revelado (ráfaga sintética de 8 cuadros de 4080×3072) —")
        withContext(Dispatchers.Default) {
            for ((label, threads, scale) in listOf(Triple("todos los núcleos", 0, 1), Triple("4 núcleos", 4, 1), Triple("50 MP multicuadro", 0, 2))) {
                say("Revelado: $label")
                val s = develop(threads, scale)
                line(if (s == null) "$label: falló" else "$label: ${s.msTotal} ms (alinear ${s.msAlign}, fusionar ${s.msGuide}, analizar ${s.msAnalyse}, revelar ${s.msTiles}) · memoria del motor ${s.peakMb.toInt()} MB")
            }
            Perf.developMs.median?.let { line("En tus fotos: ${f(it, " ms")} (mediana de ${Perf.developMs.size})") }
            say("IA: CPU y GPU")
            val n = NeuralEngine.measure(context)
            line("\n— IA (LRNet) —")
            line("GPU ${n.gpuName ?: "no disponible"}: ${f(n.gpuMsPerMp, " ms por MP")} · CPU: ${f(n.cpuMsPerMp, " ms por MP")} · diferencia ${f(n.gpuError, "", 4)}")
            line("Se usa ${n.chosen}. ${n.note}.")
        }
        val h1 = withContext(Dispatchers.Default) { health.read(true) }
        line("\nAl terminar: batería ${h1.batteryPct} % a ${f(h1.batteryC, " °C", 1)}, estado térmico ${h1.thermalLabel}, margen térmico ${f(h1.headroom, "", 2)}, memoria ${h1.pssMb} MB")
        return sb.toString()
    }

    private fun develop(threads: Int, scale: Int): EngineStats? {
        val b = FusionNative.synthetic(4080, 3072, 8)
        if (b == 0L) return null
        val out = File(context.cacheDir, "bench.jpg")
        try {
            val stats = FloatArray(EngineStats.SIZE)
            val s = SensorInfo(0, floatArrayOf(64f, 64f, 64f, 64f), 1023f, floatArrayOf(2f, 1f, 1f, 1.6f), floatArrayOf(1.6f, -0.45f, -0.15f, -0.2f, 1.5f, -0.3f, 0f, -0.55f, 1.55f))
            val r = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use {
                FusionNative.develop(b, s.pack(), 0, null, 0, 0, EngineParams(scale = scale, rotation = 90, threads = threads).pack(), null, null, null, it.fd, null, null, 0L, stats)
            }
            return if (r == 0) EngineStats(stats) else null
        } finally {
            FusionNative.destroy(b)
            out.delete()
        }
    }
}
