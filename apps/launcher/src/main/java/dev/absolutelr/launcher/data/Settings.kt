package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable

/** How the home screen presents favourites. */
enum class HomeStyle(val label: String) { LIST("Lista"), GRID("Cuadrícula"), MINIMAL("Mínimo") }

/** How all apps are organised in the drawer. Switching never touches the organisation data. */
enum class DrawerStyle(val label: String) { LIST("Lista A–Z"), GRID("Cuadrícula"), CATEGORIES("Categorías"), CUSTOM("Personalizado") }

enum class IconShape(val label: String) { CIRCLE("Círculo"), LR("LR"), ROUNDED("Redondeado"), TEARDROP("Gota"), SYSTEM("Sistema") }

enum class ClockStyle(val label: String) { LARGE("Grande"), STACKED("Apilado"), COMPACT("Compacto"), HIDDEN("Oculto") }

/** SYSTEM, MONO and SERIF come from the phone; the other three travel inside the app (SIL Open Font License). */
enum class FontChoice(val label: String) { LR("LR"), ROUND("Redonda"), READABLE("Lectura fácil"), SYSTEM("Sistema"), SERIF("Serif"), MONO("Mono") }

enum class MotionSpeed(val label: String, val stiffnessScale: Float) { NORMAL("Normal", 1f), FAST("Rápida", 1.7f), REDUCED("Reducida", 0f) }

enum class GestureAction(val label: String) {
    NONE("Nada"), SEARCH("Búsqueda"), DRAWER("Todas las apps"), NOTIFICATIONS("Notificaciones"),
    CUSTOMIZE("Personalizar"), OPEN_APP("Abrir una app"),
}

enum class FavoritesAlign(val label: String) { TOP("Arriba"), CENTER("Centro"), BOTTOM("Abajo") }

/** Which side of a list row holds the icon. LEFT is the reference: icon, then name. */
enum class IconSide(val label: String) { LEFT("Izquierda"), RIGHT("Derecha") }

/** The hand that holds the phone: the alphabet and the search button go on its side. */
enum class Hand(val label: String) { RIGHT("Derecha"), LEFT("Izquierda") }

enum class ClockAlign(val label: String) { LEFT("Izquierda"), CENTER("Centro") }

/** What is behind everything. */
enum class Backdrop(val label: String) { HOLE("Agujero negro"), WALLPAPER("Fondo del teléfono"), BLACK("Negro puro") }

enum class HoleFrame(val label: String) { FILM("Película"), SIDE("Lateral"), CENTER("Central"), HORIZON("Horizonte") }

enum class HoleTone(val label: String) { ULTRAMARINE("Ultramarino"), MARINE("Marino"), SILVER("Plata") }

/** How often a planet, or something rarer, passes by. */
enum class Visits(val label: String) { NEVER("Nunca"), SOMETIMES("De vez en cuando"), OFTEN("Seguido") }

enum class HolePower(val label: String, val detail: String) {
    SMOOTH("Fluido", "Toda la frecuencia de la pantalla, hasta 120 cuadros por segundo"),
    BALANCED("Equilibrado", "60 cuadros por segundo, con la misma definición"),
    SAVER("Bajo consumo", "30 cuadros por segundo, menos resolución y sin polvo"),
    STILL("Quieto", "Se dibuja una vez y no gasta nada más"),
}

/** How LR Gaming and LR Optimizer appear on home. */
enum class EcoStyle(val label: String) { CARDS("Tarjetas"), ROWS("En la lista"), HIDDEN("Ocultos") }

enum class AppSort(val label: String) { AZ("A–Z"), ZA("Z–A"), MOST_USED("Más usadas"), NEWEST("Más nuevas") }

/** Which apps the "Todas" section shows. */
enum class AppFilter(val label: String) { ALL("Todas"), MINE("Las que instalé"), SYSTEM("Las del teléfono") }

/** The sections of the app box. */
enum class BoxTab(val label: String) { ALL("Todas"), FAVORITES("Favoritas"), RECENTS("Recientes"), GAMES("Juegos") }

enum class BoxTransition(val label: String) { APPROACH("Acercarse"), RISE("Subir"), FADE("Fundido") }

enum class SearchPlace(val label: String) { BOTTOM("Abajo, junto al pulgar"), TOP("Arriba") }

/** Which edge the floating column sits on. */
enum class FloatingSide(val label: String) { LEFT("Izquierda"), RIGHT("Derecha") }

/** Accent presets that sit well on space black. The first is the light of the hole. */
enum class AccentPreset(val label: String, val argb: Long) {
    SILVER("Plata", 0xFFDDE1E8),
    ELECTRIC("Eléctrico", 0xFF55A8FF), ULTRAMARINE("Ultramarino", 0xFF7C88FF),
    CYAN("Cian LR", 0xFF56CFE1), ICE("Hielo", 0xFF8FB8FF), MINT("Menta", 0xFF6FE3B5), AMBER("Ámbar", 0xFFF2B35E),
    CORAL("Coral", 0xFFF07167), LAVENDER("Lavanda", 0xFFB9A6FF), WHITE("Blanco frío", 0xFFEAF3F8),
}

@Immutable
data class LauncherSettings(
    // home
    val homeStyle: HomeStyle = HomeStyle.LIST,
    /** Below: the hole has the upper half for itself. */
    val favoritesAlign: FavoritesAlign = FavoritesAlign.BOTTOM,
    val eco: EcoStyle = EcoStyle.CARDS,
    val hand: Hand = Hand.RIGHT,
    val showFavoriteIcons: Boolean = true,
    val showDock: Boolean = true,
    val showAlphabetRail: Boolean = true,
    val showWidgets: Boolean = true,
    // backdrop
    val backdrop: Backdrop = Backdrop.HOLE,
    val holeFrame: HoleFrame = HoleFrame.FILM,
    val holeTone: HoleTone = HoleTone.SILVER,
    /** Brightness: 1 = as designed. */
    val holeIntensity: Float = 1f,
    /** How fast matter turns: 1 = as designed. */
    val holeSpeed: Float = 1f,
    val holePower: HolePower = HolePower.SMOOTH,
    /** Goes down to 60 frames per second by itself with battery saver on or 20 % or less. */
    val holeAutoSave: Boolean = true,
    val holeStars: Boolean = false,
    val holeDust: Boolean = true,
    val holeVisits: Visits = Visits.SOMETIMES,
    // app box
    val sort: AppSort = AppSort.AZ,
    val filter: AppFilter = AppFilter.ALL,
    val boxTab: BoxTab = BoxTab.ALL,
    /** How much the app box covers what is behind it. */
    val boxOpacity: Float = 0.82f,
    val drawerStyle: DrawerStyle = DrawerStyle.LIST,
    val gridColumns: Int = 4,
    val iconSizeDp: Int = 50,
    val gridSpacing: Int = 1, // 0 compact … 2 airy
    val showLabels: Boolean = true,
    val showRecents: Boolean = true,
    // look
    val iconShape: IconShape = IconShape.CIRCLE,
    // lists (home favourites and the A–Z drawer)
    val iconSide: IconSide = IconSide.LEFT,
    /** Air above and below each row. 9 with 39 dp icons gives the 57 dp rhythm of the reference. */
    val rowPadDp: Int = 9,
    // floating column
    val showFloating: Boolean = false,
    val floatingSide: FloatingSide = FloatingSide.LEFT,
    val floatingIconDp: Int = 46,
    val floatingLabels: Boolean = false,
    val textScale: Float = 1f,
    val font: FontChoice = FontChoice.LR,
    val accent: AccentPreset = AccentPreset.SILVER,
    val wallpaperDim: Float = 0.25f,
    val blur: Boolean = true,
    // clock & info
    val clockStyle: ClockStyle = ClockStyle.LARGE,
    val clockAlign: ClockAlign = ClockAlign.LEFT,
    val showDate: Boolean = true,
    val showBattery: Boolean = true,
    val showNextAlarm: Boolean = true,
    // motion & gestures
    val motion: MotionSpeed = MotionSpeed.NORMAL,
    val transition: BoxTransition = BoxTransition.APPROACH,
    /** Rows arrive one after another when the app box opens. */
    val cascade: Boolean = true,
    /** The letters open up around the finger. */
    val railWave: Boolean = true,
    /** Ask for the fastest refresh rate of the screen while the launcher is in front. */
    val maxRefresh: Boolean = true,
    val swipeDown: GestureAction = GestureAction.SEARCH,
    val swipeLeft: GestureAction = GestureAction.NONE,
    val swipeRight: GestureAction = GestureAction.NONE,
    val doubleTap: GestureAction = GestureAction.NONE,
    val swipeLeftApp: String = "",
    val swipeRightApp: String = "",
    val doubleTapApp: String = "",
    // search
    val searchHistory: Boolean = true,
    val searchPlace: SearchPlace = SearchPlace.BOTTOM,
    /** The app box opens with the keyboard ready. */
    val searchOnOpen: Boolean = false,
    /** When only one app is left, it opens by itself. */
    val searchAutoOpen: Boolean = false,
    /** Finds "watsap" and "clsh". */
    val searchFuzzy: Boolean = true,
    /** Web, Play Store and phone below the results. */
    val searchActions: Boolean = true,
    val searchHidden: Boolean = false,
    // accessibility
    val boldText: Boolean = false,
    val highContrast: Boolean = false,
    val lessTransparency: Boolean = false,
    val haptics: Boolean = true,
    /** The desktop as the person arranged it. Null: home is laid out by itself, as always. */
    val desk: Desk? = null,
    /** The icons that the person changed. */
    val icons: IconPicks = IconPicks(),
) {
    fun encode(): String = listOf(
        "v" to VERSION,
        "homeStyle" to homeStyle.name, "favAlign" to favoritesAlign.name, "favIcons" to showFavoriteIcons, "eco" to eco.name, "hand" to hand.name,
        "dock" to showDock, "rail" to showAlphabetRail, "widgets" to showWidgets,
        "backdrop" to backdrop.name, "holeFrame" to holeFrame.name, "holeTone" to holeTone.name, "holeLight" to holeIntensity, "holeSpeed" to holeSpeed,
        "holePower" to holePower.name, "holeAuto" to holeAutoSave, "holeStars" to holeStars, "holeDust" to holeDust, "holeVisits" to holeVisits.name,
        "sort" to sort.name, "filter" to filter.name, "boxTab" to boxTab.name, "boxOpacity" to boxOpacity,
        "drawerStyle" to drawerStyle.name, "columns" to gridColumns, "iconSize" to iconSizeDp, "spacing" to gridSpacing,
        "labels" to showLabels, "recents" to showRecents,
        "shape2" to iconShape.name, "iconSide" to iconSide.name, "rowPad" to rowPadDp,
        "floating" to showFloating, "floatSide" to floatingSide.name, "floatIcon" to floatingIconDp, "floatLabels" to floatingLabels,
        "textScale" to textScale, "font" to font.name, "accent" to accent.name, "dim" to wallpaperDim, "blur" to blur,
        "clock" to clockStyle.name, "clockAlign" to clockAlign.name, "date" to showDate, "battery" to showBattery, "alarm" to showNextAlarm,
        "motion" to motion.name, "transition" to transition.name, "cascade" to cascade, "railWave" to railWave, "maxRefresh" to maxRefresh,
        "swipeDown" to swipeDown.name, "swipeLeft" to swipeLeft.name, "swipeRight" to swipeRight.name,
        "doubleTap" to doubleTap.name, "swipeLeftApp" to swipeLeftApp, "swipeRightApp" to swipeRightApp, "doubleTapApp" to doubleTapApp,
        "history" to searchHistory, "searchPlace" to searchPlace.name, "searchOnOpen" to searchOnOpen, "searchAuto" to searchAutoOpen,
        "searchFuzzy" to searchFuzzy, "searchActions" to searchActions, "searchHidden" to searchHidden,
        "bold" to boldText, "contrast" to highContrast, "solid" to lessTransparency, "haptics" to haptics,
        "desk" to (desk?.encode() ?: ""), "icons" to icons.encode(),
    ).joinToString("\n") { (k, v) -> "$k=${v.toString().replace("\n", " ")}" }

    /**
     * What changes once when coming from 1.x: the layout the person asked for in 2.0 (icon on the left, content at the top, the hole
     * behind). Everything they had chosen on purpose stays: icon shape, sizes, columns, clock, gestures, search history.
     */
    fun toV2(): LauncherSettings {
        val d = LauncherSettings()
        return copy(
            backdrop = d.backdrop, iconSide = d.iconSide, favoritesAlign = d.favoritesAlign,
            font = if (font == FontChoice.SYSTEM) d.font else font, accent = if (accent == AccentPreset.CYAN) d.accent else accent,
            iconSizeDp = if (iconSizeDp == 52) d.iconSizeDp else iconSizeDp,
        )
    }

    /**
     * What changes once when coming from 2.x: the light of the hole is silver, over plain black. Only what gave the launcher its blue; an accent that the person
     * had chosen among the others stays, and so does everything else.
     */
    fun toV4(): LauncherSettings = copy(
        holeTone = HoleTone.SILVER, holeStars = false,
        accent = if (accent == AccentPreset.ELECTRIC || accent == AccentPreset.ULTRAMARINE) AccentPreset.SILVER else accent,
    )

    /** And from the first builds of 3.0: the hole as in the film, above, and what was at the top goes below it. */
    fun toV5(): LauncherSettings = copy(holeFrame = HoleFrame.FILM, favoritesAlign = if (favoritesAlign == FavoritesAlign.TOP) FavoritesAlign.BOTTOM else favoritesAlign)

    /** From whatever [version] saved it to this one. */
    fun upTo5(version: Int): LauncherSettings = (if (version < 4) toV4() else this).let { if (version < 5) it.toV5() else it }

    companion object {
        const val VERSION = 5

        /** Which version saved this. 0 = 1.x, that did not say it. */
        fun versionOf(text: String): Int = text.lineSequence().firstOrNull { it.startsWith("v=") }?.substring(2)?.trim()?.toIntOrNull() ?: 0

        /** True for what 1.x saved. */
        fun isOld(text: String): Boolean = text.lineSequence().none { it.startsWith("v=") }

        /** Unknown or missing keys keep their defaults, so old saves and snapshots always load. */
        fun decode(text: String): LauncherSettings {
            val m = text.lineSequence().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
            val d = LauncherSettings()
            fun b(k: String, def: Boolean) = m[k]?.toBooleanStrictOrNull() ?: def
            fun i(k: String, def: Int, r: IntRange) = (m[k]?.toIntOrNull() ?: def).coerceIn(r)
            fun f(k: String, def: Float, lo: Float, hi: Float) = (m[k]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: def).coerceIn(lo, hi)
            return LauncherSettings(
                homeStyle = enumOr(m["homeStyle"], d.homeStyle), favoritesAlign = enumOr(m["favAlign"], d.favoritesAlign),
                // 1.x: "eco" was true or false
                eco = if (m["eco"] == "false") EcoStyle.HIDDEN else enumOr(m["eco"], d.eco), hand = enumOr(m["hand"], d.hand),
                showFavoriteIcons = b("favIcons", d.showFavoriteIcons), showDock = b("dock", d.showDock),
                showAlphabetRail = b("rail", d.showAlphabetRail), showWidgets = b("widgets", d.showWidgets),
                backdrop = enumOr(m["backdrop"], d.backdrop), holeFrame = enumOr(m["holeFrame"], d.holeFrame), holeTone = enumOr(m["holeTone"], d.holeTone),
                holeIntensity = f("holeLight", d.holeIntensity, 0.3f, 1.6f), holeSpeed = f("holeSpeed", d.holeSpeed, 0.1f, 6f),
                holePower = enumOr(m["holePower"], d.holePower).let { p ->
                    // until 2.1 "balanced" was the default, and 30 frames per second: whoever had it gets the new default, once
                    if (p == HolePower.BALANCED && (m["v"]?.toIntOrNull() ?: 0) < 3) d.holePower else p
                }, holeAutoSave = b("holeAuto", d.holeAutoSave),
                holeStars = b("holeStars", d.holeStars), holeDust = b("holeDust", d.holeDust), holeVisits = enumOr(m["holeVisits"], d.holeVisits),
                sort = enumOr(m["sort"], d.sort), filter = enumOr(m["filter"], d.filter), boxTab = enumOr(m["boxTab"], d.boxTab),
                boxOpacity = f("boxOpacity", d.boxOpacity, 0.5f, 1f),
                drawerStyle = enumOr(m["drawerStyle"], d.drawerStyle), gridColumns = i("columns", d.gridColumns, 3..6),
                iconSizeDp = i("iconSize", d.iconSizeDp, 36..76), gridSpacing = i("spacing", d.gridSpacing, 0..2),
                showLabels = b("labels", d.showLabels), showRecents = b("recents", d.showRecents),
                // "shape2": icons became circular by default in 1.2; earlier saves move to the circle once.
                iconShape = enumOr(m["shape2"], d.iconShape), iconSide = enumOr(m["iconSide"], d.iconSide),
                // 1.x: three names instead of a measure
                rowPadDp = when (m["rowSpacing"]) { "COMPACT" -> 6; "AIRY" -> 13; else -> i("rowPad", d.rowPadDp, 2..22) },
                showFloating = b("floating", d.showFloating), floatingSide = enumOr(m["floatSide"], d.floatingSide),
                floatingIconDp = i("floatIcon", d.floatingIconDp, 38..60), floatingLabels = b("floatLabels", d.floatingLabels),
                textScale = f("textScale", d.textScale, 0.8f, 1.6f), font = enumOr(m["font"], d.font), accent = enumOr(m["accent"], d.accent),
                wallpaperDim = f("dim", d.wallpaperDim, 0f, 0.85f), blur = b("blur", d.blur),
                clockStyle = enumOr(m["clock"], d.clockStyle), clockAlign = enumOr(m["clockAlign"], d.clockAlign), showDate = b("date", d.showDate),
                showBattery = b("battery", d.showBattery), showNextAlarm = b("alarm", d.showNextAlarm),
                motion = enumOr(m["motion"], d.motion), transition = enumOr(m["transition"], d.transition), cascade = b("cascade", d.cascade),
                railWave = b("railWave", d.railWave), maxRefresh = b("maxRefresh", d.maxRefresh),
                swipeDown = enumOr(m["swipeDown"], d.swipeDown), swipeLeft = enumOr(m["swipeLeft"], d.swipeLeft), swipeRight = enumOr(m["swipeRight"], d.swipeRight),
                doubleTap = enumOr(m["doubleTap"], d.doubleTap), swipeLeftApp = m["swipeLeftApp"] ?: "",
                swipeRightApp = m["swipeRightApp"] ?: "", doubleTapApp = m["doubleTapApp"] ?: "",
                searchHistory = b("history", d.searchHistory), searchPlace = enumOr(m["searchPlace"], d.searchPlace), searchOnOpen = b("searchOnOpen", d.searchOnOpen),
                searchAutoOpen = b("searchAuto", d.searchAutoOpen), searchFuzzy = b("searchFuzzy", d.searchFuzzy), searchActions = b("searchActions", d.searchActions),
                searchHidden = b("searchHidden", d.searchHidden),
                boldText = b("bold", d.boldText), highContrast = b("contrast", d.highContrast), lessTransparency = b("solid", d.lessTransparency), haptics = b("haptics", d.haptics),
                desk = m["desk"]?.takeIf { it.isNotEmpty() }?.let(Desk::decode), icons = m["icons"]?.let(IconPicks::decode) ?: d.icons,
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
