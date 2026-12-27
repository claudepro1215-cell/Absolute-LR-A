package dev.absolutelr.system

import android.app.Activity
import android.app.KeyguardManager
import dev.absolutelr.system.panel.Trail

/** It has nothing to see: Android only shows its own lock (the fingerprint, the PIN) if a screen over it asks for it. */
class UnlockActivity : Activity() {
    private var asked = false

    override fun onResume() {
        super.onResume()
        came = true
        if (asked) return
        asked = true
        val lock = App.get(this).lock
        Trail.add("lock: asked", "pidió el desbloqueo")
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { Trail.add("lock: opened", "desbloqueado desde el panel"); lock.screen(on = true, present = true); finish() }
            override fun onDismissCancelled() { Trail.add("lock: cancelled", "desbloqueo cancelado"); lock.regret(); finish() }
            // it was not locked any more, or this screen was not the one in front: if the person unlocks it, it goes on all the same
            override fun onDismissError() { Trail.add("lock: refused", "Android no mostró el desbloqueo"); if (!lock.look()) lock.go(); finish() }
        })
    }

    companion object { @Volatile var came = false }
}
