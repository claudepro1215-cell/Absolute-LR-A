package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.perf.Limit
import kotlin.math.ln

enum class Goal(val title: String) {
    COOL("Frenar el calor"), SMOOTH("Emparejar los cuadros"), RAISE("Recuperar rendimiento"), GUARD("Proteger el teléfono"), OPEN("Arrancar con lo aprendido"), SHARPNESS("Aliviar la GPU"),
}

/** Something the engine did: what, why, and how it turned out. */
data class Decision(
    val at: Long, /** of the session */ val second: Int, val goal: Goal, val from: Tune, val to: Tune, val why: String,
    val before: Shot? = null, val after: Shot? = null, val verdict: Verdict = Verdict.RUNNING, val trust: Float = 0f, val result: String = "", /** still on after judging it */ val kept: Boolean = true,
)

/** What was seen with one limit of FPS (0 = none), adding up every session. */
data class Rung(val cap: Int, val seconds: Int, val stable: Float, val low: Float, val hitches: Float, val jitter: Float = Float.NaN, val settle: Float = Float.NaN, val power: Float = Float.NaN, val sessions: Int = 1, val scale: Int = 100)

/** One session, in the numbers that can be compared with another one. */
data class Visit(
    val start: Long, val seconds: Int, val cap: Int, val avg: Float, val stable: Float, val low: Float, val hitches: Float,
    val source: Source?, val tempStart: Float, val tempMax: Float, val limit: Limit, val limitTrust: Float,
    /** Second in which the game began to lose what it kept, and the temperature then. */ val fadeAt: Int? = null, val fadeTemp: Float = Float.NaN, /** the loss came with heat */ val fadeHeat: Boolean = false,
    val decisions: Int = 0, val assisted: Boolean = false, val scale: Int = 100,
)

data class GameMemory(
    val pkg: String,
    /** Version of the game: an update can change everything that was learned. */ val version: Long = 0,
    val visits: List<Visit> = emptyList(), val rungs: List<Rung> = emptyList(), val decisions: List<Decision> = emptyList(),
    /** Busiest thread of the game, by name. */ val thread: String? = null,
    /** Size of the picture that the game draws, if Android said it. */ val picture: String? = null, /** MB */ val ram: Int = 0,
) {
    /** Sessions long enough to teach something. */
    val lessons: Int get() = visits.count { it.seconds >= LESSON }
    fun rung(cap: Int, scale: Int = 100) = rungs.firstOrNull { it.cap == cap && it.scale == scale }

    companion object { const val LESSON = 180 }
}

/** What is true of the phone, whatever the game. */
data class PhoneMemory(
    /** How long it takes to heat up (s), and from how many times that was learned. */ val tau: Float? = null, val tauTimes: Int = 0,
    /** Part of the heat that goes away with the frames, 0–1. */ val share: Float? = null, val shareTimes: Int = 0,
    /** false = this system accepts the limit of FPS and then does not apply it. */ val limitWorks: Boolean? = null,
)

/** Something that keeps happening. */
data class Pattern(val title: String, val detail: String, val times: Int, val of: Int) { val trust: Float get() = if (of == 0) 0f else (times.toFloat() / of * (1 - 1f / (1 + times))).coerceIn(0f, 1f) }

/** Turns sessions into knowledge. */
object Study {
    enum class Stage(val title: String, val about: String) {
        FIRST("Juntando datos", "La primera sesión solo mira: hace falta saber cómo se comporta el juego antes de tocarlo. Si se calienta de más, igual lo cuida."),
        PATTERNS("Buscando patrones", "Con una sesión de referencia, ya puede probar un cambio por vez y medir si sirve."),
        COMPARING("Comparando", "Compara cada sesión con las anteriores para confirmar lo que parecía."),
        REFINING("Afinando", "Arranca con lo que ya dio resultado y lo vuelve a poner a prueba cada tanto."),
    }

    fun stage(m: GameMemory) = when (m.lessons) { 0 -> Stage.FIRST; 1 -> Stage.PATTERNS; 2 -> Stage.COMPARING; else -> Stage.REFINING }

    /** A minute of the game. */
    class Minute(val second: Int, val cap: Int, val shot: Shot?, val temp: Float, val status: Int, val gpuMhz: Float, val cpuMhz: Float)

    class Fade(val second: Int, val temp: Float, val heat: Boolean, val from: Float, val to: Float)

    /** The moment from which the game no longer keeps what it kept at the start, if there is one. Only minutes with the same limit are compared. */
    fun fade(all: List<Minute>): Fade? {
        val cap = all.groupBy { it.cap }.maxByOrNull { it.value.size }?.key ?: return null
        val m = all.filter { it.cap == cap && it.shot != null }
        if (m.size < 8) return null
        fun mid(l: List<Float>) = l.filter { it.isFinite() }.sorted().let { if (it.isEmpty()) Float.NaN else it[it.size / 2] }
        val early = m.subList(1, 4)
        val base = mid(early.map { it.shot!!.stable })
        for (i in 4..m.size - 3) {
            val rest = m.subList(i, m.size)
            if (mid(m.subList(i, i + 3).map { it.shot!!.stable }) < base * 0.88f && rest.count { it.shot!!.stable < base * 0.92f } >= rest.size * 0.65f) {
                val warm = mid(m.subList(i, i + 3).map { it.temp }) - mid(early.map { it.temp })
                val g = mid(m.subList(i, i + 3).map { it.gpuMhz }) / mid(early.map { it.gpuMhz })
                val c = mid(m.subList(i, i + 3).map { it.cpuMhz }) / mid(early.map { it.cpuMhz })
                val braked = g < 0.92f || c < 0.92f || rest.take(3).any { it.status >= 1 }
                return Fade(m[i].second, m[i].temp, warm >= 1.5f && (braked || follows(m)), base, mid(rest.map { it.shot!!.stable }))
            }
        }
        return null
    }

    /** The hotter, the slower: correlation of the minutes. */
    private fun follows(m: List<Minute>): Boolean {
        val p = m.filter { it.temp.isFinite() }.map { it.temp to it.shot!!.stable }
        if (p.size < 8) return false
        val mx = p.map { it.first }.average(); val my = p.map { it.second }.average()
        var a = 0.0; var b = 0.0; var c = 0.0
        for ((x, y) in p) { a += (x - mx) * (y - my); b += (x - mx) * (x - mx); c += (y - my) * (y - my) }
        return b > 0 && c > 0 && a / kotlin.math.sqrt(b * c) <= -0.6
    }

    /** Temperature at which this game started to lose frames, when it has happened more than once. */
    fun onset(m: GameMemory, source: Source): Float? = m.visits.filter { it.fadeHeat && it.source == source && it.fadeTemp.isFinite() }.map { it.fadeTemp }.takeIf { it.size >= 2 }?.sorted()?.let { it[it.size / 2] }

    /** The limit to start with, if earlier sessions showed that one helps to keep the frames even. */
    fun opening(m: GameMemory, base: Tune): Pair<Int, String>? {
        val tried = m.decisions.filter { it.goal == Goal.SMOOTH || it.goal == Goal.OPEN }.filter { it.verdict != Verdict.RUNNING && it.to.cap > 0 && (base.cap == 0 || it.to.cap < base.cap) }
        val cap = tried.filter { it.kept && (it.verdict == Verdict.HELPED) && it.trust >= 0.6f }.maxByOrNull { it.at }?.to?.cap ?: return null
        val since = tried.filter { it.to.cap == cap }
        val good = since.count { it.verdict == Verdict.HELPED }; val bad = since.count { it.verdict == Verdict.HURT || it.verdict == Verdict.NOTHING }
        if (bad >= good) return null
        // what worked once is not true for ever: every fifth session starts free, to see whether it is still needed
        val run = m.visits.takeLastWhile { it.cap == cap }.size
        if (run >= 4) return null
        return cap to "En ${if (good == 1) "una sesión anterior" else "$good pruebas anteriores"}, con $cap FPS los cuadros salieron más parejos."
    }

    /**
     * Resolution for this session. It cannot be tried in the middle of a game, so the test takes whole sessions: two with the
     * GPU as the bottleneck, then one with fewer pixels, and the comparison decides whether it stays.
     */
    fun sharpness(m: GameMemory, base: Int, allowed: Boolean): Pair<Int, String?> {
        if (!allowed || base < 100) return base to null
        val tried = m.decisions.lastOrNull { it.goal == Goal.SHARPNESS && it.to.scale < 100 && it.verdict != Verdict.RUNNING }
        if (tried != null) return if (tried.kept) tried.to.scale to "Con la resolución al ${tried.to.scale} % este juego anduvo mejor." else 100 to null
        val v = m.visits.filter { it.seconds >= GameMemory.LESSON && it.scale == 100 }.takeLast(3)
        return if (v.count { it.limit == Limit.GPU && it.limitTrust >= 0.5f } >= 2) 85 to "En las últimas sesiones lo frenó la GPU: esta vez dibuja un 28 % menos de píxeles, para comparar." else 100 to null
    }

    /** At the end of a session with fewer pixels: against the ones with all of them. */
    fun sharpnessRuling(m: GameMemory, v: Visit): Decision? {
        if (v.scale >= 100 || v.seconds < GameMemory.LESSON || !v.stable.isFinite()) return null
        val old = m.visits.filter { it.scale == 100 && it.seconds >= GameMemory.LESSON && it.stable.isFinite() }.takeLast(3)
        if (old.isEmpty() || m.decisions.any { it.goal == Goal.SHARPNESS && it.verdict != Verdict.RUNNING }) return null
        fun mean(get: (Visit) -> Float) = old.map(get).filter { it.isFinite() }.let { if (it.isEmpty()) Float.NaN else it.average().toFloat() }
        val s = mean { it.stable }; val l = mean { it.low }; val t = mean { it.tempMax }
        val better = v.stable >= s * 1.05f || (v.low >= l * 1.1f && v.stable >= s * 0.97f) || (v.tempMax <= t - 1.5f && v.stable >= s * 0.97f)
        val said = "FPS estables: ${s.toInt()} → ${v.stable.toInt()}. 1 % más lento: ${l.toInt()} → ${v.low.toInt()}." + (if (t.isFinite() && v.tempMax.isFinite()) " Temperatura máxima: ${t.toInt()} → ${v.tempMax.toInt()} °C." else "")
        return Decision(v.start, 0, Goal.SHARPNESS, Tune(), Tune(scale = v.scale), "Lo frenaba la GPU.", Shot(old.sumOf { it.seconds }, mean { it.avg }, s, l, mean { it.hitches }, 0f, t), Shot(v.seconds, v.avg, v.stable, v.low, v.hitches, 0f, v.tempMax),
            if (better) Verdict.HELPED else Verdict.NOTHING, 0.55f, said + (if (better) " Queda así." else " No compensa verlo más blando: vuelve a la resolución completa.") + " Son partidas distintas: la comparación vale menos que una dentro de la misma sesión.", kept = better)
    }

    /** Puts a finished session into the memory. */
    fun learn(m: GameMemory, v: Visit, minutes: List<Minute>, settles: Map<Int, Float>, made: List<Decision>, version: Long, thread: String?, picture: String?, ram: Int): GameMemory {
        // the game was updated: what was known counts for a quarter
        val old = if (m.version != 0L && version != m.version) m.rungs.map { it.copy(seconds = it.seconds / 4) } else m.rungs
        val now = minutes.filter { it.shot != null }.groupBy { it.cap }.map { (cap, l) ->
            val sec = l.sumOf { it.shot!!.seconds }.coerceAtLeast(1)
            fun mean(get: (Shot) -> Float): Float { var s = 0.0; var w = 0; for (x in l) { val g = get(x.shot!!); if (g.isFinite()) { s += g * x.shot.seconds; w += x.shot.seconds } }; return if (w == 0) Float.NaN else (s / w).toFloat() }
            Rung(cap, sec, mean { it.stable }, mean { it.low }, mean { it.hitches }, mean { it.jitter }, settles[cap] ?: Float.NaN, mean { it.power }, scale = v.scale)
        }
        val rungs = (old + now).map { it.cap to it.scale }.distinct().map { (c, k) -> join(old.firstOrNull { it.cap == c && it.scale == k }, now.firstOrNull { it.cap == c && it.scale == k }) }.sortedWith(compareByDescending<Rung> { if (it.cap == 0) 1000 else it.cap }.thenByDescending { it.scale })
        return m.copy(version = version, visits = (m.visits + v).takeLast(40), rungs = rungs, decisions = (m.decisions + made + listOfNotNull(sharpnessRuling(m, v))).takeLast(60), thread = thread ?: m.thread, picture = picture ?: m.picture, ram = if (ram > 0) ram else m.ram)
    }

    private fun join(a: Rung?, b: Rung?): Rung {
        if (a == null) return b!!
        if (b == null) return a
        // an hour is memory enough: what comes later must be able to change it
        val wa = a.seconds.coerceAtMost(3600).toFloat(); val wb = b.seconds.toFloat()
        fun mix(x: Float, y: Float) = if (!x.isFinite()) y else if (!y.isFinite()) x else (x * wa + y * wb) / (wa + wb)
        return Rung(a.cap, a.seconds + b.seconds, mix(a.stable, b.stable), mix(a.low, b.low), mix(a.hitches, b.hitches), mix(a.jitter, b.jitter), mix(a.settle, b.settle), mix(a.power, b.power), a.sessions + 1, a.scale)
    }

    fun learn(p: PhoneMemory, tau: Float?, share: Float?, limitWorks: Boolean?): PhoneMemory {
        fun mix(old: Float?, n: Int, new: Float) = if (old == null) new else { val k = 1f / (minOf(n, 6) + 1); kotlin.math.exp(ln(old) * (1 - k) + ln(new) * k) }
        return p.copy(
            tau = if (tau == null) p.tau else mix(p.tau, p.tauTimes, tau), tauTimes = p.tauTimes + (if (tau != null) 1 else 0),
            share = if (share == null) p.share else mix(p.share, p.shareTimes, share.coerceIn(0.1f, 1f)), shareTimes = p.shareTimes + (if (share != null) 1 else 0), limitWorks = limitWorks ?: p.limitWorks,
        )
    }

    /** What repeats from one session to the next, in words. */
    fun patterns(m: GameMemory): List<Pattern> {
        val v = m.visits.filter { it.seconds >= GameMemory.LESSON }.takeLast(10)
        if (v.isEmpty()) return emptyList()
        val out = ArrayList<Pattern>()
        val long = v.filter { it.seconds >= 480 }
        val hot = long.filter { it.fadeHeat }
        if (hot.isNotEmpty()) {
            val at = hot.map { it.fadeAt!! / 60 }.sorted(); val t = hot.map { it.fadeTemp }.sorted()[hot.size / 2]
            out += Pattern("Pierde estabilidad con el calor", "Después de ${if (at.first() == at.last()) "${at.first()}" else "${at.first()} a ${at.last()}"} minutos, con unos ${t.toInt()} °C en la ${hot.last().source?.title?.lowercase() ?: "batería"}.", hot.size, long.size)
        }
        val other = long.filter { it.fadeAt != null && !it.fadeHeat }
        if (other.isNotEmpty()) out += Pattern("Baja con los minutos, sin relación con el calor", "Puede ser una parte más pesada del juego: no coincide con la temperatura ni con las frecuencias.", other.size, long.size)
        v.filter { it.limitTrust >= 0.45f && it.limit != Limit.UNKNOWN && it.limit != Limit.MIXED && it.limit != Limit.CAP }.groupBy { it.limit }.maxByOrNull { it.value.size }?.let { (l, s) ->
            out += Pattern(when (l) { Limit.GPU -> "Lo frena la GPU"; Limit.CPU -> "Lo frena la CPU"; Limit.HEAT -> "Lo frena el calor"; else -> "Le falta memoria" }, when (l) {
                Limit.GPU -> "Ayudan un límite de FPS, menos resolución o menos sombras."
                Limit.CPU -> (m.thread?.let { "El hilo «$it» es el que más trabaja. " } ?: "") + "Bajar la resolución no ayuda; sí la distancia de dibujado o la cantidad de objetos."
                Limit.HEAT -> "Un ritmo que se pueda sostener rinde más que un máximo que dura poco."
                else -> "Cerrar otras apps antes de jugar puede ayudar."
            }, s.size, v.size)
        }
        return out.sortedByDescending { it.trust }
    }
}
