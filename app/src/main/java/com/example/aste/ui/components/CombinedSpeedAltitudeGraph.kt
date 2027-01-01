package com.example.aste.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPeaks
import com.example.aste.utils.formatDuration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

private val AltitudeLineColor = Color(0xFF4CAF50)
private val SpeedLineColor = Color(0xFF448AFF)
private val TopSpeedDotColor = Color(0xFFFF5722)
private val PeakElevDotColor = Color(0xFF00C853)
private const val MIN_ALTITUDE_SPAN_METERS = 32f

/**
 * Flat dual-axis overlaid Altitude (left, green) and Speed (right, blue) chart with
 * subtle opening reveal, peak markers, Time/Distance X-axis toggle, and touch scrubbing.
 */
@Composable
fun CombinedSpeedAltitudeGraph(
    points: List<EnrichedTrackPoint>,
    hasElevation: Boolean,
    peaks: TripPeaks? = null,
    selectedIndex: Int? = null,
    onScrubIndexChanged: ((Int?) -> Unit)? = null,
    isLightTheme: Boolean = false,
    modifier: Modifier = Modifier
) {
    val safeSelectedIndex = selectedIndex?.takeIf { it in points.indices }
    var useDistanceAxis by remember { mutableStateOf(false) }

    val onSurface = MaterialTheme.colorScheme.onSurface
    val dotHaloColor = MaterialTheme.colorScheme.surface

    // Smooth opening left-to-right reveal animation
    val revealProgress = remember(points.size) { Animatable(0f) }
    LaunchedEffect(points.size) {
        revealProgress.snapTo(0f)
        revealProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing)
        )
    }

    val rawSpeeds = remember(points) { points.map { it.effectiveSpeedKmH.toFloat() } }
    val displaySpeeds = remember(rawSpeeds) { smoothSeries(rawSpeeds, window = 3) }
    val altitudes = remember(points, hasElevation) {
        val raw = points.map { it.point.altitudeMeters.toFloat() }
        if (hasElevation) sanitizeZeroAltitudes(raw) else raw
    }
    val displayAltitudes = remember(altitudes, hasElevation) {
        if (hasElevation) smoothSeries(altitudes, window = 3) else altitudes
    }

    val drawIndices = remember(points.size) { TripAnalytics.downsampleIndices(points.size, maxPoints = 200) }
    val chartAltitudes = remember(displayAltitudes, drawIndices) { drawIndices.map { displayAltitudes[it] } }
    val chartSpeeds = remember(displaySpeeds, drawIndices) { drawIndices.map { displaySpeeds[it] } }

    val speedAxis = remember(displaySpeeds) {
        computeNiceScale(
            minVal = 0f,
            maxVal = (displaySpeeds.maxOrNull() ?: 10f).coerceAtLeast(1f),
            ticks = 5
        )
    }

    val altAxis = remember(displayAltitudes, hasElevation) {
        if (!hasElevation || displayAltitudes.isEmpty()) {
            NiceAxisScale(0f, 100f, listOf(100f, 75f, 50f, 25f, 0f))
        } else {
            val nonZero = displayAltitudes.filter { it != 0f }.ifEmpty { displayAltitudes }
            val rawMin = nonZero.minOrNull() ?: 0f
            val rawMax = nonZero.maxOrNull() ?: (rawMin + MIN_ALTITUDE_SPAN_METERS)
            val rawSpan = rawMax - rawMin

            // Prevent flat rides from zooming into a tiny 10m window that exaggerates GPS/DEM noise
            val paddedMin: Float
            val paddedMax: Float
            if (rawSpan < MIN_ALTITUDE_SPAN_METERS) {
                val center = (rawMin + rawMax) * 0.5f
                paddedMin = center - (MIN_ALTITUDE_SPAN_METERS * 0.5f)
                paddedMax = center + (MIN_ALTITUDE_SPAN_METERS * 0.5f)
            } else {
                val margin = rawSpan * 0.08f
                paddedMin = rawMin - margin
                paddedMax = rawMax + margin
            }
            computeNiceScale(minVal = paddedMin, maxVal = paddedMax, ticks = 5)
        }
    }

    val totalDurationSec = points.lastOrNull()?.elapsedSeconds ?: 0L
    val totalDistanceKm = (points.lastOrNull()?.cumulativeDistanceMeters ?: 0.0) / 1000.0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Dual axis titles + live scrubbed values
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val altHeaderText = when {
                !hasElevation -> "Altitude (no data)"
                safeSelectedIndex != null -> {
                    String.format(Locale.US, "Altitude: %.0f m", altitudes[safeSelectedIndex])
                }
                else -> "Altitude (m)"
            }
            Text(
                text = altHeaderText,
                fontSize = 12.sp,
                fontWeight = if (safeSelectedIndex != null && hasElevation) FontWeight.Bold else FontWeight.Medium,
                color = if (hasElevation) AltitudeLineColor else onSurface.copy(alpha = 0.35f)
            )

            val speedHeaderText = if (safeSelectedIndex != null) {
                val spd = rawSpeeds[safeSelectedIndex]
                if (speedAxis.max - speedAxis.min < 10f) {
                    String.format(Locale.US, "Speed: %.1f km/h", spd)
                } else {
                    String.format(Locale.US, "Speed: %.0f km/h", spd)
                }
            } else {
                "Speed (km/h)"
            }
            Text(
                text = speedHeaderText,
                fontSize = 12.sp,
                fontWeight = if (safeSelectedIndex != null) FontWeight.Bold else FontWeight.Medium,
                color = SpeedLineColor
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (points.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Insufficient GPS points for chart",
                    fontSize = 12.sp,
                    color = onSurface.copy(alpha = 0.5f)
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
            ) {
                // Left Y-Axis (Altitude, green)
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(34.dp)
                        .padding(end = 5.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    altAxis.labels.forEach { tick ->
                        Text(
                            text = if (hasElevation) formatTick(tick, altAxis.max - altAxis.min) else "--",
                            fontSize = 10.sp,
                            color = if (hasElevation) AltitudeLineColor.copy(alpha = 0.85f)
                            else onSurface.copy(alpha = 0.25f)
                        )
                    }
                }

                val gestureModifier = if (onScrubIndexChanged != null) {
                    Modifier
                        .pointerInput(points.size) {
                            detectTapGestures { offset ->
                                val idx = xToIndex(offset.x, size.width.toFloat(), points.size)
                                onScrubIndexChanged(if (idx == safeSelectedIndex) null else idx)
                            }
                        }
                        .pointerInput(points.size) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val idx = xToIndex(change.position.x, size.width.toFloat(), points.size)
                                onScrubIndexChanged(idx)
                            }
                        }
                } else {
                    Modifier
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(gestureModifier)
                ) {
                    val width = size.width
                    val height = size.height
                    val stepX = width / (points.size - 1)
                    val sampledStepX = width / (drawIndices.size - 1).coerceAtLeast(1)
                    val gridRows = 4

                    // Horizontal subtle grid lines
                    for (i in 0..gridRows) {
                        val y = height * (i.toFloat() / gridRows)
                        drawLine(
                            color = onSurface.copy(alpha = 0.08f),
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Left green vertical axis line & right blue vertical axis line
                    drawLine(
                        color = if (hasElevation) AltitudeLineColor.copy(alpha = 0.55f)
                        else onSurface.copy(alpha = 0.14f),
                        start = Offset(0f, 0f),
                        end = Offset(0f, height),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = SpeedLineColor.copy(alpha = 0.55f),
                        start = Offset(width, 0f),
                        end = Offset(width, height),
                        strokeWidth = 1.dp.toPx()
                    )

                    // Left-to-right animated clip reveal for curves
                    clipRect(right = width * revealProgress.value) {
                        if (hasElevation) {
                            drawSmoothSeries(
                                values = chartAltitudes,
                                minY = altAxis.min,
                                maxY = altAxis.max,
                                stepX = sampledStepX,
                                height = height,
                                strokeColor = AltitudeLineColor,
                                fillTopAlpha = 0.24f
                            )
                        }

                        drawSmoothSeries(
                            values = chartSpeeds,
                            minY = speedAxis.min,
                            maxY = speedAxis.max,
                            stepX = sampledStepX,
                            height = height,
                            strokeColor = SpeedLineColor,
                            fillTopAlpha = 0.28f
                        )
                    }

                    // Peak marker dots once reveal mostly finishes
                    if (revealProgress.value > 0.85f) {
                        peaks?.topSpeedIndex?.takeIf { it in displaySpeeds.indices }?.let { idx ->
                            val x = idx * stepX
                            val spdRange = (speedAxis.max - speedAxis.min).coerceAtLeast(1f)
                            val y = height - (((displaySpeeds[idx] - speedAxis.min) / spdRange).coerceIn(0f, 1f) * height)
                            drawCircle(color = dotHaloColor, radius = 4.5.dp.toPx(), center = Offset(x, y))
                            drawCircle(color = TopSpeedDotColor, radius = 3.dp.toPx(), center = Offset(x, y))
                        }

                        if (hasElevation) {
                            peaks?.highestElevationIndex?.takeIf { it in displayAltitudes.indices }?.let { idx ->
                                val x = idx * stepX
                                val altRange = (altAxis.max - altAxis.min).coerceAtLeast(1f)
                                val y = height - (((displayAltitudes[idx] - altAxis.min) / altRange).coerceIn(0f, 1f) * height)
                                drawCircle(color = dotHaloColor, radius = 4.5.dp.toPx(), center = Offset(x, y))
                                drawCircle(color = PeakElevDotColor, radius = 3.dp.toPx(), center = Offset(x, y))
                            }
                        }
                    }

                    // Interactive scrub / replay crosshair + dual dots
                    if (safeSelectedIndex != null) {
                        val activeX = safeSelectedIndex * stepX
                        drawLine(
                            color = onSurface.copy(alpha = 0.50f),
                            start = Offset(activeX, 0f),
                            end = Offset(activeX, height),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )

                        if (hasElevation) {
                            val altRange = (altAxis.max - altAxis.min).coerceAtLeast(1f)
                            val altY = height - (((displayAltitudes[safeSelectedIndex] - altAxis.min) / altRange).coerceIn(0f, 1f) * height)
                            drawCircle(color = dotHaloColor, radius = 5.5.dp.toPx(), center = Offset(activeX, altY))
                            drawCircle(color = AltitudeLineColor, radius = 3.5.dp.toPx(), center = Offset(activeX, altY))
                        }

                        val spdRange = (speedAxis.max - speedAxis.min).coerceAtLeast(1f)
                        val spdY = height - (((displaySpeeds[safeSelectedIndex] - speedAxis.min) / spdRange).coerceIn(0f, 1f) * height)
                        drawCircle(color = dotHaloColor, radius = 5.5.dp.toPx(), center = Offset(activeX, spdY))
                        drawCircle(color = SpeedLineColor, radius = 3.5.dp.toPx(), center = Offset(activeX, spdY))
                    }
                }

                // Right Y-Axis (Speed, blue)
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(34.dp)
                        .padding(start = 5.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.Start
                ) {
                    speedAxis.labels.forEach { tick ->
                        Text(
                            text = formatTick(tick, speedAxis.max - speedAxis.min),
                            fontSize = 10.sp,
                            color = SpeedLineColor.copy(alpha = 0.90f)
                        )
                    }
                }
            }

            // Bottom X-Axis Labels (Time or Distance)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                for (i in 0..4) {
                    val label = if (useDistanceAxis) {
                        String.format(Locale.US, "%.1f", totalDistanceKm * (i / 4.0))
                    } else {
                        val t = (totalDurationSec * (i / 4.0)).roundToInt().toLong()
                        formatDuration(t)
                    }
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        color = onSurface.copy(alpha = 0.65f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 34.dp, end = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (safeSelectedIndex == null) "Drag chart to inspect" else "",
                    fontSize = 9.sp,
                    color = onSurface.copy(alpha = 0.42f)
                )
                Text(
                    text = if (useDistanceAxis) "Distance (km) ⇄" else "Time ⇄",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface.copy(alpha = 0.72f),
                    modifier = Modifier.clickable { useDistanceAxis = !useDistanceAxis }
                )
            }
        }
    }
}

/**
 * Draws a monotone cubic Bezier curve (zero overshoot) with a soft vertical gradient fill.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSmoothSeries(
    values: List<Float>,
    minY: Float,
    maxY: Float,
    stepX: Float,
    height: Float,
    strokeColor: Color,
    fillTopAlpha: Float
) {
    val n = values.size
    if (n < 2) return

    val range = (maxY - minY).coerceAtLeast(0.001f)
    val xs = FloatArray(n) { it * stepX }
    val ys = FloatArray(n) { i ->
        val norm = ((values[i] - minY) / range).coerceIn(0f, 1f)
        height - (norm * height)
    }

    // Fritsch-Carlson monotone tangents so curves never overshoot below baseline or above peak
    val slopes = FloatArray(n - 1) { k ->
        val dx = xs[k + 1] - xs[k]
        if (dx > 1e-4f) (ys[k + 1] - ys[k]) / dx else 0f
    }
    val tangents = FloatArray(n)
    tangents[0] = slopes[0]
    tangents[n - 1] = slopes[n - 2]
    for (k in 1 until n - 1) {
        tangents[k] = if (slopes[k - 1] * slopes[k] <= 0f) 0f else 0.5f * (slopes[k - 1] + slopes[k])
    }
    for (k in 0 until n - 1) {
        if (abs(slopes[k]) < 1e-6f) {
            tangents[k] = 0f
            tangents[k + 1] = 0f
        } else {
            val alpha = tangents[k] / slopes[k]
            val beta = tangents[k + 1] / slopes[k]
            val mag = hypot(alpha.toDouble(), beta.toDouble()).toFloat()
            if (mag > 3f) {
                val tau = 3f / mag
                tangents[k] = tau * alpha * slopes[k]
                tangents[k + 1] = tau * beta * slopes[k]
            }
        }
    }

    val strokePath = Path().apply {
        moveTo(xs[0], ys[0])
        for (k in 0 until n - 1) {
            val dx = xs[k + 1] - xs[k]
            val cp1x = xs[k] + dx / 3f
            val cp1y = (ys[k] + tangents[k] * dx / 3f).coerceIn(0f, height)
            val cp2x = xs[k + 1] - dx / 3f
            val cp2y = (ys[k + 1] - tangents[k + 1] * dx / 3f).coerceIn(0f, height)
            cubicTo(cp1x, cp1y, cp2x, cp2y, xs[k + 1], ys[k + 1])
        }
    }

    val fillPath = Path().apply {
        addPath(strokePath)
        lineTo(xs[n - 1], height)
        lineTo(xs[0], height)
        close()
    }

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                strokeColor.copy(alpha = fillTopAlpha),
                strokeColor.copy(alpha = 0.02f)
            ),
            startY = 0f,
            endY = height
        )
    )
    drawPath(
        path = strokePath,
        color = strokeColor,
        style = Stroke(
            width = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

/**
 * Replaces isolated 0f sentinel altitude readings with the nearest valid altitude so the
 * chart never draws fake vertical drops to sea level on a single missing GPS altitude fix.
 */
private fun sanitizeZeroAltitudes(values: List<Float>): List<Float> {
    val firstValid = values.firstOrNull { it != 0f && it.isFinite() } ?: return values
    var lastValid = firstValid
    return values.map { v ->
        if (v != 0f && v.isFinite()) {
            lastValid = v
            v
        } else {
            lastValid
        }
    }
}

private data class NiceAxisScale(
    val min: Float,
    val max: Float,
    val labels: List<Float>
)

private fun computeNiceScale(minVal: Float, maxVal: Float, ticks: Int): NiceAxisScale {
    val intervals = (ticks - 1).coerceAtLeast(1)
    val span = (maxVal - minVal).coerceAtLeast(0.1f)
    val niceSteps = floatArrayOf(0.5f, 1f, 2f, 5f, 10f, 15f, 20f, 25f, 50f, 100f, 200f, 250f, 500f)

    var step = niceSteps.firstOrNull { it >= span / intervals }
        ?: (ceil((span / intervals) / 50f) * 50f)
    var niceMin = floor(minVal / step) * step
    var niceMax = niceMin + step * intervals

    // If rounding min downward leaves maxVal outside the top tick, bump to the next clean step
    if (niceMax < maxVal) {
        val nextStep = niceSteps.firstOrNull { it > step } ?: (step + 50f)
        step = nextStep
        niceMin = floor(minVal / step) * step
        niceMax = niceMin + step * intervals
    }

    val labels = (intervals downTo 0).map { i -> niceMin + step * i }
    return NiceAxisScale(min = niceMin, max = niceMax, labels = labels)
}

private fun smoothSeries(values: List<Float>, window: Int): List<Float> {
    if (values.size < 3 || window <= 1) return values
    val half = window / 2
    return List(values.size) { i ->
        val from = (i - half).coerceAtLeast(0)
        val to = (i + half).coerceAtMost(values.lastIndex)
        var sum = 0f
        for (j in from..to) sum += values[j]
        sum / (to - from + 1)
    }
}

private fun formatTick(value: Float, range: Float): String {
    return if (range < 10f) {
        String.format(Locale.US, "%.1f", value)
    } else {
        "${value.roundToInt()}"
    }
}

private fun xToIndex(x: Float, width: Float, count: Int): Int {
    if (count <= 1 || width <= 0f) return 0
    return ((x / width).coerceIn(0f, 1f) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}