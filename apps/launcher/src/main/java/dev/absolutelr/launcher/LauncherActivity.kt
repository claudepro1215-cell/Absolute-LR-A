package dev.absolutelr.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.absolutelr.launcher.ui.LauncherScreen
import dev.absolutelr.launcher.ui.LauncherWidgets

class LauncherActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()
    private val widgets by lazy { LauncherWidgets(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { LauncherScreen(vm, widgets) }
    }

    /** singleTask: pressing Home while the launcher is in front arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) vm.onHomePressed()
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
    }

    override fun onStop() {
        super.onStop()
        widgets.stop()
        vm.onLeave()
    }
}
