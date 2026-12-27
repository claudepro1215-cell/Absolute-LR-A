package dev.absolutelr.system

import android.app.Activity
import android.app.KeyguardManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.absolutelr.system.panel.Trail

/** It has nothing to see: Android only shows its own lock (the fingerprint, the PIN) if a screen over it asks for it. */
class UnlockActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var tries = 0
    private var at = 0L
    private val lock get() = App.get(this).lock

    override fun onResume() {
        super.onResume()
        came = true
        if (tries == 0) ask()
    }

    override fun onDestroy() { main.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun ask() {
        tries++
        at = SystemClock.elapsedRealtime()
        Trail.add("lock: asked", "pidió el desbloqueo")
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { Trail.add("lock: opened", "desbloqueado desde el panel"); lock.screen(on = true, present = true); finish() }

            /**
             * The person went back, or the lock screen was still making room for this one and dropped the question before showing anything: that takes
             * an instant, and nobody regrets it that fast. Then it is asked again, and if not even so, it waits for the person to unlock.
             */
            override fun onDismissCancelled() {
                val soon = SystemClock.elapsedRealtime() - at < HASTE_MS
                Trail.add("lock: cancelled${if (soon) " at once" else ""}", if (soon) "Android descartó el pedido de desbloqueo" else "desbloqueo cancelado")
                if (soon && tries < 4 && !isFinishing && !isDestroyed) { main.postDelayed({ if (lock.look()) ask() else finish() }, 220L * tries); return }
                if (!soon) lock.regret()
                finish()
            }

            // it was not locked any more, or this screen was not the one in front: if the person unlocks it, it goes on all the same
            override fun onDismissError() { Trail.add("lock: refused", "Android no mostró el desbloqueo"); if (!lock.look()) lock.go(); finish() }
        })
    }

    companion object { @Volatile var came = false; private const val HASTE_MS = 700L }
}
