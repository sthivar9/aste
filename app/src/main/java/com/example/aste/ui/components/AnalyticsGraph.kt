package com.example.aste.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.TrackPointEntity
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AnalyticsGraph(
    title: String,
    unitLabel: String,
    points: List<TrackPointEntity>,
    graphType: GraphType,
    lineColor: Color = Color(0xFF64B5F6),
    fillGradient: List<Color> = listOf(Color(0xFF64B5F6).copy(alpha = 0.35f), Color.Transparent),
    valuesOverride: List<Float>? = null,
    selectedIndex: Int? = null,
    onScrubIndexChanged: ((Int?) -> Unit)? = null,
    emptyMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val values = valuesOverride ?: points.map { point ->
        when (graphType) {
            GraphType.SPEED -> point.speedKmH.toFloat()
            GraphType.ELEVATION -> point.altitudeMeters.toFloat()
        }
    }

    val safeSelectedIndex = selectedIndex?.takeIf { it in values.indices }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1C1C1E).copy(alpha = 0.90f))
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.15f), shape = shape)
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                val readoutText = if (safeSelectedIndex != null) {
                    val v = values[safeSelectedIndex]
                    "${formatAxisValue(v, values.maxOrNull()?.minus(values.minOrNull() ?: 0f) ?: 1f)} $unitLabel"
                } else {
                    unitLabel
                }

                Text(
                    text = readoutText,
                    fontSize = 12.sp,
                    fontWeight = if (safeSelectedIndex != null) FontWeight.Bold else FontWeight.Medium,
                    color = if (safeSelectedIndex != null) lineColor else Color.White.copy(alpha = 0.6f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (emptyMessage != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            } else if (values.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Insufficient graph points available",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            } else {
                val minY = values.minOrNull() ?: 0f
                val rawMaxY = values.maxOrNull() ?: 1f
                val rangeY = (rawMaxY - minY).let { if (it < 0.001f) 1f else it }
                val maxY = if (rawMaxY - minY < 0.001f) minY + 1f else rawMaxY
                val midY = (maxY + minY) / 2f

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                ) {
                    // Y-Axis Labels Column (uses 1 decimal place when range < 10 so labels never collapse to 0/0/0)
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = 32.dp)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = formatAxisValue(maxY, rangeY),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = formatAxisValue(midY, rangeY),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                        Text(
                            text = formatAxisValue(minY, rangeY),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                    }

                    // Interactive scrubbable Canvas X/Y Plotter
                    val gestureModifier = if (onScrubIndexChanged != null) {
                        Modifier
                            .pointerInput(values.size) {
                                detectTapGestures { offset ->
                                    val idx = xToIndex(offset.x, size.width.toFloat(), values.size)
                                    onScrubIndexChanged(if (idx == safeSelectedIndex) null else idx)
                                }
                            }
                            .pointerInput(values.size) {
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        val idx = xToIndex(change.position.x, size.width.toFloat(), values.size)
                                        onScrubIndexChanged(idx)
                                    }
                                )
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
                        val stepX = width / (values.size - 1)

                        // Draw horizontal grid lines
                        val gridCount = 3
                        for (i in 0 until gridCount) {
                            val y = height * (i.toFloat() / (gridCount - 1))
                            drawLine(
                                color = Color.White.copy(alpha = 0.08f),
                                start = Offset(0f, y),
                                end = Offset(width, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        val strokePath = Path()
                        val fillPath = Path()

                        for (i in values.indices) {
                            val x = i * stepX
                            val normalizedY = ((values[i] - minY) / rangeY).coerceIn(0f, 1f)
                            val y = height - (normalizedY * height)

                            if (i == 0) {
                                strokePath.moveTo(x, y)
                                fillPath.moveTo(x, height)
                                fillPath.lineTo(x, y)
                            } else {
                                val previousX = (i - 1) * stepX
                                val previousNormalizedY = ((values[i - 1] - minY) / rangeY).coerceIn(0f, 1f)
                                val previousY = height - (previousNormalizedY * height)

                                val controlPointX1 = previousX + (x - previousX) / 2f
                                val controlPointY1 = previousY
                                val controlPointX2 = previousX + (x - previousX) / 2f
                                val controlPointY2 = y

                                strokePath.cubicTo(
                                    controlPointX1, controlPointY1,
                                    controlPointX2, controlPointY2,
                                    x, y
                                )
                                fillPath.cubicTo(
                                    controlPointX1, controlPointY1,
                                    controlPointX2, controlPointY2,
                                    x, y
                                )
                            }

                            if (i == values.size - 1) {
                                fillPath.lineTo(x, height)
                                fillPath.close()
                            }
                        }

                        // Fill gradient
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = fillGradient,
                                startY = 0f,
                                endY = height
                            )
                        )

                        // Stroke line
                        drawPath(
                            path = strokePath,
                            color = lineColor,
                            style = Stroke(width = 2.5.dp.toPx())
                        )

                        // Scrub crosshair & indicator dot synced across charts + map
                        if (safeSelectedIndex != null) {
                            val activeX = safeSelectedIndex * stepX
                            val activeNormY = ((values[safeSelectedIndex] - minY) / rangeY).coerceIn(0f, 1f)
                            val activeY = height - (activeNormY * height)

                            drawLine(
                                color = Color.White.copy(alpha = 0.45f),
                                start = Offset(activeX, 0f),
                                end = Offset(activeX, height),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 6.dp.toPx(),
                                center = Offset(activeX, activeY)
                            )
                            drawCircle(
                                color = lineColor,
                                radius = 3.5.dp.toPx(),
                                center = Offset(activeX, activeY)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun xToIndex(x: Float, width: Float, count: Int): Int {
    if (count <= 1 || width <= 0f) return 0
    return ((x / width).coerceIn(0f, 1f) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

private fun formatAxisValue(value: Float, range: Float): String {
    return if (range < 10f) {
        String.format(Locale.US, "%.1f", value)
    } else {
        "${value.roundToInt()}"
    }
}

enum class GraphType {
    SPEED, ELEVATION
}
