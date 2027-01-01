package com.example.aste.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Zero-recomposition tactile press feedback scaling down to [pressedScale] exclusively
 * inside [graphicsLayer] during the draw phase using Material 3 Expressive's `fastSpatialSpec()`.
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
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressScale"
    )
    graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Returns a [Shape] whose corner radius subtly morphs on press using
 * Material 3 Expressive's `fastSpatialSpec()`.
 */
@Composable
fun rememberPressMorphShape(
    interactionSource: MutableInteractionSource,
    restCornerRadius: Dp,
    pressedCornerRadius: Dp
): Shape {
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) pressedCornerRadius else restCornerRadius,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressMorphCorner"
    )
    return RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))
}

/**
 * Staggered fade + subtle upward slide reveal driven by `MaterialTheme.motionScheme`:
 * `defaultSpatialSpec()` for position and `defaultEffectsSpec()` for opacity (zero bounce),
 * read strictly inside [graphicsLayer] so children are never recomposed per frame.
 */
@Composable
fun StaggeredSlideReveal(
    visible: Boolean,
    delayMillis: Int,
    offsetDp: Float = 16f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var revealed by remember { mutableStateOf(visible && delayMillis <= 0) }
    LaunchedEffect(visible, delayMillis) {
        if (visible) {
            if (delayMillis > 0) delay(delayMillis.toLong())
            revealed = true
        } else {
            revealed = false
        }
    }
    val offsetState = animateFloatAsState(
        targetValue = if (revealed) 0f else offsetDp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "staggerOffset_$delayMillis"
    )
    val alphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "staggerAlpha_$delayMillis"
    )
    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaState.value.coerceIn(0f, 1f)
            translationY = offsetState.value.dp.toPx()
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
