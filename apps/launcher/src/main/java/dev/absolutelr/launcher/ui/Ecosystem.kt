package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.AbsoluteMark
import dev.absolutelr.design.CenterMark
import dev.absolutelr.design.GamingMark
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrCenterPalette
import dev.absolutelr.design.LrGamingPalette
import dev.absolutelr.design.LrText
import kotlinx.coroutines.launch

private val ButtonWidth = 132.dp
private val ButtonHeight = 48.dp

/**
 * LR Center and LR Gaming entry points, stacked beside the clock. Two products, two treatments:
 * Center is a calm capsule (precision); Gaming is a forward-slanted blade (speed).
 * Visual only for now: a tap plays each identity's interaction, nothing is launched.
 */
@Composable
internal fun EcosystemButtons(modifier: Modifier = Modifier, interactive: Boolean = true) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End) {
        CenterButton(interactive)
        GamingButton(interactive)
    }
}

/** Calm capsule; on touch the regulation ring turns a quarter and the core settles. */
@Composable
private fun CenterButton(interactive: Boolean) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val spin = remember { Animatable(0f) }
    val core = remember { Animatable(1f) }
    val press = remember { Animatable(1f) }
    val motion = LocalMotion.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .width(ButtonWidth)
            .height(ButtonHeight)
            .graphicsLayer { scaleX = press.value; scaleY = press.value }
            .shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LrCenterPalette.Surface.copy(alpha = 0.94f), LrCenterPalette.Ground.copy(alpha = 0.94f))))
            .border(1.dp, LrCenterPalette.Mint.copy(alpha = 0.12f), shape)
            .semantics { role = Role.Button }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch { press.animateTo(0.97f, motion.quick()) }
                        tryAwaitRelease()
                        scope.launch { press.animateTo(1f, motion.soft()) }
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            if (motion.reduced) return@launch
                            spin.animateTo(spin.value + 90f, tween(520, easing = FastOutSlowInEasing))
                        }
                        scope.launch {
                            if (motion.reduced) return@launch
                            core.animateTo(0.86f, tween(140))
                            core.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 520f))
                        }
                    },
                )
            }
            .padding(start = 9.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CenterMark(Modifier.size(32.dp), spin = spin.value, core = core.value)
        Spacer(Modifier.width(10.dp))
        Column {
            LrText("LR Center", style = Lr.type.label.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = LrCenterPalette.ColdWhite)
            LrText("CONTROL", style = Lr.type.caption.copy(fontSize = 9.5.sp, letterSpacing = 1.6.sp), color = LrCenterPalette.Mint.copy(alpha = 0.72f))
        }
    }
}

/** Blade with slanted ends; on touch the chevron pushes forward and an amber glint runs along the base. */
private val BladeShape = GenericShape { size, _ ->
    val slant = size.height * 0.32f
    moveTo(slant, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - slant, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
private fun GamingButton(interactive: Boolean) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val advance = remember { Animatable(0f) }
    val glint = remember { Animatable(-1f) }
    val press = remember { Animatable(1f) }
    val motion = LocalMotion.current
    Row(
        Modifier
            .width(ButtonWidth)
            .height(ButtonHeight)
            .graphicsLayer { scaleX = press.value; scaleY = press.value }
            .shadow(10.dp, BladeShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(BladeShape)
            .background(Brush.horizontalGradient(listOf(LrGamingPalette.Ground.copy(alpha = 0.95f), LrGamingPalette.Surface.copy(alpha = 0.95f))))
            .drawWithContent {
                drawContent()
                // a hairline of warm light along the base: barely there at rest, a glint on touch
                val y = size.height - 1.5f
                drawLine(
                    Brush.horizontalGradient(listOf(Color.Transparent, LrGamingPalette.Amber.copy(alpha = 0.35f), Color.Transparent)),
                    Offset(0f, y), Offset(size.width * 0.7f, y), strokeWidth = 1.5f,
                )
                if (glint.value > -1f) {
                    val x = size.width * glint.value
                    drawLine(
                        Brush.horizontalGradient(listOf(Color.Transparent, LrGamingPalette.Amber, Color.Transparent), startX = x - 60f, endX = x + 60f),
                        Offset(x - 60f, y), Offset(x + 60f, y), strokeWidth = 2f,
                    )
                }
            }
            .semantics { role = Role.Button }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch { press.animateTo(0.97f, motion.quick()) }
                        tryAwaitRelease()
                        scope.launch { press.animateTo(1f, motion.soft()) }
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (motion.reduced) return@detectTapGestures
                        scope.launch {
                            advance.animateTo(1f, tween(110, easing = LinearEasing))
                            advance.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 700f))
                        }
                        scope.launch {
                            glint.snapTo(-0.2f)
                            glint.animateTo(1.2f, tween(420, easing = FastOutSlowInEasing))
                            glint.snapTo(-1f)
                        }
                    },
                )
            }
            .padding(start = 18.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GamingMark(Modifier.size(28.dp), advance = advance.value)
        Spacer(Modifier.width(10.dp))
        Column {
            LrText("LR Gaming", style = Lr.type.label.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp), color = Color(0xFFF6EFE8))
            LrText("RENDIMIENTO", style = Lr.type.caption.copy(fontSize = 9.5.sp, letterSpacing = 1.6.sp), color = LrGamingPalette.Amber.copy(alpha = 0.8f))
        }
    }
}

/** Process-wide: the start-up animation plays once per cold start, never on returning home. */
private var introPlayed = false

/**
 * Start-up: the black hole draws itself (photon ring, lensed light, disk) on graphite,
 * then the curtain fades into home. ~1.1 s, skipped with reduced motion.
 */
@Composable
internal fun LauncherIntro(enabled: Boolean) {
    var visible by remember { mutableStateOf(!introPlayed && enabled) }
    if (!visible) return
    val reveal = remember { Animatable(0f) }
    val curtain = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        introPlayed = true
        reveal.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
        curtain.animateTo(0f, tween(320, easing = LinearEasing))
        visible = false
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = curtain.value }
            .background(Color(0xFF080B10)),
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
