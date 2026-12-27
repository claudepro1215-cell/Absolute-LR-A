package dev.absolutelr.optimizer.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import dev.absolutelr.adaptive.AppLoad
import dev.absolutelr.adaptive.Binned
import dev.absolutelr.adaptive.Choice
import dev.absolutelr.adaptive.Day
import dev.absolutelr.adaptive.Exit
import dev.absolutelr.adaptive.Finding
import dev.absolutelr.adaptive.Grade
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Motion
import dev.absolutelr.adaptive.Packed
import dev.absolutelr.adaptive.Prepared
import dev.absolutelr.adaptive.Report
import dev.absolutelr.adaptive.Sample
import dev.absolutelr.adaptive.Scrap
import dev.absolutelr.adaptive.Sensor
import dev.absolutelr.adaptive.Speeds
import dev.absolutelr.adaptive.Spent
import dev.absolutelr.adaptive.Working
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.link.LinkState
import dev.absolutelr.optimizer.phone.AppInfo
import dev.absolutelr.optimizer.phone.Card
import dev.absolutelr.optimizer.phone.Left
import dev.absolutelr.optimizer.phone.Size
import dev.absolutelr.optimizer.phone.Traffic
import dev.absolutelr.optimizer.phone.Vital
import dev.absolutelr.optimizer.work.Choices
import dev.absolutelr.optimizer.work.Moves
import kotlinx.coroutines.flow.MutableStateFlow

/** The last minutes, one point for each reading. NaN: that time it was not known. */
@Immutable
data class Trace(val room: List<Float> = emptyList(), val cpu: List<Float> = emptyList(), val celsius: List<Float> = emptyList(), val watts: List<Float> = emptyList(), val gpu: List<Float> = emptyList(), val margin: List<Float> = emptyList(), val mhz: List<Float> = emptyList()) {
    fun plus(v: Vital): Trace {
        fun List<Float>.push(x: Float?) = (this + (x ?: Float.NaN)).takeLast(MOST)
        return Trace(
            room.push(if (v.memory.total > 0) v.memory.available * 100f / v.memory.total else null), cpu.push(v.cpu?.total), celsius.push(v.celsius), watts.push(v.watts), gpu.push(v.gpu?.busy?.toFloat() ?: v.gpu?.mhz?.toFloat()),
            margin.push(v.thermal.headroom.value), mhz.push(v.clusters.lastOrNull()?.curMhz?.toFloat()),
        )
    }
    companion object { /** Five minutes at one each two seconds. */ const val MOST = 150 }
}

/** What LR may do right now. It changes when the person comes back from giving something. */
@Immutable data class Access(val link: LinkState = LinkState.ABSENT, val deep: Boolean = false, /** the permission is of LR itself: it survives a restart */ val secure: Boolean = false, val dump: Boolean = false, val usage: Boolean = false, val notify: Boolean = false, val rest: Boolean = false, val autostart: Boolean? = null, val files: Boolean = false) {
    val linked: Boolean get() = link == LinkState.READY
    /** Somebody can ask Android what it only tells ADB. */ val told: Boolean get() = dump || linked
}

/** Who is running. [exact]: measured in /proc just now; if not, it is what Android has written down as an average. */
@Immutable class Loads(val at: Long, val apps: List<AppLoad>, val exact: Boolean, val choices: List<Choice> = emptyList(), val packed: Packed? = null)

/** What LR itself spends, measured by the core. */
@Immutable class Own(val kb: Int, val runs: Int, val due: Int, /** ms of processor of each record */ val each: Float?, val liveHours: Float, /** % of one core while the engine looks all the time */ val live: Float?, val mah: Float?)

/** Something long that is going on. [total] 0: it is not known how much is left. */
@Immutable class Busy(val title: String, val step: String = "", val done: Int = 0, val total: Int = 0)
/** What came of something that was asked for, to read it calmly. */
@Immutable class Outcome(val title: String, val text: String, val lines: List<Triple<String, String, Boolean>> = emptyList(), /** undoes it all */ val group: Long = 0, val good: Boolean = true)

/** What is known of one app when its page is opened. */
@Immutable class Portrait(val pkg: String, val version: String?, val installed: Long, val updated: Long, val size: Size?, val bucket: Int?, val prepared: Prepared?, /** permission in words, and whether it is given */ val permits: List<Pair<String, Boolean>>, val boots: Boolean, val exits: List<Exit>, val services: List<Working>?)

/** The last diagnosis, in one line, also after the app was closed. */
@Immutable class Glance(val at: Long, val headline: String, val worst: Grade?, val count: Int)

/**
 * What the pages show, apart from the settings, which have their own engine. There is nothing of Android here: the app fills it, and the pictures of the tests
 * do it by hand. Null is always «it is not known», and the page says why.
 */
@Stable
class Deck {
    val access = MutableStateFlow(Access())
    val choices = MutableStateFlow(Choices())
    val vital = MutableStateFlow<Vital?>(null)
    val trace = MutableStateFlow(Trace())
    val apps = MutableStateFlow<Map<String, AppInfo>>(emptyMap())
    val moods = MutableStateFlow<Set<Mood>>(emptySet())
    /** The engine is looking all the time. */ val live = MutableStateFlow(false)
    val report = MutableStateFlow<Report?>(null)
    val loads = MutableStateFlow<Loads?>(null)
    val working = MutableStateFlow<List<Working>?>(null)
    val day = MutableStateFlow<Day?>(null)
    val traffic = MutableStateFlow<Map<Int, Traffic>?>(null)
    val sizes = MutableStateFlow<List<Size>?>(null)
    /** Files that stayed behind. Null: they are being looked for. */ val left = MutableStateFlow<List<Left>?>(null)
    /** What LR sent to the bin and is still there. */ val bin = MutableStateFlow<List<Binned>>(emptyList())
    /** Since when, and MB that each app has grown since then. */ val grown = MutableStateFlow<Pair<Long, Map<String, Long>>?>(null)
    val spent = MutableStateFlow<Pair<Int?, List<Spent>>?>(null)
    val sensors = MutableStateFlow<List<Sensor>?>(null)
    val prepared = MutableStateFlow<List<Prepared>?>(null)
    val exits = MutableStateFlow<List<Exit>?>(null)
    val samples = MutableStateFlow<List<Sample>>(emptyList())
    val speeds = MutableStateFlow<List<Speeds?>>(emptyList())
    val card = MutableStateFlow<Card?>(null)
    val own = MutableStateFlow<Own?>(null)
    val portrait = MutableStateFlow<Portrait?>(null)
    /** Apps that start with the phone. */ val boots = MutableStateFlow<Set<String>?>(null)
    val busy = MutableStateFlow<Busy?>(null)
    val outcome = MutableStateFlow<Outcome?>(null)
    /** µAh that fit in the battery. */ val capacity = MutableStateFlow<Long?>(null)
    val glance = MutableStateFlow<Glance?>(null)
    /** The newest first. */ val notes = MutableStateFlow<List<dev.absolutelr.adaptive.Note>>(emptyList())
    /** Something that was asked for needs this permission: the interface explains it. */ val wanted = MutableStateFlow<Permit?>(null)
    /** The app whose frames are being counted. */ val counting = MutableStateFlow<String?>(null)
}

/** What the pages can ask for. All of it returns at once, and the answer comes through the [Deck], except the ones that wait. */
interface Asks {
    /** Keeps up to date what a page shows while it is in sight. It does not end: whoever calls it is cancelled when the page goes away. */
    suspend fun look(page: Page, focus: String?) { }
    fun choose(how: (Choices) -> Choices) { }
    suspend fun preview(id: String?): Moves = Moves("", emptyList(), 0, 0, 0)
    fun profile(id: String?) { }
    fun diagnose() { }
    fun fix(f: Finding) { }
    /** Ends apps that are waiting, and says how much room there was before and after. */ fun close(pkgs: List<String>) { }
    /** Packs their memory without ending them. */ fun pack(pkgs: List<String>) { }
    /** The same with everything that waits and still has it loose. */ fun packAll() { }
    /** Stops an app completely, whatever it is doing. */ fun stop(pkg: String) { }
    fun protect(pkg: String, on: Boolean) { }
    fun prepare(pkgs: List<String>) { }
    fun time(pkg: String) { }
    /** Counts the frames of an app from now on; the second time, says how they went. */ fun frames(pkg: String) { }
    fun trim() { }
    /** How the phone moves, all at once. */ fun motion(m: Motion) { }
    /** To the bin of Android. */ fun toss(l: List<Scrap>) { }
    fun fetch(l: List<Binned>) { }
    /** Out of the bin, for good. */ fun empty(l: List<Binned>) { }
    fun undo(group: Long) { }
    fun restore() { }
    fun connect() { }
    /** LR gives itself, through the bridge, the permissions that survive a restart. */ fun settle() { }
    fun openShizuku() { }
    /** The screen of HyperOS where apps are allowed to start by themselves. */ fun openAutostart() { }
    /** The page of an app in the settings of the phone. */ fun openApp(pkg: String) { }
    fun launch(pkg: String) { }
    /** Android asks, and takes it away. */ fun remove(pkg: String) { }
    /** Asks Android to put the button of LR Settings in its panel. */ fun addTile() { }
    fun copy(text: String) { }
    suspend fun icon(pkg: String): ImageBitmap? = null
    fun kept(pkg: String): ImageBitmap? = null
    fun report(): String = ""
    fun forgetNotes() { }

    companion object { val NONE = object : Asks { } }
}
