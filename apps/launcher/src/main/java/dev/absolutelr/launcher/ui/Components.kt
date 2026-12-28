package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.IconPick
import dev.absolutelr.launcher.data.IconPlace
import java.util.Locale

internal val LabelShadow = Shadow(color = Color(0xD9000000), offset = Offset(0f, 1f), blurRadius = 9f)

/**
 * Icon from the cache when present (first frame), otherwise decoded off the main thread. [place]: where it is, for the icon that the person may have chosen there.
 */
@Composable
internal fun AppIconImage(entry: AppEntry, repo: AppRepository, size: Dp, modifier: Modifier = Modifier, place: IconPlace? = null) {
    val pick = place?.let { LocalIconPicks.current.of(it, entry.key) }
    if (pick is IconPick.Drawing) { DrawnIcon(pick.name, size, modifier); return }
    val shape = LocalIconShape.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by loadedFor(repo.iconId(entry, px, shape, pick), { repo.cachedIcon(entry, px, shape, pick) }) { repo.icon(entry, px, shape, pick) }
    // the same icon at another size: until the new one is ready, the one there was
    val same = remember(entry.key, entry.revision, shape, pick) { arrayOfNulls<ImageBitmap>(1) }
    Box(modifier.size(size)) {
        val b = bitmap?.also { same[0] = it } ?: same[0]
        // the ones that were ready are simply there; only the ones that were waited for fade in
        val waited = remember { booleanArrayOf(false) }
        if (b != null) {
            if (waited[0]) Late(b) else Image(bitmap = b, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            waited[0] = true
            // placeholder in the final silhouette: no layout jump when the icon arrives
            Box(Modifier.fillMaxSize().clip(shapeFor(shape, size)).background(Lr.colors.surfaceRaised.copy(alpha = 0.55f)))
        }
    }
}

@Composable
private fun Late(b: ImageBitmap) {
    val light = remember { Animatable(0f) }
    val motion = LocalMotion.current
    LaunchedEffect(Unit) { if (motion.reduced) light.snapTo(1f) else light.animateTo(1f, tween(150)) }
    Image(bitmap = b, contentDescription = null, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = light.value })
}

/** Grid tile: icon + optional label. Reports its bounds for the clip-reveal launch. */
@Composable
internal fun AppTile(
    entry: AppEntry,
    repo: AppRepository,
    iconSize: Dp,
    showLabel: Boolean,
    onOpen: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    shadow: Boolean = false,
    place: IconPlace? = null,
) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Column(
        modifier = modifier
            .lrPressable(role = Role.Button, onLongClick = { onLongPress(entry) }, onClick = { onOpen(entry, coords[0]?.toRect()) })
            // an icon alone says nothing to a screen reader
            .then(if (showLabel) Modifier else Modifier.semantics { contentDescription = entry.label })
            .padding(vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconImage(entry, repo, iconSize, Modifier.onPlaced { coords[0] = it }, place)
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            LrText(
                entry.label,
                style = if (shadow) Lr.type.caption.copy(shadow = LabelShadow) else Lr.type.caption,
                color = Lr.colors.textPrimary.copy(alpha = 0.92f),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            )
        }
    }
}

/** The name of an app in a list: the most read text of the launcher. */
@Composable
internal fun rowStyle(): TextStyle = Lr.type.title.let { it.copy(fontSize = it.fontSize * 0.73f, lineHeight = it.lineHeight * 0.76f, letterSpacing = 0.sp) }

/** Space between an icon and its name in the lists that follow the person's style. */
internal val RowGap = 22.dp

/** On the free desktop a row is as wide as what it says: this is the air around it, and the longest that a name can be. */
internal val FreePad = 6.dp
private val FreeName = 220.dp

/**
 * List row (drawer list, favourites list, search): icon + name, generous touch target.
 * With [follow] the row takes the person's list style: icon on the left and the name next to it, as in the
 * reference, or mirrored; the row rhythm comes from the spacing setting.
 * [free]: on the desktop that the person arranged, only as wide as its content. [mark] goes on that content.
 */
@Composable
internal fun AppListRow(
    entry: AppEntry,
    repo: AppRepository,
    iconSize: Dp,
    onOpen: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    showIcon: Boolean = true,
    shadow: Boolean = false,
    follow: Boolean = false,
    place: IconPlace? = null,
    free: Boolean = false,
    mark: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val list = LocalListStyle.current
    val right = follow && list.iconRight
    val vPad = if (follow) list.rowPad else if (large) 9.dp else 7.dp
    Row(
        modifier
            .then(if (free) Modifier else Modifier.fillMaxWidth())
            .onPlaced { coords[0] = it }
            .lrPressable(role = Role.Button, onLongClick = { onLongPress(entry) }, onClick = { onOpen(entry, coords[0]?.toRect()) })
            .then(if (free) Modifier.padding(FreePad) else Modifier.padding(horizontal = LrSpacing.l, vertical = vPad))
            .then(mark),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (right) Arrangement.End else Arrangement.Start,
    ) {
        if (right) trailing?.invoke()
        if (showIcon && !right) {
            AppIconImage(entry, repo, iconSize, place = place)
            Spacer(Modifier.width(if (follow) RowGap else 14.dp))
        }
        val style = if (follow || large) rowStyle() else Lr.type.body.copy(fontSize = Lr.type.body.fontSize * 1.08f)
        LrText(
            entry.label,
            style = if (shadow) style.copy(shadow = LabelShadow) else style,
            maxLines = 1,
            textAlign = if (right) TextAlign.End else null,
            modifier = if (free) Modifier.widthIn(max = FreeName) else Modifier.weight(1f),
        )
        if (showIcon && right) {
            Spacer(Modifier.width(RowGap))
            AppIconImage(entry, repo, iconSize, place = place)
        }
        if (!right) trailing?.invoke()
    }
}

/** Folder plate with up to four miniature icons, same footprint as one icon. */
@Composable
internal fun FolderPlate(apps: List<AppEntry>, repo: AppRepository, size: Dp) {
    val shape = LocalIconShape.current
    val mini = (size - size * 0.28f) / 2
    Box(
        Modifier.size(size).clip(shapeFor(shape, size)).background(Lr.colors.surface.copy(alpha = 0.82f)).padding(size * 0.1f),
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(size * 0.06f)) {
            apps.take(4).chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.06f)) {
                    pair.forEach { AppIconImage(it, repo, mini) }
                    if (pair.size == 1) Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

@Composable
internal fun FolderTile(
    name: String, apps: List<AppEntry>, repo: AppRepository, iconSize: Dp, showLabel: Boolean,
    onOpen: () -> Unit, onLongPress: () -> Unit, modifier: Modifier = Modifier, shadow: Boolean = false,
) {
    Column(
        modifier.lrPressable(role = Role.Button, onLongClick = onLongPress, onClick = onOpen).padding(vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FolderPlate(apps, repo, iconSize)
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            LrText(
                name, style = if (shadow) Lr.type.caption.copy(shadow = LabelShadow) else Lr.type.caption, maxLines = 1,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
internal fun FolderRow(
    name: String, apps: List<AppEntry>, repo: AppRepository, iconSize: Dp, onOpen: () -> Unit, onLongPress: () -> Unit,
    large: Boolean, showIcon: Boolean, shadow: Boolean, follow: Boolean = false, free: Boolean = false, mark: Modifier = Modifier,
) {
    val list = LocalListStyle.current
    val right = follow && list.iconRight
    Row(
        Modifier
            .then(if (free) Modifier else Modifier.fillMaxWidth())
            .lrPressable(role = Role.Button, onLongClick = onLongPress, onClick = onOpen)
            .then(if (free) Modifier.padding(FreePad) else Modifier.padding(horizontal = LrSpacing.l, vertical = if (follow) list.rowPad else if (large) 9.dp else 7.dp))
            .then(mark),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = if (follow || large) rowStyle() else Lr.type.body
        val count = @Composable { LrText("${apps.size}", style = Lr.type.caption.copy(shadow = if (shadow) LabelShadow else null), color = Lr.colors.textTertiary) }
        if (right) {
            count()
            Spacer(Modifier.width(10.dp))
            LrText(name, style = if (shadow) style.copy(shadow = LabelShadow) else style, maxLines = 1, textAlign = TextAlign.End, modifier = if (free) Modifier.widthIn(max = FreeName) else Modifier.weight(1f))
            if (showIcon) {
                Spacer(Modifier.width(RowGap))
                FolderPlate(apps, repo, iconSize)
            }
        } else {
            if (showIcon) {
                FolderPlate(apps, repo, iconSize)
                Spacer(Modifier.width(RowGap))
            }
            LrText(name, style = if (shadow) style.copy(shadow = LabelShadow) else style, maxLines = 1, modifier = if (free) Modifier.widthIn(max = FreeName) else Modifier.weight(1f))
            if (free) Spacer(Modifier.width(10.dp))
            count()
        }
    }
}

/** Continuous setting with a value readout; drag or tap anywhere on the track. */
@Composable
internal fun LrSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, format: (Float) -> String, modifier: Modifier = Modifier) {
    val accent = Lr.colors.accent
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val span = range.endInclusive - range.start
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            Modifier
                .weight(1f)
                .height(32.dp)
                .pointerInput(range) {
                    detectTapGestures { p -> change((range.start + p.x / size.width * span).coerceIn(range)) }
                }
                .pointerInput(range) {
                    // by position, not by adding up steps: with a value that is rounded, small steps would never get anywhere
                    detectHorizontalDragGestures { ch, _ ->
                        ch.consume()
                        change((range.start + ch.position.x / size.width * span).coerceIn(range))
                    }
                }
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(current, range, 19)
                    setProgress { v -> change(v.coerceIn(range)); true }
                },
        ) {
            val y = size.height / 2
            val x = (value - range.start) / span * size.width
            drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(accent, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, 9.dp.toPx(), Offset(x, y))
        }
        Spacer(Modifier.width(LrSpacing.s))
        LrText(format(value), style = Lr.type.numeric, modifier = Modifier.width(52.dp), textAlign = TextAlign.End)
    }
}

internal fun pct(v: Float) = String.format(Locale.ROOT, "%d %%", (v * 100).toInt())

internal fun LayoutCoordinates.toRect(): Rect? {
    if (!isAttached) return null
    val b = boundsInWindow()
    return Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
}
