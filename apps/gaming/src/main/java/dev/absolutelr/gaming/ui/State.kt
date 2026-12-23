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
import dev.absolutelr.gaming.hole.Pose
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.lab.LabState
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.perf.Advice
import dev.absolutelr.gaming.perf.Report
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.SessionData
import dev.absolutelr.gaming.session.SessionHead
import dev.absolutelr.gaming.session.Vitals

/** The places of the app, and where the hole is in each one. Changing place is a move of the camera, not a new page. */
enum class Place(val title: String, val icon: ImageVector, val pose: Pose) {
    CORE("Núcleo", Glyphs.Hole, Pose(cx = 0.535f, cy = 0.415f, shadow = 0.178f, left = 0.72f, right = 0.80f, bottom = 0.55f)),
    AI("LR AI", Glyphs.Orbit, Pose(cx = 0.885f, cy = 0.375f, shadow = 0.112f, elev = 0.17f, roll = -0.08f, left = 0.80f, reach = 0.42f, bottom = 0.75f, gain = 0.92f)),
    LIBRARY("Biblioteca", Glyphs.Library, Pose(cx = 0.215f, cy = 0.285f, shadow = 0.115f, elev = 0.19f, roll = -0.10f, right = 0.90f, bottom = 0.85f, gain = 0.92f)),
    PROFILES("Perfiles", LrIcons.Sliders, Pose(cx = 1.04f, cy = 0.40f, shadow = 0.38f, elev = 0.12f, roll = 0.16f, left = 0.92f, reach = 0.93f, gain = 0.60f)),
    HUD("HUD", Glyphs.Hud, Pose(cx = 0.73f, cy = 0.42f, shadow = 0.155f, elev = 0.22f, roll = 0.10f, left = 0.92f, reach = 0.58f, bottom = 0.2f, gain = 0.85f)),
    SESSIONS("Sesiones", LrIcons.Pulse, Pose(cx = 0.90f, cy = -0.22f, shadow = 0.26f, elev = 0.10f, roll = 0.05f, left = 0.90f, reach = 0.95f, bottom = 0.90f, gain = 0.62f)),
    LAB("Laboratorio", Glyphs.Lab, Pose(cx = 0.71f, cy = 0.35f, shadow = 0.195f, elev = 0.13f, roll = -0.10f, left = 0.88f, reach = 0.55f, bottom = 0.90f, gain = 0.95f)),
    SYSTEM("Sistema", Glyphs.Shield, Pose(cx = 1.06f, cy = 1.10f, shadow = 0.44f, elev = 0.14f, roll = -0.12f, left = 0.90f, reach = 1.18f, gain = 0.50f)),
}

/** Width of the left part of the library, after the rail. */
fun libraryColumn(width: Dp): Dp = maxOf(width * 0.265f, 190.dp)

enum class AiTab(val title: String) { NOW("Ahora"), GAME("Este juego"), LOG("Decisiones"), SENSORS("Sensores"), CONTROL("Control") }

/** While reading lists, the hole of LR AI moves away to the corner. */
private val Away = Pose(cx = 1.03f, cy = -0.06f, shadow = 0.30f, elev = 0.12f, roll = 0.10f, left = 0.92f, reach = 0.86f, bottom = 0.88f, gain = 0.55f)

fun Ui.pose(width: Dp, cut: Dp): Pose = if (place == Place.AI && aiTab != AiTab.NOW) Away else place.poseOn(width, cut)

/** The pose on a screen of this [width] whose left side is occupied by a camera of [cut]: the hole follows what it holds. */
fun Place.poseOn(width: Dp, cut: Dp): Pose = if (this != Place.LIBRARY || width <= 0.dp) pose else pose.copy(cx = (cut + RailWidth + 14.dp + libraryColumn(width) * 0.46f) / width)

/** What Android has allowed, at this moment. */
@Immutable
data class Allowed(val overlay: Boolean = false, val quiet: Boolean = false, val usage: Boolean = false, val notifications: Boolean = false, val battery: Boolean = false, /** null = HyperOS does not say */ val popup: Boolean? = true, val xiaomi: Boolean = false, val link: LinkState = LinkState.ABSENT, val root: Boolean = false) {
    val have: Set<Need> get() = buildSet { add(Need.NOTHING); if (overlay) add(Need.OVERLAY); if (quiet) add(Need.QUIET); if (link == LinkState.READY || link == LinkState.CONNECTED) add(Need.LINK) }
    /** How many of the ones that matter are missing. */
    val missing: Int get() = listOf(overlay, quiet, usage, notifications).count { !it }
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
    /** null = nobody has asked yet. */ val survey: List<Finding>? = null, val surveying: Boolean = false,
    /** Another engine that moves the same settings is installed. */ val rival: Boolean = false,
    val launching: Boolean = false,
    /** Said once, at the bottom. */ val message: String? = null,
) {
    fun profileOf(pkg: String?): Profile = profiles.firstOrNull { it.id == pkg?.let { p -> configs[p]?.profile } } ?: profiles.first()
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
    object None : Orders
}

enum class Permit { OVERLAY, QUIET, USAGE, NOTIFICATIONS, BATTERY, POPUP, LINK }
