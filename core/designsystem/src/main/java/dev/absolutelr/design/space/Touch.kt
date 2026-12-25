package dev.absolutelr.design.space

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch

/** What is touched gets a little light, and gives it back slowly. It only draws: nothing is measured nor composed again. */
private object Glow : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun hashCode() = 7
    override fun equals(other: Any?) = other === this

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private val light = Animatable(0f)
        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect { i ->
                    when (i) {
                        is PressInteraction.Press -> launch { light.animateTo(1f, Gravity.flick()) }
                        is PressInteraction.Release, is PressInteraction.Cancel -> launch { light.animateTo(0f, Gravity.glow()) }
                    }
                }
            }
        }
        override fun ContentDrawScope.draw() {
            if (light.value > 0.001f) drawRect(Space.Beam, alpha = 0.13f * light.value)
            drawContent()
        }
    }
}

/** Something that is touched. Holding it is another thing, and Android already answers to that with its own vibration. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.touchable(role: Role? = Role.Button, enabled: Boolean = true, said: String? = null, onHold: (() -> Unit)? = null, holdSaid: String? = null, onClick: () -> Unit): Modifier =
    combinedClickable(interactionSource = null, indication = Glow, enabled = enabled, onClickLabel = said, role = role, onLongClickLabel = holdSaid, onLongClick = onHold, onClick = onClick)

/** The vibrations of the phone, each for what it is. If the person turned them off in the phone, there are none. */
class Pulse(private val view: View) {
    private fun play(now: Int, before: Int) { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) now else before) }
    fun flip(on: Boolean) = play(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF, HapticFeedbackConstants.CLOCK_TICK)
    /** The finger goes by a step. */
    fun step() = play(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK, HapticFeedbackConstants.CLOCK_TICK)
    fun edge() = play(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE, HapticFeedbackConstants.CLOCK_TICK)
    fun no() = play(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.REJECT)
}

@Composable
fun rememberPulse(): Pulse { val v = LocalView.current; return remember(v) { Pulse(v) } }
