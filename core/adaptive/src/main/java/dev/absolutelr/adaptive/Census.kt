package dev.absolutelr.adaptive

/** What a process is doing for the person, from the number that Android gives it: the lower, the more it matters. Nothing below [HOME] is ever closed from LR. */
enum class Weight(val title: String, /** What it means for whoever looks at the list. */ val about: String) {
    CORE("Sistema", "Parte de Android o de HyperOS"),
    FRONT("A la vista", "Lo que estás usando"),
    FELT("Se nota", "Música, teclado, una llamada o algo que se ve"),
    WORKING("Trabajando", "Un servicio en marcha"),
    HOME("Inicio", "El launcher"),
    RECENT("Recién usada", "La última que dejaste"),
    READY("En espera", "Lista para volver al instante. No gasta procesador");

    companion object {
        fun of(adj: Int): Weight = when {
            adj < 0 -> CORE
            adj < 200 -> FRONT
            adj < 500 -> FELT
            adj < 600 || adj in 800..899 -> WORKING
            adj < 700 -> HOME
            adj < 800 -> RECENT
            else -> READY
        }
    }
}

/** One process. [anon] and [swap] in kB: what would be given back if it ended, now in memory and packed. [ticks]: processor used since it was [born]. */
class Proc(val pid: Int, val uid: Int, val adj: Int, val anon: Long, val swap: Long, val ticks: Long, val born: Long, val name: String) {
    val own: Long get() = anon + swap
    val weight: Weight get() = Weight.of(adj)
    /** Android keeps it for the app, and it is not the app doing something: the mould that the tabs of Chrome come out of, or a process of ADB with its name. */
    val aside: Boolean get() = uid < 10_000 || name.endsWith("_zygote")
}

/** Everything that is running at one moment, as the process with ADB permissions reads it from /proc. Any app is blind to this. */
class Census(val at: Long, val hertz: Int, val all: List<Proc>) {
    private val byPid = all.associateBy { it.pid }

    /** % of one core that [p] used since [before]. Null: it was not there, or it is another one with the same number. */
    fun load(p: Proc, before: Census?): Float? {
        val q = before?.byPid?.get(p.pid) ?: return null
        val s = (at - before.at) / 1000f
        if (q.born != p.born || s < 0.3f || hertz <= 0) return null
        return (p.ticks - q.ticks).coerceAtLeast(0) * 100f / hertz / s
    }

    /** By app, the one that takes the most first. [owner]: whose a process is, or null if it is of nobody that can be named. */
    fun apps(before: Census? = null, owner: (Proc) -> String?): List<AppLoad> = all.groupBy(owner).mapNotNull { (pkg, ps) ->
        if (pkg == null) null else AppLoad(pkg, ps, ps.mapNotNull { load(it, before) }.takeIf { it.isNotEmpty() }?.sum())
    }.sortedByDescending { it.own }

    companion object {
        /** First line: moment in ms and ticks per second. Then, a process in each line. A line that cannot be read only loses itself. */
        fun parse(text: String?): Census? {
            val lines = text?.split('\n') ?: return null
            val head = lines.first().split('\t')
            val at = head.getOrNull(0)?.toLongOrNull() ?: return null
            val all = lines.drop(1).mapNotNull { l ->
                val p = l.split('\t', limit = 8)
                if (p.size < 8 || p[7].isBlank()) null else Proc(
                    p[0].toIntOrNull() ?: return@mapNotNull null, p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: return@mapNotNull null,
                    p[3].toLongOrNull() ?: 0, p[4].toLongOrNull() ?: 0, p[5].toLongOrNull() ?: 0, p[6].toLongOrNull() ?: 0, p[7],
                )
            }
            return if (all.isEmpty()) null else Census(at, head.getOrNull(1)?.toIntOrNull() ?: 100, all)
        }

        /** The app that a process is named after: "com.foo:remote" is of com.foo. */
        fun named(name: String): String = name.substringBefore(':')
    }
}

/** An app with all of its processes. Its weight is the one of the most important of those that are the app at work ([Proc.aside]). */
class AppLoad(val pkg: String, val procs: List<Proc>, /** % of one core, or null if it was not measured */ val cpu: Float?) {
    val own: Long = procs.sumOf { it.own }
    val swap: Long = procs.sumOf { it.swap }
    private val its = procs.filterNot { it.aside }.ifEmpty { procs }
    val adj: Int = its.minOf { it.adj }
    val weight: Weight = Weight.of(adj)
    /** All of it is waiting: closing it takes nothing away from what is going on. */
    val idle: Boolean = its.all { it.adj >= 700 }
    /** kB of its own that are still loose in the memory. Android packs by itself the ones that wait, a while after they are left: what is already packed cannot be packed again. */
    val loose: Long = its.sumOf { it.anon }
}
