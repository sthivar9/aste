package com.example.aste.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Shared GPU-friendly motion tokens (durations, easing curves, spring specs, and
 * tactile press feedback) for consistent 60/120fps animations across the app.
 */
object MotionTokens {
    // Durations (ms)
    const val DurationQuick = 140
    const val DurationExit = 150
    const val DurationDialogEnter = 180
    const val DurationDialogExit = 140
    const val DurationHudEnter = 220
    const val DurationScreenEnter = 320
    const val DurationScreenExit = 240
    const val DurationStaggerItem = 260
    const val DurationCountUp = 450
    const val DurationPulseHalfCycle = 750

    // Easing curves
    val StandardEasing = FastOutSlowInEasing
    val EaseOutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

    // Spring specs (zero-bounce snappy & smooth)
    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> smoothSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Zero-recomposition tactile press feedback scaling down to [pressedScale] exclusively
 * inside [graphicsLayer] during the draw phase.
 *
 * Pass the same [interactionSource] to your `.clickable(interactionSource = ...)` modifier
 * so ripple indication and scale animation stay perfectly synchronized.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = MotionTokens.snappySpring(),
        label = "pressScale"
    )
    graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Staggered fade + subtle upward slide reveal reading animation state strictly inside
 * [graphicsLayer] so children are never recomposed per frame.
 */
@Composable
fun StaggeredSlideReveal(
    visible: Boolean,
    delayMillis: Int,
    durationMillis: Int = MotionTokens.DurationStaggerItem,
    offsetDp: Float = 16f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progressState = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = durationMillis,
            delayMillis = delayMillis,
            easing = MotionTokens.EaseOutCubic
        ),
        label = "staggerReveal_$delayMillis"
    )
    Box(
        modifier = modifier.graphicsLayer {
            val p = progressState.value
            alpha = p
            translationY = (1f - p) * offsetDp.dp.toPx()
        }
    ) {
        content()
    }
}

/**
 * Convenience helper to remember a [MutableInteractionSource] for tactile buttons.
 */
@Composable
fun rememberPressInteractionSource(): MutableInteractionSource = remember { MutableInteractionSource() }
