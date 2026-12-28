package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.AbsoluteMark
import dev.absolutelr.design.LocalLrColors
import dev.absolutelr.design.LocalLrContentColor
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.R
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.LrApp
import dev.absolutelr.launcher.data.LrAppState
import dev.absolutelr.launcher.data.LrSlot

private fun LrSlot.note(): String? = when (state) { LrAppState.Missing -> "No instalada"; LrAppState.Off -> "Desactivada"; else -> null }
/** Held down, the same menu as any other app: its own shortcuts (LR Settings, RAM…) first. */
private fun LrSlot.menu(open: (AppEntry) -> Unit): (() -> Unit)? = (state as? LrAppState.Ready)?.entry?.let { e -> { open(e) } }
private fun LrSlot.spoken(): String = when (state) { LrAppState.Missing -> "$label, no instalada"; LrAppState.Off -> "$label, desactivada"; else -> "Abrir $label" }

/**
 * The icon of an LR app. Installed, it is the one that the app itself declares, so it can never be out of date. Otherwise, the
 * one of its latest build (copied from its ic_mark and ic_ground), dimmed.
 */
@Composable
internal fun LrAppIcon(slot: LrSlot, repo: AppRepository, size: Dp) {
    val s = slot.state
    if (s is LrAppState.Ready) { AppIconImage(s.entry, repo, size); return }
    val absent = s == LrAppState.Missing || s == LrAppState.Off
    val filter = remember(absent) { if (absent) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.15f) }) else null }
    val (ground, mark) = when (slot.app) {
        LrApp.GAMING -> R.drawable.lr_gaming_ground to R.drawable.lr_gaming_mark
        LrApp.OPTIMIZER -> R.drawable.lr_optimizer_ground to R.drawable.lr_optimizer_mark
    }
    Box(
        Modifier.size(size).graphicsLayer { alpha = if (absent) 0.55f else 1f }.clip(shapeFor(LocalIconShape.current, size)),
        contentAlignment = Alignment.Center,
    ) {
        // the platform shows the middle 72 of the 108 units of an adaptive icon
        listOf(ground, mark).forEach { Image(painterResource(it), null, Modifier.requiredSize(size * 1.5f), colorFilter = filter) }
    }
}

/** LR Gaming and LR Optimizer side by side, below the clock. They open the apps; if one cannot be opened, they say why. */
@Composable
internal fun LrCards(slots: List<LrSlot>, repo: AppRepository, onOpen: (LrSlot, Rect?) -> Unit, onMenu: (AppEntry) -> Unit, modifier: Modifier = Modifier, mark: (LrSlot) -> Modifier = { Modifier }) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        slots.forEach { LrCardAlone(it, repo, onOpen, onMenu, Modifier.weight(1f).then(mark(it))) }
    }
}

/** One of the two, with the colours that both have. */
@Composable
internal fun LrCardAlone(slot: LrSlot, repo: AppRepository, onOpen: (LrSlot, Rect?) -> Unit, onMenu: (AppEntry) -> Unit, modifier: Modifier) {
    val colors = LocalCardColors.current
    CompositionLocalProvider(LocalLrColors provides colors, LocalLrContentColor provides colors.textPrimary) { LrCard(slot, repo, onOpen, onMenu, modifier) }
}

private val CardShape = RoundedCornerShape(19.dp)

@Composable
private fun LrCard(slot: LrSlot, repo: AppRepository, onOpen: (LrSlot, Rect?) -> Unit, onMenu: (AppEntry) -> Unit, modifier: Modifier) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val solid = LocalFeel.current.solid
    val surface = Lr.colors.surface
    val light = Lr.colors.accent
    val note = slot.note()
    Row(
        modifier
            .onPlaced { coords[0] = it }
            .lrPressable(role = Role.Button, onLongClick = slot.menu(onMenu)) { onOpen(slot, coords[0]?.toRect()) }
            .semantics(mergeDescendants = true) { contentDescription = slot.spoken() }
            .clip(CardShape)
            .drawBehind {
                drawRect(surface.copy(alpha = if (solid) 1f else 0.62f))
                // light grazing the upper edge, brightest over the icon: the same light as the ring of the hole
                drawRect(Brush.horizontalGradient(0f to light.copy(alpha = 0f), 0.2f to light.copy(alpha = if (note == null) 0.55f else 0.18f), 1f to light.copy(alpha = 0f)), Offset.Zero, Size(size.width, 1.dp.toPx()))
            }
            .heightIn(min = 56.dp)
            .padding(start = 9.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrAppIcon(slot, repo, 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val name = Lr.type.body.copy(fontWeight = FontWeight.Medium)
            FitLine(slot.label, name.copy(color = if (note == null) Lr.colors.textPrimary else Lr.colors.textSecondary), slot.label, align = Alignment.CenterStart)
            if (note != null) LrText(note, style = Lr.type.caption, color = Lr.colors.warning, maxLines = 1)
        }
    }
}

/** The same two, as rows of the list of favourites. */
@Composable
internal fun LrRows(slots: List<LrSlot>, repo: AppRepository, iconSize: Dp, showIcon: Boolean, onOpen: (LrSlot, Rect?) -> Unit, onMenu: (AppEntry) -> Unit, free: Boolean = false, mark: (LrSlot) -> Modifier = { Modifier }) {
    val list = LocalListStyle.current
    slots.forEach { slot ->
        val coords = remember(slot.app) { arrayOfNulls<LayoutCoordinates>(1) }
        Row(
            Modifier
                .then(if (free) Modifier else Modifier.fillMaxWidth())
                .onPlaced { coords[0] = it }
                .lrPressable(role = Role.Button, onLongClick = slot.menu(onMenu)) { onOpen(slot, coords[0]?.toRect()) }
                .semantics(mergeDescendants = true) { contentDescription = slot.spoken() }
                .then(if (free) Modifier.padding(FreePad) else Modifier.padding(horizontal = 16.dp, vertical = list.rowPad))
                .then(mark(slot)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val name = @Composable {
                Column(if (free) Modifier else Modifier.weight(1f), horizontalAlignment = if (list.iconRight) Alignment.End else Alignment.Start) {
                    LrText(slot.label, style = rowStyle().copy(shadow = LabelShadow), maxLines = 1)
                    slot.note()?.let { LrText(it, style = Lr.type.caption.copy(shadow = LabelShadow), color = Lr.colors.warning, maxLines = 1) }
                }
            }
            if (list.iconRight) name()
            if (showIcon) {
                if (list.iconRight) Spacer(Modifier.width(RowGap))
                LrAppIcon(slot, repo, iconSize)
                if (!list.iconRight) Spacer(Modifier.width(RowGap))
            }
            if (!list.iconRight) name()
        }
    }
}

/** Process-wide: the start-up animation plays once per cold start, never on returning home. */
private var introPlayed = false

/**
 * Start-up without the live hole behind (with it, the hole itself is the entrance): the mark draws itself, then the
 * curtain fades into home. ~1.1 s, skipped with reduced motion.
 */
@Composable
internal fun LauncherIntro(enabled: Boolean) {
    var visible by remember { mutableStateOf(!introPlayed && enabled) }
    LaunchedEffect(Unit) { introPlayed = true }
    if (!visible) return
    val reveal = remember { Animatable(0f) }
    val curtain = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
        curtain.animateTo(0f, tween(320, easing = LinearEasing))
        visible = false
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = curtain.value }
            .background(Space.Void),
        contentAlignment = Alignment.Center,
    ) {
        AbsoluteMark(
            Modifier
                .size(168.dp)
                .graphicsLayer {
                    val s = 0.94f + 0.06f * reveal.value
                    scaleX = s
                    scaleY = s
                },
            reveal = reveal.value,
        )
        LrText(
            "ABSOLUTE LR",
            style = Lr.type.label.copy(fontSize = 12.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Light),
            color = Color(0xFFEAF3F8).copy(alpha = ((reveal.value - 0.5f) * 2f).coerceIn(0f, 0.8f)),
            modifier = Modifier.align(Alignment.Center).padding(top = 230.dp),
        )
    }
}
