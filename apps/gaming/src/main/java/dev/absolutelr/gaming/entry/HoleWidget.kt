package dev.absolutelr.gaming.entry

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.MainActivity
import dev.absolutelr.gaming.R

/** The button of LR Gaming for the home screen: the hole, and the last game. Touching it falls straight into the game. */
class HoleWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = draw(c, m, ids)

    companion object {
        fun refresh(c: Context) { val m = AppWidgetManager.getInstance(c); val ids = m.getAppWidgetIds(ComponentName(c, HoleWidget::class.java)); if (ids.isNotEmpty()) draw(c, m, ids) }

        private fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            val app = App.get(c)
            val pkg = app.store.lastGame.value?.takeIf(app.library::installed)
            val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) i.setAction(MainActivity.START).putExtra(MainActivity.PKG, pkg)
            val v = RemoteViews(c.packageName, R.layout.widget_hole)
            v.setTextViewText(R.id.title, if (pkg != null) app.library.label(pkg) else "LR Gaming")
            v.setTextViewText(R.id.detail, if (pkg != null) "Iniciar" else "Elegir un juego")
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 2, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            m.updateAppWidget(ids, v)
        }
    }
}
