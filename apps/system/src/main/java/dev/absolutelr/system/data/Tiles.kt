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
    PLANE("plane", "Avión"),
    NFC("nfc", "NFC"),
    DARK("dark", "Oscuro"),
    HOTSPOT("hotspot", "Zona Wi‑Fi"),
    SHOT("shot", "Captura"),
    LOCK("lock", "Bloquear"),
    GAMING("gaming", "LR Gaming"),
    CENTER("center", "LR Center");

    companion object {
        /** The ones of the panel of HyperOS that have an equivalent, in a similar order, and the two apps of LR. */
        val DEFAULT = listOf(BLUETOOTH, TORCH, SAVER, ROTATION, LOCATION, QUIET, SOUND, PLANE, NFC, SHOT, GAMING, CENTER)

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
