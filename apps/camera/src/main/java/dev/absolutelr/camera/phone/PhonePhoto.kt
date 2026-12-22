package dev.absolutelr.camera.phone

import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import dev.absolutelr.camera.capture.Lens
import kotlin.math.abs
import kotlin.math.max

/** What a photo of the phone's camera app says about how it was taken: enough to take ours the same way. */
class PhonePhoto(val uri: Uri, val focalMm: Float?, val focal35: Int?, val digitalZoom: Float?, val live: Boolean) {
    /** The camera of this app that sees through the same lens and gives RAW. */
    fun lensAmong(all: List<Lens>): Lens? {
        val raw = all.filter { it.raws.isNotEmpty() }
        val f = focalMm ?: return raw.firstOrNull { !it.isFront }
        return raw.filter { l -> sameLens(f, l.focalMm) }.minByOrNull { abs((it.focalMm ?: 0f) - f) }
    }

    fun zoomOn(l: Lens): Float = zoom(digitalZoom, focal35, l.focal35)

    companion object {
        fun sameLens(a: Float, b: Float?): Boolean = b != null && b > 0f && abs(a / b - 1f) < 0.05f

        /** Some phones write the crop in the 35 mm focal length, others as digital zoom: the larger of the two is the framing. */
        fun zoom(digital: Float?, f35: Int?, lens35: Int?): Float {
            val byFocal = if (f35 != null && f35 > 0 && lens35 != null && lens35 > 0) f35 / lens35.toFloat() else 1f
            // focal lengths are rounded: a few per cent is no zoom
            return max(digital ?: 1f, if (byFocal > 1.12f) byFocal else 1f).coerceIn(1f, 20f)
        }

        fun isLive(head: ByteArray): Boolean = String(head, Charsets.ISO_8859_1).let { "MotionPhoto=\"1\"" in it || "MicroVideo=\"1\"" in it }

        fun read(context: Context, uri: Uri): PhonePhoto? = runCatching {
            val head = context.contentResolver.openInputStream(uri)?.use { i -> ByteArray(256 * 1024).let { b -> var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; b.copyOf(n) } } ?: return null
            val x = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            PhonePhoto(
                uri,
                focalMm = x?.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)?.toFloat()?.takeIf { it > 0f },
                focal35 = x?.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)?.takeIf { it > 0 },
                digitalZoom = x?.getAttributeDouble(ExifInterface.TAG_DIGITAL_ZOOM_RATIO, 0.0)?.toFloat()?.takeIf { it >= 1f },
                live = isLive(head),
            )
        }.getOrNull()
    }
}
