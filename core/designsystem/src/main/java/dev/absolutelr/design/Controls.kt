package dev.absolutelr.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- toggles

@Composable
fun LrSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    SwitchFace(checked, modifier.semantics { toggleableState = ToggleableState(checked) }.lrPressable(role = Role.Switch) { onCheckedChange(!checked) })

/** A setting that is on or off. The whole row responds: the switch alone is a small target for a thumb. */
@Composable
fun LrSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null) = LrSettingRow(
    title, modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(checked) }.lrPressable(role = Role.Switch) { onCheckedChange(!checked) }, detail,
) { SwitchFace(checked) }

@Composable
private fun SwitchFace(checked: Boolean, modifier: Modifier = Modifier) {
    val c = Lr.colors
    val track by animateColorAsState(if (checked) c.accent else c.surfaceRaised, LrMotion.quick(), label = "track")
    val knobX by animateDpAsState(if (checked) 20.dp else 2.dp, LrMotion.quick(), label = "knob")
    Box(
        modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(LrShapes.pill)
            .background(track)
            .border(1.dp, if (checked) Color.Transparent else c.outline, LrShapes.pill),
    ) {
        Box(
            Modifier
                .offset(x = knobX, y = 2.dp)
                .size(22.dp)
                .clip(LrShapes.pill)
                .background(if (checked) c.background else c.textSecondary),
        )
    }
}

/** Two to four mutually exclusive options. */
@Composable
fun <T> LrSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Lr.colors
    Row(
        modifier
            .clip(LrShapes.pill)
            .background(c.surfaceRaised)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val bg by animateColorAsState(if (on) c.textPrimary else Color.Transparent, LrMotion.quick(), label = "seg")
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .widthIn(min = 56.dp)
                    .clip(LrShapes.pill)
                    .background(bg)
                    .lrPressable(role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = LrSpacing.m),
                contentAlignment = Alignment.Center,
            ) {
                LrText(label, style = Lr.type.label, color = if (on) c.background else c.textSecondary, maxLines = 1)
            }
        }
    }
}

/** A settings row: title, optional detail, trailing control. */
@Composable
fun LrSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = LrSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = LrSpacing.m)) {
            LrText(title, style = Lr.type.body)
            if (detail != null) LrText(detail, style = Lr.type.caption, color = Lr.colors.textTertiary)
        }
        trailing()
    }
}

// ---------------------------------------------------------------- sheet

/**
 * Bottom sheet: graphite scrim, titanium panel that slides up ~200 ms.
 * Tapping the scrim or Back dismisses it.
 */
@Composable
fun LrSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Lr.colors.scrim.copy(alpha = 0.72f))
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(LrMotion.panel()) { it / 3 } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(160)) { it / 3 } + fadeOut(tween(120)),
        ) {
            Column(
                modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(LrSpacing.m)
                    .clip(LrShapes.large)
                    .background(Lr.colors.surface)
                    .border(1.dp, Lr.colors.outline, LrShapes.large)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(LrSpacing.l),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 32.dp, height = 4.dp)
                        .background(Lr.colors.outline, LrShapes.pill),
                )
                Spacer(Modifier.height(LrSpacing.m))
                content()
            }
        }
    }
}

/** One tappable action row inside a sheet. */
@Composable
fun LrActionRow(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: LrTone = LrTone.Neutral,
) {
    val color = if (tone == LrTone.Neutral) Lr.colors.textPrimary else tone.color()
    Row(
        modifier
            .fillMaxWidth()
            .clip(LrShapes.medium)
            .lrPressable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = LrSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(36.dp).clip(LrShapes.small).background(Lr.colors.surfaceRaised),
                contentAlignment = Alignment.Center,
            ) { LrIcon(icon, tint = color, size = 20.dp) }
            Spacer(Modifier.width(LrSpacing.m))
        }
        LrText(label, style = Lr.type.body, color = color, modifier = Modifier.weight(1f), maxLines = 1)
    }
}

// ---------------------------------------------------------------- data viz

/**
 * Circular gauge for a real 0–1 value. The arc starts at 135° and sweeps 270°,
 * leaving the bottom open for the label.
 */
@Composable
fun LrRing(
    fraction: Float?,
    label: String,
    caption: String,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    color: Color = Lr.colors.textPrimary,
    icon: ImageVector? = null,
) {
    val animated by animateFloatAsState((fraction ?: 0f).coerceIn(0f, 1f), tween(600), label = "ring")
    val track = Lr.colors.surfaceRaised
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 6.dp.toPx()
                val inset = w / 2
                val arcSize = Size(this.size.width - w, this.size.height - w)
                drawArc(track, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
                if (fraction != null && animated > 0.001f) {
                    drawArc(color, 135f, 270f * animated, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (icon != null) LrIcon(icon, tint = Lr.colors.textTertiary, size = 16.dp)
                LrText(label, style = Lr.type.headline, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
        Spacer(Modifier.height(LrSpacing.xs))
        LrText(caption, style = Lr.type.caption, color = Lr.colors.textSecondary, maxLines = 1)
    }
}

/** Placeholder block shown while real data loads. Static (no shimmer): costs nothing to draw. */
@Composable
fun LrSkeleton(modifier: Modifier = Modifier, height: Dp = 16.dp, shape: RoundedCornerShape = LrShapes.small) {
    Box(modifier.height(height).clip(shape).background(Lr.colors.surfaceRaised))
}

/** Round icon-only button. */
@Composable
fun LrIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Lr.colors.textSecondary,
) {
    Box(
        modifier
            .size(44.dp)
            .clip(LrShapes.pill)
            .lrPressable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LrIcon(icon, tint = tint, size = 22.dp, contentDescription = contentDescription) }
}

/** Card header with a small leading icon: the same rhythm in every LR panel. */
@Composable
fun LrCardHeader(title: String, icon: ImageVector, modifier: Modifier = Modifier, trailing: @Composable BoxScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(bottom = LrSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        LrIcon(icon, tint = Lr.colors.textTertiary, size = 18.dp)
        Spacer(Modifier.width(LrSpacing.s))
        LrText(title.uppercase(), style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.weight(1f))
        Box(content = trailing)
    }
}


/**
 * Value + trend for a short history of real samples. Shows the latest value large,
 * the line, and the observed min–max of the window so the line has a scale.
 */
@Composable
fun LrTrend(
    title: String,
    value: String,
    samples: List<Float>,
    unit: String,
    modifier: Modifier = Modifier,
    color: Color = Lr.colors.accent,
    format: (Float) -> String = { String.format(java.util.Locale.getDefault(), "%.0f", it) },
) {
    val finite = samples.filter { it.isFinite() }
    Column(modifier.fillMaxWidth().padding(vertical = LrSpacing.s)) {
        Row(verticalAlignment = Alignment.Bottom) {
            LrText(title, style = Lr.type.body, color = Lr.colors.textSecondary, modifier = Modifier.weight(1f))
            LrText(value, style = Lr.type.numeric)
        }
        Spacer(Modifier.height(LrSpacing.s))
        if (finite.size >= 2) {
            LrSparkline(samples, color = color)
            Spacer(Modifier.height(LrSpacing.xs))
            LrText(
                "mín ${format(finite.min())} · máx ${format(finite.max())} $unit · ${finite.size} muestras",
                style = Lr.type.caption,
                color = Lr.colors.textTertiary,
            )
        } else {
            LrSkeleton(Modifier.fillMaxWidth(), height = 36.dp)
            Spacer(Modifier.height(LrSpacing.xs))
            LrText("Juntando muestras…", style = Lr.type.caption, color = Lr.colors.textTertiary)
        }
    }
}
