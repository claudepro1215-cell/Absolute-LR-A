package dev.absolutelr.media

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What a photo says about how it was taken. Null = unknown: the tag is left out, never invented. */
data class ShotExif(
    val make: String,
    val model: String,
    val software: String,
    /** "yyyy:MM:dd HH:mm:ss" */
    val dateTime: String,
    val subSec: String? = null,
    /** "+hh:mm" */
    val offset: String? = null,
    val width: Int,
    val height: Int,
    val exposureS: Double? = null,
    val iso: Int? = null,
    val aperture: Float? = null,
    val focalMm: Float? = null,
    val focal35: Int? = null,
    val evBias: Float? = null,
    val digitalZoom: Float? = null,
    val subjectDistanceM: Float? = null,
    val flash: Boolean = false,
    val manualExposure: Boolean = false,
    val manualWhiteBalance: Boolean = false,
    val night: Boolean = false,
    val lens: String? = null,
    /** The picture is in sRGB. If not, the colour space is "uncalibrated" and the ICC profile in the file says which one. */
    val srgb: Boolean = false,
)

/**
 * EXIF 2.32 as a bare TIFF block (little endian), ready to go after the "Exif\0\0" header of an APP1 segment.
 * The picture is stored upright (orientation 1), in sRGB or with the ICC profile of its colour space.
 */
object ExifBlock {
    private const val ASCII = 2
    private const val SHORT = 3
    private const val LONG = 4
    private const val RATIONAL = 5
    private const val UNDEFINED = 7
    private const val SRATIONAL = 10

    private class Entry(val tag: Int, val type: Int, val count: Int, val data: ByteArray)

    fun build(e: ShotExif): ByteArray {
        val main = ArrayList<Entry>()
        main += ascii(0x010F, e.make); main += ascii(0x0110, e.model)
        main += short(0x0112, 1)
        main += rational(0x011A, 72, 1); main += rational(0x011B, 72, 1); main += short(0x0128, 2)
        main += ascii(0x0131, e.software); main += ascii(0x0132, e.dateTime)

        val x = ArrayList<Entry>()
        e.exposureS?.takeIf { it > 0 }?.let { s ->
            if (s < 0.4) x += rational(0x829A, 1, (1 / s).roundToLong().coerceAtLeast(1)) else x += rational(0x829A, (s * 1000).roundToLong(), 1000)
            x += srational(0x9201, (-log2(s) * 1000).roundToInt(), 1000)
        }
        e.aperture?.takeIf { it > 0 }?.let {
            x += rational(0x829D, (it * 100).roundToLong(), 100)
            x += rational(0x9202, (2 * log2(it.toDouble()) * 1000).roundToLong().coerceAtLeast(0), 1000)
        }
        x += short(0x8822, if (e.manualExposure) 1 else 2)
        e.iso?.let { x += short(0x8827, it.coerceIn(1, 65535)); x += short(0x8830, 2) }
        x += Entry(0x9000, UNDEFINED, 4, "0232".toByteArray())
        x += ascii(0x9003, e.dateTime); x += ascii(0x9004, e.dateTime)
        e.offset?.let { x += ascii(0x9010, it); x += ascii(0x9011, it); x += ascii(0x9012, it) }
        e.evBias?.let { x += srational(0x9204, (it * 100).roundToInt(), 100) }
        e.subjectDistanceM?.takeIf { it > 0 && it < 1000 }?.let { x += rational(0x9206, (it * 100).roundToLong(), 100) }
        x += short(0x9207, 2)
        x += short(0x9209, if (e.flash) 0x09 else 0x10)
        e.focalMm?.takeIf { it > 0 }?.let { x += rational(0x920A, (it * 1000).roundToLong(), 1000) }
        e.subSec?.let { x += ascii(0x9290, it); x += ascii(0x9291, it); x += ascii(0x9292, it) }
        x += Entry(0xA000, UNDEFINED, 4, "0100".toByteArray())
        x += short(0xA001, if (e.srgb) 1 else 0xFFFF)
        x += long(0xA002, e.width.toLong()); x += long(0xA003, e.height.toLong())
        x += short(0xA402, if (e.manualExposure) 1 else 0); x += short(0xA403, if (e.manualWhiteBalance) 1 else 0)
        e.digitalZoom?.takeIf { it > 1.01f }?.let { x += rational(0xA404, (it * 100).roundToLong(), 100) }
        e.focal35?.let { x += short(0xA405, it) }
        x += short(0xA406, if (e.night) 3 else 0)
        e.lens?.let { x += ascii(0xA434, it) }

        val mainCount = main.size + 1
        val exifAt = 8 + 2 + mainCount * 12 + 4 + main.sumOf { spill(it) }
        main += long(0x8769, exifAt.toLong())
        val out = ByteArrayOutputStream(1024)
        out.write(byteArrayOf(0x49, 0x49, 0x2A, 0, 8, 0, 0, 0))
        directory(out, main, 8)
        check(out.size() == exifAt) { "EXIF layout" }
        directory(out, x, exifAt)
        return out.toByteArray()
    }

    private fun spill(e: Entry) = if (e.data.size > 4) e.data.size + (e.data.size and 1) else 0

    private fun directory(out: ByteArrayOutputStream, entries: List<Entry>, at: Int) {
        val sorted = entries.sortedBy { it.tag }
        var extra = at + 2 + sorted.size * 12 + 4
        val b = ByteBuffer.allocate(2 + sorted.size * 12 + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(sorted.size.toShort())
        for (e in sorted) {
            b.putShort(e.tag.toShort()); b.putShort(e.type.toShort()); b.putInt(e.count)
            if (e.data.size <= 4) b.put(e.data.copyOf(4)) else { b.putInt(extra); extra += spill(e) }
        }
        b.putInt(0)
        out.write(b.array())
        for (e in sorted) if (e.data.size > 4) { out.write(e.data); if (e.data.size and 1 == 1) out.write(0) }
    }

    private fun le(n: Int, f: ByteBuffer.() -> Unit) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).apply(f).array()
    private fun ascii(tag: Int, s: String): Entry {
        val b = s.map { if (it.code in 32..126) it else '?' }.joinToString("").toByteArray(Charsets.US_ASCII) + 0
        return Entry(tag, ASCII, b.size, b)
    }
    private fun short(tag: Int, v: Int) = Entry(tag, SHORT, 1, le(2) { putShort(v.toShort()) })
    private fun long(tag: Int, v: Long) = Entry(tag, LONG, 1, le(4) { putInt(v.toInt()) })
    private fun rational(tag: Int, n: Long, d: Long) = Entry(tag, RATIONAL, 1, le(8) { putInt(n.toInt()); putInt(d.toInt()) })
    private fun srational(tag: Int, n: Int, d: Int) = Entry(tag, SRATIONAL, 1, le(8) { putInt(n); putInt(d) })
}
