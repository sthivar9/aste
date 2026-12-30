package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.DailyActivity
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Frameless smooth cubic-bezier Distance Trend chart with left-to-right draw-in animation,
 * dashed baseline, gradient fill, selectable peak purple dot, and floating dark tooltip pill.
 */
@Composable
internal fun ProfileDistanceTrendChart(
    bars: List<DailyActivity>,
    animateIn: Boolean,
    countUpFraction: Float,
    modifier: Modifier = Modifier
) {
    val maxDist = remember(bars) { bars.maxOfOrNull { it.distanceMeters }?.coerceAtLeast(1.0) ?: 1.0 }
    val totalKm = remember(bars) { bars.sumOf { it.distanceMeters } / 1000.0 }
    val hasData = remember(bars) { bars.any { it.distanceMeters > 0.0 } }
    val defaultPeakIdx = remember(bars) {
        if (hasData) bars.indices.maxByOrNull { bars[it].distanceMeters } ?: -1 else bars.lastIndex
    }
    var selectedIdx by remember(bars) { mutableIntStateOf(defaultPeakIdx) }

    val drawProgress = remember { Animatable(0f) }
    LaunchedEffect(animateIn) {
        if (animateIn) {
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, delayMillis = 120, easing = ProfileEaseOutCubic)
            )
        }
    }
    val tooltipProgress by animateFloatAsState(
        targetValue = if (animateIn && drawProgress.value > 0.78f) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = ProfileEaseOutCubic),
        label = "chartTooltip"
    )

    val animatedTotalKm = totalKm * countUpFraction

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header row: uppercase DISTANCE TREND on left, vibrant green total distance on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DISTANCE TREND",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.0.sp,
                color = ProfilePalette.TextSecondary
            )
            Text(
                text = String.format(Locale.US, "%.1f km", animatedTotalKm),
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = ProfilePalette.Green,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val padX = with(density) { 14.dp.toPx() }
            val topPad = with(density) { 36.dp.toPx() }
            val bottomPad = with(density) { 12.dp.toPx() }
            val plotW = (widthPx - padX * 2f).coerceAtLeast(1f)
            val plotH = (heightPx - topPad - bottomPad).coerceAtLeast(1f)
            val baseY = topPad + plotH

            val stepX = if (bars.size > 1) plotW / (bars.size - 1) else 0f
            val points = remember(bars, widthPx, heightPx) {
                bars.mapIndexed { index, day ->
                    val x = padX + stepX * index
                    val ratio = if (hasData) {
                        (day.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Offset(x, baseY - ratio * plotH)
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(points) {
                        detectTapGestures { tap ->
                            if (points.isNotEmpty()) {
                                selectedIdx = points.indices.minByOrNull { kotlin.math.abs(points[it].x - tap.x) }
                                    ?: defaultPeakIdx
                            }
                        }
                    }
            ) {
                // Subtle horizontal dashed baseline
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(0f, baseY),
                    end = Offset(size.width, baseY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                )

                if (points.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (i in 0 until points.size - 1) {
                            val p0 = points[i]
                            val p1 = points[i + 1]
                            val midX = (p0.x + p1.x) / 2f
                            cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(points.last().x, baseY)
                        lineTo(points.first().x, baseY)
                        close()
                    }

                    // Sweep curve and gradient fill left-to-right
                    clipRect(right = size.width * drawProgress.value) {
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    ProfilePalette.Blue.copy(alpha = 0.34f),
                                    ProfilePalette.Blue.copy(alpha = 0.10f),
                                    Color.Transparent
                                ),
                                startY = topPad,
                                endY = baseY
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = Color(0xFF4F8EF7),
                            style = Stroke(
                                width = 2.6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                // Highlight selected / peak data point with white-bordered purple dot
                if (selectedIdx in points.indices && tooltipProgress > 0.01f) {
                    val dot = points[selectedIdx]
                    val haloR = 11.dp.toPx() * (0.7f + 0.3f * tooltipProgress)
                    val dotR = 5.5.dp.toPx() * (0.6f + 0.4f * tooltipProgress)
                    drawCircle(
                        color = ProfilePalette.Purple.copy(alpha = 0.28f * tooltipProgress),
                        radius = haloR,
                        center = dot
                    )
                    drawCircle(
                        color = ProfilePalette.Purple.copy(alpha = tooltipProgress),
                        radius = dotR,
                        center = dot
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = tooltipProgress),
                        radius = dotR,
                        center = dot,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Floating dark tooltip pill above selected/peak point
            if (selectedIdx in points.indices && bars.isNotEmpty()) {
                val pt = points[selectedIdx]
                val valKm = bars[selectedIdx].distanceMeters / 1000.0
                val tooltipW = with(density) { 64.dp.toPx() }
                val rawX = pt.x - tooltipW / 2f
                val clampedX = rawX.coerceIn(0f, (widthPx - tooltipW).coerceAtLeast(0f))
                val tooltipY = (pt.y - with(density) { 36.dp.toPx() }).coerceAtLeast(0f)

                Surface(
                    color = ProfilePalette.SurfaceElevated,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, ProfilePalette.Purple.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), tooltipY.roundToInt()) }
                        .graphicsLayer {
                            alpha = tooltipProgress
                            scaleX = 0.85f + 0.15f * tooltipProgress
                            scaleY = 0.85f + 0.15f * tooltipProgress
                        }
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f km", valKm),
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = ProfilePalette.TextPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Single-letter day labels along bottom
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            bars.forEachIndexed { idx, day ->
                val isSelected = idx == selectedIdx
                val labelColor = when {
                    isSelected -> ProfilePalette.Purple
                    day.isToday -> ProfilePalette.TextPrimary
                    else -> ProfilePalette.TextSecondary
                }
                Text(
                    text = day.dayLabel,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (isSelected || day.isToday) FontWeight.Bold else FontWeight.Medium,
                    color = labelColor,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
