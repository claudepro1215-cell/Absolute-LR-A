package dev.absolutelr.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.drawable.toBitmap
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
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

/** Standard Android app widgets on home. Ids are allocated here; Android asks the person before letting this launcher show one. */
class LauncherWidgets(context: Context) {
    val host by lazy { AppWidgetHost(context.applicationContext, HOST_ID) }
    val manager: AppWidgetManager by lazy { AppWidgetManager.getInstance(context.applicationContext) }

    fun allocate(): Int = host.allocateAppWidgetId()
    fun release(id: Int) = runCatching { host.deleteAppWidgetId(id) }
    fun start() = runCatching { host.startListening() }
    fun stop() = runCatching { host.stopListening() }

    /** True once the id is bound to a provider. */
    fun isBound(id: Int) = manager.getAppWidgetInfo(id) != null

    /** Every widget that the apps of the phone offer for home, by app. */
    suspend fun offers(pm: PackageManager): List<WidgetOffer> = withContext(Dispatchers.IO) {
        val collator = Collator.getInstance()
        manager.installedProviders.filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }.map { i ->
            val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(i.provider.packageName, 0)).toString() }.getOrDefault(i.provider.packageName)
            WidgetOffer(i, app, runCatching { i.loadLabel(pm) }.getOrNull() ?: app)
        }.sortedWith { a, b -> collator.compare(a.app, b.app).takeIf { it != 0 } ?: collator.compare(a.name, b.name) }
    }

    /** Whether Android already lets this launcher show [offer]. If not, [ask] is the question that it has to be asked. */
    fun bind(id: Int, offer: WidgetOffer): Boolean = runCatching { manager.bindAppWidgetIdIfAllowed(id, offer.info.profile, offer.info.provider, null) }.getOrDefault(false)
    fun ask(id: Int, offer: WidgetOffer): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, offer.info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, offer.info.profile)

    /** The one that is asking the person for something before showing anything. */
    var asking = -1

    companion object {
        const val HOST_ID = 0x4C52
        const val ASKED = 0x4C52
    }
}

class WidgetOffer(val info: AppWidgetProviderInfo, val app: String, val name: String)

/** The widgets of the phone, with the picture that each one gives of itself. */
@Composable
internal fun ColumnScope.PickWidgetContent(widgets: LauncherWidgets, onPick: (WidgetOffer) -> Unit) {
    val context = LocalContext.current
    val all by produceState<List<WidgetOffer>?>(null) { value = widgets.offers(context.packageManager) }
    LrText("Elegir un widget", style = Lr.type.headline, modifier = Modifier.padding(bottom = LrSpacing.s))
    val list = all ?: return
    if (list.isEmpty()) { LrText("Ninguna app instalada ofrece widgets.", style = Lr.type.body, color = Lr.colors.textSecondary); return }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
        items(list, key = { it.info.provider.flattenToString() + it.info.profile.hashCode() }) { o ->
            val density = LocalDensity.current
            val picture by produceState<ImageBitmap?>(null) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val d = o.info.loadPreviewImage(context, 0) ?: o.info.loadIcon(context, 0) ?: return@runCatching null
                        val k = minOf(with(density) { 84.dp.toPx() } / d.intrinsicWidth.coerceAtLeast(1), with(density) { 60.dp.toPx() } / d.intrinsicHeight.coerceAtLeast(1))
                        d.toBitmap((d.intrinsicWidth.coerceAtLeast(1) * k).roundToInt().coerceAtLeast(1), (d.intrinsicHeight.coerceAtLeast(1) * k).roundToInt().coerceAtLeast(1)).asImageBitmap()
                    }.getOrNull()
                }
            }
            Row(Modifier.fillMaxWidth().lrPressable(role = Role.Button) { onPick(o) }.semantics(mergeDescendants = true) { contentDescription = "Widget ${o.name} de ${o.app}" }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp, 60.dp), contentAlignment = Alignment.Center) { picture?.let { Image(it, null) } }
                Spacer(Modifier.width(LrSpacing.m))
                Column(Modifier.weight(1f)) {
                    LrText(o.name, style = Lr.type.body, maxLines = 1)
                    LrText("${o.app} · ${(o.info.minWidth / density.density).roundToInt()} × ${(o.info.minHeight / density.density).roundToInt()} dp", style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
                }
            }
        }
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
internal fun LauncherWidgets.about(id: Int, density: Float, pm: PackageManager): Pair<Float, String>? =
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
