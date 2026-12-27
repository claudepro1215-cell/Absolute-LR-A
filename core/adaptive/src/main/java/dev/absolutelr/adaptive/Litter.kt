package dev.absolutelr.adaptive

/** A file of the storage that the apps share, as the index of Android has it. [at]: when it was last written, ms. */
data class Paper(val id: Long, val path: String, val size: Long, val at: Long) { val name: String get() = path.substringAfterLast('/') }

/** Something that stayed behind. [papers]: the files that it is made of. */
class Scrap(val kind: Litter, val name: String, /** The folder, as a person says it. */ val where: String, val papers: List<Paper>) {
    val size: Long = papers.sumOf { it.size }
    val at: Long = papers.maxOfOrNull { it.at } ?: 0
}

/**
 * What can be told to be of no use any more only by its name and its place. Photos, videos, documents, and whatever does not clearly fit in one of these, are
 * never here: nobody can know from outside what a file is worth to its owner. That is also why nothing comes chosen beforehand.
 */
enum class Litter(val title: String, val about: String) {
    INSTALLER("Instaladores", "El archivo con el que se instala una app. Una vez instalada, no lo necesita"),
    HALF("Descargas a medias", "Quedaron sin terminar hace más de dos días"),
    ORPHAN("Carpetas de apps que ya no están", "La app se desinstaló y esto quedó"),
    REPORT("Informes de errores", "Los escribió el teléfono, o una app, cuando algo falló");

    companion object {
        private const val DAY = 86_400_000L
        private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
        val INSTALLERS = setOf("apk", "apks", "xapk", "apkm")
        val HALVES = setOf("crdownload", "part", "partial", "tmp", "temp", "download", "opdownload")
        val DUMPS = setOf("hprof", "dmp")
        /** Where what is downloaded or received lands. Elsewhere, a `.tmp` may be of an app that is using it. */
        val LANDING = setOf("Download", "Bluetooth")

        /** [root]: where the shared storage is. [here]: whether an app is installed. */
        fun sort(all: Collection<Paper>, root: String, here: (String) -> Boolean, now: Long): List<Scrap> {
            val base = root.trimEnd('/') + "/"; val out = mutableListOf<Scrap>(); val left = LinkedHashMap<String, MutableList<Paper>>()
            for (p in all.distinctBy { it.id }) {
                if (!p.path.startsWith(base)) continue
                val parts = p.path.removePrefix(base).split('/'); val name = parts.last()
                if (name.isEmpty() || name.startsWith(".trashed-") || name.startsWith(".pending-")) continue // Android has them on their way already
                if (parts[0] == "Android") { // what is in there belongs to an app: only the ones that are not here any more
                    val pkg = parts.getOrNull(2) ?: continue
                    if (parts[1] == "media" && parts.size > 3 && PKG.matches(pkg) && !here(pkg)) left.getOrPut(pkg) { mutableListOf() } += p
                    continue
                }
                out += Scrap(kind(parts, name.lowercase(), p, now) ?: continue, name, parts.dropLast(1).joinToString(" › ").ifEmpty { "Memoria interna" }, listOf(p))
            }
            left.forEach { (pkg, l) -> out += Scrap(ORPHAN, pkg, "Android › media", l) }
            return out.sortedWith(compareBy<Scrap> { it.kind.ordinal }.thenByDescending { it.size })
        }

        private fun kind(parts: List<String>, name: String, p: Paper, now: Long): Litter? {
            val ext = name.substringAfterLast('.', "")
            return when {
                ext in INSTALLERS -> INSTALLER
                ext in HALVES && parts.size > 1 && parts[0] in LANDING && now - p.at > 2 * DAY -> HALF
                ext in DUMPS || parts[0] == "MIUI" && parts.getOrNull(1) == "debug_log" || name.startsWith("bugreport") && ext in setOf("zip", "txt") -> REPORT
                else -> null
            }
        }

        /** What an installer is worth today. [pkg] null: it could not be read. */
        fun worth(pkg: String?, version: Long, installed: Long?): String = when {
            pkg == null -> "No se pudo leer: puede estar incompleto"
            installed == null -> "Esa app no está instalada"
            version == installed -> "Ya instalada, la misma versión"
            version < installed -> "Más vieja que la que tenés"
            else -> "Más nueva que la que tenés"
        }
    }
}

/** Something that LR sent to the bin of Android, to be able to bring it back. */
data class Binned(val id: Long, val name: String, val size: Long, val at: Long) {
    fun write() = "$id\t$size\t$at\t${name.replace('\t', ' ').replace('\n', ' ')}"
    companion object { fun read(line: String): Binned? { val p = line.split('\t', limit = 4); return if (p.size < 4) null else Binned(p[0].toLongOrNull() ?: return null, p[3], p[1].toLongOrNull() ?: return null, p[2].toLongOrNull() ?: return null) } }
}
