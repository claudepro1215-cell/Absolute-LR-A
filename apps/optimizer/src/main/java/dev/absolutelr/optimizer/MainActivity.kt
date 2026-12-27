package dev.absolutelr.optimizer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.space.SpaceTheme
import dev.absolutelr.optimizer.ui.Page
import dev.absolutelr.optimizer.ui.Shell

class MainActivity : ComponentActivity() {
    private val app by lazy { App.get(this) }
    /** A page that somebody asked for from outside. */
    private val asked = mutableStateOf<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) hear(intent)
        setContent {
            SpaceTheme {
                val art by app.art.collectAsStateWithLifecycle()
                val power by app.battery.now.collectAsStateWithLifecycle()
                val handset by app.handset.collectAsStateWithLifecycle()
                Shell(app.engine, app.doorman, app.grants, handset, art, power, app.frames, asked.value) { asked.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); hear(intent) }
    private fun hear(i: Intent) { asked.value = i.getStringExtra("page")?.let { n -> Page.entries.firstOrNull { it.name.equals(n, true) } } }

    override fun onStart() { super.onStart(); app.watcher.start(); app.battery.start(); app.frames.start(window) }
    /** The permissions are given outside of the app: whatever was missing may be there now. */
    override fun onResume() { super.onResume(); app.engine.refresh() }
    override fun onStop() { super.onStop(); app.watcher.stop(); app.battery.stop(); app.frames.stop() }
}
