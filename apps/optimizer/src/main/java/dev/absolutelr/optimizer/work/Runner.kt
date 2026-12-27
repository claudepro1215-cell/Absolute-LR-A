package dev.absolutelr.optimizer.work

import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.Board
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Plan
import dev.absolutelr.adaptive.Profile
import dev.absolutelr.adaptive.Profiles
import dev.absolutelr.adaptive.Step
import dev.absolutelr.adaptive.Wish
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Got
import dev.absolutelr.engine.Moved
import dev.absolutelr.engine.Setting
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One thing that a profile would move, or moved, as a person reads it. [permit]: it is waiting for it. [trouble]: the phone said no. */
@Immutable class Line(val title: String, val was: String?, val now: String, val why: String, val permit: Permit? = null, val trouble: String? = null)

/** How it went. [group]: what was written down together in the history, to undo it together; 0, nothing. */
@Immutable class Moves(val title: String, val lines: List<Line>, val group: Long, /** Already in their place. */ val same: Int, /** The person moved them by hand. */ val own: Int) {
    val done: List<Line> get() = lines.filter { it.permit == null && it.trouble == null }
    val waiting: List<Line> get() = lines.filter { it.permit != null }
    val refused: List<Line> get() = lines.filter { it.trouble != null }
}

/**
 * Takes the phone to what a profile asks for, and back. Each thing goes through the engine of settings, one by one: it is read again afterwards, written down
 * with what there was, and can be undone. Nothing is moved that is already in its place.
 */
class Runner(private val engine: Engine, private val keep: Keep, private val top: () -> Int) {
    private val lock = Mutex()

    fun profile(id: String?): Profile? = Profiles.of(id) { keep.choices.value.let { Profiles.custom(it.custom, it.customRoom) } }
    private fun real(setting: String, v: String): String? = if (v == Wish.TOP) top().takeIf { it > 0 }?.toString() else v
    private fun steps(p: Profile?, moods: Collection<Mood>, fresh: Boolean, only: Set<String>? = null): List<Step> = Plan.steps(p, moods, if (fresh) keep.board.copy(own = emptySet()) else keep.board, engine::packed, ::real, engine::same, only)
    private fun name(id: String) = engine.item(id)?.title ?: id
    private fun line(s: Step, was: String?, permit: Permit? = null, trouble: String? = null) = Line(name(s.setting), was?.let { engine.words(s.setting, it) }, engine.words(s.setting, s.value) ?: s.value, s.why, permit, trouble)

    /** What choosing [id] would do right now. Nothing is touched. Reads the phone: not from the main thread. */
    fun preview(id: String?, moods: Collection<Mood>): Moves {
        val p = profile(id); val go = steps(p, moods, fresh = true)
        val lines = go.map { s ->
            val why = p?.wishes?.firstOrNull { it.setting == s.setting && !s.back }?.why ?: s.why
            Step(s.setting, s.value, why, s.back).let { line(it, engine.packed(s.setting), (engine.item(s.setting) as? Setting<*>)?.always?.takeIf { q -> !engine.has(q) }) }
        }
        return Moves(p?.title ?: "Sin perfil", lines, 0, Plan.target(p, moods).count { (s, _) -> go.none { it.setting == s } && engine.packed(s) != null }, 0)
    }

    /**
     * Goes to [id] with [moods] over it. [chosen]: the person has just chosen it, so what they had moved by hand no longer counts. [who]: what the history says
     * of each change; if not, who asked for it.
     */
    suspend fun go(id: String?, moods: Collection<Mood>, chosen: Boolean, who: String? = null): Moves = lock.withLock { move(id, moods, chosen, who) }

    /**
     * The same, for whoever is not the person: [to] says where to go only when its turn comes. The person may have changed the profile while this one was
     * reading the phone or waiting, and the last thing that they chose is what counts. [from]: where it was; then only what is different is moved.
     */
    suspend fun follow(from: ((Choices) -> Pair<String?, Collection<Mood>>)? = null, to: (Choices) -> Pair<String?, Collection<Mood>>): Moves = lock.withLock {
        val c = keep.choices.value; val (id, moods) = to(c)
        move(id, moods, false, null, from?.invoke(c)?.let { (old, over) -> Plan.between(Plan.target(profile(old), over), Plan.target(profile(id), moods)) })
    }

    /** Nobody takes the phone to a profile while [what] puts things back. */
    suspend fun <T> alone(what: suspend () -> T): T = lock.withLock { what() }

    private suspend fun move(id: String?, moods: Collection<Mood>, chosen: Boolean, who: String?, only: Set<String>? = null): Moves {
        val p = profile(id)
        if (chosen) keep.board(keep.board.copy(own = emptySet()))
        val group = engine.journal.group(); val lines = mutableListOf<Line>(); var moved = false
        for (s in steps(p, moods, false, only)) {
            // how it was is written down before moving it, and what goes back is forgotten only afterwards: whatever moment the process ends at, nothing is lost
            val old = keep.board; if (!s.back) keep.board(Plan.moved(old, s, engine.lasting(s.setting)))
            val m: Moved = engine.put(s.setting, s.value, who ?: if (s.back) "Como estaba" else if (s.why == p?.title) "Perfil ${s.why}" else "Motor · ${s.why}", group)
            when (m.got) {
                Got.DONE, Got.SAME -> { if (s.back) keep.board(Plan.moved(keep.board, s, m.before)); if (m.got == Got.DONE) { moved = true; lines += line(s, m.before) } }
                Got.MISSING -> { keep.board(old); lines += line(s, m.before, m.permit) }
                Got.REFUSED -> { keep.board(old); lines += line(s, m.before, trouble = m.why ?: "El teléfono no lo aceptó.") }
                Got.ABSENT -> keep.board(old)
            }
        }
        val target = Plan.target(p, moods)
        return Moves(p?.title ?: "Sin perfil", lines, if (moved) group else 0, target.keys.count { s -> s !in keep.board.own && lines.none { it.title == name(s) } && engine.packed(s) != null }, target.keys.count { it in keep.board.own })
    }

    /** From now on that one is of the person: nothing touches it until another profile is chosen. Without a profile there is nothing to respect. */
    fun byHand(setting: String) { if (keep.choices.value.profile != null || keep.board.base.isNotEmpty()) keep.board(Plan.byHand(keep.board, setting)) }

    /** Everything went back to before LR: there is nothing to go back to any more. */
    fun forget() = keep.board(Board())
}
