package dev.absolutelr.center

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.absolutelr.design.LrTheme

class CenterActivity : ComponentActivity() {
    private val vm: CenterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // LR Center has its own green identity: jade accent on the shared design system
        setContent { LrTheme(accent = dev.absolutelr.design.LrCenterPalette.Jade) { CenterScreen(vm) } }
    }
}
