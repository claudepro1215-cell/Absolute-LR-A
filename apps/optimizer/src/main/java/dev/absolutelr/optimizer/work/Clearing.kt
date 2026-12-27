package dev.absolutelr.optimizer.work

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.AppLoad
import dev.absolutelr.adaptive.Census
import dev.absolutelr.adaptive.Choice
import dev.absolutelr.adaptive.Closing
import dev.absolutelr.adaptive.Return
import dev.absolutelr.adaptive.Rule
import dev.absolutelr.adaptive.Weight
import dev.absolutelr.link.Link
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Vitals
import kotlin.math.abs

/** What came of asking for room, measured: kB available before and after. */
@Immutable class Cleared(val before: Long, val after: Long, val apps: List<String>, val failed: List<String> = emptyList()) { val gained: Long get() = after - before }

/** The memory that can be given back, and what it costs. Everything is measured before and after with the same yardstick: what the core says is available. */
class Clearing(private val apps: Apps, private val vitals: Vitals, private val keep: Keep) {
    /** Two looks a moment apart, so that what each app uses of the processor is known too. */
    fun look(gap: Long = 1_200): List<AppLoad>? {
        val a = Census.parse(Link.census()) ?: return null
        SystemClock.sleep(gap)
        return (Census.parse(Link.census()) ?: return null).apps(a) { apps.owner(it) }
    }

    fun rule(pkg: String): Rule = if (pkg in keep.choices.value.protected) Rule.PROTECTED else Rule.NORMAL
    /** [used]: hours since each app was last in sight. */
    fun choose(all: List<AppLoad>, used: (String) -> Float?): List<Choice> = Closing.choose(all, { it == Apps.SYSTEM || apps.vital(it) }, ::rule, used) { keep.returns[it] ?: Return() }

    /** Ends the ones that are waiting. Android itself refuses the ones that are doing something: `am kill` only takes what is safe to take. */
    fun close(pkgs: List<String>): Cleared {
        SystemClock.sleep(SETTLE); val before = vitals.available(); val failed = mutableListOf<String>()
        for (p in pkgs) if (!Link.run("am", "kill", "--user", "0", p).ok) failed += p
        SystemClock.sleep(1_800)
        val still = Census.parse(Link.census())?.let { c -> c.apps { apps.owner(it) }.filter { it.weight == Weight.READY || it.weight == Weight.RECENT }.map { it.pkg }.toSet() }.orEmpty()
        val after = vitals.available()
        val gone = pkgs.filter { it !in failed && it !in still }
        return Cleared(before, after, gone, pkgs - gone.toSet())
    }

    /** Which of them are back by themselves. */
    fun back(pkgs: List<String>): List<String> { val c = Census.parse(Link.census()) ?: return emptyList(); val now = c.apps { apps.owner(it) }.filter { a -> a.procs.any { !it.aside } }.map { it.pkg }.toSet(); return pkgs.filter { it in now } }

    /** Packs the memory of the ones that wait into the zram: they stay open and take less. Coming back to one costs a little more the first time. */
    fun pack(all: List<AppLoad>): Cleared {
        SystemClock.sleep(SETTLE); val before = vitals.available(); val done = mutableListOf<String>(); val failed = mutableListOf<String>()
        for (a in all) { var ok = false; for (p in a.procs) if (p.anon > 10_000 && !p.aside && Link.run("am", "compact", "full", "${p.pid}", ms = 12_000).ok) ok = true; if (ok) done += a.pkg else failed += a.pkg }
        SystemClock.sleep(1_500)
        return Cleared(before, vitals.available(), done, failed)
    }

    companion object {
        /** ms. The sheet that says that something is going on takes memory too: it has to be there both before and after. */
        const val SETTLE = 900L
        /** kB still loose, among all the chosen ones, from which packing them is worth it. */
        const val LOOSE = 60_000L
        /** Less than this comes and goes by itself: it is not a result. kB. */
        const val NOISE = 25_000L
        fun words(r: Cleared, mb: (Long) -> String): String = when {
            abs(r.gained) < NOISE -> "Casi no cambió: ${mb(r.before)} → ${mb(r.after)} disponibles."
            r.gained > 0 -> "Disponible: ${mb(r.before)} → ${mb(r.after)} (+${mb(r.gained)})."
            else -> "No se ganó lugar: ${mb(r.before)} → ${mb(r.after)} disponibles. En ese rato el teléfono pidió más de lo que se soltó."
        }
    }
}
