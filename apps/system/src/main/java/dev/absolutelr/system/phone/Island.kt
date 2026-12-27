package dev.absolutelr.system.phone

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import dev.absolutelr.system.panel.IslandSigns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Listens for what makes the island of HyperOS appear (see [IslandSigns]), only while the strip of the gesture is on the screen. It asks
 * for no permission of its own: it uses the access to notifications that the person already gave, and of each notice it looks at whether
 * it is made for the island, and at nothing else. Everything here happens on the main thread.
 */
class Island(private val c: Context, private val scope: CoroutineScope) {
    private val who = ComponentName(c, NoticeAccess::class.java)
    private val sessions = c.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val signs = IslandSigns()
    private val _there = MutableStateFlow(true)
    /** It may be on the screen: its place belongs to it. */
    val there: StateFlow<Boolean> = _there
    private var watching = false
    private var hearing = false
    private var players = emptyList<MediaController>()
    private var later: Job? = null
    private var reading: Job? = null

    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private val updates = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = music()
        override fun onSessionDestroyed() = music()
    }

    fun watch() {
        if (watching) return
        watching = true
        listen()
    }

    fun unwatch() {
        if (!watching) return
        watching = false
        deaf()
        later?.cancel(); reading?.cancel()
    }

    /** Android connected the access to notifications, or let go of it. */
    fun joined(on: Boolean) { if (watching) { if (on) listen() else { deaf(); tell() } } }

    fun posted(n: StatusBarNotification) { if (hearing) { signs.notice(n.key, made(n.notification)); tell() } }
    fun removed(key: String) { if (hearing) { signs.notice(key, false); tell() } }
    fun touched() { signs.touched(SystemClock.elapsedRealtime()); tell() }
    fun why() = signs.why(SystemClock.elapsedRealtime())

    private fun listen() {
        deaf()
        val door = NoticeAccess.live
        if (door != null) try {
            sessions.addOnActiveSessionsChangedListener(changes, who, main)
            hearing = true
            follow(sessions.getActiveSessions(who))
            // what was already there: the list is long, and it is not read on the main thread
            reading?.cancel()
            reading = scope.launch {
                val all = withContext(Dispatchers.Default) { try { door.activeNotifications.orEmpty().filterNotNull().filter { made(it.notification) }.map { it.key } } catch (_: Exception) { emptyList() } }
                if (hearing) { signs.only(all); tell() }
            }
        } catch (_: SecurityException) { }
        tell()
    }

    private fun deaf() {
        if (hearing) sessions.removeOnActiveSessionsChangedListener(changes)
        hearing = false
        players.forEach { it.unregisterCallback(updates) }
        players = emptyList()
    }

    private fun follow(all: List<MediaController>) {
        players.forEach { it.unregisterCallback(updates) }
        players = all
        all.forEach { it.registerCallback(updates, main) }
        music()
    }

    private fun music() {
        val now = players.mapNotNull { it.playbackState }
        signs.music(now.any { it.state in SOUNDING }, now.filter { it.state == PlaybackState.STATE_PAUSED && it.lastPositionUpdateTime > 0 }.maxOfOrNull { it.lastPositionUpdateTime })
        tell()
    }

    private fun tell() {
        signs.told(hearing)
        val now = SystemClock.elapsedRealtime()
        val free = signs.there(now)
        if (free != _there.value) Log.i(TAG, if (free) "island: ${signs.why(now)}" else "island: gone")
        _there.value = free
        later?.cancel()
        later = signs.next(now)?.let { scope.launch { delay(it + 50); tell() } }
    }

    companion object {
        private const val TAG = "LrPanel"
        private val SOUNDING = setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING)

        /** HyperOS draws in the island the notices that carry its own extras (`miui.focus.param` and its family), and the calls. */
        fun made(n: Notification): Boolean = try {
            n.category == Notification.CATEGORY_CALL || n.extras.keySet().any { it.startsWith("miui.focus.") }
        } catch (_: Exception) { false }
    }
}
