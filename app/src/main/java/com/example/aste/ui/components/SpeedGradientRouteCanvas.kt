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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.TrackPointEntity

@Composable
fun SpeedGradientRouteCanvas(
    points: List<TrackPointEntity>,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(shape)
            .background(Color(0xFF141622))
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.15f), shape = shape)
            .padding(16.dp)
    ) {
        if (points.size < 2) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Insufficient GPS points recorded",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
        } else {
            val minLat = points.minOf { it.latitude }
            val maxLat = points.maxOf { it.latitude }
            val minLng = points.minOf { it.longitude }
            val maxLng = points.maxOf { it.longitude }

            val latRange = (maxLat - minLat).let { if (it == 0.0) 0.0001 else it }
            val lngRange = (maxLng - minLng).let { if (it == 0.0) 0.0001 else it }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val padding = 24.dp.toPx()

                val drawWidth = width - (padding * 2)
                val drawHeight = height - (padding * 2)

                // Grid background lines
                val gridRows = 4
                for (i in 0..gridRows) {
                    val y = padding + (drawHeight * (i.toFloat() / gridRows))
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(padding, y),
                        end = Offset(width - padding, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Project GPS Coordinates (Lng/Lat) to Canvas (X/Y)
                val canvasPoints = points.map { point ->
                    val x = padding + (((point.longitude - minLng) / lngRange) * drawWidth).toFloat()
                    val y = padding + ((1.0 - ((point.latitude - minLat) / latRange)) * drawHeight).toFloat()
                    Pair(Offset(x, y), point.speedKmH)
                }

                // Draw Speed Gradient Polyline Segments
                for (i in 0 until canvasPoints.size - 1) {
                    val p1 = canvasPoints[i]
                    val p2 = canvasPoints[i + 1]

                    val avgSpeed = (p1.second + p2.second) / 2.0
                    val segmentColor = when {
                        avgSpeed <= 15.0 -> Color(0xFF4CAF50)  // Green: Slow
                        avgSpeed <= 35.0 -> Color(0xFFFFEB3B)  // Yellow: Medium
                        else -> Color(0xFFF44336)              // Red: High
                    }

                    drawLine(
                        color = segmentColor,
                        start = p1.first,
                        end = p2.first,
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Draw Start (Green Dot) & End (Red Dot) Markers
                val startPos = canvasPoints.first().first
                val endPos = canvasPoints.last().first

                drawCircle(color = Color(0xFF4CAF50), radius = 6.dp.toPx(), center = startPos)
                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = startPos)

                drawCircle(color = Color(0xFFEF5350), radius = 6.dp.toPx(), center = endPos)
                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = endPos)
            }

            // Map Speed Legend overlay
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LegendItem(color = Color(0xFF4CAF50), label = "Slow (<15 km/h)")
                LegendItem(color = Color(0xFFFFEB3B), label = "Medium")
                LegendItem(color = Color(0xFFF44336), label = "Fast (>35 km/h)")
            }
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.6f)
        )
    }
}
