package dev.absolutelr.system.phone

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import dev.absolutelr.system.UnlockActivity
import dev.absolutelr.system.panel.Unlocked
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The lock of the phone, as the panel has to treat it. LR never opens it nor goes around it: what needs the phone open waits until Android
 * itself says that the person has unlocked it, with the lock screen that they always use.
 */
class Lock(private val c: Context, private val scope: CoroutineScope) {
    private val guard = c.getSystemService(KeyguardManager::class.java)
    private val unlocked = Unlocked()
    private val _on = MutableStateFlow(guard.isKeyguardLocked)
    /** The lock screen is there, even if it asks for nothing. */
    val on: StateFlow<Boolean> = _on

    private var waiting: (() -> Unit)? = null
    private var until = 0L

    /** Asked to Android at this moment. */
    fun look(): Boolean { val now = unlocked.locked(guard.isKeyguardLocked); _on.value = now; return now }

    /** Nobody has shown who they are: what is private is not shown. This is always what Android says, without any correction of ours. */
    fun closed(): Boolean = guard.isDeviceLocked

    fun screen(on: Boolean, present: Boolean) {
        unlocked.screen(on, present)
        if (!on) waiting = null
        look()
        if (present) go()
    }

    /** Does it now, or asks the person to unlock and does it then. What was waiting is forgotten if the screen goes off or after a while. */
    fun then(action: () -> Unit) {
        if (!look()) { action(); return }
        waiting = action
        until = SystemClock.elapsedRealtime() + PATIENCE_MS
        UnlockActivity.came = false
        try { c.startActivity(Intent(c, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) } catch (e: Exception) { Log.w(TAG, "the lock could not be asked for", e) }
        // HyperOS may not let a screen of an app over the lock: then the person unlocks as always, and it goes on from there
        scope.launch { delay(900); if (waiting != null && !UnlockActivity.came) Toast.makeText(c, "Desbloqueá para continuar", Toast.LENGTH_SHORT).show() }
    }

    /** Android said yes. */
    fun go() {
        val w = waiting ?: return
        waiting = null
        if (SystemClock.elapsedRealtime() < until) w()
    }

    fun regret() { waiting = null }

    private companion object { const val TAG = "LrPanel"; const val PATIENCE_MS = 45_000L }
}
