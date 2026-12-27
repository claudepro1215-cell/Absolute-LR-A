package dev.absolutelr.engine

import dev.absolutelr.capabilities.Answer
import dev.absolutelr.capabilities.Grants
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.Proofs
import dev.absolutelr.settingsdata.Change
import dev.absolutelr.settingsdata.Journal
import dev.absolutelr.settingsdata.Origins
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class Phase {
    /** It shows what Android says. */ STILL,
    /** It shows what was asked, and Android has not confirmed it yet. */ CHECKING,
}

/** A setting as it is shown. [text] is null until it is read for the first time. */
data class Live<T : Any>(val value: T? = null, val text: String? = null, val phase: Phase = Phase.STILL, val missing: Permit? = null, val trouble: String? = null, /** This phone has it. */ val here: Boolean = true)

/** How something that was asked by a profile, by the engine or by a repair ended. */
enum class Got { DONE, /** It was already like that. */ SAME, /** A permission is missing. */ MISSING, REFUSED, /** This phone does not have it. */ ABSENT }
class Moved(val got: Got, val permit: Permit? = null, val why: String? = null, /** What there was, as the history keeps it. */ val before: String? = null)

/**
 * The only way in. The interface asks here and draws what it gets; it never talks to Android. It has no Android in it either: the phone
 * is what [items] know how to read and write, so all of this is tried without one.
 *
 * A change is asked, read again until Android says the new value, and written down with the one that there was. If Android does not say it,
 * the control goes back and tells why.
 */
class Engine(
    val items: List<Item>,
    private val grants: Grants,
    private val proofs: Proofs,
    val journal: Journal,
    private val scope: CoroutineScope,
    /** Where reading and writing happen. */
    private val work: CoroutineDispatcher,
    /** The first of these screens that this phone has. */
    private val find: (List<Route>) -> Route?,
    private val clock: () -> Long = System::currentTimeMillis,
    /** How each thing was before LR. */
    private val origins: Origins? = null,
    /** The ones that are not in the catalogue because there is one for each app: they are made when somebody asks for them. */
    private val dynamic: (String) -> Item? = { null },
    /** The person moved this one by hand, and the phone obeyed. */
    private val onHand: (String) -> Unit = { },
) {
    private val byId = items.associateBy { it.id }
    private val lives = ConcurrentHashMap<String, MutableStateFlow<Live<*>>>()
    private val saids = ConcurrentHashMap<String, MutableStateFlow<String?>>()
    /** Changes of the same setting go one after another, in the order in which they were asked. */
    private class Turns { val lock = Mutex(); val waiting = AtomicInteger() }
    private val turns = ConcurrentHashMap<String, Turns>()

    private val _routes = MutableStateFlow<Map<String, Route>?>(null)
    /** Which screens of the phone exist here, by item. Null until it is known. */
    val routes: StateFlow<Map<String, Route>?> = _routes

    private val _tested = MutableStateFlow(0)
    /** Goes up each time that something new is known about what this phone obeys. */
    val tested: StateFlow<Int> = _tested

    fun item(id: String): Item? = byId[id] ?: dynamic(id)
    fun of(place: Place): List<Item> = items.filter { it.place == place }
    fun answer(id: String): Answer = proofs.of(id)
    fun has(p: Permit): Boolean = grants.has(p)

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> flow(s: Setting<T>) = lives.getOrPut(s.id) { MutableStateFlow(Live<T>()) } as MutableStateFlow<Live<T>>
    fun <T : Any> live(s: Setting<T>): StateFlow<Live<T>> = flow(s)
    /** What a [Door] or a [Fact] says about the phone. */
    fun said(i: Item): StateFlow<String?> = saids.getOrPut(i.id) { MutableStateFlow(null) }

    // ------------------------------------------------------------ reading

    private val stale = MutableStateFlow<Set<Signal>>(emptySet())
    private val bell = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch(work) {
            _routes.value = items.mapNotNull { i -> find(i.official)?.let { i.id to it } }.toMap()
            journal.load()
        }
        scope.launch(work) {
            for (x in bell) {
                var now: Set<Signal> = emptySet()
                stale.update { now = it; emptySet() }
                for (i in items) look(i, now)
            }
        }
    }

    /** Reads again what depends on [what]. Many calls in a row are one reading. */
    fun refresh(what: Set<Signal> = Signal.entries.toSet()) { stale.update { it + what }; bell.trySend(Unit) }

    private fun look(i: Item, now: Set<Signal>) {
        when (i) {
            is Setting<*> -> if (i.signals.any(now::contains)) show(i)
            is Door -> if (i.state != null && i.signals.any(now::contains)) (said(i) as MutableStateFlow).value = quietly(i.state)
            is Fact -> if (i.signals.any(now::contains)) (said(i) as MutableStateFlow).value = quietly(i.read)
        }
    }

    /** Reads one that is not in the catalogue, or that somebody is looking at. */
    fun refresh(s: Setting<*>) { scope.launch(work) { show(s) } }

    private fun <T : Any> show(s: Setting<T>, trouble: String? = null, force: Boolean = false) {
        if (quietly(s.here) == false) { flow(s).value = Live(here = false); return }
        val v = quietly(s.read)
        val t = v?.let { quietly { s.text(it) } }
        val missing = s.always?.takeIf { !grants.has(it) }
        // while a change is on its way, what is read may still be the old value
        flow(s).update { if (it.phase == Phase.CHECKING && (!force || overtaken(s))) it else Live(v, t, Phase.STILL, missing, trouble) }
    }

    private fun <T> quietly(f: () -> T?): T? = try { f() } catch (_: Exception) { null }

    // ------------------------------------------------------------ changing

    /**
     * Changes [s]. Returns at once: the control answers in the same frame and the rest comes later through [live].
     * What it returns is the permission that is missing, and then nothing was changed.
     */
    fun <T : Any> change(s: Setting<T>, want: T): Permit? {
        missing(s, flow(s).value.value, want)?.let { return it }
        queue(s, want) { carry(s, want, quietly(s.read)) }
        return null
    }

    private fun <T : Any> missing(s: Setting<T>, now: T?, want: T): Permit? = (s.always ?: s.asks(now, want))?.takeIf { !grants.has(it) }
    private fun turn(s: Setting<*>) = turns.getOrPut(s.id) { Turns() }

    /** Shows [want] at once, takes its place in the queue before returning, and does the rest away from here. */
    private fun <T : Any> queue(s: Setting<T>, want: T, todo: suspend () -> Unit) {
        val t = turn(s)
        t.waiting.incrementAndGet() // before it is shown, so that one that is ending does not cover it
        flow(s).update { it.copy(value = want, phase = Phase.CHECKING, trouble = null) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { t.lock.withLock { withContext(work) { try { todo() } finally { t.waiting.decrementAndGet() } } } }
    }
    /** Somebody has already asked for something newer: what this one ended in is not to be shown. */
    private fun overtaken(s: Setting<*>) = turn(s).waiting.get() > 1 || drags.containsKey(s.id)

    // a finger on a slider: the phone follows it, and only the end is a change

    private class Drag(val before: Any?, val to: Channel<Any>, val job: Job)
    private val drags = ConcurrentHashMap<String, Drag>()

    /** The finger goes by [want]. Whatever Android has no time to do is skipped. */
    fun slide(s: Setting<Int>, want: Int): Permit? {
        missing(s, flow(s).value.value, want)?.let { return it }
        val d = drags.getOrPut(s.id) {
            val to = Channel<Any>(Channel.CONFLATED)
            Drag(flow(s).value.value, to, scope.launch(work) { for (v in to) quietly { s.write(v as Int) } })
        }
        flow(s).update { it.copy(value = want, phase = Phase.CHECKING, trouble = null) }
        d.to.trySend(want)
        return null
    }

    /** The finger let go at [want]. */
    fun settle(s: Setting<Int>, want: Int) {
        val d = drags.remove(s.id) ?: run { change(s, want); return }
        d.to.close()
        queue(s, want) { d.job.join(); carry(s, want, d.before as Int?) }
    }

    /**
     * The same, for whoever is not a finger: a profile, the engine, a repair. It takes a value as the history keeps it, waits for the end, and says how it
     * ended. [by] and [group] stay in the history.
     */
    suspend fun put(id: String, packed: String, by: String, group: Long = 0): Moved = (item(id) as? Setting<*>)?.let { put(it, packed, by, group) } ?: Moved(Got.ABSENT)

    private suspend fun <T : Any> put(s: Setting<T>, packed: String, by: String, group: Long): Moved {
        val want = s.code.open(packed) ?: return Moved(Got.ABSENT)
        val now = withContext(work) { if (quietly(s.here) == false) null else quietly(s.read) } ?: return Moved(Got.ABSENT, why = "El teléfono no lo informa.")
        val was = s.code.pack(now)
        if (s.same(now, want)) return Moved(Got.SAME, before = was)
        withContext(work) { missing(s, now, want) }?.let { return Moved(Got.MISSING, it, before = was) }
        val end = CompletableDeferred<Moved>()
        queue(s, want) { val ok = try { carry(s, want, quietly(s.read), by = by, group = group) } catch (_: Exception) { false }; end.complete(if (ok) Moved(Got.DONE, before = was) else Moved(Got.REFUSED, why = flow(s).value.trouble, before = was)) }
        return end.await()
    }

    /** How it is now, as the history keeps it. Null: this phone does not have it, or does not say. Not from the main thread. */
    fun packed(id: String): String? = (item(id) as? Setting<*>)?.let { pack(it) }
    private fun <T : Any> pack(s: Setting<T>): String? = if (quietly(s.here) == false) null else quietly(s.read)?.let { s.code.pack(it) }

    /** The same, without what is only for a while: this is what is put back some day. */
    fun lasting(id: String): String? = (item(id) as? Setting<*>)?.let { lasting(it) }
    private fun <T : Any> lasting(s: Setting<T>): String? = if (quietly(s.here) == false) null else quietly(s.read)?.let { s.code.pack(s.lasting(it)) }

    /** Whether two values, as the history keeps them, are the same thing. */
    fun same(id: String, a: String, b: String): Boolean = a == b || (item(id) as? Setting<*>)?.let { same(it, a, b) } == true
    private fun <T : Any> same(s: Setting<T>, a: String, b: String): Boolean { val x = s.code.open(a); val y = s.code.open(b); return x != null && y != null && s.same(x, y) }
    /** A value of the history, as a person reads it. */
    fun words(id: String, packed: String): String? = (item(id) as? Setting<*>)?.let { words(it, packed) }
    private fun <T : Any> words(s: Setting<T>, packed: String): String? = s.code.open(packed)?.let { v -> quietly { s.text(v) } }

    private suspend fun <T : Any> carry(s: Setting<T>, want: T, before: T?, undoes: Long? = null, by: String = "", group: Long = 0): Boolean {
        quietly { s.text(want) }?.let { t -> if (!overtaken(s)) flow(s).update { it.copy(text = t) } }
        var why: String? = null
        // written down before it is moved: if the process ends halfway, what there was is not lost
        val fresh = origins != null && before != null && !s.same(before, want) && s.id !in origins.all()
        if (fresh) origins?.note(s.id, s.code.pack(s.lasting(before!!)))
        try { s.write(want) } catch (e: Refused) { why = e.message } catch (_: SecurityException) { why = "Android no permitió este cambio." } catch (e: Exception) { why = "Android rechazó el cambio (${e.javaClass.simpleName})." }
        var ok = why == null && settled(s, want)
        if (!ok && why == null) why = "El teléfono no aceptó el cambio: sigue como estaba."
        if (ok) proofs.note(s.id, true, clock()) else if (undoes == null) proofs.note(s.id, false, clock())
        _tested.update { it + 1 }

        // nothing to put back is nothing to write down
        val entry = if (before != null && (!ok || !s.same(before, want))) journal.add(Change(
            id = 0, setting = s.id, title = s.title, before = s.code.pack(before), after = s.code.pack(want),
            was = quietly { s.text(before) }.orEmpty(), now = quietly { s.text(want) }.orEmpty(), at = clock(), ok = ok, why = why, undoes = undoes, by = by, group = group,
        )) else null
        if (origins != null) {
            if (ok) { if (origins.all()[s.id]?.let { same(s, it, s.code.pack(want)) } == true) origins.forget(s.id) }
            else if (fresh && quietly(s.read)?.let { s.same(it, before!!) } == true) origins.forget(s.id) // it never moved
        }
        if (ok && by.isEmpty()) onHand(s.id)
        if (ok && undoes != null) journal.edit(undoes) { it.copy(undone = true) }
        show(s, why, force = true)

        // some phones say yes and go back a moment later
        if (ok && entry != null) scope.launch(work) {
            delay(HOLD_MS)
            val newest = journal.all.value?.firstOrNull { it.setting == s.id }?.id
            val v = quietly(s.read)
            if (newest == entry.id && flow(s).value.phase == Phase.STILL && !drags.containsKey(s.id) && v != null && !s.same(v, want) && s.same(v, before!!)) {
                val back = "El teléfono volvió atrás el cambio."
                ok = false
                proofs.note(s.id, false, clock()); _tested.update { it + 1 }
                journal.edit(entry.id) { it.copy(ok = false, why = back) }
                show(s, back, force = true)
            }
        }
        return ok
    }

    private suspend fun <T : Any> settled(s: Setting<T>, want: T): Boolean {
        var left = s.patience
        while (true) {
            val v = quietly(s.read)
            if (v != null && s.same(v, want)) return true
            if (left <= 0) return false
            delay(STEP_MS); left -= STEP_MS
        }
    }

    // ------------------------------------------------------------ putting back

    /** Leaves the setting as it was before [c]. Returns the permission that is missing, if there is one. */
    fun undo(c: Change): Permit? {
        val s = item(c.setting) as? Setting<*> ?: return null
        return undo(s, c)
    }

    /** Undoes together what was made together, the last thing first. Returns what could not be put back, with why. */
    suspend fun undoGroup(group: Long, by: String): List<Pair<Change, Moved>> {
        val all = journal.load().filter { it.group == group && it.ok && !it.undone && it.undoes == null }
        val g = journal.group(); val out = mutableListOf<Pair<Change, Moved>>()
        for (c in all) { val m = put(c.setting, c.before, by, g); if (m.got == Got.DONE || m.got == Got.SAME) journal.edit(c.id) { it.copy(undone = true) } else out += c to m }
        return out
    }

    /** Leaves everything as it was before LR moved anything. Returns what could not be put back; that stays written down, for another time. */
    suspend fun restore(by: String): List<Pair<String, Moved>> {
        val g = journal.group(); val out = mutableListOf<Pair<String, Moved>>()
        for ((id, value) in origins?.all().orEmpty()) { val m = put(id, value, by, g); if (m.got == Got.DONE || m.got == Got.SAME) origins?.forget(id) else out += id to m }
        return out
    }
    /** How many things are not as they were before LR. */
    fun moved(): Map<String, String> = origins?.all().orEmpty()

    private fun <T : Any> undo(s: Setting<T>, c: Change): Permit? {
        val want = s.code.open(c.before) ?: return null
        missing(s, flow(s).value.value, want)?.let { return it }
        queue(s, want) { carry(s, want, quietly(s.read), undoes = c.id) }
        return null
    }

    // ------------------------------------------------------------ trying

    /** The settings that can be tried without anybody noticing. */
    val triable: List<Setting<*>> = items.filterIsInstance<Setting<*>>().filter { it.beside != null }

    /** Moves each one of [triable] a hair, looks whether the phone obeyed, and leaves it as it was. Nothing of this goes to the history. */
    fun tryAll(done: () -> Unit = {}): Job = scope.launch(work) {
        try { for (s in triable) tryOne(s) } finally { done() }
    }

    private suspend fun <T : Any> tryOne(s: Setting<T>) = turn(s).lock.withLock {
        val now = quietly(s.read) ?: return@withLock
        val near = s.beside?.invoke(now) ?: return@withLock
        if (missing(s, now, near) != null) return@withLock
        val works = try { s.write(near); settled(s, near) } catch (_: Exception) { false } finally { quietly { s.write(now) } }
        proofs.note(s.id, works && settled(s, now), clock())
        _tested.update { it + 1 }
        if (turn(s).waiting.get() == 0) show(s, force = true)
    }

    companion object {
        private const val STEP_MS = 30L
        private const val HOLD_MS = 700L
    }
}
