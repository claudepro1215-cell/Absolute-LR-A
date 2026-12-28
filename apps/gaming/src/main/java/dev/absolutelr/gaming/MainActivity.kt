package dev.absolutelr.gaming

import android.Manifest
import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.absolutelr.gaming.hole.Mood
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.ui.Backdrop
import dev.absolutelr.gaming.ui.Cockpit
import dev.absolutelr.gaming.ui.HorizonTheme
import dev.absolutelr.gaming.ui.Icons
import dev.absolutelr.gaming.ui.LocalIcons
import dev.absolutelr.gaming.ui.Permit
import dev.absolutelr.gaming.ui.Place
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val hub: Hub by viewModels()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) App.get(this).access.askNotifications() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        WindowCompat.getInsetsController(window, window.decorView).apply { systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsetsCompat.Type.systemBars()) }
        val app = App.get(this)
        setContent {
            val ui by hub.ui.collectAsStateWithLifecycle()
            val mood = when { ui.lab.running != null -> Mood.STRESS; ui.live != null -> Mood.SESSION; ui.place == Place.CORE && ui.chosen != null -> Mood.READY; else -> Mood.REST }
            val icons = remember { Icons(app.library::cached) { app.library.icon(it) } }
            HorizonTheme(ui.settings.reducedMotion) {
                CompositionLocalProvider(LocalIcons provides icons) {
                    Cockpit(ui, hub) { pose -> Backdrop(hub.hole, pose, mood, ui.settings.hole, ui.settings.reducedMotion) }
                }
            }
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { hub.launches.collect(::open) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { hub.requests.collect(::ask) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { hub.shares.collect(::share) } }
        if (savedInstanceState == null) act(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); act(intent) }

    /** START: a game, from its shortcut or the widget. OPEN: a page, for the other apps of LR (docs/GAMING.md, «Puerta para las otras apps»). */
    private fun act(i: Intent?) {
        when (i?.action) {
            START -> i.getStringExtra(PKG)?.let(hub::launchFrom)
            OPEN -> hub.page(i.getStringExtra("page"))
        }
    }

    override fun onStop() { hub.hidden(); super.onStop() }
    // also when coming back from the permissions of Android
    override fun onResume() { super.onResume(); SessionService.ownFront(true); hub.visible() }
    override fun onPause() { SessionService.ownFront(false); super.onPause() }

    private fun open(i: Intent) {
        try { startActivity(i, ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()) } catch (_: Exception) { }
    }

    private fun share(u: android.net.Uri) {
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir el informe")) } catch (_: Exception) { }
    }

    private fun ask(p: Permit) {
        val a = App.get(this).access
        when (p) {
            Permit.OVERLAY -> a.askOverlay()
            Permit.QUIET -> a.askQuiet()
            Permit.USAGE -> a.askUsage()
            Permit.NOTIFICATIONS -> notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            Permit.BATTERY -> a.askBattery()
            Permit.POPUP -> a.askPopup()
            Permit.LINK -> when (Link.state.value) { LinkState.ABSENT -> a.getShizuku(); LinkState.STOPPED -> if (!a.openShizuku()) a.getShizuku(); LinkState.DENIED -> Link.requestPermission(); else -> Unit }
        }
    }

    companion object {
        const val START = "dev.absolutelr.gaming.START"
        const val PKG = "pkg"
        const val OPEN = "dev.absolutelr.gaming.OPEN"
    }
}
