package dev.absolutelr.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- text

@Composable
fun LrText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Lr.type.body,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
) {
    val resolved = color.orIfUnspecified(style.color.orIfUnspecified(LocalLrContentColor.current))
    var s = style.copy(color = resolved)
    if (textAlign != null) s = s.copy(textAlign = textAlign)
    BasicText(text = text, modifier = modifier, style = s, maxLines = maxLines, overflow = overflow)
}

// ---------------------------------------------------------------- interaction

/**
 * LR press feedback: a short spring scale instead of a ripple. Cheaper to draw
 * (one layer property) and consistent across every LR surface.
 * Long press gets the platform haptic tick from combinedClickable.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.lrPressable(
    enabled: Boolean = true,
    role: Role? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) LrMotion.PRESS_SCALE else 1f,
        animationSpec = LrMotion.quick(),
        label = "lrPress",
    )
    // combinedClickable (foundation 1.7+) already fires the long-press haptic itself.
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

// ---------------------------------------------------------------- containers

@Composable
fun LrCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(LrSpacing.l),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Lr.colors
    Column(
        modifier = modifier
            .clip(LrShapes.medium)
            .background(c.surface)
            .border(1.dp, c.outline, LrShapes.medium)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun LrSectionHeader(text: String, modifier: Modifier = Modifier) {
    LrText(
        text = text.uppercase(),
        modifier = modifier.padding(bottom = LrSpacing.s),
        style = Lr.type.caption,
        color = Lr.colors.textTertiary,
    )
}

// ---------------------------------------------------------------- buttons

enum class LrButtonStyle { Primary, Secondary, Quiet }

@Composable
fun LrButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LrButtonStyle = LrButtonStyle.Secondary,
    enabled: Boolean = true,
) {
    val c = Lr.colors
    val bg = when (style) {
        LrButtonStyle.Primary -> c.accent
        LrButtonStyle.Secondary -> c.surfaceRaised
        LrButtonStyle.Quiet -> Color.Transparent
    }
    val fg = when {
        !enabled -> c.textTertiary
        style == LrButtonStyle.Primary -> c.background
        style == LrButtonStyle.Quiet -> c.accent
        else -> c.textPrimary
    }
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(LrShapes.pill)
            .background(if (enabled) bg else c.surfaceRaised)
            .lrPressable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = LrSpacing.l),
        contentAlignment = Alignment.Center,
    ) {
        LrText(text, style = Lr.type.label, color = fg, maxLines = 1)
    }
}

// ---------------------------------------------------------------- data display

enum class LrTone { Neutral, Accent, Positive, Warning, Critical, Muted }

@Composable
fun LrTone.color(): Color = when (this) {
    LrTone.Neutral -> Lr.colors.textSecondary
    LrTone.Accent -> Lr.colors.accent
    LrTone.Positive -> Lr.colors.positive
    LrTone.Warning -> Lr.colors.warning
    LrTone.Critical -> Lr.colors.critical
    LrTone.Muted -> Lr.colors.textTertiary
}

@Composable
fun LrTag(text: String, tone: LrTone, modifier: Modifier = Modifier) {
    val color = tone.color()
    Box(
        modifier = modifier
            .clip(LrShapes.pill)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = LrSpacing.s, vertical = LrSpacing.xxs),
    ) {
        LrText(text, style = Lr.type.caption, color = color, maxLines = 1)
    }
}

/** label ............ [tag]  value */
@Composable
fun LrMetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.Unspecified,
    tag: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = LrSpacing.xs + LrSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrText(label, modifier = Modifier.weight(1f), color = Lr.colors.textSecondary, maxLines = 1)
        if (tag != null) {
            tag()
            Spacer(Modifier.width(LrSpacing.s))
        }
        LrText(value, style = Lr.type.numeric, color = valueColor, maxLines = 1)
    }
}

@Composable
fun LrProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = Lr.colors.textPrimary,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(LrShapes.pill)
            .background(Lr.colors.surfaceRaised),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(LrShapes.pill)
                .background(color),
        )
    }
}

/**
 * Minimal line chart for short metric histories. No axes on purpose:
 * the number next to it is the reading, the line is the trend.
 */
@Composable
fun LrSparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = Lr.colors.accent,
) {
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        val finite = values.filter { it.isFinite() }
        if (finite.size < 2) return@Canvas
        val lo = finite.min()
        val hi = finite.max()
        val span = (hi - lo).takeIf { it > 1e-6f } ?: 1f
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        var started = false
        values.forEachIndexed { i, v ->
            if (!v.isFinite()) return@forEachIndexed
            val x = i * stepX
            val y = size.height - ((v - lo) / span) * size.height
            if (!started) {
                path.moveTo(x, y); started = true
            } else {
                path.lineTo(x, y)
            }
        }
        drawPath(path, color, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val last = values.last()
        if (last.isFinite()) {
            drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(size.width, size.height - ((last - lo) / span) * size.height))
        }
    }
}

// ---------------------------------------------------------------- input

@Composable
fun LrSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {},
) {
    val c = Lr.colors
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(LrShapes.pill)
            .background(c.surfaceRaised)
            .border(1.dp, if (focused) c.accent.copy(alpha = 0.6f) else c.outline, LrShapes.pill)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = LrSpacing.l),
        singleLine = true,
        textStyle = Lr.type.body.copy(color = c.textPrimary),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        decorationBox = { inner ->
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                LrIcon(LrIcons.Search, tint = c.textTertiary, size = 18.dp)
                Spacer(Modifier.width(LrSpacing.s))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) LrText(placeholder, color = c.textTertiary, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    LrIcon(
                        LrIcons.Close,
                        tint = c.textSecondary,
                        size = 18.dp,
                        modifier = Modifier.lrPressable(role = Role.Button) { onValueChange("") },
                    )
                }
            }
        },
    )
}

// ---------------------------------------------------------------- icons

@Composable
fun LrIcon(
    vector: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = LocalLrContentColor.current,
    size: Dp = 24.dp,
    contentDescription: String? = null,
) {
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Stroke icons on a 24 grid, 2 px line, round caps. Drawn white, tinted at use. */
object LrIcons {
    val Search: ImageVector by lazy {
        ImageVector.Builder("lr.search", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(17f, 10.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 4f, 10.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 17f, 10.5f)
                close()
                moveTo(15.4f, 15.4f)
                lineTo(20f, 20f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder("lr.close", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }.build()
    }
}
