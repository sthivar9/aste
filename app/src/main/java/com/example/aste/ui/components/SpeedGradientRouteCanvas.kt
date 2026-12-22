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
import com.example.aste.utils.TripStatsCalculator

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
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val padding = 24.dp.toPx()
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

                // Project GPS Coordinates preserving aspect ratio (with cos(avgLat) correction)
                val projected = TripStatsCalculator.projectRouteToCanvas(
                    points = points,
                    width = width,
                    height = height,
                    padding = padding
                )

                // Draw Speed Gradient Polyline Segments
                for (i in 0 until projected.size - 1) {
                    val p1 = projected[i]
                    val p2 = projected[i + 1]

                    val avgSpeed = (p1.speedKmH + p2.speedKmH) / 2.0
                    val segmentColor = when {
                        avgSpeed <= 15.0 -> Color(0xFF4CAF50)  // Green: Slow
                        avgSpeed <= 35.0 -> Color(0xFFFFEB3B)  // Yellow: Medium
                        else -> Color(0xFFF44336)              // Red: High
                    }

                    drawLine(
                        color = segmentColor,
                        start = Offset(p1.x, p1.y),
                        end = Offset(p2.x, p2.y),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Draw Start (Green Dot) & End (Red Dot) Markers
                val startPos = Offset(projected.first().x, projected.first().y)
                val endPos = Offset(projected.last().x, projected.last().y)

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
                LegendItem(color = Color(0xFF4CAF50), label = "Slow (≤15 km/h)")
                LegendItem(color = Color(0xFFFFEB3B), label = "15–35 km/h")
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
