package dev.absolutelr.gaming.bench

import dev.absolutelr.gaming.ai.Odds
import dev.absolutelr.gaming.perf.Metric
import dev.absolutelr.gaming.perf.Summary
import dev.absolutelr.gaming.perf.Track
import dev.absolutelr.gaming.profile.Profile
import org.json.JSONArray
import org.json.JSONObject

/** One turn of the comparison: a stretch of the game with one mode. */
data class Run(val mode: String, val session: String, val at: Long, /** °C of the battery when it began */ val temp: Float = Float.NaN, val level: Int = -1, val charging: Boolean = false)

/** The comparison of the modes in one game: the same minutes of the same thing, one after another. */
data class Bench(val pkg: String, val minutes: Int = 5, val runs: List<Run> = emptyList()) {
    fun run(mode: String) = runs.lastOrNull { it.mode == mode }
    val base: Run? get() = run(Profile.NONE.id)
    /** The one that comes next. */ val next: Profile? get() = TURNS.firstOrNull { run(it.id) == null }
    fun with(r: Run) = copy(runs = runs.filter { it.mode != r.mode } + r)

    /** °C to go down before the next turn is comparable with the first one. 0 = it can start. */
    fun cooling(now: Float): Float { val b = base?.temp ?: return 0f; return if (b.isFinite() && now.isFinite()) (now - b - SLACK).coerceAtLeast(0f) else 0f }

    companion object {
        /** The reference goes first. */
        val TURNS = listOf(Profile.NONE) + Profile.MODES
        const val SLACK = 1.5f

        fun write(l: Collection<Bench>): String = JSONArray().apply { l.forEach { b -> put(JSONObject().put("pkg", b.pkg).put("min", b.minutes).put("runs", JSONArray().apply { b.runs.forEach { r -> put(JSONObject().put("mode", r.mode).put("id", r.session).put("at", r.at).put("t", if (r.temp.isFinite()) r.temp.toDouble() else JSONObject.NULL).put("lv", r.level).put("ch", r.charging)) } })) } }.toString()

        fun read(text: String?): Map<String, Bench> = try {
            val a = JSONArray(text ?: "[]")
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("pkg").isNotBlank() }.map { o ->
                val r = o.optJSONArray("runs") ?: JSONArray()
                Bench(o.getString("pkg"), o.optInt("min", 5).coerceIn(1, 30), (0 until r.length()).mapNotNull { r.optJSONObject(it) }.filter { it.optString("id").isNotBlank() }.map { Run(it.optString("mode"), it.optString("id"), it.optLong("at"), if (it.isNull("t")) Float.NaN else it.optDouble("t").toFloat(), it.optInt("lv", -1), it.optBoolean("ch")) })
            }.associateBy { it.pkg }
        } catch (_: Exception) { emptyMap() }
    }
}

enum class Mark(val title: String) { BASE("Referencia"), BETTER("Mejor"), WORSE("Peor"), SAME("Sin diferencia clara"), SHORT("Faltan datos") }

/** A mode against the reference. [gain]: % of FPS. */
data class Row(val mode: Profile, val run: Run, val summary: Summary, val verdict: Mark, val gain: Float?, val lowGain: Float?, val sure: Float, val ramFree: Float?, val doubts: List<String>)

object Ranking {
    /** Mean of FPS every five seconds of game: the units that are compared. */
    fun blocks(t: Track): List<Float> = t.column(Metric.FPS).filter { it.isFinite() && it >= 1f }.chunked(5).filter { it.size == 5 }.map { it.average().toFloat() }

    /** The first minute is loading and settling down: it is left out if there is enough left. */
    private fun fair(t: Track) = blocks(t).let { if (it.size >= 24) it.drop(12) else it }

    fun rows(b: Bench, open: (String) -> Pair<Summary, Track>?): List<Row> {
        val ref = b.base?.let { r -> open(r.session)?.let { r to it } }
        return Bench.TURNS.mapNotNull { mode ->
            val r = b.run(mode.id) ?: return@mapNotNull null
            val (s, t) = open(r.session) ?: return@mapNotNull null
            val free = t.mean(Metric.RAM_FREE)
            if (mode.id == Profile.NONE.id) return@mapNotNull Row(mode, r, s, Mark.BASE, null, null, 1f, free, emptyList())
            if (ref == null) return@mapNotNull Row(mode, r, s, Mark.SHORT, null, null, 0f, free, listOf("Falta la pasada sin LR Gaming"))
            val (r0, x) = ref
            val a = fair(x.second); val c = fair(t)
            val odds = Odds.compare(a, c)
            fun gain(now: Float?, was: Float?) = if (now == null || was == null || was <= 0f) null else (now / was - 1f) * 100f
            val g = gain(c.takeIf { it.isNotEmpty() }?.average()?.toFloat(), a.takeIf { it.isNotEmpty() }?.average()?.toFloat())
            val v = when { a.size < 6 || c.size < 6 || g == null -> Mark.SHORT; odds.sure < 0.9f || kotlin.math.abs(g) < 3f -> Mark.SAME; g > 0 -> Mark.BETTER; else -> Mark.WORSE }
            Row(mode, r, s, v, g, gain(s.lowFps, x.first.lowFps), odds.sure, free, doubts(r0, r))
        }
    }

    /** What makes two turns not comparable. */
    fun doubts(a: Run, b: Run): List<String> = buildList {
        if (a.temp.isFinite() && b.temp.isFinite() && kotlin.math.abs(a.temp - b.temp) > 2.5f) add("empezó ${if (b.temp > a.temp) "más caliente" else "más frío"} (${b.temp.toInt()} °C contra ${a.temp.toInt()})")
        if (a.charging != b.charging) add(if (b.charging) "estaba cargando" else "la referencia estaba cargando")
        if (a.level in 0..100 && b.level in 0..19 && a.level >= 20) add("quedaba poca batería")
        if (kotlin.math.abs(a.at - b.at) > 12 * 3_600_000L) add("se midió otro día")
    }
}
