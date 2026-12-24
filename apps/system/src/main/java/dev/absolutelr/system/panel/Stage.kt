package dev.absolutelr.system.panel

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

/**
 * Gives [Motion] the frames of the screen and tells the interface. The same one moves the panel over the system and the one
 * inside the app. It asks for frames only while something moves.
 *
 * [travel]: how far the finger goes, in pixels, to open the whole of it. [onFrame] on every frame, [onRest] when it stops.
 */
@Stable
class Stage(private val scope: CoroutineScope, private val travel: () -> Float, private val onFrame: (Float) -> Unit = {}, private val onRest: (Boolean) -> Unit = {}) : Flowing {
    private val m = Motion(PIECES)
    private var beat by mutableIntStateOf(0)
    private var page by mutableFloatStateOf(0f)
    private var ring by mutableFloatStateOf(-1f)
    /** The hole on its way out, and how open the panel was when that began. */
    private var sink by mutableFloatStateOf(0f)
    private var leaving = false
    private var crest = 0f
    private var pageGoal = 0f
    private var pageSpeed = 0f
    private var pageHeld = false
    private var loop: Job? = null
    private var told = true
    private var held = false

    override fun lead(): Float { beat; return m.lead }
    override fun at(piece: Int): Float { beat; return m.at(piece) }
    override fun side() = page
    override fun wave() = ring
    override fun fall() = sink
    override fun stay(): Float { beat; return maxOf(m.lead, crest) }
    /** Without asking to be told when it changes. */
    val now: Float get() = m.lead
    /** Going to be open, or open. */
    val open: Boolean get() = held || m.opening
    var pace by m::pace

    private fun leave() { if (!leaving) { leaving = true; crest = m.lead } }
    private fun settled() { leaving = false; crest = 0f; sink = 0f }

    fun hold(p: Float) { if (!held && m.opening) leave(); held = true; told = true; m.hold(p.coerceIn(0f, 1f)); go() }

    /** Pixels of the finger. Returns the ones that were used. */
    fun drag(dy: Float): Float { val b = m.lead; hold(b + dy / travel()); return (m.lead - b) * travel() }

    fun send(open: Boolean, velocity: Float = 0f) {
        if (open && m.lead < 0.75f) ring = 0f
        if (open) leaving = false else leave()
        held = false; told = false
        m.send(if (open) 1f else 0f, velocity / travel())
        go()
    }

    fun jump(open: Boolean) { loop?.cancel(); loop = null; held = false; told = true; ring = -1f; settled(); m.jump(if (open) 1f else 0f); page = pageGoal; pageSpeed = 0f; beat++; onFrame(m.lead) }

    /** Which side it opens on: only while it is closed. */
    fun startAt(notices: Boolean) { pageGoal = if (notices) 1f else 0f; page = pageGoal; pageSpeed = 0f; pageHeld = false }
    fun slide(dx: Float, width: Float) { pageHeld = true; page = (page + dx / width).let { if (it < 0f) it * 0.4f else if (it > 1f) 1f + (it - 1f) * 0.4f else it }; go() }
    fun turn(notices: Boolean, velocity: Float = 0f) { pageHeld = false; pageGoal = if (notices) 1f else 0f; pageSpeed = velocity; go() }
    val onNotices: Boolean get() = pageGoal > 0.5f

    private fun go() {
        if (loop?.isActive == true) return
        // without waiting for a turn: asked from a touch, the first step is in this same frame
        loop = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var last = 0L
            while (true) {
                val t = withFrameNanos { it }
                val dt = if (last == 0L) 0.0083f else (t - last) / 1e9f
                last = t
                var busy = m.step(dt)
                beat++
                if (!pageHeld && (page != pageGoal || pageSpeed != 0f)) {
                    Motion.spring(page, pageSpeed, pageGoal, 17f, 0.92f, dt.coerceAtMost(0.034f) * m.pace) { p, s -> page = p; pageSpeed = s }
                    if (abs(page - pageGoal) < 0.0008f && abs(pageSpeed) < 0.02f) { page = pageGoal; pageSpeed = 0f } else busy = true
                }
                if (ring >= 0f) { ring += dt.coerceAtMost(0.034f) * m.pace / 0.85f; if (ring >= 1f) ring = -1f else busy = true }
                val deep = if (leaving) Motion.fallen(m.lead / crest.coerceAtLeast(0.01f)) else 0f
                if (sink != deep) { sink += (deep - sink) * (1 - exp(-dt.coerceAtMost(0.12f) * m.pace * 55f)); if (abs(deep - sink) < 0.004f) sink = deep else busy = true }
                if (!leaving && m.lead >= crest) crest = 0f
                onFrame(m.lead)
                // what is drawn hears of it now and not one frame later
                Snapshot.sendApplyNotifications()
                if (!told && !held && m.lead == (if (m.opening) 1f else 0f)) { told = true; val o = m.opening; onRest(o); if (!o && !held && !m.opening) { ring = -1f; settled(); break } }
                if (!busy && !held) break
            }
            loop = null
        }
    }

    companion object { const val PIECES = 14 }
}
