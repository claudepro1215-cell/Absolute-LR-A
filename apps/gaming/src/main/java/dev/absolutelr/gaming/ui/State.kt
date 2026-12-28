package dev.absolutelr.gaming.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcons
import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Finding
import dev.absolutelr.gaming.ai.GameMemory
import dev.absolutelr.gaming.ai.PhoneMemory
import dev.absolutelr.gaming.data.GameConfig
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.auto.Chooser
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.auto.Deciding
import dev.absolutelr.gaming.auto.Ground
import dev.absolutelr.gaming.auto.Pick
import dev.absolutelr.gaming.bench.Bench
import dev.absolutelr.gaming.bench.Row
import dev.absolutelr.gaming.check.Fix
import dev.absolutelr.gaming.check.Issue
import dev.absolutelr.gaming.hole.Pose
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.lab.LabState
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.memory.AppCard
import dev.absolutelr.gaming.memory.AppLoad
import dev.absolutelr.gaming.perf.Advice
import dev.absolutelr.gaming.perf.Report
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.profile.Tweaks
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.SessionData
import dev.absolutelr.gaming.session.SessionHead
import dev.absolutelr.gaming.session.Vitals
import dev.absolutelr.gaming.system.Kin
import dev.absolutelr.gaming.vivid.Paint

/**
 * The places of the app, and where the hole is in each one. Changing place is a move of the camera, not a new page. [title]: in the rail, or in the tabs of its
 * group; [home]: the place of the rail that it belongs to.
 */
enum class Place(val title: String, val icon: ImageVector, val pose: Pose, private val of: Int = -1) {
    CORE("Dashboard", Glyphs.Hole, Pose(cx = 0.535f, cy = 0.385f, shadow = 0.168f, left = 0.72f, right = 0.80f, bottom = 0.62f)),
    LIBRARY("Game Profiles", Glyphs.Library, Pose(cx = 0.215f, cy = 0.285f, shadow = 0.115f, elev = 0.19f, roll = -0.10f, right = 0.90f, bottom = 0.85f, gain = 0.92f)),
    PROFILES("Performance", LrIcons.Bolt, Pose(cx = 1.04f, cy = 0.40f, shadow = 0.38f, elev = 0.12f, roll = 0.16f, left = 0.92f, reach = 0.93f, gain = 0.60f)),
    AI("LR AI", Glyphs.Orbit, Pose(cx = 0.885f, cy = 0.375f, shadow = 0.112f, elev = 0.17f, roll = -0.08f, left = 0.80f, reach = 0.42f, bottom = 0.75f, gain = 0.92f), 2),
    BENCH("Comparativa", Glyphs.Compare, Pose(cx = 0.96f, cy = -0.12f, shadow = 0.30f, elev = 0.11f, roll = -0.06f, left = 0.92f, reach = 0.98f, bottom = 0.92f, gain = 0.60f), 2),
    LAB("Laboratorio", Glyphs.Lab, Pose(cx = 0.71f, cy = 0.35f, shadow = 0.195f, elev = 0.13f, roll = -0.10f, left = 0.88f, reach = 0.55f, bottom = 0.90f, gain = 0.95f), 2),
    MEMORY("Exceptions", LrIcons.Memory, Pose(cx = 1.02f, cy = 0.24f, shadow = 0.34f, elev = 0.13f, roll = 0.14f, left = 0.92f, reach = 1.0f, bottom = 0.5f, gain = 0.58f)),
    DISPLAY("Display", Glyphs.Sun, Pose(cx = 0.98f, cy = 1.06f, shadow = 0.40f, elev = 0.15f, roll = -0.14f, left = 0.92f, reach = 1.02f, gain = 0.58f)),
    MONITOR("Monitor", LrIcons.Pulse, Pose(cx = 0.56f, cy = -0.34f, shadow = 0.33f, elev = 0.10f, roll = 0.04f, left = 0.90f, right = 0.80f, reach = 0.85f, bottom = 0.92f, gain = 0.55f)),
    SESSIONS("Sesiones", LrIcons.Pulse, Pose(cx = 0.90f, cy = -0.22f, shadow = 0.26f, elev = 0.10f, roll = 0.05f, left = 0.90f, reach = 0.95f, bottom = 0.90f, gain = 0.62f), 8),
    HUD("HUD", Glyphs.Hud, Pose(cx = 0.73f, cy = 0.42f, shadow = 0.155f, elev = 0.22f, roll = 0.10f, left = 0.92f, reach = 0.58f, bottom = 0.2f, gain = 0.85f), 8),
    SYSTEM("Settings", Glyphs.Shield, Pose(cx = 1.06f, cy = 1.10f, shadow = 0.44f, elev = 0.14f, roll = -0.12f, left = 0.90f, reach = 1.18f, gain = 0.50f)),
    FEATURES("Funciones", Glyphs.Shield, Pose(cx = 1.00f, cy = 0.10f, shadow = 0.36f, elev = 0.12f, roll = 0.10f, left = 0.92f, reach = 1.05f, bottom = 0.6f, gain = 0.52f), 11);

    val home: Place get() = if (of < 0) this else entries[of]
    /** What it is called among its own group. */
    val tab: String get() = when (this) { PROFILES -> "Modos"; MONITOR -> "En vivo"; SYSTEM -> "Permisos y opciones"; else -> title }

    companion object {
        val rail = entries.filter { it.of < 0 }
        fun group(p: Place) = entries.filter { it.home == p.home }
    }
}

/** Width of the left part of the library, after the rail. */
fun libraryColumn(width: Dp): Dp = maxOf(width * 0.265f, 190.dp)

enum class AiTab(val title: String) { NOW("Ahora"), GAME("Este juego"), LOG("Decisiones"), SENSORS("Sensores"), CONTROL("Control") }

/** While reading lists, the hole of LR AI moves away to the corner. */
private val Away = Pose(cx = 1.07f, cy = -0.15f, shadow = 0.28f, elev = 0.12f, roll = 0.10f, left = 0.92f, reach = 0.92f, bottom = 0.88f, gain = 0.55f)

fun Ui.pose(width: Dp, cut: Dp): Pose = if (place == Place.AI && aiTab != AiTab.NOW) Away else place.poseOn(width, cut)

/** The pose on a screen of this [width] whose left side is occupied by a camera of [cut]: the hole follows what it holds. */
fun Place.poseOn(width: Dp, cut: Dp): Pose = if (this != Place.LIBRARY || width <= 0.dp) pose else pose.copy(cx = (cut + RailWidth + 14.dp + libraryColumn(width) * 0.46f) / width)

/** What Android has allowed, at this moment. */
@Immutable
data class Allowed(val overlay: Boolean = false, val quiet: Boolean = false, val usage: Boolean = false, val notifications: Boolean = false, val battery: Boolean = false, /** null = HyperOS does not say */ val popup: Boolean? = true, val xiaomi: Boolean = false, val link: LinkState = LinkState.ABSENT, val root: Boolean = false, /** a session that was cut left something changed, and it waits for the link */ val owed: Boolean = false, val kin: Set<Kin> = emptySet()) {
    val have: Set<Need> get() = buildSet { add(Need.NOTHING); if (overlay) add(Need.OVERLAY); if (quiet) add(Need.QUIET); if (link == LinkState.READY || link == LinkState.CONNECTED) add(Need.LINK) }
    /** How many of the ones that matter are missing. */
    val missing: Int get() = listOf(overlay, quiet, usage, notifications).count { !it }
}

/** What the monitor draws: one value per second, NaN where it was not measured. */
@Immutable
class Past(val fps: FloatArray = FloatArray(0), val cpu: FloatArray = FloatArray(0), val gpu: FloatArray = FloatArray(0), val ram: FloatArray = FloatArray(0), val temp: FloatArray = FloatArray(0)) {
    fun plus(f: Float?, c: Float?, g: Float?, r: Float?, t: Float?) = Past(fps.push(f), cpu.push(c), gpu.push(g), ram.push(r), temp.push(t))
    private fun FloatArray.push(v: Float?) = (if (size >= KEEP) copyOfRange(size - KEEP + 1, size) else this) + (v ?: Float.NaN)
    companion object { const val KEEP = 120 }
}

/** A session open to be read, with what the analysis found in it. */
@Immutable
data class Opened(val data: SessionData, val report: Report)

@Immutable
data class Ui(
    val place: Place = Place.CORE,
    val games: List<Game>? = null,
    val others: List<Game> = emptyList(),
    val configs: Map<String, GameConfig> = emptyMap(),
    val chosen: Game? = null,
    val profiles: List<Profile> = Profile.DEFAULTS,
    val settings: Settings = Settings(),
    val allowed: Allowed = Allowed(),
    val vitals: Vitals = Vitals(),
    val live: Live? = null,
    val heads: List<SessionHead> = emptyList(),
    val opened: Opened? = null,
    val against: Opened? = null,
    val lab: LabState = LabState(),
    val aiTab: AiTab = AiTab.NOW,
    /** What LR AI has learned: of each game, and of the phone. */ val memories: Map<String, GameMemory> = emptyMap(), val phone: PhoneMemory = PhoneMemory(),
    /** Every app that can be opened. null = still being read. */ val apps: List<AppCard>? = null, /** Memory Exceptions. */ val keep: Set<String> = emptySet(), /** Locked in the recents of HyperOS. */ val locked: Set<String> = emptySet(),
    /** What is running, by app, while somebody is looking. */ val loads: Map<String, AppLoad> = emptyMap(),
    /** The mode that LR would choose for the game that is on screen. */ val pick: Pick? = null,
    /** How this phone can have more intense colours. null = not known. */ val paint: Paint? = null, /** Trying them for a few seconds. */ val trying: Boolean = false,
    val benches: Map<String, Bench> = emptyMap(), val ranking: List<Row> = emptyList(),
    val issues: List<Issue> = emptyList(), /** The last two minutes, a value per second. */ val past: Past = Past(),
    val answers: Map<Change, Pair<Result, String>> = emptyMap(), /** A mode that needs a yes first. */ val asking: Profile? = null, /** A game that is being prepared. */ val preparing: String? = null, val clearing: Boolean = false, val rates: List<Int> = listOf(60, 90, 120),
    /** null = nobody has asked yet. */ val survey: List<Finding>? = null, val surveying: Boolean = false,
    /** Another engine that moves the same settings is installed. */ val rival: Boolean = false,
    val launching: Boolean = false,
    /** Said once, at the bottom. */ val message: String? = null,
) {
    /** The mode of a game, and why if it is LR who chooses. */
    fun modeOf(pkg: String?): Pair<Profile, String?> = Deciding.mode(settings.command, configs[pkg]?.profile, settings.general, profiles) { if (pkg == chosen?.pkg) pick ?: Pick(Profile.BALANCED, "Todavía no conoce este juego") else Chooser.pick(memories[pkg], Ground(hz = rates.max())) }
    fun profileOf(pkg: String?): Profile = modeOf(pkg).first
    /** With what the game has of its own: what is really going to be done. */
    fun fullOf(pkg: String?): Profile = profileOf(pkg).let { if (pkg == null) it else Deciding.full(it, configs[pkg]?.tweaks ?: Tweaks(), settings.vivid) }
    /** The phone at this moment: the session measures while the game is on screen, and LR Gaming while it is itself. */
    val now: Vitals get() = live?.takeIf { it.inGame }?.vitals ?: vitals
    val profile: Profile get() = live?.profile ?: profileOf(chosen?.pkg)
}

/** What can be asked from the screens. The body is empty here so that a screen can be drawn alone. */
interface Orders {
    fun go(p: Place) {}
    fun choose(g: Game) {}
    fun start() {}
    fun back() {}
    fun end() {}
    fun assign(pkg: String, profile: String?) {}
    fun game(pkg: String, change: (GameConfig) -> GameConfig) {}
    fun add(g: Game) {}
    fun hide(g: Game) {}
    fun settings(change: (Settings) -> Settings) {}
    fun hud(change: (HudConfig) -> HudConfig) {}
    fun save(p: Profile) {}
    fun delete(p: Profile) {}
    fun open(id: String?) {}
    fun compare(id: String?) {}
    fun deleteSession(id: String) {}
    fun follow(a: Advice, pkg: String) {}
    fun lab(kind: LabKind, minutes: Int) {}
    fun stopLab() {}
    fun allow(what: Permit) {}
    fun touched() {}
    fun ai(change: (AiSettings) -> AiSettings) {}
    fun aiTab(t: AiTab) {}
    /** Automatic ↔ by hand, in the session that is running. */
    fun aiSwitch() {}
    fun aiAccept() {}
    fun aiForget(pkg: String) {}
    fun aiReport() {}
    fun survey() {}
    fun command(c: Command) {}
    /** The mode of the chosen game; null = let LR choose. */
    fun mode(p: Profile?) {}
    fun sure(yes: Boolean) {}
    fun detect(on: Boolean) {}
    fun keep(pkgs: Collection<String>, on: Boolean) {}
    /** Makes room now, with the exceptions. */
    fun clear() {}
    fun close(pkg: String) {}
    fun vivid(change: (VividConfig) -> VividConfig) {}
    /** Paints the screen for a few seconds, and puts it back. */
    fun tryVivid() {}
    fun colours() {}
    fun prepare(pkg: String, on: Boolean) {}
    /** Starts the next turn of the comparison. */
    fun turn(pkg: String, minutes: Int) {}
    fun again(pkg: String, mode: String?) {}
    fun fix(f: Fix) {}
    fun visit(k: Kin) {}
    object None : Orders
}

enum class Permit { OVERLAY, QUIET, USAGE, NOTIFICATIONS, BATTERY, POPUP, LINK }
