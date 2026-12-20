package dev.absolutelr.camera.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.absolutelr.camera.CameraActivity
import dev.absolutelr.camera.CameraSettingsStore
import dev.absolutelr.camera.LrCameraController
import dev.absolutelr.camera.gallery.GalleryScreen
import dev.absolutelr.camera.gallery.MediaRepository
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText

private sealed interface Screen {
    data object Camera : Screen
    data class Gallery(val openNewest: Boolean) : Screen
    data object Compare : Screen
}

@Composable
fun CameraApp(activity: CameraActivity) {
    val context = activity
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var cameraGranted by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        cameraGranted = result[Manifest.permission.CAMERA] == true || granted(Manifest.permission.CAMERA)
        asked = true
    }
    val permissions = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    LaunchedEffect(Unit) { if (!cameraGranted) launcher.launch(permissions) }

    if (!cameraGranted) {
        PermissionScreen(asked) { launcher.launch(permissions) }
        return
    }

    val settings = remember { CameraSettingsStore(context.applicationContext) }
    val repo = remember { MediaRepository(context.applicationContext) }
    val controller = remember { LrCameraController(context, activity, settings) }
    var screen by remember { mutableStateOf<Screen>(Screen.Camera) }

    DisposableEffect(Unit) { onDispose { controller.release() } }

    // The camera is only bound while the viewfinder is on screen.
    LaunchedEffect(screen) {
        if (screen == Screen.Camera) controller.start() else controller.stop()
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "screen",
        modifier = Modifier.fillMaxSize().background(Lr.colors.background),
    ) { s ->
        when (s) {
            Screen.Camera -> CameraScreen(
                activity = activity,
                controller = controller,
                settingsStore = settings,
                repo = repo,
                onOpenGallery = { screen = Screen.Gallery(openNewest = true) },
            )
            is Screen.Gallery -> GalleryScreen(repo, s.openNewest, onClose = { screen = Screen.Camera }, onCompare = { screen = Screen.Compare })
            Screen.Compare -> dev.absolutelr.camera.compare.CompareScreen(onClose = { screen = Screen.Gallery(openNewest = false) })
        }
    }
}

@Composable
private fun PermissionScreen(asked: Boolean, onRequest: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Lr.colors.background).padding(LrSpacing.xl), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            LrIcon(LrIcons.Camera, tint = Lr.colors.textSecondary, size = 40.dp)
            Spacer(Modifier.height(LrSpacing.l))
            LrText("LR Camera necesita la cámara", style = Lr.type.title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(LrSpacing.s))
            LrText(
                "El micrófono es para el sonido de los videos. Las fotos se guardan en DCIM/LR Camera y nunca salen del teléfono.",
                color = Lr.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(LrSpacing.xl))
            LrButton(if (asked) "Volver a intentar" else "Permitir", onRequest, style = LrButtonStyle.Primary)
            if (asked) {
                Spacer(Modifier.height(LrSpacing.s))
                LrText(
                    "Si Android ya no pregunta, activalo en Ajustes › Apps › LR Camera › Permisos.",
                    style = Lr.type.caption,
                    color = Lr.colors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
