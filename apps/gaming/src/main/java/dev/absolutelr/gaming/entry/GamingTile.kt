package dev.absolutelr.gaming.entry

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.MainActivity
import dev.absolutelr.gaming.session.Foreground
import dev.absolutelr.gaming.session.SessionService
import kotlinx.coroutines.launch

/**
 * The button of LR Gaming in the quick settings. Over a game, it starts measuring it without leaving it; during a session it
 * opens the panel; anywhere else it opens the app.
 */
class GamingTile : TileService() {
    override fun onStartListening() {
        val t = qsTile ?: return
        val l = SessionService.live.value
        t.state = if (l != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "LR Gaming"
        t.subtitle = l?.label ?: "Sin sesión"
        t.updateTile()
    }

    override fun onClick() {
        if (SessionService.live.value != null) { SessionService.panel(this); return }
        val app = App.get(this)
        app.scope.launch {
            val front = if (app.access.usage()) Foreground(app).now() else null
            if (app.library.games.value == null) app.library.load(false)
            val game = app.library.games.value?.firstOrNull { it.pkg == front }
            if (game == null || !SessionService.start(app, game.pkg)) mainExecutor.execute { openApp() }
        }
    }

    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i)
    }
}
