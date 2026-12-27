package dev.absolutelr.adaptive

/** What `dumpsys` prints, turned into something that can be shown. Android 15 itself wrote the examples of the tests. Whatever is not understood is left out. */

/** A service that an app has running. [front]: with a notice of its own, so that Android does not end it. [asked]: somebody started it; if not, it is only connected. */
class Working(val pkg: String, val name: String, val process: String, val front: Boolean, val asked: Boolean, /** s since it was made */ val age: Long?, val types: Int)

object Services {
    private val HEAD = Regex("""\* ServiceRecord\{\S+ u(\d+) ([^/ ]+)/(\S+?)( c:\S+)?\}""")

    fun parse(text: String): List<Working> {
        val out = mutableListOf<Working>()
        var pkg: String? = null; var name = ""; var process = ""; var front = false; var asked = false; var age: Long? = null; var types = 0
        fun close() { pkg?.let { out += Working(it, name, process.ifEmpty { it }, front, asked, age, types) }; pkg = null; process = ""; front = false; asked = false; age = null; types = 0 }
        for (l in text.lineSequence()) {
            val t = l.trim()
            if (t.startsWith("* ServiceRecord{")) { close(); HEAD.find(t)?.let { pkg = it.groupValues[2]; name = it.groupValues[3].let { n -> if (n.startsWith(".")) it.groupValues[2] + n else n } } }
            else if (pkg != null) when {
                t.startsWith("processName=") -> process = t.removePrefix("processName=")
                t.startsWith("startRequested=true") -> asked = true
                t.startsWith("isForeground=true") -> { front = true; types = Regex("types=0x([0-9a-fA-F]+)").find(t)?.groupValues?.get(1)?.toLongOrNull(16)?.toInt() ?: 0 }
                t.startsWith("createTime=") -> age = span(t.removePrefix("createTime=").substringBefore(' '))
            }
        }
        close()
        return out
    }

    /** "-1d2h3m4s5ms" as Android writes a time that has passed, in s. */
    fun span(text: String): Long? {
        val m = Regex("""^[-+]?(?:(\d+)d)?(?:(\d+)h)?(?:(\d+)m(?!s))?(?:(\d+)s)?(?:(\d+)ms)?$""").find(text) ?: return null
        val (d, h, mi, s) = m.destructured
        fun n(x: String) = x.toLongOrNull() ?: 0
        return n(d) * 86_400 + n(h) * 3_600 + n(mi) * 60 + n(s)
    }
}

/** How an app is prepared to run. [status]: "speed-profile" or "speed" is translated beforehand; "verify" is not, and it is translated while it is used. */
class Prepared(val pkg: String, val status: String, val reason: String) {
    /** It has nothing done beforehand: the first seconds of each opening cost more. */
    val raw: Boolean get() = status in RAW
    companion object { private val RAW = setOf("verify", "extract", "quicken", "run-from-apk", "assume-verified", "space", "space-profile", "error") }
}

object Dexopt {
    private val PKG = Regex("""^\s*\[([A-Za-z][\w]*(?:\.[\w]+)+)]\s*$""")
    private val STATE = Regex("""\[status=([\w-]+)] \[reason=([\w-]+)]""")

    /** From `dumpsys package dexopt`. Only the main part of each app, for the processor of the phone. */
    fun parse(text: String): List<Prepared> {
        val out = mutableListOf<Prepared>(); var pkg: String? = null
        for (l in text.lineSequence()) {
            val p = PKG.find(l)
            if (p != null) { pkg = p.groupValues[1]; continue }
            val s = STATE.find(l) ?: continue
            pkg?.let { if (s.groupValues[1] != "unknown") out += Prepared(it, s.groupValues[1], s.groupValues[2]) }
            pkg = null
        }
        return out
    }
}

/** `am get-standby-bucket`: how much Android lets each app work behind, by how much it is used. */
object Standby {
    fun parse(text: String): Map<String, Int> = text.lineSequence().mapNotNull { l -> l.trim().split(": ").takeIf { it.size == 2 }?.let { (p, b) -> b.trim().toIntOrNull()?.let { p to it } } }.toMap()
    fun name(bucket: Int): String = when { bucket <= 5 -> "Exenta"; bucket <= 10 -> "Activa"; bucket <= 20 -> "Uso habitual"; bucket <= 30 -> "Frecuente"; bucket <= 40 -> "Poco usada"; bucket <= 45 -> "Restringida"; else -> "Nunca usada" }
}

/** What one app spent, in mAh, since the battery was last full. [behind]: out of sight. It is what Android works out, and not a measurement. */
class Spent(val uid: Int, val mah: Float, val front: Float, val behind: Float)

object BatteryUse {
    private val UID = Regex("""^\s*UID (u\d+a\d+|u\d+i\d+|\d+): ([\d.E-]+)(.*)""")

    /** From `dumpsys batterystats --usage`: capacity of the battery and what each app spent. */
    fun parse(text: String): Pair<Int?, List<Spent>> {
        val capacity = Regex("""Capacity: (\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val all = text.lineSequence().mapNotNull { l ->
            val m = UID.find(l) ?: return@mapNotNull null
            val rest = m.groupValues[3].substringBefore('(')
            fun part(k: String) = Regex("""\b$k: ([\d.E-]+)""").find(rest)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
            Spent(uid(m.groupValues[1]) ?: return@mapNotNull null, m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null, part("fg"), part("bg") + part("fgs") + part("cached"))
        }.toList()
        return capacity to all.sortedByDescending { it.mah }
    }

    /** "u0a143" is 10143. */
    fun uid(name: String): Int? = name.toIntOrNull() ?: Regex("""u(\d+)a(\d+)""").matchEntire(name)?.let { it.groupValues[1].toInt() * 100_000 + 10_000 + it.groupValues[2].toInt() }
}

/** How the frames of an app went, in the words of the renderer of Android (`dumpsys gfxinfo`). */
class Frames(val total: Int, val late: Int, val median: Int, val p95: Int) {
    val share: Float get() = if (total == 0) 0f else late * 100f / total

    companion object {
        fun parse(text: String): Frames? {
            fun n(k: String) = Regex("""^\s*$k:? ?(\d+)""", RegexOption.MULTILINE).findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
            val total = n("Total frames rendered:"); val late = n("Janky frames:")
            // an app may have several windows or processes: the one that drew the most is the one that was looked at
            val i = total.indices.maxByOrNull { total[it] } ?: return null
            return if (total[i] == 0) null else Frames(total[i], late.getOrNull(i) ?: 0, n("50th percentile:").getOrNull(i) ?: 0, n("95th percentile:").getOrNull(i) ?: 0)
        }
    }
}

/** What the zram takes and what it holds, in kB, from `dumpsys meminfo`: nobody else tells. */
class Packed(val takes: Long, val holds: Long) {
    val ratio: Float get() = if (takes <= 0) 0f else holds.toFloat() / takes
    companion object {
        private val LONG = Regex("""ZRAM:\s+([\d,.]+)K physical used for\s+([\d,.]+)K in swap""")
        private fun n(s: String) = s.filter(Char::isDigit).toLongOrNull() ?: 0
        fun parse(text: String): Packed? = Regex("""^zram,(\d+),(\d+),(\d+)""", RegexOption.MULTILINE).find(text)?.let { m -> Packed(m.groupValues[1].toLong(), m.groupValues[2].toLong() - m.groupValues[3].toLong()) }
            ?: LONG.find(text)?.let { Packed(n(it.groupValues[1]), n(it.groupValues[2])) }
    }
}

/** A temperature that the maker publishes (`dumpsys thermalservice`). [severe]: from where the phone cuts down hard. */
class Sensor(val name: String, val type: Int, val celsius: Float, val status: Int, val severe: Float?) {
    val what: String get() = when (type) { 0 -> "CPU"; 1 -> "GPU"; 2 -> "Batería"; 3 -> "Carcasa"; 4 -> "Puerto USB"; 5 -> "Antena"; 9 -> "Procesador neuronal"; 13 -> "Módem"; 14 -> "Chip"; 15 -> "Pantalla"; else -> "Otro" }

    companion object {
        private val NOW = Regex("""Temperature\{mValue=(-?[0-9.]+(?:E-?[0-9]+)?), mType=(-?\d+), mName=([^,]*), mStatus=(\d+)\}""")
        private val TOP = Regex("""TemperatureThreshold\{mType=(-?\d+), mName=([^,]*), mHotThrottlingThresholds=\[([^]]*)]""")

        fun parse(text: String): List<Sensor> {
            val limits = TOP.findAll(text).associate { m -> (m.groupValues[1].toInt() to m.groupValues[2]) to m.groupValues[3].split(',').getOrNull(3)?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() && it in 30f..125f } }
            val live = text.substringAfter("Current temperatures from HAL", "").substringBefore("Current cooling devices")
            return NOW.findAll(live).toList().ifEmpty { NOW.findAll(text).toList() }.mapNotNull { m ->
                val v = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null; val type = m.groupValues[2].toInt()
                // the ones that are off say 0 or something absurd; 6, 7 and 8 are not temperatures
                if (v < 5f || v > 130f || type in 6..8) null else Sensor(m.groupValues[3], type, v, m.groupValues[4].toInt(), limits[type to m.groupValues[3]])
            }.distinctBy { it.type to it.name }.sortedWith(compareBy({ it.type }, { it.name }))
        }
    }
}

/** How Android itself looks after memory in this phone (`dumpsys activity settings`). Only read. */
class Keeper(val freezer: Boolean?, val compaction: Boolean?, val waiting: Int?) {
    companion object {
        fun parse(text: String): Keeper {
            fun of(k: String) = Regex("""^\s*$k=(\S+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
            return Keeper(of("use_freezer")?.toBooleanStrictOrNull(), of("use_compaction")?.toBooleanStrictOrNull(), of("CUR_MAX_CACHED_PROCESSES")?.toIntOrNull())
        }
    }
}

/** `am start -W`: how long an app took to open. */
class Opening(val ms: Int, val cold: Boolean) {
    companion object {
        fun parse(text: String): Opening? = Regex("""TotalTime: (\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { Opening(it, "LaunchState: COLD" in text) }
    }
}
