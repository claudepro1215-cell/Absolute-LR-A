package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/**
 * LR Center and LR Gaming entry points: two cards side by side under the clock, equal width.
 * Each carries its own reference: Center is charcoal with the teal hexagon and soft, rounded corners;
 * Gaming is deep navy with the shield, cut corners and the violet→orange sweep as a hairline at its base.
 * Visual only for now: a tap plays each identity's interaction and nothing is launched.
 */
@Composable
internal fun EcosystemCards(modifier: Modifier = Modifier, interactive: Boolean = true) {
    Row(modifier.fillMaxWidth().height(CardHeight), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CenterCard(interactive, Modifier.weight(1f))
        GamingCard(interactive, Modifier.weight(1f))
    }
}

private val CardHeight = 76.dp

/** Press → 0.97 with a quick spring, release → back softly. Shared so both cards feel equally solid. */
@Composable
private fun Modifier.cardPress(interactive: Boolean, press: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, onTap: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val haptics = LocalHapticFeedback.current
    return this
        .graphicsLayer { scaleX = press.value; scaleY = press.value }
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
                    onTap()
                },
            )
        }
}

@Composable
private fun CenterCard(interactive: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val turn = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .fillMaxHeight()
            .cardPress(interactive, press) {
                if (!motion.reduced) scope.launch {
                    turn.snapTo(0f)
                    turn.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                    turn.snapTo(0f)
                }
            }
            .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .drawBehind {
                // charcoal ground, a little lighter behind the mark (as in the reference)
                drawRect(LrCenterPalette.Ground)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFF262626), Color(0x00262626)), center = Offset(42.dp.toPx(), size.height / 2), radius = size.height * 1.3f),
                    radius = size.height * 1.3f, center = Offset(42.dp.toPx(), size.height / 2),
                )
            }
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CenterMark(Modifier.size(44.dp), turn = turn.value)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LrText("LR Center", style = Lr.type.label.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = LrCenterPalette.ColdWhite, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            LrText("Control", style = Lr.type.caption.copy(fontSize = 11.sp, letterSpacing = 0.6.sp), color = LrCenterPalette.Teal, maxLines = 1)
        }
    }
}

/** Cut corners top-left and bottom-right, echoing the shield's chamfers; small rounding on the other two. */
private val GamingShape = CutCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 4.dp)

@Composable
private fun GamingCard(interactive: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val advance = remember { Animatable(0f) }
    val sweep = remember { Animatable(-1f) }
    val press = remember { Animatable(1f) }
    val edge = remember { Brush.horizontalGradient(*dev.absolutelr.design.LrGamingSweep.toTypedArray()) }
    Row(
        modifier
            .fillMaxHeight()
            .cardPress(interactive, press) {
                if (motion.reduced) return@cardPress
                scope.launch {
                    advance.animateTo(1f, tween(120, easing = LinearEasing))
                    advance.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 650f))
                }
                scope.launch {
                    sweep.snapTo(0f)
                    sweep.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                    sweep.snapTo(-1f)
                }
            }
            .shadow(14.dp, GamingShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(GamingShape)
            .drawBehind {
                // deep navy ground, lifted toward the mark (as in the reference)
                drawRect(LrGamingPalette.Ground)
                val c = Offset(40.dp.toPx(), size.height / 2)
                drawCircle(Brush.radialGradient(listOf(LrGamingPalette.Navy, Color(0x000C0A4A)), center = c, radius = size.height * 1.4f), size.height * 1.4f, c)
                // the reference's sweep as a hairline along the base: colour from the logo, not a glow
                val h = 2.dp.toPx()
                drawRect(edge, topLeft = Offset(0f, size.height - h), size = Size(size.width, h), alpha = 0.85f)
                if (sweep.value >= 0f) {
                    val x = size.width * sweep.value
                    val w = size.width * 0.35f
                    drawRect(
                        Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0x8CFFF3EA), Color(0x00FFFFFF)), startX = x - w / 2, endX = x + w / 2),
                        topLeft = Offset(x - w / 2, size.height - h), size = Size(w, h),
                    )
                }
            }
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GamingMark(Modifier.size(42.dp), advance = advance.value)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LrText("LR Gaming", style = Lr.type.label.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = LrGamingPalette.Warm, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            LrText("Rendimiento", style = Lr.type.caption.copy(fontSize = 11.sp, letterSpacing = 0.6.sp), color = LrGamingPalette.Orange, maxLines = 1)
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
