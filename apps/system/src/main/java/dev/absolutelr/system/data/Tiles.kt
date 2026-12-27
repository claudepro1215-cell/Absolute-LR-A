package dev.absolutelr.system.data

/** The small buttons of the panel. [id] is what is saved: it must not change. */
enum class Tile(val id: String, val title: String) {
    BLUETOOTH("bluetooth", "Bluetooth"),
    TORCH("torch", "Linterna"),
    LOCATION("location", "Ubicación"),
    ROTATION("rotation", "Girar"),
    QUIET("quiet", "No molestar"),
    SOUND("sound", "Sonido"),
    SAVER("saver", "Ahorro"),
    PERFORMANCE("performance", "Rendimiento"),
    PLANE("plane", "Avión"),
    NFC("nfc", "NFC"),
    DARK("dark", "Oscuro"),
    HOTSPOT("hotspot", "Zona Wi‑Fi"),
    SHOT("shot", "Captura"),
    LOCK("lock", "Bloquear"),
    GAMING("gaming", "LR Gaming"),
    CENTER("center", "LR Center"),
    /** What LR Center and LR Settings were; the second button opens its page of settings. */
    OPTIMIZER("optimizer", "LR Optimizer"),
    SETTINGS("lrsettings", "LR Settings"),
    /** The recorder of Xiaomi, not one of ours. */
    RECORD("record", "Grabar");

    companion object {
        /** The ones of the panel of HyperOS that have an equivalent, in a similar order, and the two apps of LR: the three rows of 0.1. */
        private val FIRST = listOf(BLUETOOTH, TORCH, SAVER, ROTATION, LOCATION, QUIET, SOUND, PLANE, NFC, SHOT, GAMING, CENTER)
        val DEFAULT = FIRST + listOf(OPTIMIZER, SETTINGS, PERFORMANCE, DARK, HOTSPOT, LOCK, RECORD)

        /** What 0.1 saved, plus the performance mode at the end: every button that was there stays where the hand knows it. */
        fun upgrade(old: List<Tile>): List<Tile> = when { old == FIRST -> DEFAULT - RECORD; old.isEmpty() || PERFORMANCE in old -> old; else -> old + PERFORMANCE }

        /** What 0.2 saved, plus the recorder at the end. */
        fun record(old: List<Tile>): List<Tile> = if (old.isEmpty() || RECORD in old) old else old + RECORD

        /** What 0.2.6 saved, plus LR Optimizer and LR Settings where LR Center is, or at the end. The one of LR Center stays for whoever still has it; without it, it is not drawn. */
        fun optimizer(old: List<Tile>): List<Tile> {
            if (old.isEmpty() || OPTIMIZER in old || SETTINGS in old) return old
            val at = old.indexOf(CENTER).let { if (it < 0) old.size else it + 1 }
            return old.take(at) + OPTIMIZER + SETTINGS + old.drop(at)
        }

        /** Reads what was saved. Unknown names (from another version) and repeated ones are left out; nothing saved means the usual ones. */
        fun read(saved: String?): List<Tile> = saved?.split(',')?.mapNotNull { n -> entries.firstOrNull { it.id == n } }?.distinct() ?: DEFAULT
        fun write(tiles: List<Tile>) = tiles.joinToString(",") { it.id }

        fun move(tiles: List<Tile>, tile: Tile, by: Int): List<Tile> {
            val from = tiles.indexOf(tile)
            val to = from + by
            if (from < 0 || to !in tiles.indices) return tiles
            return tiles.toMutableList().apply { add(to, removeAt(from)) }
        }
    }
}
