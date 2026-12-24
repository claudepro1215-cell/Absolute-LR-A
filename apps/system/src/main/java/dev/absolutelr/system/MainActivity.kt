package dev.absolutelr.system

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.panel.PanelService
import dev.absolutelr.system.ui.Home

class MainActivity : ComponentActivity() {
    private val page = mutableIntStateOf(0)
    /** Goes up each time the app comes back: the permissions are given outside of it. */
    private val visits = mutableIntStateOf(0)
    /** The app itself sent the person to another screen, to give a permission: they are coming back. */
    private var errand = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        page.intValue = savedInstanceState?.getInt(PAGE) ?: intent.getIntExtra(PAGE, 0)
        setContent { Home(App.get(this), page.intValue, { page.intValue = it }, visits.intValue) }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.hasExtra(PAGE)) page.intValue = i.getIntExtra(PAGE, 0) }
    override fun startActivityForResult(i: Intent, code: Int, options: Bundle?) { errand = true; super.startActivityForResult(i, code, options) }

    /** Only where taking the card of the app away has already closed the panel (see Diary): there, no card is left to be taken away. */
    override fun onStop() {
        super.onStop()
        if (!errand && !isChangingConfigurations && PanelService.running.value && App.get(this).diary.cardless) finishAndRemoveTask()
    }

    override fun onResume() { super.onResume(); errand = false; Link.refresh(); PanelService.refresh(); visits.intValue++ }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt(PAGE, page.intValue) }

    companion object {
        const val PAGE = "page"
        const val PAGE_PANEL = 1
    }
}
