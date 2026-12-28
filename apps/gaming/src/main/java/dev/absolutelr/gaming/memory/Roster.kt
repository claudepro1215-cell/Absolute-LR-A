package dev.absolutelr.gaming.memory

import dev.absolutelr.gaming.profile.Sweep

/** One process, as the link reads it. [own] kB: what would be given back if it ended, loose or packed. [ticks]: processor used since it was [born]. */
class Proc(val pid: Int, val uid: Int, val adj: Int, val anon: Long, val swap: Long, val ticks: Long, val born: Long, val name: String) {
    val own: Long get() = anon + swap
    /** Kept by Android with the name of the app, without being the app at work: the mould of the tabs of Chrome, or a process of ADB. */
    val aside: Boolean get() = uid < 10_000 || name.endsWith("_zygote")
}

/** Everything that runs at one moment. */
class Census(val at: Long, val hertz: Int, val all: List<Proc>) {
    private val byPid = all.associateBy { it.pid }

    /** % of one core that [p] used since [before]; null if it is not the same process. */
    private fun load(p: Proc, before: Census?): Float? {
        val q = before?.byPid?.get(p.pid) ?: return null
        val s = (at - before.at) / 1000f
        return if (q.born != p.born || s < 0.3f || hertz <= 0) null else (p.ticks - q.ticks).coerceAtLeast(0) * 100f / hertz / s
    }

    /** By app, the biggest first. [owner]: whose it is, or null if it cannot be said. */
    fun apps(before: Census? = null, owner: (Proc) -> String?): List<AppLoad> = all.groupBy(owner).mapNotNull { (pkg, l) -> if (pkg == null) null else AppLoad(pkg, l, l.mapNotNull { load(it, before) }.takeIf { it.isNotEmpty() }?.sum()) }.sortedByDescending { it.own }

    companion object {
        /** First line: moment (ms) and ticks per second. Then one process per line. A line that cannot be read only loses itself. */
        fun parse(text: String?): Census? {
            val lines = text?.split('\n') ?: return null
            val head = lines.first().split('\t')
            val at = head.getOrNull(0)?.toLongOrNull() ?: return null
            val all = lines.drop(1).mapNotNull { l ->
                val p = l.split('\t', limit = 8)
                if (p.size < 8 || p[7].isBlank()) null else Proc(p[0].toIntOrNull() ?: return@mapNotNull null, p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: return@mapNotNull null, p[3].toLongOrNull() ?: 0, p[4].toLongOrNull() ?: 0, p[5].toLongOrNull() ?: 0, p[6].toLongOrNull() ?: 0, p[7])
            }
            return if (all.isEmpty()) null else Census(at, head.getOrNull(1)?.toIntOrNull() ?: 100, all)
        }
    }
}

/** An app with all of its processes. */
class AppLoad(val pkg: String, val procs: List<Proc>, /** % of one core */ val cpu: Float?) {
    val own: Long = procs.sumOf { it.own }
    private val its = procs.filterNot { it.aside }.ifEmpty { procs }
    /** What it is doing for the person, in Android's number: the lower, the more it matters. */ val adj: Int = its.minOf { it.adj }
    /** All of it waits. */ val idle: Boolean get() = its.all { it.adj >= WAITING }
    /** A service without anything to see or hear. */ val behind: Boolean get() = !idle && its.all { it.adj >= SERVICE }
    val mb: Int get() = (own / 1024).toInt()

    companion object { const val WAITING = 700; const val SERVICE = 500; const val HOME = 600 }
}

/** Why an app is left alone, in the order in which it is asked. */
enum class Spare(val title: String) {
    GAME("Es el juego"), VITAL("Es parte del teléfono"), PROTECTED("La protegiste"), BUSY("Está haciendo algo"), SMALL("Casi no ocupa"), STUBBORN("Vuelve sola: cerrarla gasta más"),
}

class Choice(val app: AppLoad, val spare: Spare?)

/** Decides which apps may be closed. It only thinks: somebody else does it. */
object Roster {
    private const val BIG = 150 * 1024L
    private const val CRUMBS = 20 * 1024L
    /** Share of the memory under which it can be said that room is missing, and the one that is enough. */
    const val LOW = 0.20f
    const val ENOUGH = 0.30f

    fun choose(apps: List<AppLoad>, sweep: Sweep, game: String?, vital: (String) -> Boolean, protected: Set<String>, stubborn: (String) -> Boolean = { false }): List<Choice> = apps.map { a ->
        Choice(a, when {
            a.pkg == game -> Spare.GAME
            a.pkg in protected -> Spare.PROTECTED
            vital(a.pkg) || a.adj == AppLoad.HOME -> Spare.VITAL
            !(a.idle || sweep == Sweep.RELENTLESS && a.behind) -> Spare.BUSY
            a.own < if (sweep == Sweep.HEAVY || sweep == Sweep.SHORT) BIG else CRUMBS -> Spare.SMALL
            stubborn(a.pkg) -> Spare.STUBBORN
            else -> null
        })
    }

    /** What to close now, the biggest first. [free], [total]: kB. With [Sweep.SHORT], only what is needed to have room again, and nothing if there is. */
    fun victims(choices: List<Choice>, sweep: Sweep, free: Long, total: Long): List<AppLoad> {
        val l = choices.filter { it.spare == null }.map { it.app }
        if (sweep == Sweep.NONE || total <= 0) return emptyList()
        if (sweep != Sweep.SHORT) return l
        if (free >= total * LOW) return emptyList()
        var room = free
        return l.takeWhile { val go = room < total * ENOUGH; room += it.own; go }
    }

    /** During the game: whether it is worth looking again. */
    fun again(sweep: Sweep, free: Long, total: Long): Boolean = when (sweep) { Sweep.RELENTLESS -> total > 0 && free < total * 0.25f; Sweep.SHORT, Sweep.HEAVY, Sweep.ALL -> total > 0 && free < total * 0.12f; Sweep.NONE -> false }
}

/** HyperOS keeps in one of its settings the apps locked in the recents screen: `[{"u":0,"pkgs":["com.whatsapp"]}]`. */
object HyperLocks {
    fun parse(text: String?): Set<String> {
        if (text.isNullOrBlank() || text == "null") return emptySet()
        return try {
            val a = org.json.JSONArray(text)
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optInt("u", -1) == 0 }.flatMap { o -> o.optJSONArray("pkgs")?.let { p -> (0 until p.length()).map { p.optString(it) } }.orEmpty() }.filter { it.contains('.') }.toSet()
        } catch (_: Exception) { emptySet() }
    }
}
