package com.example.aste.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val DirectionAccentGreen = Color(0xFF00E676)
private val CompassNorthRed = Color(0xFFEF5350)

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
    shape: Shape = RoundedCornerShape(10.dp)
) {
    val bgColor = if (isAlignedToTravelDirection) {
        Color(0xFF14241C).copy(alpha = 0.92f)
    } else {
        Color(0xFF181B28).copy(alpha = 0.88f)
    }
    val borderColor = if (isAlignedToTravelDirection) {
        DirectionAccentGreen.copy(alpha = 0.85f)
    } else {
        Color.White.copy(alpha = 0.18f)
    }
    val description = if (isAlignedToTravelDirection) {
        "Travel direction locked — tap for north up"
    } else {
        "Align map to travel direction"
    }

    Box(
        modifier = modifier
            .size(size)
            .shadow(elevation = 8.dp, shape = shape, spotColor = Color.Black)
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (isAlignedToTravelDirection) 1.5.dp else 1.dp,
                color = borderColor,
                shape = shape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.56f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f

            if (isAlignedToTravelDirection) {
                // Crisp forward navigation arrow pointing straight up (direction of travel)
                val arrow = Path().apply {
                    moveTo(cx, h * 0.08f)
                    lineTo(w * 0.82f, h * 0.86f)
                    lineTo(cx, h * 0.66f)
                    lineTo(w * 0.18f, h * 0.86f)
                    close()
                }
                drawPath(path = arrow, color = DirectionAccentGreen)
            } else {
                // Dual-color compass needle rotating with map bearing (red points geographic North)
                rotate(degrees = (-bearingDegrees).toFloat()) {
                    val northHalf = Path().apply {
                        moveTo(cx, h * 0.06f)
                        lineTo(w * 0.72f, cy)
                        lineTo(w * 0.28f, cy)
                        close()
                    }
                    val southHalf = Path().apply {
                        moveTo(cx, h * 0.94f)
                        lineTo(w * 0.72f, cy)
                        lineTo(w * 0.28f, cy)
                        close()
                    }
                    drawPath(path = northHalf, color = CompassNorthRed)
                    drawPath(path = southHalf, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
    }
}
