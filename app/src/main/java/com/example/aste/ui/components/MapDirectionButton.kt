package com.example.aste.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val DirectionAccentGreen = Color(0xFF00E676)
private val CompassNorthRed = Color(0xFFEF5350)

private enum class DirectionIconState {
    NORTH_UP,
    FOLLOW_TRAVEL,
    FOLLOW_COMPASS
}

/**
 * Floating map button that shows the current compass bearing and aligns the map
 * to the user's or route's travel direction (course-up) vs North-up.
 */
@Composable
fun MapDirectionButton(
    bearingDegrees: Double,
    isAlignedToTravelDirection: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(10.dp),
    backgroundModifier: Modifier? = null,
    borderColor: Color? = null,
    iconColor: Color? = null,
    inactiveIconColor: Color? = null,
    activeFillColor: Color? = null,
    shadowColor: Color = Color.Black,
    monochrome: Boolean = false,
    isCompassHeading: Boolean = false
) {
    val fallbackBgColor by animateColorAsState(
        targetValue = if (isAlignedToTravelDirection) {
            Color(0xFF14241C).copy(alpha = 0.92f)
        } else {
            Color(0xFF181B28).copy(alpha = 0.88f)
        },
        animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapDirectionFallbackBg"
    )
    val animatedActiveFill by animateColorAsState(
        targetValue = if (monochrome && isAlignedToTravelDirection && activeFillColor != null) {
            activeFillColor
        } else {
            Color.Transparent
        },
        animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapDirectionFillColor"
    )
    val resolvedBgModifier = backgroundModifier ?: Modifier.background(fallbackBgColor)
    val resolvedBorderColor = borderColor ?: if (isAlignedToTravelDirection) {
        DirectionAccentGreen.copy(alpha = 0.85f)
    } else {
        Color.White.copy(alpha = 0.18f)
    }
    val resolvedBorderWidth = if (!monochrome && isAlignedToTravelDirection) 1.5.dp else 1.dp
    val primaryColor = iconColor ?: if (isAlignedToTravelDirection) DirectionAccentGreen else Color.White.copy(alpha = 0.85f)
    val secondaryColor = inactiveIconColor ?: Color.White.copy(alpha = 0.55f)
    val description = when {
        isAlignedToTravelDirection && isCompassHeading -> "Compass heading locked — tap for north up"
        isAlignedToTravelDirection -> "Travel direction locked — tap for north up"
        else -> "Align map to heading"
    }
    val iconState = when {
        isAlignedToTravelDirection && isCompassHeading -> DirectionIconState.FOLLOW_COMPASS
        isAlignedToTravelDirection -> DirectionIconState.FOLLOW_TRAVEL
        else -> DirectionIconState.NORTH_UP
    }

    val interactionSource = rememberPressInteractionSource()
    Box(
        modifier = modifier
            .size(size)
            .pressScale(interactionSource)
            .then(
                if (monochrome) Modifier
                else Modifier.shadow(elevation = 8.dp, shape = shape, spotColor = shadowColor)
            )
            .clip(shape)
            .then(resolvedBgModifier)
            .background(animatedActiveFill)
            .border(
                width = resolvedBorderWidth,
                color = resolvedBorderColor,
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val iconEffects = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val iconSpatial = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = iconState,
            transitionSpec = {
                (fadeIn(iconEffects) + scaleIn(initialScale = 0.85f, animationSpec = iconSpatial)) togetherWith
                    (fadeOut(iconEffects) + scaleOut(targetScale = 0.85f, animationSpec = iconSpatial))
            },
            label = "mapDirectionIcon"
        ) { currentState ->
            Canvas(modifier = Modifier.size(size * 0.52f)) {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f
                val cy = h / 2f

                when (currentState) {
                    DirectionIconState.FOLLOW_TRAVEL,
                    DirectionIconState.FOLLOW_COMPASS -> {
                        // Crisp filled arrow for GPS travel direction; outlined arrow for device compass heading
                        val arrow = Path().apply {
                            moveTo(cx, h * 0.08f)
                            lineTo(w * 0.82f, h * 0.86f)
                            lineTo(cx, h * 0.66f)
                            lineTo(w * 0.18f, h * 0.86f)
                            close()
                        }
                        if (currentState == DirectionIconState.FOLLOW_COMPASS) {
                            drawPath(path = arrow, color = primaryColor, style = Stroke(width = w * 0.09f))
                        } else {
                            drawPath(path = arrow, color = primaryColor)
                        }
                    }
                    DirectionIconState.NORTH_UP -> {
                        // Compass needle rotating with map bearing
                        rotate(degrees = (-bearingDegrees).toFloat()) {
                            val northHalf = Path().apply {
                                moveTo(cx, h * 0.08f)
                                lineTo(w * 0.72f, cy)
                                lineTo(w * 0.28f, cy)
                                close()
                            }
                            val southHalf = Path().apply {
                                moveTo(cx, h * 0.92f)
                                lineTo(w * 0.72f, cy)
                                lineTo(w * 0.28f, cy)
                                close()
                            }
                            if (monochrome) {
                                val stroke = Stroke(width = w * 0.08f)
                                drawPath(path = southHalf, color = secondaryColor, style = stroke)
                                drawPath(path = northHalf, color = primaryColor, style = stroke)
                            } else {
                                drawPath(path = northHalf, color = CompassNorthRed)
                                drawPath(path = southHalf, color = Color.White.copy(alpha = 0.85f))
                            }
                        }
                    }
                }
            }
        }
    }
}
