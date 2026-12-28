package dev.absolutelr.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.absolutelr.launcher.data.Backdrop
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
        // before the first frame: otherwise the wallpaper of the phone would flash behind the hole
        val hosted = vm.settings.value.backdrop == Backdrop.HOLE && HoleWallpaper.look(this)
        if (vm.settings.value.backdrop != Backdrop.WALLPAPER && !hosted) window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        setContent { LauncherScreen(vm, widgets) }
    }

    /**
     * Asks for the panel's fastest mode at the current resolution (120 Hz on the 12T Pro), or leaves the choice to the phone.
     * Only a preference: the system still drops it for battery saver or thermal limits.
     */
    fun preferFastest(on: Boolean) {
        val display = display ?: return
        if (!on) {
            if (window.attributes.preferredDisplayModeId != 0) window.attributes = window.attributes.also { it.preferredDisplayModeId = 0 }
            return
        }
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId != window.attributes.preferredDisplayModeId) {
            window.attributes = window.attributes.also { it.preferredDisplayModeId = best.modeId }
        }
    }

    /** A widget asked for something before being shown, and the person said no: then it does not stay, empty, on the desktop. */
    @Deprecated("The host of the widgets only answers here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != LauncherWidgets.ASKED) return
        val id = widgets.asking
        widgets.asking = -1
        if (id >= 0 && resultCode == RESULT_CANCELED) { vm.removeWidget(id); widgets.release(id) }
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
