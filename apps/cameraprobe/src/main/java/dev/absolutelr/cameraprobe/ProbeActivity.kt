package dev.absolutelr.cameraprobe

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrCard
import dev.absolutelr.design.LrSectionHeader
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { LrTheme { ProbeScreen() } }
    }
}

@Composable
private fun ProbeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<ProbeReport?>(null) }
    var running by remember { mutableStateOf(false) }

    fun runProbe() {
        running = true
        scope.launch {
            report = withContext(Dispatchers.IO) { CameraProbe(context).run() }
            running = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { runProbe() }

    val bars = WindowInsets.systemBars.asPaddingValues()
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Lr.colors.background),
        contentPadding = PaddingValues(
            start = LrSpacing.l,
            end = LrSpacing.l,
            top = bars.calculateTopPadding() + LrSpacing.l,
            bottom = bars.calculateBottomPadding() + LrSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(LrSpacing.m),
    ) {
        item {
            Column {
                LrText("LR Camera Probe", style = Lr.type.title)
                LrText(
                    "Lee qué expone el HAL de cámara a una app común. No abre ninguna cámara.",
                    style = Lr.type.caption,
                    color = Lr.colors.textSecondary,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(LrSpacing.s)) {
                LrButton(
                    text = if (running) "Analizando…" else "Analizar",
                    style = LrButtonStyle.Primary,
                    enabled = !running,
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) runProbe() else permission.launch(Manifest.permission.CAMERA)
                    },
                )
                report?.let { r ->
                    LrButton("Copiar JSON", onClick = {
                        val cb = context.getSystemService(ClipboardManager::class.java)
                        cb.setPrimaryClip(ClipData.newPlainText("lr-camera-probe", r.toJson().toString(2)))
                        Toast.makeText(context, "JSON copiado", Toast.LENGTH_SHORT).show()
                    })
                    LrButton("Compartir", onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_TEXT, r.toJson().toString(2))
                        context.startActivity(Intent.createChooser(send, "Compartir reporte"))
                    })
                }
            }
        }
        report?.let { r ->
            item {
                LrCard(Modifier.fillMaxWidth()) {
                    LrSectionHeader("Dispositivo")
                    Fact("Modelo", r.device)
                    Fact("Build", r.build)
                    Fact("vendor.camera.aux.packagelist", r.auxPackageList)
                    Fact("Cámaras encontradas", r.cameras.size.toString())
                }
            }
            item {
                LrCard(Modifier.fillMaxWidth()) {
                    LrSectionHeader("Códecs de video")
                    r.codecs.forEach { (k, v) -> Fact(k, if (v is List<*>) v.joinToString("\n") else v.toString()) }
                }
            }
            items(r.cameras, key = { it.id }) { cam -> CameraCard(cam) }
        }
    }
}

@Composable
private fun CameraCard(cam: CameraInfo) {
    LrCard(Modifier.fillMaxWidth()) {
        LrSectionHeader("Cámara ${cam.id}")
        cam.facts.forEach { (label, value) ->
            Fact(label, if (value is List<*>) value.joinToString("\n") else value.toString())
        }
        if (cam.vendorRequestKeys.isNotEmpty()) {
            Spacer(Modifier.height(LrSpacing.s))
            LrText("Claves de request de vendor (primeras 30; todas en el JSON)", style = Lr.type.caption, color = Lr.colors.textTertiary)
            LrText(cam.vendorRequestKeys.take(30).joinToString("\n"), style = Lr.type.caption, color = Lr.colors.textSecondary)
        }
        if (cam.vendorKeys.isNotEmpty()) {
            Spacer(Modifier.height(LrSpacing.s))
            LrText("Claves de vendor (primeras 30; todas en el JSON)", style = Lr.type.caption, color = Lr.colors.textTertiary)
            LrText(cam.vendorKeys.take(30).joinToString("\n"), style = Lr.type.caption, color = Lr.colors.textSecondary)
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = LrSpacing.xs)) {
        LrText(label, style = Lr.type.caption, color = Lr.colors.textTertiary)
        LrText(value, style = Lr.type.numeric)
    }
}
