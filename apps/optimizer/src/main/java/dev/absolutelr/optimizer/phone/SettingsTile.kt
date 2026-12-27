package dev.absolutelr.optimizer.phone

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.absolutelr.optimizer.MainActivity

/**
 * LR Settings in the panel of Android. It is a door and nothing else: Android only calls it when it is touched (the manifest says ACTIVE_TILE), so having it
 * there costs neither memory nor battery.
 */
class SettingsTile : TileService() {
    override fun onTileAdded() = requestListeningState(this, ComponentName(this, SettingsTile::class.java))
    /** Never lit: it is not something that is on. */
    override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } }

    override fun onClick() { if (isLocked) unlockAndRun(::open) else open() }
    @Suppress("DEPRECATION")
    private fun open() {
        val i = Intent(this, MainActivity::class.java).setAction(MainActivity.OPEN).putExtra("page", "settings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) else startActivityAndCollapse(i)
    }
}
