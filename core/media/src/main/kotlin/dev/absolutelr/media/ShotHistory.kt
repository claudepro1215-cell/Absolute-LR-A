package dev.absolutelr.media

/**
 * How a photo was made, stored inside the photo itself (XMP, namespace lr:). The gallery shows it, and it says in plain
 * words when pixels come from multi-frame super-resolution or when a neural network took part.
 */
data class ShotHistory(private val values: Map<String, String>) {
    operator fun get(key: String): String? = values[key]
    val isEmpty: Boolean get() = values.isEmpty()
    val keys: Set<String> get() = values.keys

    /** Attributes for an rdf:Description. */
    fun attributes(): String = buildString {
        append("xmlns:lr=\"").append(NS).append('"')
        for ((k, v) in values) if (v.isNotEmpty()) append(" lr:").append(k).append("=\"").append(escape(v)).append('"')
    }

    companion object {
        const val NS = "https://absolute-lr.dev/ns/camera/1.0/"
        const val ENGINE = "Engine"
        const val MODE = "Mode"
        const val FRAMES = "Frames"
        const val STRATEGY = "Strategy"
        const val EXPOSURE = "Exposure"
        /** "nativa" or "multicuadro x2". */
        const val RESOLUTION = "Resolution"
        const val LOOK = "Look"
        const val PROCESSING = "Processing"
        const val AI = "AI"

        private val ATTR = Regex("""\blr:(\w+)="([^"]*)"""")

        /** Adds [h] to a JPEG made by somebody else (the phone's processor). Files that already carry XMP are left alone. */
        fun embed(jpeg: ByteArray, h: ShotHistory): ByteArray {
            if (!MotionPhoto.isJpeg(jpeg) || h.isEmpty) return jpeg
            var p = 2
            while (p + 4 <= jpeg.size && (jpeg[p].toInt() and 0xFF) == 0xFF && (jpeg[p + 1].toInt() and 0xFF) in 0xE0..0xEF) {
                val len = ((jpeg[p + 2].toInt() and 0xFF) shl 8) or (jpeg[p + 3].toInt() and 0xFF)
                if (len < 2 || p + 2 + len > jpeg.size) return jpeg
                if (String(jpeg, p + 4, minOf(28, len - 2), Charsets.ISO_8859_1).startsWith("http://ns.adobe.com/xap/1.0/")) return jpeg
                p += 2 + len
            }
            val xmp = "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description rdf:about=\"\" ${h.attributes()}/></rdf:RDF></x:xmpmeta>".toByteArray()
            if (xmp.size > 65_000) return jpeg
            val seg = byteArrayOf(-1, 0xE1.toByte(), ((xmp.size + 2) shr 8).toByte(), (xmp.size + 2).toByte())
            return jpeg.copyOfRange(0, p) + seg + xmp + jpeg.copyOfRange(p, jpeg.size)
        }

        fun parse(xmp: String): ShotHistory = ShotHistory(if (NS !in xmp) emptyMap() else ATTR.findAll(xmp).associate { it.groupValues[1] to unescape(it.groupValues[2]) })

        private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace(Regex("[\\u0000-\\u001f]"), " ")
        private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")
    }
}

/** What kind of file this is, from its first bytes. */
data class PhotoTraits(val width: Int, val height: Int, val ultraHdr: Boolean, val motion: Boolean, val history: ShotHistory) {
    companion object {
        private val HEADER = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)

        /** [head]: at least the metadata segments of a JPEG (256 KB is plenty). Null if it is not a JPEG. */
        fun read(head: ByteArray): PhotoTraits? {
            if (!MotionPhoto.isJpeg(head)) return null
            var p = 2
            var w = 0
            var h = 0
            var xmp = ""
            while (p + 9 < head.size && (head[p].toInt() and 0xFF) == 0xFF) {
                val m = head[p + 1].toInt() and 0xFF
                if (m == 0xDA) break
                val len = u16(head, p + 2)
                if (len < 2) break
                if (m == 0xE1 && p + 4 + HEADER.size < head.size && HEADER.indices.all { head[p + 4 + it] == HEADER[it] }) {
                    val from = p + 4 + HEADER.size
                    xmp = String(head, from, (p + 2 + len).coerceAtMost(head.size) - from, Charsets.UTF_8)
                }
                if (m in 0xC0..0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) { h = u16(head, p + 5); w = u16(head, p + 7) }
                p += 2 + len
            }
            return PhotoTraits(w, h, "hdrgm:Version" in xmp, "MotionPhoto=\"1\"" in xmp, ShotHistory.parse(xmp))
        }

        private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
    }
}
