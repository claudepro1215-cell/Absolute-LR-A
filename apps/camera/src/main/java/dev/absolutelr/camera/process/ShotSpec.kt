package dev.absolutelr.camera.process

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything needed to develop a shot apart from its pixels. It can be written to disk next to the RAW copy, so a photo
 * survives a crash, a full memory or the phone running out of battery.
 */
class ShotSpec(
    val id: String,
    /** File name without extension. */
    val name: String,
    val title: String,
    val takenMs: Long,
    val sensor: SensorInfo,
    val params: EngineParams,
    val faces: IntArray,
    val exif: ByteArray,
    /** History attributes to embed; empty for Live photos, whose metadata must stay exactly as WhatsApp expects. */
    val xmp: String,
    val live: Boolean,
    val strategy: String,
    val extra: Map<String, String> = emptyMap(),
    /** If the burst proves to hold detail beyond one frame, develop it at ×2 with this description of the file. */
    val better: Better? = null,
) {
    /** EXIF and history of the ×2 version: the size of the file is written in both. */
    class Better(val exif: ByteArray, val xmp: String)

    fun toJson(): String = JSONObject().apply {
        put("v", 3); put("id", id); put("name", name); put("title", title); put("taken", takenMs)
        put("sensor", floats(sensor.pack())); put("cfa", sensor.cfa); put("source", sensor.source); sensor.otherCcm?.let { put("ccm2", floats(it)) }
        sensor.lsc?.let { put("lsc", floats(it)); put("lscW", sensor.lscW); put("lscH", sensor.lscH) }
        put("params", floats(params.pack())); put("faces", JSONArray(faces.toList()))
        put("exif", Base64.encodeToString(exif, Base64.NO_WRAP)); put("xmp", xmp)
        put("live", live); put("strategy", strategy); put("extra", JSONObject(extra))
        better?.let { put("exif2", Base64.encodeToString(it.exif, Base64.NO_WRAP)); put("xmp2", it.xmp) }
    }.toString()

    /** The same shot seen through a rectangle of its frames. */
    fun window(x: Int, y: Int, w: Int, h: Int): ShotSpec {
        val inside = faces.toList().chunked(4).filter { it.size == 4 && it[2] > x && it[0] < x + w && it[3] > y && it[1] < y + h }
        return ShotSpec(
            id, name, title, takenMs, sensor, params.copy(cropW = 0, cropH = 0), inside.flatMap { listOf(it[0] - x, it[1] - y, it[2] - x, it[3] - y) }.toIntArray(),
            exif, xmp, live, strategy, extra + ("ventana" to "$x,$y,$w,$h"),
        )
    }

    companion object {
        private fun floats(a: FloatArray) = a.joinToString(" ")
        private fun String.floats() = if (isBlank()) FloatArray(0) else split(' ').map { it.toFloat() }.toFloatArray()

        fun fromJson(text: String): ShotSpec? = runCatching {
            val j = JSONObject(text)
            // a photo taken with an earlier version and left half way is still somebody's photo: it is developed with this one
            val v = j.getInt("v")
            if (v !in 2..3) return null
            val s = j.getString("sensor").floats()
            val p = j.getString("params").floats()
            val sensor = SensorInfo(
                cfa = j.getInt("cfa"), black = s.copyOfRange(0, 4), white = s[4], wb = s.copyOfRange(5, 9), ccm = s.copyOfRange(9, 18),
                lsc = if (j.has("lsc")) j.getString("lsc").floats() else null, lscW = j.optInt("lscW"), lscH = j.optInt("lscH"),
                source = j.optString("source"), otherCcm = if (j.has("ccm2")) j.getString("ccm2").floats() else null,
            )
            val params = EngineParams(
                scale = p[0].toInt(), rotation = p[1].toInt(), cropW = p[2].toInt(), cropH = p[3].toInt(), mirror = p[4] > 0.5f, exposureGain = p[5],
                light = if (v == 3) p[6] else 99f, previewKey = p[7], bias = p[8], hdr = p[9], denoise = p[10], sharpen = p[11], clarity = p[12], ghost = p[13],
                wide = v == 3 && p[14] > 0.5f, saturation = p[15], contrast = p[16], temperature = p[17], trust = if (v == 3) p[18] else 0f,
                regions = p[19] > 0.5f, jpegQuality = p[20].toInt(), chroma444 = p[21] > 0.5f, ultraHdr = p[22] > 0.5f, threads = p[23].toInt(), faceLight = p.getOrElse(24) { 0f },
            )
            val f = j.getJSONArray("faces")
            val e = j.getJSONObject("extra")
            ShotSpec(
                j.getString("id"), j.getString("name"), j.getString("title"), j.getLong("taken"), sensor, params, IntArray(f.length()) { f.getInt(it) },
                Base64.decode(j.getString("exif"), Base64.NO_WRAP), j.getString("xmp"), j.getBoolean("live"), j.getString("strategy"),
                e.keys().asSequence().associateWith { e.getString(it) },
                if (j.has("exif2")) Better(Base64.decode(j.getString("exif2"), Base64.NO_WRAP), j.optString("xmp2")) else null,
            )
        }.getOrNull()
    }
}
