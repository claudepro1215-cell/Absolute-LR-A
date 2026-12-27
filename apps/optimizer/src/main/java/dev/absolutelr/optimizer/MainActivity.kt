package dev.absolutelr.optimizer

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.space.SpaceTheme
import dev.absolutelr.optimizer.ui.Page
import dev.absolutelr.optimizer.ui.Shell

class MainActivity : ComponentActivity() {
    private val app by lazy { App.get(this) }
    /** A page that somebody asked for from outside, and what to look at in it. */
    private val asked = mutableStateOf<Pair<Page, String?>?>(null)
    private val notices = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        app.machine.access()
        // the second time that it is refused Android does not ask any more: only its own screen is left
        if (!given && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) for (i in app.grants.screens(Permit.NOTIFY)) try { startActivity(i); break } catch (_: Exception) { }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        app.show()
        if (savedInstanceState == null) hear(intent)
        setContent {
            SpaceTheme {
                val art by app.art.collectAsStateWithLifecycle()
                val handset by app.handset.collectAsStateWithLifecycle()
                Shell(app.engine, app.doorman, app.grants, handset, art, app.machine.deck, app.machine, app.frames, asked.value, onNotices = { notices.launch(Manifest.permission.POST_NOTIFICATIONS) }) { asked.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); hear(intent) }
    private fun hear(i: Intent) { asked.value = i.getStringExtra("page")?.let { Page.of(it) } }

    override fun onStart() { super.onStart(); app.watcher.start(); app.machine.seen(true); app.frames.start(window) }
    /** The permissions are given outside of the app: whatever was missing may be there now. */
    override fun onResume() { super.onResume(); app.machine.access() }
    override fun onStop() { super.onStop(); app.watcher.stop(); app.machine.seen(false); app.frames.stop() }
}
