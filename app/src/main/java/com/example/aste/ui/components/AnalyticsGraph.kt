package com.example.aste.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.TrackPointEntity

@Composable
fun AnalyticsGraph(
    title: String,
    unitLabel: String,
    points: List<TrackPointEntity>,
    graphType: GraphType,
    lineColor: Color = Color(0xFF64B5F6),
    fillGradient: List<Color> = listOf(Color(0xFF64B5F6).copy(alpha = 0.35f), Color.Transparent),
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)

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
                Text(
                    text = unitLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (points.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Insufficient graph points available",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.5f)
                    )
                }
            } else {
                val values = points.map { point ->
                    when (graphType) {
                        GraphType.SPEED -> point.speedKmH.toFloat()
                        GraphType.ELEVATION -> point.altitudeMeters.toFloat()
                    }
                }

                val minY = values.minOrNull() ?: 0f
                val maxY = (values.maxOrNull() ?: 1f).let { if (it == minY) it + 1f else it }
                val rangeY = maxY - minY

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    // Y-Axis Labels Column
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "${maxY.toInt()}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Text(
                            text = "${((maxY + minY) / 2).toInt()}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                        Text(
                            text = "${minY.toInt()}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                    }

                    // Canvas X/Y Plotter
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val width = size.width
                        val height = size.height
                        val stepX = width / (values.size - 1)

                        // Draw Grid Lines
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
                            val normalizedY = (values[i] - minY) / rangeY
                            val y = height - (normalizedY * height)

                            if (i == 0) {
                                strokePath.moveTo(x, y)
                                fillPath.moveTo(x, height)
                                fillPath.lineTo(x, y)
                            } else {
                                val previousX = (i - 1) * stepX
                                val previousNormalizedY = (values[i - 1] - minY) / rangeY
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

                        // Render Fill Gradient
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = fillGradient,
                                startY = 0f,
                                endY = height
                            )
                        )

                        // Render Stroke Line
                        drawPath(
                            path = strokePath,
                            color = lineColor,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

enum class GraphType {
    SPEED, ELEVATION
}
