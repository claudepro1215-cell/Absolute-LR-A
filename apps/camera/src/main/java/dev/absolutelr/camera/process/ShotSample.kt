package dev.absolutelr.camera.process

import android.os.Build
import android.os.ParcelFileDescriptor
import dev.absolutelr.camera.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.math.sqrt

private typealias Stage = (ShotSpec) -> Triple<SensorInfo, EngineParams, Int>?

/**
 * A piece of a shot, to study it on a computer: the middle of every RAW frame as it left the sensor, the values it was
 * developed with, what the engine did with it and a picture of each stage of the development, in one zip small enough to send.
 * `tools/fusion-lab/replay.cpp` develops it again. It carries no location: the app never asks for it.
 */
class ShotSample private constructor(private val raw: File, private val spec: ShotSpec) {
    fun zip(out: OutputStream, result: JSONObject) {
        ZipOutputStream(out.buffered(1 shl 16)).use { z ->
            z.setLevel(Deflater.BEST_SPEED)  // sensor noise hardly compresses
            fun entry(name: String, write: () -> Unit) { z.putNextEntry(ZipEntry(name)); write(); z.closeEntry() }
            entry("muestra.raw") { raw.inputStream().use { it.copyTo(z, 1 shl 18) } }
            entry("muestra.json") { z.write(spec.toJson().toByteArray()) }
            entry("historial.json") { z.write(result.toString(1).toByteArray()) }
            for ((name, what) in STAGES) stage(what)?.let { j -> entry("$name.jpg") { z.write(j) } }
            entry("leeme.txt") {
                z.write(
                    """
                    |Muestra RAW de LR Camera ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
                    |${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}
                    |
                    |Es el centro de todos los cuadros de la foto ${spec.name}, tal como salieron del sensor, con los datos con
                    |que se reveló. No incluye la ubicación. Se vuelve a revelar con tools/fusion-lab/replay.cpp.
                    |
                    |Las imágenes muestran el mismo recorte en cada etapa, con el mismo criterio de exposición y color:
                    |  1_un_cuadro   el RAW de referencia solo, sin fusionar ni limpiar
                    |  2_fusion      todos los cuadros alineados y sumados
                    |  3_sin_ruido   después de separar ruido de textura
                    |  4_nitidez     después de recuperar el desenfoque de la lente
                    |  5_final       con el tratamiento por zonas y las sombras: como la foto
                    |  6_otro_color  la final con la matriz de color del procesador del teléfono en lugar de la calibración del sensor
                    |
                    """.trimMargin().toByteArray(),
                )
            }
        }
    }

    /** The sample developed up to a point. Null if it does not apply or it failed: a sample without a picture is still useful. */
    private fun stage(what: Stage): ByteArray? = runCatching {
        val (sensor, params, frames) = what(spec) ?: return null
        val handle = ParcelFileDescriptor.open(raw, ParcelFileDescriptor.MODE_READ_ONLY).use { FusionNative.load(it.fd) }
        if (handle == 0L) return null
        val out = File(raw.path + ".jpg")
        try {
            if (frames > 0) FusionNative.trim(handle, frames)
            val p = params.copy(scale = 1, cropW = 0, cropH = 0, jpegQuality = 95, ultraHdr = false)
            val r = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use {
                FusionNative.develop(handle, sensor.pack(), sensor.cfa, sensor.lsc, sensor.lscW, sensor.lscH, p.pack(), spec.faces.takeIf { f -> f.isNotEmpty() }, null, null, it.fd, null, null, FloatArray(EngineStats.SIZE))
            }
            if (r == 0) out.readBytes() else null
        } finally { FusionNative.destroy(handle); out.delete() }
    }.getOrNull()

    fun delete() { raw.delete() }

    companion object {
        /** Development up to each stage, in order. The number of frames 0 means all of them. */
        private val STAGES: List<Pair<String, Stage>> = listOf(
            "1_un_cuadro" to { s -> Triple(s.sensor, s.params.copy(denoise = 0f, sharpen = 0f, regions = false), 1) },
            "2_fusion" to { s -> Triple(s.sensor, s.params.copy(denoise = 0f, sharpen = 0f, regions = false), 0) },
            "3_sin_ruido" to { s -> Triple(s.sensor, s.params.copy(sharpen = 0f, regions = false), 0) },
            "4_nitidez" to { s -> Triple(s.sensor, s.params.copy(regions = false), 0) },
            "5_final" to { s -> Triple(s.sensor, s.params, 0) },
            "6_otro_color" to { s -> s.sensor.otherCcm?.let { Triple(s.sensor.copy(ccm = it), s.params, 0) } },
        )
        /** RAW bytes of a sample: shows texture and still fits in a message. */
        private const val BYTES = 21_000_000.0

        /** Middle rectangle [x, y, w, h] of a burst of [w]×[h]. Multiples of 64 keep the colour pattern of the sensor. */
        fun window(w: Int, h: Int, frames: Int, tenBits: Boolean): IntArray {
            val side = sqrt(BYTES / (frames.coerceAtLeast(1) * (if (tenBits) 1.25 else 2.0)))
            var cw = min(w.toDouble(), side)
            val ch = min(h.toDouble(), side * side / cw)
            cw = min(w.toDouble(), side * side / ch)  // a burst cropped by the zoom may be short: use the width it leaves
            val iw = cw.toInt() / 64 * 64
            val ih = ch.toInt() / 64 * 64
            return intArrayOf((w - iw) / 2 / 4 * 4, (h - ih) / 2 / 4 * 4, iw, ih)
        }

        /** Must run before developing: the engine repairs pixels in place. Null if it could not be written. */
        fun cut(handle: Long, spec: ShotSpec, dir: File): ShotSample? {
            val size = IntArray(2).also { FusionNative.size(handle, it) }
            val (x, y, w, h) = window(size[0], size[1], FusionNative.count(handle), spec.sensor.white < 1024)
            if (w < 128 || h < 128) return null
            val file = File(dir, "${spec.id}.sample")
            val ok = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
                .use { FusionNative.saveWindow(handle, x, y, w, h, it.fd) }
            if (!ok) { file.delete(); return null }
            return ShotSample(file, spec.window(x, y, w, h))
        }
    }
}
