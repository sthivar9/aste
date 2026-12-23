package com.example.aste.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val AltitudeLineColor = Color(0xFF66BB6A)
private val AltitudeFillColor = Color(0xFF66BB6A).copy(alpha = 0.24f)
private val SpeedLineColor = Color(0xFF448AFF)
private val SpeedFillColor = Color(0xFF448AFF).copy(alpha = 0.34f)
private val TopSpeedDotColor = Color(0xFFFF5722)
private val PeakElevDotColor = Color(0xFF00C853)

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
    modifier: Modifier = Modifier
) {
    val safeSelectedIndex = selectedIndex?.takeIf { it in points.indices }
    var useDistanceAxis by remember { mutableStateOf(false) }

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
    val altitudes = remember(points) { points.map { it.point.altitudeMeters.toFloat() } }
    val drawIndices = remember(points.size) { TripAnalytics.downsampleIndices(points.size, maxPoints = 260) }
    val chartAltitudes = remember(altitudes, drawIndices) { drawIndices.map { altitudes[it] } }
    val chartSpeeds = remember(displaySpeeds, drawIndices) { drawIndices.map { displaySpeeds[it] } }

    val speedAxis = remember(displaySpeeds) {
        computeNiceScale(
            minVal = 0f,
            maxVal = (displaySpeeds.maxOrNull() ?: 10f).coerceAtLeast(1f),
            ticks = 5
        )
    }

    val altAxis = remember(altitudes, hasElevation) {
        if (!hasElevation || altitudes.isEmpty()) {
            NiceAxisScale(0f, 100f, listOf(100f, 75f, 50f, 25f, 0f))
        } else {
            val nonZero = altitudes.filter { it != 0f }.ifEmpty { altitudes }
            val minA = nonZero.minOrNull() ?: 0f
            val maxA = (nonZero.maxOrNull() ?: 10f).let { if (it - minA < 1f) minA + 10f else it }
            computeNiceScale(minVal = minA, maxVal = maxA, ticks = 5)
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
                color = if (hasElevation) AltitudeLineColor else Color.White.copy(alpha = 0.35f)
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
                    color = Color.White.copy(alpha = 0.5f)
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
                            else Color.White.copy(alpha = 0.25f)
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
                            color = Color.White.copy(alpha = 0.08f),
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Left green vertical axis line & right blue vertical axis line
                    drawLine(
                        color = if (hasElevation) AltitudeLineColor.copy(alpha = 0.55f)
                        else Color.White.copy(alpha = 0.14f),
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

                    // Left-to-right animated clip reveal for curves (downsampled for long trips)
                    clipRect(right = width * revealProgress.value) {
                        if (hasElevation) {
                            drawSeries(
                                values = chartAltitudes,
                                minY = altAxis.min,
                                maxY = altAxis.max,
                                stepX = sampledStepX,
                                height = height,
                                strokeColor = AltitudeLineColor,
                                fillColor = AltitudeFillColor
                            )
                        }

                        drawSeries(
                            values = chartSpeeds,
                            minY = speedAxis.min,
                            maxY = speedAxis.max,
                            stepX = sampledStepX,
                            height = height,
                            strokeColor = SpeedLineColor,
                            fillColor = SpeedFillColor
                        )
                    }

                    // Peak marker dots once reveal mostly finishes
                    if (revealProgress.value > 0.85f) {
                        peaks?.topSpeedIndex?.takeIf { it in displaySpeeds.indices }?.let { idx ->
                            val x = idx * stepX
                            val spdRange = (speedAxis.max - speedAxis.min).coerceAtLeast(1f)
                            val y = height - (((displaySpeeds[idx] - speedAxis.min) / spdRange).coerceIn(0f, 1f) * height)
                            drawCircle(color = Color.White, radius = 4.5.dp.toPx(), center = Offset(x, y))
                            drawCircle(color = TopSpeedDotColor, radius = 3.dp.toPx(), center = Offset(x, y))
                        }

                        if (hasElevation) {
                            peaks?.highestElevationIndex?.takeIf { it in altitudes.indices }?.let { idx ->
                                val x = idx * stepX
                                val altRange = (altAxis.max - altAxis.min).coerceAtLeast(1f)
                                val y = height - (((altitudes[idx] - altAxis.min) / altRange).coerceIn(0f, 1f) * height)
                                drawCircle(color = Color.White, radius = 4.5.dp.toPx(), center = Offset(x, y))
                                drawCircle(color = PeakElevDotColor, radius = 3.dp.toPx(), center = Offset(x, y))
                            }
                        }
                    }

                    // Interactive scrub / replay crosshair + dual dots
                    if (safeSelectedIndex != null) {
                        val activeX = safeSelectedIndex * stepX
                        drawLine(
                            color = Color.White.copy(alpha = 0.55f),
                            start = Offset(activeX, 0f),
                            end = Offset(activeX, height),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )

                        if (hasElevation) {
                            val altRange = (altAxis.max - altAxis.min).coerceAtLeast(1f)
                            val altY = height - (((altitudes[safeSelectedIndex] - altAxis.min) / altRange).coerceIn(0f, 1f) * height)
                            drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(activeX, altY))
                            drawCircle(color = AltitudeLineColor, radius = 3.5.dp.toPx(), center = Offset(activeX, altY))
                        }

                        val spdRange = (speedAxis.max - speedAxis.min).coerceAtLeast(1f)
                        val spdY = height - (((displaySpeeds[safeSelectedIndex] - speedAxis.min) / spdRange).coerceIn(0f, 1f) * height)
                        drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(activeX, spdY))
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
                        color = Color.White.copy(alpha = 0.65f)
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
                    color = Color.White.copy(alpha = 0.38f)
                )
                Text(
                    text = if (useDistanceAxis) "Distance (km) ⇄" else "Time ⇄",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.68f),
                    modifier = Modifier.clickable { useDistanceAxis = !useDistanceAxis }
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeries(
    values: List<Float>,
    minY: Float,
    maxY: Float,
    stepX: Float,
    height: Float,
    strokeColor: Color,
    fillColor: Color
) {
    val range = (maxY - minY).coerceAtLeast(0.001f)
    val strokePath = Path()
    val fillPath = Path()

    for (i in values.indices) {
        val x = i * stepX
        val norm = ((values[i] - minY) / range).coerceIn(0f, 1f)
        val y = height - (norm * height)
        if (i == 0) {
            strokePath.moveTo(x, y)
            fillPath.moveTo(x, height)
            fillPath.lineTo(x, y)
        } else {
            strokePath.lineTo(x, y)
            fillPath.lineTo(x, y)
        }
        if (i == values.lastIndex) {
            fillPath.lineTo(x, height)
            fillPath.close()
        }
    }

    drawPath(path = fillPath, color = fillColor)
    drawPath(path = strokePath, color = strokeColor, style = Stroke(width = 1.6.dp.toPx()))
}

private data class NiceAxisScale(
    val min: Float,
    val max: Float,
    val labels: List<Float>
)

private fun computeNiceScale(minVal: Float, maxVal: Float, ticks: Int): NiceAxisScale {
    val span = (maxVal - minVal).coerceAtLeast(0.1f)
    val rawStep = span / (ticks - 1)
    val step = when {
        rawStep <= 0.5f -> 0.5f
        rawStep <= 1f -> 1f
        rawStep <= 2f -> 2f
        rawStep <= 5f -> 5f
        rawStep <= 10f -> 10f
        rawStep <= 15f -> 15f
        rawStep <= 20f -> 20f
        rawStep <= 25f -> 25f
        rawStep <= 50f -> 50f
        rawStep <= 100f -> 100f
        else -> (ceil(rawStep / 50f) * 50f)
    }

    val niceMin = (floor(minVal / step) * step)
    val niceMax = niceMin + step * (ticks - 1)
    val adjustedMax = if (niceMax < maxVal) niceMax + step else niceMax
    val actualStep = (adjustedMax - niceMin) / (ticks - 1)
    val labels = (ticks - 1 downTo 0).map { i -> niceMin + actualStep * i }
    return NiceAxisScale(min = niceMin, max = adjustedMax, labels = labels)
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
