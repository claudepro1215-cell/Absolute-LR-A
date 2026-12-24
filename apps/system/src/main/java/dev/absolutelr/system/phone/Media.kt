package dev.absolutelr.system.phone

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Android ties "what is playing" to the access to notifications. This does nothing with them: it is only the key to that door. */
class MediaAccess : NotificationListenerService()

@Immutable
data class Playing(val title: String, val artist: String, val on: Boolean, val art: ImageBitmap?, val app: String, val packageName: String)

/** What is playing, only while the panel is open. */
class Media(private val c: Context) {
    /** Either of the two accesses opens this door. */
    private val doors = listOf(ComponentName(c, MediaAccess::class.java), ComponentName(c, NoticeAccess::class.java))
    private val sessions = c.getSystemService(MediaSessionManager::class.java)
    private val audio = c.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val _now = MutableStateFlow<Playing?>(null)
    val now: StateFlow<Playing?> = _now
    private var chosen: MediaController? = null
    private var watching = false
    private var watchers = 0

    private fun door() = c.getSystemService(NotificationManager::class.java).run { doors.firstOrNull { isNotificationListenerAccessGranted(it) } }
    fun allowed() = door() != null

    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { pick(it.orEmpty()) }
    private val updates = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = show()
        override fun onMetadataChanged(metadata: MediaMetadata?) = show()
        override fun onSessionDestroyed() { choose(null) }
    }

    fun watch() {
        watchers++
        if (watching) return
        val who = door() ?: return
        try {
            sessions.addOnActiveSessionsChangedListener(changes, who, main)
            watching = true
            pick(sessions.getActiveSessions(who))
        } catch (_: SecurityException) { }
    }

    fun unwatch() {
        if (watchers > 0) watchers--
        if (watchers > 0) return
        if (watching) sessions.removeOnActiveSessionsChangedListener(changes)
        watching = false
        chosen?.unregisterCallback(updates)
        chosen = null
    }

    private fun pick(all: List<MediaController>) = choose(all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull())

    private fun choose(m: MediaController?) {
        chosen?.unregisterCallback(updates)
        chosen = m
        m?.registerCallback(updates, main)
        show()
    }

    private fun show() {
        val m = chosen
        val d = m?.metadata
        val title = d?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: d?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (m == null || d == null || title.isNullOrBlank()) { _now.value = null; return }
        val art = d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: d.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: d.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val app = try { c.packageManager.run { getApplicationLabel(getApplicationInfo(m.packageName, 0)).toString() } } catch (_: Exception) { "" }
        _now.value = Playing(
            title, d.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: d.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: "",
            m.playbackState?.state == PlaybackState.STATE_PLAYING, art?.asImageBitmap(), app, m.packageName,
        )
    }

    /** The key of a headset: works also without the access, for whoever played last. */
    private fun key(code: Int) { audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }

    fun toggle() = key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun next() = key(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
}
