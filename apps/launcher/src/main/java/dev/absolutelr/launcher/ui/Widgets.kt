package dev.absolutelr.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrSpacing
import kotlin.math.roundToInt

/** Standard Android app widgets on home. Ids are allocated here and bound by the system picker. */
class LauncherWidgets(context: Context) {
    val host by lazy { AppWidgetHost(context.applicationContext, HOST_ID) }
    val manager: AppWidgetManager by lazy { AppWidgetManager.getInstance(context.applicationContext) }

    fun allocate(): Int = host.allocateAppWidgetId()
    fun release(id: Int) = runCatching { host.deleteAppWidgetId(id) }
    fun start() = runCatching { host.startListening() }
    fun stop() = runCatching { host.stopListening() }

    /** True once the id is bound to a provider (the picker did it). */
    fun isBound(id: Int) = manager.getAppWidgetInfo(id) != null

    companion object {
        const val HOST_ID = 0x4C52
    }
}

@Composable
internal fun WidgetArea(ids: List<Int>, widgets: LauncherWidgets, mark: (Int) -> Modifier = { Modifier }) {
    if (ids.isEmpty()) return
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth().padding(horizontal = LrSpacing.l), verticalArrangement = Arrangement.spacedBy(LrSpacing.m)) {
        ids.forEach { id ->
            val info = widgets.manager.getAppWidgetInfo(id) ?: return@forEach
            val minH = with(density) { info.minHeight.toDp() }.coerceIn(72.dp, 280.dp)
            Box(Modifier.fillMaxWidth().height(minH).then(mark(id)).clip(RoundedCornerShape(24.dp)).background(Lr.colors.surface.copy(alpha = 0.18f))) {
                AndroidView(
                    factory = { ctx ->
                        widgets.host.createView(ctx, id, info).apply { setAppWidget(id, info) }
                    },
                    update = { v ->
                        val wDp = (v.width / density.density).roundToInt()
                        val hDp = (v.height / density.density).roundToInt()
                        if (wDp > 0 && hDp > 0) {
                            v.updateAppWidgetSize(Bundle(), wDp, hDp, wDp, hDp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(minH),
                )
            }
        }
    }
}

/** The height that a widget asks for, and its name. Null once it is no longer there. */
internal fun LauncherWidgets.about(id: Int, density: Float, pm: android.content.pm.PackageManager): Pair<Float, String>? =
    manager.getAppWidgetInfo(id)?.let { (it.minHeight / density).coerceIn(72f, 280f) to (runCatching { it.loadLabel(pm) }.getOrNull() ?: "Widget") }

/** One widget on the free desktop: it takes the size that it is given, and is told about it, so that it can show more or less. */
@Composable
internal fun WidgetAlone(id: Int, widgets: LauncherWidgets) {
    val info = remember(id) { widgets.manager.getAppWidgetInfo(id) } ?: return
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(Lr.colors.surface.copy(alpha = 0.18f))) {
        val w = maxWidth.value.roundToInt(); val h = maxHeight.value.roundToInt()
        val view = remember(id) { mutableStateOf<AppWidgetHostView?>(null) }
        AndroidView(factory = { ctx -> widgets.host.createView(ctx, id, info).apply { setAppWidget(id, info) }.also { view.value = it } }, modifier = Modifier.fillMaxSize())
        LaunchedEffect(view.value, w, h) { if (w > 0 && h > 0) view.value?.updateAppWidgetSize(Bundle(), w, h, w, h) }
    }
}
