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

/**
 * A piece of a shot, to study it on a computer: the middle of every RAW frame as it left the sensor, the values it was
 * developed with and what the engine did with it, in one zip small enough to send. `tools/fusion-lab/replay.cpp`
 * develops it again. It carries no location: the app never asks for it.
 */
class ShotSample private constructor(private val raw: File, private val spec: ShotSpec) {
    fun zip(out: OutputStream, result: JSONObject) {
        ZipOutputStream(out.buffered(1 shl 16)).use { z ->
            z.setLevel(Deflater.BEST_SPEED)  // sensor noise hardly compresses
            fun entry(name: String, write: () -> Unit) { z.putNextEntry(ZipEntry(name)); write(); z.closeEntry() }
            entry("muestra.raw") { raw.inputStream().use { it.copyTo(z, 1 shl 18) } }
            entry("muestra.json") { z.write(spec.toJson().toByteArray()) }
            entry("historial.json") { z.write(result.toString(1).toByteArray()) }
            entry("leeme.txt") {
                z.write(
                    """
                    |Muestra RAW de LR Camera ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
                    |${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}
                    |
                    |Es el centro de todos los cuadros de la foto ${spec.name}, tal como salieron del sensor, con los datos con
                    |que se reveló. No incluye la ubicación. Se vuelve a revelar con tools/fusion-lab/replay.cpp.
                    |
                    """.trimMargin().toByteArray(),
                )
            }
        }
    }

    fun delete() { raw.delete() }

    companion object {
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
