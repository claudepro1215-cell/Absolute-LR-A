package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.IconShape
import androidx.compose.foundation.shape.RoundedCornerShape

internal val LabelShadow = Shadow(color = Color(0x99000000), offset = Offset(0f, 1f), blurRadius = 6f)

/** Same silhouette the icon shaper uses (30 % corners), for folder plates and placeholders. */
internal fun lrIconShape(size: Dp) = RoundedCornerShape(size * 0.30f)

@Composable
internal fun AppIconImage(entry: AppEntry, repo: AppRepository, size: Dp, shape: IconShape, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by produceState(initialValue = repo.cachedIcon(entry, px, shape), entry.key, px, shape) {
        if (value == null) value = repo.icon(entry, px, shape)
    }
    Box(modifier.size(size)) {
        val b = bitmap
        if (b != null) {
            Image(bitmap = b, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            // Placeholder in the final silhouette: no layout jump when the icon arrives.
            Box(Modifier.fillMaxSize().clip(lrIconShape(size)).background(Lr.colors.surfaceRaised.copy(alpha = 0.6f)))
        }
    }
}

/** Icon + optional label. Reports its on-screen bounds for the clip-reveal launch animation. */
@Composable
internal fun AppTile(
    entry: AppEntry,
    repo: AppRepository,
    iconSize: Dp,
    shape: IconShape,
    showLabel: Boolean,
    labelShadow: Boolean,
    onOpen: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Column(
        modifier = modifier
            .lrPressable(
                role = Role.Button,
                onLongClick = { onLongPress(entry) },
                onClick = { onOpen(entry, coords[0]?.toRect()) },
            )
            .padding(vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconImage(entry, repo, iconSize, shape, Modifier.onPlaced { coords[0] = it })
        if (showLabel) {
            Spacer(Modifier.height(LrSpacing.xs + LrSpacing.xxs))
            LrText(
                entry.label,
                style = if (labelShadow) Lr.type.caption.copy(shadow = LabelShadow) else Lr.type.caption,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = LrSpacing.xxs),
            )
        }
    }
}

/** Folder: a frosted plate with up to four miniature icons, same footprint as an app icon. */
@Composable
internal fun FolderTile(
    name: String,
    apps: List<AppEntry>,
    repo: AppRepository,
    iconSize: Dp,
    shape: IconShape,
    showLabel: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .lrPressable(role = Role.Button, onLongClick = onLongPress, onClick = onOpen)
            .padding(vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val mini = (iconSize - 14.dp) / 2
        Box(
            Modifier
                .size(iconSize)
                .clip(lrIconShape(iconSize))
                .background(Lr.colors.surface.copy(alpha = 0.78f))
                .padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                apps.take(4).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { AppIconImage(it, repo, mini, shape) }
                        if (pair.size == 1) Spacer(Modifier.size(mini))
                    }
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(LrSpacing.xs + LrSpacing.xxs))
            LrText(
                name,
                style = Lr.type.caption.copy(shadow = LabelShadow),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = LrSpacing.xxs),
            )
        }
    }
}

internal fun LayoutCoordinates.toRect(): Rect? {
    if (!isAttached) return null
    val b = boundsInWindow()
    return Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
}
