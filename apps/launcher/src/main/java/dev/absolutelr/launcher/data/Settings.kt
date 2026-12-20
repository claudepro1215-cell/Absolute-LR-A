package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable

/** How the home screen presents favourites. */
enum class HomeStyle(val label: String) { LIST("Lista"), GRID("Cuadrícula"), MINIMAL("Mínimo") }

/** How all apps are organised in the drawer. Switching never touches the organisation data. */
enum class DrawerStyle(val label: String) { LIST("Lista A–Z"), GRID("Cuadrícula"), CATEGORIES("Categorías"), CUSTOM("Personalizado") }

enum class IconShape(val label: String) { CIRCLE("Círculo"), LR("LR"), ROUNDED("Redondeado"), TEARDROP("Gota"), SYSTEM("Sistema") }

enum class ClockStyle(val label: String) { LARGE("Grande"), STACKED("Apilado"), COMPACT("Compacto"), HIDDEN("Oculto") }

enum class FontChoice(val label: String) { SYSTEM("Sistema"), MONO("Mono"), SERIF("Serif") }

enum class MotionSpeed(val label: String, val stiffnessScale: Float) { NORMAL("Normal", 1f), FAST("Rápida", 1.7f), REDUCED("Reducida", 0f) }

enum class GestureAction(val label: String) {
    NONE("Nada"), SEARCH("Búsqueda"), DRAWER("Todas las apps"), NOTIFICATIONS("Notificaciones"),
    CUSTOMIZE("Personalizar"), OPEN_APP("Abrir una app"),
}

enum class FavoritesAlign(val label: String) { BOTTOM("Abajo"), CENTER("Centro") }

/** Which side of a list row holds the icon. RIGHT is the Niagara layout: icon at the edge, name just to its left. */
enum class IconSide(val label: String) { RIGHT("Derecha"), LEFT("Izquierda") }

/** Vertical rhythm of list rows. */
enum class RowSpacing(val label: String, val padDp: Int) { COMPACT("Compacta", 8), COMFORT("Cómoda", 12), AIRY("Amplia", 16) }

/** Which edge the floating column sits on. */
enum class FloatingSide(val label: String) { LEFT("Izquierda"), RIGHT("Derecha") }

/** Accent presets that sit well on graphite. Cyan stays the identity default. */
enum class AccentPreset(val label: String, val argb: Long) {
    CYAN("Cian LR", 0xFF56CFE1), ICE("Hielo", 0xFF8FB8FF), MINT("Menta", 0xFF6FE3B5), AMBER("Ámbar", 0xFFF2B35E),
    CORAL("Coral", 0xFFF07167), LAVENDER("Lavanda", 0xFFB9A6FF), WHITE("Blanco frío", 0xFFEAF3F8),
}

@Immutable
data class LauncherSettings(
    // home
    val homeStyle: HomeStyle = HomeStyle.LIST,
    val favoritesAlign: FavoritesAlign = FavoritesAlign.BOTTOM,
    val showFavoriteIcons: Boolean = true,
    val showDock: Boolean = true,
    val showAlphabetRail: Boolean = true,
    val showWidgets: Boolean = true,
    // drawer
    val drawerStyle: DrawerStyle = DrawerStyle.LIST,
    val gridColumns: Int = 4,
    val iconSizeDp: Int = 52,
    val gridSpacing: Int = 1, // 0 compact … 2 airy
    val showLabels: Boolean = true,
    val showRecents: Boolean = true,
    // look
    val iconShape: IconShape = IconShape.CIRCLE,
    // lists (home favourites and the A–Z drawer)
    val iconSide: IconSide = IconSide.RIGHT,
    val rowSpacing: RowSpacing = RowSpacing.COMFORT,
    // floating column
    val showFloating: Boolean = false,
    val floatingSide: FloatingSide = FloatingSide.LEFT,
    val floatingIconDp: Int = 46,
    val floatingLabels: Boolean = false,
    val textScale: Float = 1f,
    val font: FontChoice = FontChoice.SYSTEM,
    val accent: AccentPreset = AccentPreset.CYAN,
    val wallpaperDim: Float = 0.25f,
    val blur: Boolean = true,
    // clock & info
    val clockStyle: ClockStyle = ClockStyle.LARGE,
    val showDate: Boolean = true,
    val showBattery: Boolean = true,
    val showNextAlarm: Boolean = true,
    /** LR Center / LR Gaming entry points beside the clock (visual only for now). */
    val showEcosystem: Boolean = true,
    // motion & gestures
    val motion: MotionSpeed = MotionSpeed.NORMAL,
    val swipeDown: GestureAction = GestureAction.SEARCH,
    val swipeLeft: GestureAction = GestureAction.NONE,
    val swipeRight: GestureAction = GestureAction.NONE,
    val doubleTap: GestureAction = GestureAction.NONE,
    val swipeLeftApp: String = "",
    val swipeRightApp: String = "",
    val doubleTapApp: String = "",
    // search
    val searchHistory: Boolean = true,
) {
    fun encode(): String = listOf(
        "homeStyle" to homeStyle.name, "favAlign" to favoritesAlign.name, "favIcons" to showFavoriteIcons,
        "dock" to showDock, "rail" to showAlphabetRail, "widgets" to showWidgets,
        "drawerStyle" to drawerStyle.name, "columns" to gridColumns, "iconSize" to iconSizeDp, "spacing" to gridSpacing,
        "labels" to showLabels, "recents" to showRecents,
        "shape2" to iconShape.name, "iconSide" to iconSide.name, "rowSpacing" to rowSpacing.name,
        "floating" to showFloating, "floatSide" to floatingSide.name, "floatIcon" to floatingIconDp, "floatLabels" to floatingLabels, "textScale" to textScale, "font" to font.name, "accent" to accent.name,
        "dim" to wallpaperDim, "blur" to blur,
        "clock" to clockStyle.name, "date" to showDate, "battery" to showBattery, "alarm" to showNextAlarm, "eco" to showEcosystem,
        "motion" to motion.name, "swipeDown" to swipeDown.name, "swipeLeft" to swipeLeft.name, "swipeRight" to swipeRight.name,
        "doubleTap" to doubleTap.name, "swipeLeftApp" to swipeLeftApp, "swipeRightApp" to swipeRightApp, "doubleTapApp" to doubleTapApp,
        "history" to searchHistory,
    ).joinToString("\n") { (k, v) -> "$k=${v.toString().replace("\n", " ")}" }

    companion object {
        /** Unknown or missing keys keep their defaults, so old saves and snapshots always load. */
        fun decode(text: String): LauncherSettings {
            val m = text.lineSequence().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
            val d = LauncherSettings()
            fun b(k: String, def: Boolean) = m[k]?.toBooleanStrictOrNull() ?: def
            fun i(k: String, def: Int, r: IntRange) = (m[k]?.toIntOrNull() ?: def).coerceIn(r)
            fun f(k: String, def: Float, lo: Float, hi: Float) = (m[k]?.toFloatOrNull() ?: def).coerceIn(lo, hi)
            return LauncherSettings(
                homeStyle = enumOr(m["homeStyle"], d.homeStyle), favoritesAlign = enumOr(m["favAlign"], d.favoritesAlign),
                showFavoriteIcons = b("favIcons", d.showFavoriteIcons), showDock = b("dock", d.showDock),
                showAlphabetRail = b("rail", d.showAlphabetRail), showWidgets = b("widgets", d.showWidgets),
                drawerStyle = enumOr(m["drawerStyle"], d.drawerStyle), gridColumns = i("columns", d.gridColumns, 3..6),
                iconSizeDp = i("iconSize", d.iconSizeDp, 40..68), gridSpacing = i("spacing", d.gridSpacing, 0..2),
                showLabels = b("labels", d.showLabels), showRecents = b("recents", d.showRecents),
                // "shape2": icons became circular by default in 1.2; earlier saves move to the circle once.
                iconShape = enumOr(m["shape2"], d.iconShape),
                iconSide = enumOr(m["iconSide"], d.iconSide), rowSpacing = enumOr(m["rowSpacing"], d.rowSpacing),
                showFloating = b("floating", d.showFloating), floatingSide = enumOr(m["floatSide"], d.floatingSide),
                floatingIconDp = i("floatIcon", d.floatingIconDp, 38..60), floatingLabels = b("floatLabels", d.floatingLabels), textScale = f("textScale", d.textScale, 0.85f, 1.3f),
                font = enumOr(m["font"], d.font), accent = enumOr(m["accent"], d.accent),
                wallpaperDim = f("dim", d.wallpaperDim, 0f, 0.85f), blur = b("blur", d.blur),
                clockStyle = enumOr(m["clock"], d.clockStyle), showDate = b("date", d.showDate),
                showBattery = b("battery", d.showBattery), showNextAlarm = b("alarm", d.showNextAlarm), showEcosystem = b("eco", d.showEcosystem),
                motion = enumOr(m["motion"], d.motion), swipeDown = enumOr(m["swipeDown"], d.swipeDown),
                swipeLeft = enumOr(m["swipeLeft"], d.swipeLeft), swipeRight = enumOr(m["swipeRight"], d.swipeRight),
                doubleTap = enumOr(m["doubleTap"], d.doubleTap), swipeLeftApp = m["swipeLeftApp"] ?: "",
                swipeRightApp = m["swipeRightApp"] ?: "", doubleTapApp = m["doubleTapApp"] ?: "",
                searchHistory = b("history", d.searchHistory),
            )
        }

        /** v0.2 settings (separate keys) → v1.0. */
        fun fromLegacy(columns: Int?, labels: Boolean?, shape: String?, swipeDown: String?, alarm: Boolean?): LauncherSettings {
            val d = LauncherSettings()
            return d.copy(
                gridColumns = (columns ?: d.gridColumns).coerceIn(3, 6),
                showLabels = labels ?: d.showLabels,
                iconShape = enumOr(shape, d.iconShape),
                swipeDown = if (swipeDown == "NONE") GestureAction.NONE else GestureAction.SEARCH,
                showNextAlarm = alarm ?: d.showNextAlarm,
            )
        }

        inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
    }
}

/** A saved configuration the user can go back to. */
@Immutable
data class SettingsSnapshot(val timeMs: Long, val name: String, val settings: LauncherSettings) {
    fun encode(): String = "$timeMs\u001F${name.replace('\u001F', ' ').replace('\u001E', ' ')}\u001F${settings.encode()}"

    companion object {
        const val MAX = 12

        fun decodeAll(text: String): List<SettingsSnapshot> = text.split('\u001E').mapNotNull { s ->
            val p = s.split('\u001F')
            if (p.size < 3) null else p[0].toLongOrNull()?.let { SettingsSnapshot(it, p[1], LauncherSettings.decode(p[2])) }
        }

        fun encodeAll(list: List<SettingsSnapshot>): String = list.joinToString("\u001E") { it.encode() }

        /** Newest first; identical consecutive configurations are not stored twice. */
        fun push(list: List<SettingsSnapshot>, snap: SettingsSnapshot): List<SettingsSnapshot> {
            if (list.firstOrNull()?.settings == snap.settings) return list
            return (listOf(snap) + list).take(MAX)
        }
    }
}
