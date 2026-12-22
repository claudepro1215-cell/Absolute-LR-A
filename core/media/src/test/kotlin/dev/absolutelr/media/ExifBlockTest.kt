package dev.absolutelr.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExifBlockTest {
    private val shot = ShotExif(
        make = "Xiaomi", model = "22081212UG", software = "LR Camera", dateTime = "2026:12:22 10:20:30", subSec = "123", offset = "-03:00",
        width = 3072, height = 4080, exposureS = 0.002, iso = 80, aperture = 1.69f, focalMm = 6.43f, focal35 = 24, evBias = -0.33f, digitalZoom = 2f, lens = "Principal",
    )

    /** Minimal reader written apart from the writer: tag → (type, count, raw value bytes). */
    private fun parse(b: ByteArray): Map<Int, Triple<Int, Int, ByteBuffer>> {
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x4949, bb.getShort(0).toInt()); assertEquals(42, bb.getShort(2).toInt())
        val out = HashMap<Int, Triple<Int, Int, ByteBuffer>>()
        fun dir(at: Int) {
            val n = bb.getShort(at).toInt()
            var last = -1
            for (i in 0 until n) {
                val e = at + 2 + i * 12
                val tag = bb.getShort(e).toInt() and 0xFFFF
                assertTrue("etiquetas en orden", tag > last); last = tag
                val type = bb.getShort(e + 2).toInt()
                val count = bb.getInt(e + 4)
                val size = count * intArrayOf(0, 1, 1, 2, 4, 8, 0, 1, 0, 4, 8)[type]
                val from = if (size <= 4) e + 8 else bb.getInt(e + 8)
                assertTrue("valor dentro del bloque", from + size <= b.size)
                assertEquals("alineado", 0, if (size > 4) from and 1 else 0)
                out[tag] = Triple(type, count, ByteBuffer.wrap(b, from, size).slice().order(ByteOrder.LITTLE_ENDIAN))
            }
            out[0x8769]?.takeIf { at == 8 }?.let { dir(it.third.getInt(0)) }
        }
        dir(8)
        return out
    }

    private fun Triple<Int, Int, ByteBuffer>.text() = ByteArray(second - 1) { third.get(it) }.toString(Charsets.US_ASCII)
    private fun Triple<Int, Int, ByteBuffer>.ratio() = third.getInt(0).toDouble() / third.getInt(4)

    @Test fun everyValueComesBack() {
        val t = parse(ExifBlock.build(shot))
        assertEquals("Xiaomi", t.getValue(0x010F).text())
        assertEquals("2026:12:22 10:20:30", t.getValue(0x9003).text())
        assertEquals("-03:00", t.getValue(0x9011).text())
        assertEquals(1, t.getValue(0x0112).third.getShort(0).toInt())
        assertEquals(1.0 / 500, t.getValue(0x829A).ratio(), 1e-6)
        assertEquals(1.69, t.getValue(0x829D).ratio(), 0.005)
        assertEquals(80, t.getValue(0x8827).third.getShort(0).toInt())
        assertEquals(6.43, t.getValue(0x920A).ratio(), 0.001)
        assertEquals(24, t.getValue(0xA405).third.getShort(0).toInt())
        assertEquals(-0.33, t.getValue(0x9204).ratio(), 0.005)
        assertEquals(2.0, t.getValue(0xA404).ratio(), 0.005)
        assertEquals(3072, t.getValue(0xA002).third.getInt(0))
    }

    @Test fun longExposuresAndMissingData() {
        val t = parse(ExifBlock.build(shot.copy(exposureS = 2.5, iso = null, aperture = null, focalMm = null, offset = null, digitalZoom = 1f)))
        assertEquals(2.5, t.getValue(0x829A).ratio(), 1e-3)
        for (tag in listOf(0x8827, 0x829D, 0x920A, 0x9011, 0xA404)) assertNull("no se inventa ${tag.toString(16)}", t[tag])
    }

    @Test fun historySurvivesTheFile() {
        val h = ShotHistory(linkedMapOf(ShotHistory.MODE to "Auto", ShotHistory.STRATEGY to "6 cuadros \"del instante\" & 1 <corto>", ShotHistory.AI to ""))
        val back = ShotHistory.parse("<rdf:Description ${h.attributes()}/>")
        assertEquals("Auto", back[ShotHistory.MODE])
        assertEquals("6 cuadros \"del instante\" & 1 <corto>", back[ShotHistory.STRATEGY])
        assertNull("lo vacío no se escribe", back[ShotHistory.AI])
        assertTrue(ShotHistory.parse("<x lr:Mode=\"otro\"/>").isEmpty)
    }

    private fun jpeg(xmp: String?): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        o.write(byteArrayOf(-1, 0xD8.toByte()))
        if (xmp != null) {
            val p = ("http://ns.adobe.com/xap/1.0/\u0000" + xmp).toByteArray()
            o.write(0xFF); o.write(0xE1); o.write((p.size + 2) shr 8); o.write((p.size + 2) and 255); o.write(p)
        }
        o.write(byteArrayOf(-1, 0xC0.toByte(), 0, 17, 8, 0x0F, 0xF0.toByte(), 0x0C, 0, 3, 1, 0x11, 0, 2, 0x11, 1, 3, 0x11, 1))
        o.write(byteArrayOf(-1, 0xDA.toByte(), 0, 12)); o.write(ByteArray(40))
        return o.toByteArray()
    }

    @Test fun historyCanBeAddedToAForeignJpeg() {
        val plain = jpeg(null)
        val with = ShotHistory.embed(plain, ShotHistory(mapOf("Resolution" to "nativa")))
        val t = PhotoTraits.read(with)!!
        assertEquals("nativa", t.history["Resolution"]); assertEquals(3072, t.width)
        assertEquals("un XMP ajeno no se toca", with.size, ShotHistory.embed(with, ShotHistory(mapOf("Resolution" to "otra"))).size)
    }

    @Test fun traitsFromTheFirstBytes() {
        val plain = PhotoTraits.read(jpeg(null))!!
        assertEquals(3072, plain.width); assertEquals(4080, plain.height)
        assertFalse(plain.ultraHdr); assertFalse(plain.motion); assertTrue(plain.history.isEmpty)
        val hdr = PhotoTraits.read(jpeg("hdrgm:Version=\"1.0\" ${ShotHistory(mapOf("Mode" to "HDR")).attributes()}"))!!
        assertTrue(hdr.ultraHdr); assertEquals("HDR", hdr.history["Mode"])
        assertTrue(PhotoTraits.read(jpeg(MotionPhoto.buildXmp(1000)))!!.motion)
        assertNull(PhotoTraits.read(ByteArray(50)))
    }

    @Test
    fun `un archivo mas grande que el bufer se copia entero con su historial`() {
        val body = ByteArray(900_000) { (it * 31 + it / 977).toByte() }
        val exif = byteArrayOf(-1, 0xE1.toByte(), 0, 10, 'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0, 1, 2)
        val sos = byteArrayOf(-1, 0xDA.toByte(), 0, 2)
        val src = byteArrayOf(-1, 0xD8.toByte()) + exif + sos + body
        val out = java.io.ByteArrayOutputStream()
        ShotHistory.embed(src.inputStream(), out, ShotHistory(mapOf(ShotHistory.RESOLUTION to "nativa 16320×12240")))
        val r = out.toByteArray()
        assertArrayEquals("lo de antes del historial queda igual", src.copyOfRange(0, 2 + exif.size), r.copyOfRange(0, 2 + exif.size))
        assertArrayEquals("y todo lo de después también", src.copyOfRange(2 + exif.size, src.size), r.copyOfRange(r.size - (src.size - 2 - exif.size), r.size))
        assertEquals("nativa 16320×12240", PhotoTraits.read(r.copyOf(1 shl 18))!!.history[ShotHistory.RESOLUTION])
        val same = java.io.ByteArrayOutputStream()
        ShotHistory.embed(src.inputStream(), same, ShotHistory(emptyMap()))
        assertArrayEquals("sin historial es una copia", src, same.toByteArray())
    }
}
