package dev.absolutelr.camera.diag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.hardware.camera2.CameraExtensionCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import dev.absolutelr.camera.BuildConfig
import dev.absolutelr.camera.CameraController
import dev.absolutelr.camera.LrMode
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.compare.ImageMetrics
import dev.absolutelr.camera.phone.ExtensionShot
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.phone.VendorMap
import dev.absolutelr.camera.store.PhotoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * The same scene through every way of developing it that this phone gives to the app: LR Fusion, the phone's own processor and the
 * manufacturer's extensions. The photos stay in the gallery to be looked at; the numbers only describe them. This is how it is
 * decided, mode by mode, whether our engine or Xiaomi's is worth using: on the real phone, not by assumption.
 */
class Duel(private val context: Context, private val c: CameraController) {
    private class Entry(val label: String, val uri: Uri?, val ms: Long, val why: String?) { var size = ""; var m: ImageMetrics? = null }

    suspend fun run(say: (String) -> Unit): String {
        val sb = StringBuilder("LR Camera ${BuildConfig.VERSION_NAME} · Duelo de motores\n${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} · ${Build.DISPLAY}\n")
        val all = ArrayList<Entry>()
        suspend fun shot(label: String, tag: String, e: PhotoEngine, m: LrMode) {
            say(label)
            val t = SystemClock.elapsedRealtime()
            val r = runCatching { c.trial(e, m, tag) }
            all += Entry(label, r.getOrNull(), SystemClock.elapsedRealtime() - t, r.exceptionOrNull()?.message ?: if (r.getOrNull() == null) "no entregó la foto" else null)
        }
        try {
            shot("LR Fusion · Foto", "duelo1_LR", PhotoEngine.LR, LrMode.PHOTO)
            val need = c.ui.value.engine.need
            val dark = need > ShotPlanner.DIM
            val lens = c.ui.value.engine.lens
            sb.append("Escena: ").append(if (need > ShotPlanner.DARK) "oscura" else if (dark) "con poca luz" else "con buena luz").append(" (ISO·s ${"%.1f".format(Locale.ROOT, need)})\n")
            shot("${PhoneCamera.brand} (sistema) · Foto", "duelo2_sistema", PhotoEngine.ORIGINAL, LrMode.PHOTO)
            shot("LR Realista · Foto", "duelo2_realista", PhotoEngine.REALIST, LrMode.PHOTO)
            shot("LR Fusión con ${PhoneCamera.brand} · Foto", "duelo2_fusion", PhotoEngine.FUSION, LrMode.PHOTO)
            shot("LR Máxima · Foto", "duelo2_maxima", PhotoEngine.MAX, LrMode.PHOTO)
            val special = if (dark) LrMode.NIGHT else LrMode.HDR
            shot("LR Fusion · ${special.label}", "duelo3_LR_${special.name}", PhotoEngine.LR, special)
            if (lens != null) {
                if ((if (dark) android.hardware.camera2.CameraMetadata.CONTROL_SCENE_MODE_NIGHT else android.hardware.camera2.CameraMetadata.CONTROL_SCENE_MODE_HDR) in lens.sceneModes)
                    shot("${PhoneCamera.brand} (sistema) · ${special.label}", "duelo4_sistema_${special.name}", PhotoEngine.ORIGINAL, special)
                val x = ExtensionShot(context)
                val offered = x.offered(lens.id)
                sb.append("Extensiones que ofrece el fabricante: ").append(offered.joinToString { ExtensionShot.name(it) }.ifEmpty { "ninguna" }).append('\n')
                val wanted = listOf(CameraExtensionCharacteristics.EXTENSION_AUTOMATIC, if (dark) CameraExtensionCharacteristics.EXTENSION_NIGHT else CameraExtensionCharacteristics.EXTENSION_HDR).filter { it in offered }
                for ((i, e) in wanted.withIndex()) {
                    val label = "${PhoneCamera.brand} (extensión) · ${ExtensionShot.name(e)}"
                    say(label)
                    val (uri, s) = c.trialExtension(x, lens, e, "duelo${5 + i}_extension")
                    all += Entry(label, uri, s.ms, s.why)
                }
                val keys = context.getSystemService(CameraManager::class.java).getCameraCharacteristics(lens.id).let { ExtensionShot.vendorKeys(it) }
                keysReport(sb, keys)
            }
        } finally {
            say("Volviendo a la cámara")
            c.endTrial()
        }
        say("Midiendo las fotos")
        withContext(Dispatchers.Default) { for (e in all) e.uri?.let { runCatching { measure(e, it) } } }
        sb.append("\n— Resultados —\n")
        for (e in all) {
            sb.append("\n").append(e.label).append('\n')
            val m = e.m
            if (e.why != null || m == null) { sb.append("  ").append(e.why ?: "no se pudo medir").append('\n'); continue }
            sb.append("  ${e.size} · ${"%.1f".format(Locale.ROOT, e.ms / 1000f)} s en total\n")
            sb.append("  detalle ${f(m.detail)} · ruido ${f(m.noise)} · brillo ${f(m.lightness)} · color ${f(m.chroma)}\n")
            sb.append("  quemado ${f(m.clippedHighlightsPct)} % · negro cerrado ${f(m.crushedShadowsPct)} %\n")
        }
        sb.append("\n«detalle» también sube con ruido o con nitidez exagerada: hay que mirar las fotos. Están en la galería, con «duelo» en el nombre.\n")
        return sb.toString().also { runCatching { File(context.filesDir, FILE).writeText(it) } }
    }

    private fun keysReport(sb: StringBuilder, keys: List<String>) {
        val g = VendorMap.group(keys)
        sb.append("Parámetros del fabricante a la vista de esta app: ${keys.size}\n")
        for ((k, v) in g) sb.append("  $k: ${v.size} (${v.take(4).joinToString { it.substringAfter("xiaomi.").substringAfter("com.") }}${if (v.size > 4) "…" else ""})\n")
    }

    private fun f(v: Float) = "%.2f".format(Locale.ROOT, v)

    /** Noise and detail on the middle of the picture (the same piece of scene in all of them), the rest on the whole of it. */
    private fun measure(e: Entry, uri: Uri) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val w = o.outWidth
        val h = o.outHeight
        e.size = "$w×$h"
        val side = (minOf(w, h) / 3) and 1.inv()
        val dec = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        val cut = dec.decodeRegion(Rect(w / 2 - side / 2, h / 2 - side / 2, w / 2 + side / 2, h / 2 + side / 2), null)
        dec.recycle()
        val a = metrics(Bitmap.createScaledBitmap(cut, 1000, 1000, true))
        val small = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((maxOf(w, h) / 1000).coerceAtLeast(1)) })
        val b = metrics(small)
        e.m = b.copy(detail = a.detail, noise = a.noise)
    }

    private fun metrics(b: Bitmap): ImageMetrics { val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); return ImageMetrics.compute(px, b.width, b.height) }

    companion object {
        private const val FILE = "duelo.txt"
        fun last(context: Context): String? = runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull()
    }
}
