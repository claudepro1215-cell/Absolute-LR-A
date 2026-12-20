package dev.absolutelr.media

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Motion Photo format 1.0 (Android): a JPEG with an MP4 appended, described by
 * Camera + Container XMP in the JPEG. Google Photos and LR Gallery play it.
 *
 * Layout written here:
 *   SOI · [leading APPn: JFIF/Exif] · APP1 XMP (ours) · rest of JPEG · MP4 bytes
 *
 * The MP4 must be the last bytes of the file (spec requirement), and the file
 * name should end in "MP" before the extension.
 */
object MotionPhoto {
    private const val XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000"
    private const val MAX_SEGMENT_PAYLOAD = 65_533 // 0xFFFF minus the 2 length bytes

    /** Spec regex for writer file names. */
    val FILE_NAME_REGEX = Regex("^([^\\s/\\\\][^/\\\\]*MP)\\.(JPG|jpg|JPEG|jpeg|HEIC|heic|AVIF|avif)$")

    fun fileName(base: String): String = "${base}MP.jpg"

    fun buildXmp(videoLength: Long, presentationTimestampUs: Long = -1): String {
        require(videoLength > 0) { "video must not be empty" }
        return """<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="ABSOLUTE LR">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:Camera="http://ns.google.com/photos/1.0/camera/"
    xmlns:Container="http://ns.google.com/photos/1.0/container/"
    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
    Camera:MotionPhoto="1"
    Camera:MotionPhotoVersion="1"
    Camera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs">
   <Container:Directory>
    <rdf:Seq>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/>
     </rdf:li>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$videoLength"/>
     </rdf:li>
    </rdf:Seq>
   </Container:Directory>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>"""
    }

    /**
     * Writes jpeg + video as a Motion Photo. Any XMP segment already in the JPEG is
     * replaced (a JPEG must carry a single standard XMP packet).
     */
    fun write(jpeg: ByteArray, video: ByteArray, out: OutputStream, presentationTimestampUs: Long = -1) {
        require(isJpeg(jpeg)) { "primary image is not a JPEG" }
        require(isMp4(video)) { "video is not an MP4/ISO-BMFF stream" }

        val xmpPayload = (XMP_HEADER + buildXmp(video.size.toLong(), presentationTimestampUs)).toByteArray(Charsets.UTF_8)
        require(xmpPayload.size <= MAX_SEGMENT_PAYLOAD) { "XMP too large for one APP1 segment" }

        val segments = leadingSegments(jpeg)
        val insertAt = segments.lastOrNull()?.end ?: 2

        out.write(jpeg, 0, 2) // SOI
        for (seg in segments) {
            if (!seg.isXmp) out.write(jpeg, seg.start, seg.end - seg.start)
        }
        out.write(0xFF); out.write(0xE1)
        val len = xmpPayload.size + 2
        out.write(len ushr 8); out.write(len and 0xFF)
        out.write(xmpPayload)
        out.write(jpeg, insertAt, jpeg.size - insertAt)
        out.write(video)
    }

    fun compose(jpeg: ByteArray, video: ByteArray, presentationTimestampUs: Long = -1): ByteArray =
        ByteArrayOutputStream(jpeg.size + video.size + 2048).also { write(jpeg, video, it, presentationTimestampUs) }.toByteArray()

    data class Parsed(val xmp: String, val videoOffset: Int, val videoLength: Int, val presentationTimestampUs: Long)

    /** Reads back what [write] (or another spec-following writer) produced. Null if not a Motion Photo. */
    fun parse(file: ByteArray): Parsed? {
        if (!isJpeg(file)) return null
        val xmpSeg = leadingSegments(file).firstOrNull { it.isXmp } ?: return null
        val xmp = String(file, xmpSeg.start + 4 + XMP_HEADER.length, xmpSeg.end - xmpSeg.start - 4 - XMP_HEADER.length, Charsets.UTF_8)
        if (!Regex("""Camera:MotionPhoto="1"""").containsMatchIn(xmp)) return null
        // Attribute order inside the element is free, so find the element first, then its Length.
        val item = Regex("""<Container:Item\b[^>]*Item:Semantic="MotionPhoto"[^>]*>""").find(xmp)?.value ?: return null
        val length = Regex("""Item:Length="(\d+)"""").find(item)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val offset = file.size - length
        if (length <= 0 || offset <= xmpSeg.end) return null
        if (!isMp4(file, offset)) return null
        val ts = Regex("""Camera:MotionPhotoPresentationTimestampUs="(-?\d+)"""").find(xmp)
            ?.groupValues?.get(1)?.toLongOrNull() ?: -1L
        return Parsed(xmp, offset, length, ts)
    }

    // ----------------------------------------------------------- JPEG/MP4 helpers

    private class Segment(val start: Int, val end: Int, val isXmp: Boolean)

    /** APPn segments that directly follow SOI (where JFIF/Exif/XMP live). */
    private fun leadingSegments(jpeg: ByteArray): List<Segment> {
        val out = ArrayList<Segment>()
        var p = 2
        while (p + 4 <= jpeg.size && (jpeg[p].toInt() and 0xFF) == 0xFF) {
            val marker = jpeg[p + 1].toInt() and 0xFF
            if (marker !in 0xE0..0xEF) break
            val len = ((jpeg[p + 2].toInt() and 0xFF) shl 8) or (jpeg[p + 3].toInt() and 0xFF)
            val end = p + 2 + len
            if (len < 2 || end > jpeg.size) break
            val isXmp = marker == 0xE1 && startsWith(jpeg, p + 4, XMP_HEADER.toByteArray(Charsets.ISO_8859_1))
            out += Segment(p, end, isXmp)
            p = end
        }
        return out
    }

    fun isJpeg(b: ByteArray) = b.size >= 4 && (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xFF) == 0xD8

    /** ISO-BMFF files start with a box whose type is "ftyp". */
    fun isMp4(b: ByteArray, offset: Int = 0) =
        b.size >= offset + 8 && startsWith(b, offset + 4, "ftyp".toByteArray(Charsets.ISO_8859_1))

    private fun startsWith(b: ByteArray, at: Int, prefix: ByteArray): Boolean {
        if (at < 0 || at + prefix.size > b.size) return false
        for (i in prefix.indices) if (b[at + i] != prefix[i]) return false
        return true
    }
}
