package dev.absolutelr.gaming.session

import dev.absolutelr.gaming.perf.FrameHistogram
import dev.absolutelr.gaming.perf.Metric
import dev.absolutelr.gaming.perf.Summary
import dev.absolutelr.gaming.perf.Track
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt

/** What a list of sessions needs: the header of the file, without opening the measurements. */
data class SessionHead(val id: String, val pkg: String, val label: String, val start: Long, val seconds: Int, val profileId: String, val profile: String, val summary: Summary)

class SessionData(val head: SessionHead, val track: Track, val frames: FrameHistogram)

/**
 * One session, one file: a small header, and behind it one value per second of each thing measured, in 16 bits and compressed.
 * An hour takes about 40 KB.
 */
object SessionFile {
    private const val MAGIC = 0x4C525331 // LRS1
    private const val NONE = Short.MIN_VALUE.toInt()

    fun write(file: File, d: SessionData) {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { o ->
            val h = d.head
            o.writeInt(MAGIC)
            o.writeUTF(h.pkg); o.writeUTF(h.label); o.writeLong(h.start); o.writeInt(h.seconds); o.writeUTF(h.profileId); o.writeUTF(h.profile)
            val s = h.summary
            listOf(s.avgFps, s.minFps, s.maxFps, s.lowFps, s.steadiness, s.frameMedianMs, s.frameP99Ms, s.drops.toFloat(), s.maxTemp, s.maxTempFrom?.ordinal?.toFloat(), s.batteryUsed?.toFloat(), s.avgPowerW).forEach { o.writeFloat(it ?: Float.NaN) }
            val z = GZIPOutputStream(o)
            val b = DataOutputStream(z)
            b.writeInt(d.track.size)
            val used = Metric.entries.filter { d.track.has(it) }
            b.writeInt(used.size)
            for (m in used) {
                b.writeUTF(m.name)
                for (v in d.track.column(m)) b.writeShort(if (v.isFinite()) (v * m.scale).roundToInt().coerceIn(-32767, 32767) else NONE)
            }
            for (n in d.frames.toArray()) b.writeInt(n)
            b.writeDouble(d.frames.longMs)
            b.flush(); z.finish()
        }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun head(file: File): SessionHead? = try { DataInputStream(file.inputStream().buffered(1024)).use { head(it, file.nameWithoutExtension) } } catch (_: Exception) { null }

    fun read(file: File): SessionData? = try {
        DataInputStream(file.inputStream().buffered()).use { i ->
            val h = head(i, file.nameWithoutExtension) ?: return null
            val b = DataInputStream(GZIPInputStream(i).buffered())
            val n = b.readInt()
            require(n in 0..200_000)
            val cols = HashMap<Metric, FloatArray>()
            repeat(b.readInt()) {
                val name = b.readUTF()
                val m = Metric.entries.firstOrNull { it.name == name }
                val v = FloatArray(n) { val s = b.readShort().toInt(); if (s == NONE) Float.NaN else s / (m?.scale ?: 1f) }
                if (m != null) cols[m] = v
            }
            val hist = IntArray(FrameHistogram.SIZE) { b.readInt() }
            val long = b.readDouble()
            val t = Track(n.coerceAtLeast(1))
            for (k in 0 until n) t.add(cols.mapValues { it.value[k] })
            SessionData(h, t, FrameHistogram(hist, long))
        }
    } catch (_: Exception) { null }

    private fun head(i: DataInputStream, id: String): SessionHead? {
        if (i.readInt() != MAGIC) return null
        val pkg = i.readUTF(); val label = i.readUTF(); val start = i.readLong(); val seconds = i.readInt(); val pid = i.readUTF(); val pname = i.readUTF()
        val f = Array(12) { i.readFloat().takeIf { v -> v.isFinite() } }
        return SessionHead(id, pkg, label, start, seconds, pid, pname, Summary(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]?.toInt() ?: 0, f[8], f[9]?.let { o -> Metric.entries.getOrNull(o.toInt()) }, f[10]?.toInt(), f[11]))
    }
}
