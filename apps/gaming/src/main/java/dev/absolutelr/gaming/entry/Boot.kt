package dev.absolutelr.gaming.entry

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.session.SessionService

/** After a restart, or a new version: goes back to watching for games, only if the person had asked for it. */
class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (App.get(c).store.settings.value.detect) SessionService.watch(c, true)
    }
}
