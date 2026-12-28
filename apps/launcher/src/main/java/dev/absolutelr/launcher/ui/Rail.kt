package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import dev.absolutelr.design.Lr
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.RailMath
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Distance between letters when there is room: the same as in the reference. */
private val IdealPitch = 19.dp
internal val RailWidth = 46.dp
/** Up from the lower edge of the screen: the middle of the rail within reach of the thumb. It ends at nine tenths, like the reference. */
internal const val RailRise = 0.105f
internal fun railHeight(letters: Int, screenHeight: Dp): Dp = min(IdealPitch * (letters + 1), screenHeight * 0.60f)
/** The letters go over the whitest part of the disk: they carry their own dark with them. */
private val InkShadow = Shadow(Color.Black, Offset.Zero, 7f)
/** From the edge of the screen to the middle of the letters. */
private val RailCentre = 27.dp

/**
 * The alphabet, in the same place on home and in the app box: a star that goes home, and one mark per letter that has apps.
 * Touching or sliding takes the list there; the letters open up around the finger so that it does not cover them.
 *
 * One drawing, not thirty texts: sliding a finger over it only repeats the drawing, without composing or measuring anything.
 */
@Composable
internal fun BoxScope.AlphabetRail(
    letters: List<Char>,
    hand: Hand,
    wave: Boolean,
    screenHeight: Dp,
    onStar: () -> Unit,
    onLetter: (Char) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Screenshots only: draws it as if a finger were on this mark. */
    pinned: Int = -1,
    alpha: () -> Float = { 1f },
    /** Only the rail, without its place at the edge: the free desktop puts it where the person did. */
    alone: Boolean = false,
    /** Whether the letters open up to the right: towards the middle of the screen, wherever the rail is. */
    toRight: () -> Boolean = { hand == Hand.LEFT },
    onTouch: () -> Unit = {},
) {
    val n = letters.size + 1
    val density = LocalDensity.current
    val height = railHeight(letters.size, screenHeight)
    val pitch = height / n
    val pitchPx = with(density) { pitch.toPx() }
    val right = hand == Hand.RIGHT

    val measurer = rememberTextMeasurer(cacheSize = 40)
    val style = Lr.type.label.copy(fontSize = with(density) { (pitch * 0.72f).toSp() }, lineHeight = with(density) { pitch.toSp() }, fontWeight = FontWeight.SemiBold, letterSpacing = with(density) { 0.dp.toSp() })
    val drawn = remember(letters, style) { letters.map { if (it == '#') null else measurer.measure(it.toString(), style) } }
    val star = remember { starPath() }

    val haptics = LocalHapticFeedback.current
    val feel = LocalFeel.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val open = remember { Animatable(if (pinned >= 0) 1f else 0f) }
    var finger by remember { mutableFloatStateOf(if (pinned >= 0) (pinned + 0.5f) * pitchPx else 0f) }
    var chosen by remember { mutableIntStateOf(pinned) }
    val list by rememberUpdatedState(letters)
    val star_ by rememberUpdatedState(onStar)
    val letter_ by rememberUpdatedState(onLetter)
    val release_ by rememberUpdatedState(onRelease)
    val touch_ by rememberUpdatedState(onTouch)
    val tick by rememberUpdatedState(feel.haptics)
    val rest = Lr.colors.textSecondary
    val on = Lr.colors.accent
    val shadow = InkShadow

    Box(
        modifier
            .then(if (alone) Modifier else Modifier.align(if (right) Alignment.BottomEnd else Alignment.BottomStart).offset(y = -screenHeight * RailRise))
            .width(RailWidth)
            .height(height)
            .systemGestureExclusion()
            .semantics {
                contentDescription = "Abecedario"
                customActions = listOf(CustomAccessibilityAction("Volver al inicio") { onStar(); true }) +
                    letters.map { l -> CustomAccessibilityAction(if (l == '#') "Ir a los números y símbolos" else "Ir a la letra $l") { onLetter(l); onRelease(); true } }
            }
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(n) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        touch_()
                        var last = -1
                        fun pick(y: Float) {
                            finger = y.coerceIn(0f, size.height.toFloat())
                            val i = RailMath.at(y, size.height.toFloat() / (list.size + 1), list.size + 1)
                            if (i == last || i < 0) return
                            last = i
                            chosen = i
                            if (tick) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (i == 0) star_() else list.getOrNull(i - 1)?.let { letter_(it) }
                        }
                        pick(down.position.y)
                        down.consume()
                        scope.launch { open.animateTo(1f, motion.quick()) }
                        try {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) break
                                pick(c.position.y)
                                c.consume()
                            }
                        } finally {
                            chosen = -1
                            scope.launch { open.animateTo(0f, motion.soft()) }
                            release_()
                        }
                    }
                },
            )
            // the letters open up beyond their own column: a layer of its size would cut them
            .graphicsLayer { this.alpha = alpha(); compositingStrategy = CompositingStrategy.ModulateAlpha },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val x0 = if (right) size.width - RailCentre.toPx() else RailCentre.toPx()
            val into = if (toRight()) 1f else -1f
            val p = size.height / n
            for (i in 0 until n) {
                val y = (i + 0.5f) * p
                val s = if (wave) open.value * RailMath.swell(y, finger, p) else 0f
                val here = i == chosen
                val color = lerp(rest, on, if (here) 1f else 0f)
                // the chosen one steps out of the line and grows; its neighbours only make room, so that they never overlap
                val at = Offset(x0 + into * (s * 50.dp.toPx() + (if (here && wave) open.value * 26.dp.toPx() else 0f)), y)
                val k = 1f + if (here) (if (wave) 1.3f * open.value else 0.5f) else 0.12f * s
                scale(k, k, at) {
                    val t = if (i == 0) null else drawn[i - 1]
                    when {
                        i == 0 -> {
                            val r = p * 0.40f
                            val path = Path().apply { addPath(star.scaled(r), at) }
                            drawPath(path, color, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
                        }
                        t == null -> drawCircle(color, p * 0.17f, at, style = Stroke(1.5.dp.toPx()))
                        else -> {
                            val corner = Offset(at.x - t.size.width / 2f, at.y - t.size.height / 2f)
                            drawText(t, Color.Black, corner, alpha = color.alpha * 0.75f, shadow = shadow) // twice: a dark edge all around
                            drawText(t, color, corner, shadow = shadow)
                        }
                    }
                }
            }
        }
    }
}

/** Five points, radius 1, centred. */
private fun starPath(): List<Offset> = List(10) { i ->
    val r = if (i % 2 == 0) 1f else 0.47f
    val a = Math.toRadians(-90.0 + i * 36.0)
    Offset(r * cos(a).toFloat(), r * sin(a).toFloat() + 0.05f)
}

private fun List<Offset>.scaled(r: Float): Path = Path().apply {
    forEachIndexed { i, o -> if (i == 0) moveTo(o.x * r, o.y * r) else lineTo(o.x * r, o.y * r) }
    close()
}
