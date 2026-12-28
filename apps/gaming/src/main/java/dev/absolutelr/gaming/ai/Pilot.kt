package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.profile.Stance
import dev.absolutelr.gaming.perf.Limit
import kotlin.math.roundToInt

enum class Phase(val title: String) {
    LEARNING("Aprendiendo"), WATCHING("Vigilando"), TRYING("Probando un cambio"), HOLDING("Sosteniendo un ajuste"), GUARDING("Protegiendo el teléfono"),
    MANUAL("Control manual"), YIELDED("En pausa"), OFF("Apagado"),
}

/** What the screens show. */
data class PilotView(
    val phase: Phase, val said: String, val tune: Tune, val forecast: Forecast?, val diagnosis: Diagnosis, val shot: Shot?, val source: Source?, val target: Float,
    val decisions: List<Decision>, val advice: Order?, val stage: Study.Stage, /** one value every ten seconds */ val temps: FloatArray = FloatArray(0),
)

/** A change to make. [back]: undoing one that was not worth it. */
data class Order(val tune: Tune, val goal: Goal, val why: String, val back: Boolean = false, /** it has a known cost, and it is accepted because the heat comes first */ val forced: Boolean = false)

/**
 * The engine. It looks at the game every second, thinks every five, and makes at most one change at a time. Each change has a
 * reason, a stretch of game before it and another after it; with both, it stays or it is undone. It never asks for more than
 * the profile of the person allows, and it never touches Android's own protections.
 *
 * No Android here: [beat] goes in, an [Order] comes out, and somebody else carries it out and answers with [done].
 */
class Pilot(
    private val ai: AiSettings, private val memory: GameMemory, private val phone: PhoneMemory,
    /** The profile: what the person chose is the ceiling. */ private val base: Tune,
    private val rates: List<Int>, able: Set<Lever>, source: Source?, private val clock: () -> Long = System::currentTimeMillis,
) {
    /** What is being followed. */ var source: Source? = source; private set

    private class Trial(val goal: Goal, val from: Tune, val to: Tune, val why: String, val start: Int, val before: Shot?, val blocks: List<Shot>, val was: Forecast?, val index: Int, /** not a test: the least bad of what was already tried */ val forced: Boolean)

    private val beats = ArrayDeque<Beat>()
    private val heat = Heat(phone.tau)
    private val usual = Usual()
    private var levers = able.intersect(ai.levers) - (if (phone.limitWorks == false) setOf(Lever.LIMIT) else emptySet())
    private val ladder = Ladder.of(rates).filter { base.cap == 0 || it < base.cap }
    private val log = ArrayList<Decision>()
    private val minutes = ArrayList<Study.Minute>()
    private val settles = HashMap<Int, Float>()
    private val temps = ArrayList<Float>()
    private var minute = ArrayList<Beat>()
    private val banned = HashSet<Tune>()

    /** Seconds of game. */ var second = 0; private set
    var tune = base; private set
    private var since = 0
    private var trial: Trial? = null
    private var asked: Order? = null
    private var wait = CALM
    /** Last time that going up seemed to work. */ private var raised = -1
    private var phase = if (ai.autonomy == Autonomy.OFF) Phase.OFF else if (memory.lessons == 0) Phase.LEARNING else Phase.WATCHING
    private var said = ""
    private var advice: Order? = null
    private var calm = 0
    private var forecast: Forecast? = null
    private var diagnosis = Diagnosis.NONE
    private var shot: Shot? = null
    private var limitWorks: Boolean? = null
    private var share: Float? = null
    private var first = Float.NaN
    private val opening = if (ai.autonomy == Autonomy.AUTO && Lever.LIMIT in levers && ai.stance == Stance.CARE) Study.opening(memory, base) else null
    private val onset get() = source?.let { Study.onset(memory, it) }

    /** The temperature it works for: the person's, or a bit less if this game has shown that it loses frames before that. */
    var target: Float = aim(); private set
    private fun aim() = onset?.let { minOf(ai.target, it - 0.7f).coerceAtLeast(ai.target - 4f) } ?: ai.target

    /** A sensor that does not move is not measuring: the other one takes its place. */
    fun follow(s: Source) { if (s == source) return; source = s; target = aim(); heat.restart(); forecast = null; first = Float.NaN; temps.replaceAll { Float.NaN }; settles.clear() }

    private val auto get() = ai.autonomy == Autonomy.AUTO && phase != Phase.MANUAL && phase != Phase.YIELDED
    private val top = rates.maxOrNull() ?: 60
    /** What a tune lets through, in FPS. */
    private fun pace(t: Tune) = if (t.cap > 0) t.cap else if (t.hz > 0) t.hz else top

    fun view() = PilotView(phase, said, tune, forecast, diagnosis, shot, source, target, log.toList(), advice, Study.stage(memory), temps.toFloatArray())

    fun beat(b: Beat): Order? {
        second++
        beats += b; if (beats.size > 1200) beats.removeFirst()
        if (!first.isFinite() && b.temp.isFinite()) first = b.temp
        heat.push(second, b.temp); usual.see(b)
        if (second % 10 == 0) temps += b.temp
        minute += b
        if (minute.size == 60) { minutes += Study.Minute(second - 60, tune.cap, Frames.shot(minute), minute.map { it.temp }.filter { it.isFinite() }.let { if (it.isEmpty()) Float.NaN else it.average().toFloat() }, minute.maxOf { it.status }, mid(minute.map { it.gpuMhz }), mid(minute.map { it.cpuMhz })); minute = ArrayList() }
        if (asked != null) return null // still being carried out
        if (phase == Phase.OFF) { if (second % 5 == 0) look(); return null }
        guard(b)?.let { return give(it) }
        if (second == 3) opening?.let { (cap, why) -> return give(Order(limited(cap, cool = false), Goal.OPEN, why)) }
        if (second % 5 != 0) return null
        look()
        if (phase == Phase.MANUAL || phase == Phase.YIELDED) return null
        val t = trial
        if (t != null) return judge(t)?.let(::give)
        if (phase == Phase.GUARDING || second - since < REST) return null
        val next = think()
        if (ai.autonomy == Autonomy.ADVISE) { advice = next; if (next != null) said = next.why else quiet(); return null }
        if (next == null) quiet()
        return next?.let(::give)
    }

    private fun give(o: Order): Order { asked = o; advice = null; return o }

    /** The order was carried out, or Android refused it. */
    fun done(ok: Boolean, note: String = "") {
        val o = asked ?: return
        asked = null
        if (!ok) {
            banned += o.tune
            log += Decision(clock(), second, o.goal, tune, o.tune, o.why, verdict = Verdict.IGNORED, trust = 1f, result = note, kept = false)
            // it may be only this game: Android takes these changes only for apps declared as games
            if (o.tune.cap != tune.cap) levers = levers - Lever.LIMIT
            since = second; said = note
            return
        }
        val from = tune
        val before = Frames.shot(recent(BEFORE), forecast?.settle ?: Float.NaN)
        forecast?.takeIf { it.trust >= 0.5f }?.let { settles[from.cap] = it.settle }
        if (o.back) { tune = o.tune; if (phase != Phase.MANUAL && phase != Phase.YIELDED) { phase = resting(); said = o.why } }
        else {
            // what a limit did in earlier sessions is the "before" of the one that starts with it
            val past = if (o.goal == Goal.OPEN) memory.rung(base.cap, base.scale)?.let { Shot(it.seconds, it.stable, it.stable, it.low, it.hitches, it.jitter) } else null
            log += Decision(clock(), second, o.goal, from, o.tune, o.why, before ?: past)
            trial = Trial(o.goal, from, o.tune, o.why, second, before ?: past, blocks(recent(BEFORE)), forecast, log.size - 1, o.forced)
            tune = o.tune
            phase = if (o.goal == Goal.GUARD) Phase.GUARDING else Phase.TRYING
            said = o.why
        }
        // it went up and has to come down again: next time it waits longer, or it would go up and down for ever
        if (!o.back && (o.goal == Goal.COOL || o.goal == Goal.SMOOTH) && raised >= 0) { wait = if (second - raised < LASTING) (wait * 2).coerceAtMost(LONGEST) else CALM; raised = -1 }
        since = second
        heat.turn()
        calm = 0
    }

    /** The person takes over. Returns what has to be undone, if there is something. */
    fun manual(): Order? {
        if (phase == Phase.MANUAL || phase == Phase.OFF) return null
        close(Verdict.UNCLEAR, 0f, "Pasaste a control manual antes de terminar la prueba.", kept = false)
        phase = Phase.MANUAL; said = "Los ajustes los manejás vos. Sigo midiendo y aprendiendo, sin tocar nada."; advice = null
        if (tune == base) return null
        val o = Order(base, Goal.RAISE, "Vuelve a lo que dice tu perfil.", back = true)
        asked = o
        return o
    }

    /** Back to automatic. */
    fun resume() { if (phase == Phase.MANUAL || phase == Phase.YIELDED) { phase = resting(); since = second; quiet() } }

    /** Accepts the suggestion that is on screen. */
    fun accept(): Order? = advice?.let(::give)

    /** The game was out of the screen for a while: the phone cooled down without the engine seeing it, and a test has to start again. */
    fun broke() {
        heat.turn()
        val t = trial
        if (t == null) { since = maxOf(since, second - REST / 2); return }
        trial = Trial(t.goal, t.from, t.to, t.why, second, t.before, t.blocks, t.was, t.index, t.forced)
        since = second
    }

    /** Somebody else changed what the engine had set: two engines pulling at once are worse than none. */
    fun yield(note: String) {
        if (phase == Phase.OFF || phase == Phase.MANUAL) return
        close(Verdict.UNCLEAR, 0f, note, kept = false)
        phase = Phase.YIELDED; said = note; advice = null
    }

    // ---------------------------------------------------------------- looking

    private fun mid(v: List<Float>) = v.filter { it.isFinite() }.sorted().let { if (it.isEmpty()) Float.NaN else it[it.size / 2] }
    /** The last seconds with the adjustments that are on now, without the moment of the change. */
    private fun recent(n: Int): List<Beat> { val k = minOf(n, second - since - (if (since > 0) SETTLE else 0), beats.size); return if (k <= 0) emptyList() else beats.toList().subList(beats.size - k, beats.size) }
    private fun blocks(l: List<Beat>) = l.filter { it.active }.chunked(5).filter { it.size == 5 }.mapNotNull { Frames.shot(it) }

    private fun look() {
        forecast = heat.forecast()
        heat.learned?.let { tau = it }
        shot = Frames.shot(beats.toList().takeLast(60), forecast?.settle ?: Float.NaN)
        val now = recent(75)
        if (now.size >= 20) { looks++; seen.merge(diagnosis.limit, diagnosis.trust) { a, b -> a + b } }
        if (now.size >= 20) diagnosis = Doctor.look(now, usual, tune.cap).let { if (it.limit == Limit.CAP && tune.cap > 0 && tune.cap != base.cap) it.copy(evidence = "Lo frena a propósito el límite de ${tune.cap} FPS que puso LR AI.") else it }
    }
    private var tau: Float? = null
    /** Every time it was looked at: the bottleneck of a session is the one that was there the most. */ private val seen = HashMap<Limit, Float>()
    private var looks = 0

    private fun resting() = if (tune != base) Phase.HOLDING else if (memory.lessons == 0) Phase.LEARNING else Phase.WATCHING

    private fun quiet() {
        val f = forecast
        phase = resting()
        val heat = when {
            f == null -> if (source == null) "Este teléfono no da ninguna temperatura." else "Midiendo la temperatura."
            f.trust < 0.35f -> "${one(f.now)} °C. Todavía es pronto para prever hacia dónde va."
            f.reaches(target) == null -> "${one(f.now)} °C. A este ritmo se estabiliza cerca de ${one(f.path.last())} °C, por debajo de ${one(target)}."
            f.now >= target -> "${one(f.now)} °C, por encima de los ${one(target)} que buscás." + stuck()
            else -> "${one(f.now)} °C. A este ritmo llegaría a ${one(target)} en ${(f.reaches(target)!! / 60).coerceAtLeast(1)} min." + stuck()
        }
        said = (if (phase == Phase.HOLDING) "Con ${tune.words}: " else "") + heat
    }
    private fun stuck(): String = if (lower(null).isEmpty() || !tooHot()) (if (tooHot()) " No quedan ajustes permitidos que ayuden: conviene bajar los gráficos del juego, sacar la funda o hacer una pausa." else "") else ""

    // ---------------------------------------------------------------- thinking

    private var heatWhy = ""
    private fun one(v: Float) = String.format(java.util.Locale.getDefault(), "%.1f", v)

    /** Heat is seen by where it is going, not by the number it shows. */
    private fun tooHot(): Boolean {
        if (ai.stance == Stance.LAST) return false // the person asked for everything: only [guard] acts, when Android itself says that it is serious
        val f = forecast
        val last = beats.lastOrNull() ?: return false
        val charge = if (last.charging) " Está cargando, y eso también calienta." else ""
        heatWhy = when {
            last.status >= 2 -> "Android ya declaró estado térmico moderado: va a frenar al juego por su cuenta."
            f != null && f.now >= target - 0.2f && f.perMinute > -0.1f -> "Está a ${one(f.now)} °C, en el objetivo de ${one(target)}, y no baja."
            f != null && f.lately >= 0.6f && f.now + f.lately * 2 >= target -> "Está a ${one(f.now)} °C y sube rápido, ${one(f.lately)} por minuto: en 2 minutos estaría en el objetivo."
            f != null && f.trust >= 0.4f && f.soon - f.band * 0.7f >= target -> "Está a ${one(f.now)} °C y sube ${one(f.perMinute)} por minuto: en 5 minutos estaría cerca de ${one(f.soon)}."
            f != null && f.trust >= 0.55f && f.settle - f.settleBand * 0.8f > target && (f.reaches(target) ?: 9999) <= 600 -> "A este ritmo llegaría a ${one(target)} °C en ${(f.reaches(target)!! / 60).coerceAtLeast(1)} min y seguiría subiendo hasta unos ${one(f.settle)}."
            last.marginSoon >= 0.95f -> "Android calcula que en un minuto estaría al borde de un recorte severo (margen ${one(last.marginSoon)} de 1)."
            else -> return false
        } + (if (target < ai.target) " En sesiones anteriores empezó a perder cuadros a los ${one(target + 0.7f)} °C." else "") + charge
        return true
    }

    private fun think(): Order? {
        if (tooHot()) return cooler()
        if (tune != base || (memory.lessons >= 1 && second >= WARM)) rough()?.let { return it }
        return raise()
    }

    /** A limit, and the refresh rate that suits it. */
    private fun limited(cap: Int, cool: Boolean): Tune = tune.copy(cap = cap, hz = if (Lever.SCREEN in levers) Ladder.screen(cap, rates, cool) else tune.hz)

    /** Not under the floor that the person set, unless the game is already not keeping even that. */
    private fun allowed(cap: Int, now: Shot?) = cap >= ai.floor || (now != null && cap >= now.stable * 0.97f)

    /** What is below, from the most FPS to the fewest. */
    private fun lower(now: Shot?, hurry: Boolean = false): List<Tune> {
        val at = minOf(pace(tune).toFloat(), now?.avg ?: pace(tune).toFloat())
        val steps = when {
            // the same limit on a slower screen spends a little less, but each late frame lasts longer: first with the fast one
            Lever.LIMIT in levers -> (if (!hurry && tune.cap > 0) listOf(limited(tune.cap, cool = true)) else emptyList()) + ladder.filter { it < at * 0.88f && allowed(it, now) }.flatMap { if (hurry) listOf(limited(it, cool = true)) else listOf(limited(it, cool = false), limited(it, cool = true)) }
            Lever.SCREEN in levers -> rates.filter { it < at * 0.92f && it < pace(tune) && it >= ai.floor }.sortedDescending().map { tune.copy(hz = it) }
            else -> emptyList()
        }
        // the light of the screen is the last thing: it can be seen
        val light = if (Lever.LIGHT in levers && tune.light == 0) listOf(tune.copy(light = 75)) else emptyList()
        return (steps + light).distinct().filter { it != tune && it !in banned }
    }

    /** Where the temperature would settle at another pace, by what this phone has shown (or half of the heat, until it shows it). */
    private fun settleAt(pace: Float, now: Float, settle: Float): Float {
        val ground = minOf(if (first.isFinite()) first else 30f, 32f)
        val k = phone.share ?: share ?: 0.5f
        return ground + (settle - ground) * (1 + k * (pace / now - 1))
    }

    private fun cooler(): Order? {
        val now = Frames.shot(recent(BEFORE))
        val f = forecast
        val left = f?.reaches(target)
        val fast = f != null && f.lately >= 0.6f && f.now + f.lately * 2 >= target
        val hurry = f == null || fast || f.now >= target - 0.5f || (left != null && left < 120) || beats.last().status >= 2
        // what spoiled the frames on another day is left for the end
        val options = lower(now, hurry).let { l -> l.filter { it.cap !in spoilers || it.cap == tune.cap } }
        if (options.isEmpty()) return leastBad()
        val at = now?.avg ?: pace(tune).toFloat()
        // with time ahead, the smallest step, and then it will be seen; without it, the smallest that is enough, and if none is, the biggest
        val pick = when {
            !hurry || f == null -> options.first()
            f.trust >= 0.4f -> options.firstOrNull { it.light == tune.light && settleAt(minOf(pace(it).toFloat(), at), at, maxOf(f.settle, f.now)) <= target - 0.3f } ?: options.lastOrNull { it.light == tune.light } ?: options.first()
            else -> options.firstOrNull { pace(it) <= at * 0.72f } ?: options.last()
        }
        return Order(pick, Goal.COOL, heatWhy + if (pick.light != tune.light) " Queda bajar un poco el brillo." else " Pruebo ${pick.words}.")
    }

    /** What is known of the game with a limit: seconds and FPS that it kept, from this session and the ones before. */
    private fun known(cap: Int): Pair<Int, Float>? {
        val l = minutes.filter { it.cap == cap && it.shot != null }.map { it.shot!! }
        val old = memory.rung(cap, base.scale)
        val n = l.sumOf { it.seconds }
        if (n >= 100) return n to l.map { it.stable }.average().toFloat() // today counts more than any other day
        return if (old != null && old.seconds >= 100) old.seconds to old.stable else null
    }
    /** null = it is not clear. */ private fun keeps(cap: Int): Boolean? = known(cap)?.let { if (it.second >= cap * 0.93f) true else if (it.second < cap * 0.85f) false else null }

    /** Limits that cooled and spoiled the frames in earlier sessions, and have not done well since. */
    private val spoilers = memory.decisions.filter { it.goal == Goal.COOL && it.to.cap > 0 }.groupBy { it.to.cap }.filterValues { it.last().verdict == Verdict.HURT }.keys

    /** Everything that cools had a cost in frames. The health of the phone comes first: the one that cost the least stays, and it is said. */
    private fun leastBad(): Order? {
        val d = (memory.decisions + log).filter { it.goal == Goal.COOL && it.verdict == Verdict.HURT && it.after != null && pace(it.to) < pace(tune) * 0.95f && it.to.cap in ladder }.maxByOrNull { it.after!!.low + it.after.stable } ?: return null
        return Order(d.to, Goal.COOL, "$heatWhy Todo lo que enfría tuvo un costo en los cuadros. Dejo ${d.to.words}, que fue lo menos malo: el calor va primero.", forced = true)
    }

    /** The game goes up and down: would it be more even with a limit that it can always keep? */
    private fun rough(): Order? {
        if (Lever.LIMIT !in levers || ai.stance != Stance.CARE) return null
        val l = recent(BEFORE)
        val now = Frames.shot(l) ?: return null
        if (now.seconds < BEFORE * 3 / 4) return null
        if (now.evenness >= 0.82f && now.jitter < 0.22f && now.hitches < 12f) return null
        if (diagnosis.limit == Limit.CAP) return null
        val f = Frames.join(l.filter { it.active })
        val below = ladder.filter { allowed(it, now) && it < now.avg * 0.97f && limited(it, false) !in banned }
        // on a screen at 90 Hz a late frame lasts 22 ms, and hides that 60 would be possible: what was already seen counts too
        val c = below.firstOrNull { keeps(it) == true || (keeps(it) != false && Frames.holds(f, it) >= 0.93f) } ?: return null
        // giving up much more than what is lost anyway is not a good deal
        if (c < now.stable * 0.78f) return null
        val fits = (Frames.holds(f, c) * 100).roundToInt()
        return Order(limited(c, cool = false), Goal.SMOOTH, "Promedia ${now.avg.roundToInt()} FPS, pero solo sostiene ${now.stable.roundToInt()}. " + if (fits >= 93) "Con $c fijos habría entrado el $fits % del tiempo." else "Con $c fijos ya se mantuvo parejo antes.")
    }

    /** Nothing lasts longer than it is needed. */
    private fun raise(): Order? {
        if (tune == base) return null
        val f = forecast
        val l = recent(BEFORE)
        val now = Frames.shot(l)
        if (second - since < wait) return null
        if (tune.light != 0) return if (f != null && f.soon <= target - 1.5f) Order(tune.copy(light = 0), Goal.RAISE, "Ya no hace falta el brillo más bajo.") else null
        val up = when { tune.cap > 0 -> (listOf(base.cap) + ladder).filter { (if (it == 0) 999 else it) > tune.cap }.minByOrNull { if (it == 0) 999 else it }?.let { if (it == base.cap) base else limited(it, cool = true) }; else -> base } ?: return null
        val here = now?.avg ?: pace(tune).toFloat()
        val there = pace(up).toFloat()
        if (source != null) {
            if (f == null || f.trust < 0.45f || f.now > target - 1.2f || f.soon > target - 1.0f) return null
            if (settleAt(there, here, maxOf(f.settle, f.now)) > target - 0.3f && !learnedRoom(up)) return null
        }
        // How much more it could do: by how busy it is, at the clocks it has now, in the heaviest moments of the last minutes...
        val long = recent(240)
        val load = long.map { b -> listOf(b.gpu * part(b.gpuMhz, usual.gpuMhz), b.thread * part(b.cpuMhz, usual.cpuMhz)).filter { it.isFinite() }.maxOrNull() ?: Float.NaN }.filter { it.isFinite() }.sorted().let { if (it.size < long.size / 2 || it.isEmpty()) null else it[(it.size * 0.85f).toInt()] }
        val needed = if (up.cap > 0) up.cap.toFloat() else (ladder.filter { it > tune.cap }.minOrNull() ?: top).toFloat()
        val room = load?.let { here * 90f / it.coerceAtLeast(5f) }
        // ...or by what it kept with nothing holding it
        val free = listOfNotNull(memory.rung(base.cap, base.scale)?.stable, log.filter { it.from == base }.mapNotNull { it.before?.stable }.maxOrNull()).filter { it.isFinite() }.maxOrNull()
        val could = room?.let { it >= needed * 1.05f } == true || free?.let { it >= needed * 0.95f } == true || keeps(up.cap) == true
        if (!could && (room != null || free != null || second - since < 900)) return null
        // it was tried and it did not hold: not again so soon
        if (up.cap > 0 && keeps(up.cap) == false && second - since < maxOf(wait, 900)) return null
        return Order(up, Goal.RAISE, (if (f != null) "Está a ${one(f.now)} °C y se estabiliza en ${one(f.settle)}: hay margen" else "Hace rato que va parejo") + (load?.let { ", y usa cerca del ${it.roundToInt()} % de lo que puede" } ?: "") + ". Pruebo ${up.words}.")
    }

    private fun part(now: Float, most: Float) = if (now.isFinite() && most > 0) (now / most).coerceAtMost(1f) else 1f

    /** Minutes at the higher limit in earlier sessions say more than any formula. */
    private fun learnedRoom(up: Tune): Boolean = memory.rung(up.cap, base.scale)?.let { it.seconds >= 600 && it.settle.isFinite() && it.settle <= target - 0.8f } ?: false

    // ---------------------------------------------------------------- checking

    private fun judge(t: Trial): Order? {
        if (t.goal == Goal.GUARD) return null // it is not a test
        val el = second - t.start
        val after = beats.toList().takeLast((el - SETTLE).coerceAtLeast(0))
        // the limit was accepted: is the game keeping it?
        if (t.to.cap > 0 && t.to.cap < pace(t.from) && el in 15..25) {
            val fps = mid(after.map { it.fps })
            if (fps.isFinite() && fps > t.to.cap * 1.12f) {
                levers = levers - Lever.LIMIT; limitWorks = false; banned += t.to
                close(Verdict.IGNORED, 0.9f, "Android aceptó ${t.to.cap} FPS, pero el juego siguió a ${fps.roundToInt()}. En este teléfono ese límite no sirve.", kept = false)
                return Order(t.from, t.goal, "El límite no tuvo efecto: lo saco.", back = true)
            }
            // with the screen at that same rate, it could be the screen that is doing it
            if (fps.isFinite() && (t.before?.avg ?: 0f) > t.to.cap * 1.15f && t.to.hz != t.to.cap) limitWorks = true
        }
        val b = Frames.shot(after)
        val seen = after.count { it.active }
        val need = when (t.goal) { Goal.COOL -> 180; Goal.RAISE -> 90; Goal.OPEN -> 120; else -> 75 }
        val measured = after.any { it.fps.isFinite() }
        // no need to wait if it is plainly bad
        val early = !t.forced && b != null && t.before != null && seen >= 30 && b.stable < 0.7f * minOf(t.before.stable, pace(t.to).toFloat()) && b.jitter > t.before.jitter
        if (!early && (if (measured) seen < need else el < need)) {
            if (t.goal == Goal.RAISE && el >= 45 && (forecast?.let { it.trust >= 0.4f && it.now > target } == true)) return finish(t, Ruling(Verdict.HURT, 0.7f, "La temperatura pasó el objetivo al subir."))
            return null
        }
        val blocks = blocks(after)
        val r = when (t.goal) {
            Goal.SMOOTH, Goal.OPEN -> if (b == null || t.before == null) Ruling(Verdict.UNCLEAR, 0f, "No hubo cuadros suficientes para comparar.") else if (t.blocks.isEmpty()) remembered(t.before, b) else Judge.smooth(t.before, b, t.blocks, blocks, t.to.cap)
            Goal.COOL -> Judge.cool(t.before, b, t.blocks, blocks, t.was, forecast, t.to.cap)
            Goal.RAISE -> if (b == null || t.before == null) Ruling(if ((forecast?.soon ?: 0f) <= target) Verdict.HELPED else Verdict.HURT, 0.4f, "Sin cuadros medidos: solo se miró la temperatura.") else Judge.raise(t.before, b, t.blocks, blocks, forecast, target)
            else -> return null
        }
        return finish(t, r)
    }

    /** Against the numbers of earlier sessions: another match, another moment. It is worth less. */
    private fun remembered(a: Shot, b: Shot): Ruling {
        val said = "Hoy sostiene ${b.stable.roundToInt()} FPS; sin límite, en sesiones anteriores, ${a.stable.roundToInt()}. 1 % más lento: ${b.low.roundToInt()} contra ${a.low.roundToInt()}."
        return when {
            b.stable >= a.stable * 0.95f && b.jitter <= a.jitter * 0.7f -> Ruling(Verdict.HELPED, 0.6f, "$said Los cuadros salen más parejos.")
            b.stable >= a.stable * 1.05f || b.low >= a.low * 1.15f -> Ruling(Verdict.HELPED, 0.6f, said); b.stable < a.stable * 0.85f -> Ruling(Verdict.HURT, 0.55f, said); else -> Ruling(Verdict.NOTHING, 0.5f, said) }
    }

    private fun finish(t: Trial, r: Ruling): Order? {
        val stillHot = tooHot()
        val keep = when (t.goal) {
            Goal.COOL -> t.forced || r.verdict == Verdict.HELPED || r.verdict == Verdict.COST || (stillHot && r.verdict != Verdict.HURT)
            Goal.GUARD -> true
            else -> r.verdict == Verdict.HELPED || r.verdict == Verdict.COST
        }
        teach(t)
        close(r.verdict, r.trust, r.text, keep)
        if (t.goal == Goal.RAISE) { if (keep) raised = second else wait = (wait * 2).coerceAtMost(LONGEST) }
        if (!keep && t.goal != Goal.RAISE && t.goal != Goal.OPEN) banned += t.to
        since = if (keep) t.start else second
        if (keep) { phase = resting(); said = r.text; return null }
        // over the target there is no going back to what heats: the next thing is tried from here
        if (t.goal == Goal.COOL && stillHot && (forecast?.now ?: 0f) >= target - 0.5f) cooler()?.takeIf { it.tune != t.to }?.let { return it.copy(why = r.text + " " + it.why) }
        return Order(t.from, t.goal, r.text + " Vuelvo a ${t.from.words}.", back = true)
    }

    /** How much of the heat went away with the frames: the phone's own number replaces the guess. */
    private fun teach(t: Trial) {
        val a = t.was ?: return; val b = forecast ?: return
        val x = t.before ?: return; val y = Frames.shot(recent(BEFORE)) ?: return
        if (t.goal != Goal.COOL || a.trust < 0.6f || b.trust < 0.6f || y.avg > x.avg * 0.85f) return
        val ground = minOf(first, 32f)
        if (a.settle - ground < 5f) return
        share = ((1 - (b.settle - ground) / (a.settle - ground)) / (1 - y.avg / x.avg)).coerceIn(0.1f, 1f)
    }

    private fun close(v: Verdict, trust: Float, text: String, kept: Boolean) {
        val t = trial ?: return
        val b = Frames.shot(beats.toList().takeLast((second - t.start - SETTLE).coerceAtLeast(0)).takeLast(240), forecast?.settle ?: Float.NaN)
        log[t.index] = log[t.index].copy(after = b, verdict = v, trust = trust, result = text, kept = kept)
        trial = null
    }

    // ---------------------------------------------------------------- protecting

    /** Not a matter of performance: here nothing is tested, and the floor of the person does not count. */
    private fun guard(b: Beat): Order? {
        val far = when (source) { Source.SKIN -> 48f; Source.BATTERY -> 46f; null -> 999f }
        val danger = b.status >= 3 || b.temp >= far
        if (phase == Phase.GUARDING) {
            calm = if (b.status <= 1 && !(b.temp > target - 1f)) calm + 1 else 0
            if (calm < 120) return null
            close(Verdict.HELPED, 0.8f, "La temperatura volvió a ${one(b.temp)} °C.", kept = true)
            phase = resting(); since = second; wait = CALM
            return null
        }
        if (!danger || !auto) { if (danger && phase != Phase.OFF) said = "El teléfono está muy caliente: conviene parar un rato."; return null }
        val low = ladder.minOrNull()?.takeIf { Lever.LIMIT in levers }?.let { limited(it, cool = true) } ?: rates.minOrNull()?.takeIf { Lever.SCREEN in levers }?.let { tune.copy(hz = it) }
        val why = if (b.status >= 3) "Android declaró estado térmico severo." else "Llegó a ${one(b.temp)} °C."
        close(Verdict.UNCLEAR, 0f, "Se cortó la prueba: $why", kept = false)
        if (low == null || low == tune || pace(low) >= pace(tune)) { phase = Phase.GUARDING; said = "$why Hacé una pausa: no quedan ajustes que lo bajen."; calm = 0; return null }
        return Order(low, Goal.GUARD, "$why Bajo todo lo permitido hasta que se enfríe. Conviene una pausa.")
    }

    // ---------------------------------------------------------------- at the end

    /** What this session leaves for the next ones. */
    fun leave(start: Long, version: Long, thread: String?, picture: String?, ram: Int): Pair<GameMemory, PhoneMemory> {
        close(Verdict.UNCLEAR, 0f, "La sesión terminó antes que la prueba.", kept = false)
        if (second < 60) return memory.copy(decisions = (memory.decisions + log).takeLast(60)) to phone
        forecast?.takeIf { it.trust >= 0.5f }?.let { settles[tune.cap] = it.settle }
        val good = minutes.filter { it.shot != null }
        val fade = Study.fade(minutes)
        fun mean(get: (Shot) -> Float) = if (good.isEmpty()) Float.NaN else good.map { get(it.shot!!) }.average().toFloat()
        val heat = beats.isNotEmpty() && temps.any { it.isFinite() }
        val most = seen.filter { it.key != Limit.UNKNOWN }.maxByOrNull { it.value }
        val v = Visit(
            start, second, minutes.groupBy { it.cap }.maxByOrNull { it.value.size }?.key ?: tune.cap, mean { it.avg }, mean { it.stable }, mean { it.low }, mean { it.hitches },
            source.takeIf { heat }, first, temps.filter { it.isFinite() }.maxOrNull() ?: Float.NaN, most?.key ?: Limit.UNKNOWN, if (most == null || looks == 0) 0f else most.value / looks, fade?.second, fade?.temp ?: Float.NaN, fade?.heat ?: false, log.size, ai.autonomy == Autonomy.AUTO, base.scale,
        )
        return Study.learn(memory, v, minutes, settles, log, version, thread, picture, ram) to Study.learn(phone, tau, share, limitWorks)
    }

    companion object {
        /** Seconds: of game that are looked at before a change; that are ignored after it; between two changes. */
        const val BEFORE = 60; const val SETTLE = 8; const val REST = 60
        /** Before judging whether a game is uneven: menus and loading screens are at the beginning. */ const val WARM = 150
        /** How long a limit stays on before trying without it, and the most that it can become after failing. */ const val CALM = 240; const val LONGEST = 1920
        /** A rise that lasts this much was a good one. */ const val LASTING = 1200
    }
}
