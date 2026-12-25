package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.screens.profile.ProfileBikeColor
import com.example.aste.ui.screens.profile.ProfileCarColor
import com.example.aste.ui.screens.profile.ProfileCardBorder
import com.example.aste.ui.screens.profile.ProfileCardSurface
import com.example.aste.ui.screens.profile.ProfileWalkColor
import com.example.aste.utils.DailyActivity
import java.util.Locale

@Composable
internal fun DistanceTrendCard(bars: List<DailyActivity>) {
    val shape = RoundedCornerShape(18.dp)
    val maxDist = bars.maxOfOrNull { it.distanceMeters }?.coerceAtLeast(1.0) ?: 1.0
    val peakKm = (bars.maxOfOrNull { it.distanceMeters } ?: 0.0) / 1000.0
    val totalWeekKm = bars.sumOf { it.distanceMeters } / 1000.0
    val peakIndex = if (bars.any { it.distanceMeters > 0.0 }) {
        bars.indices.maxByOrNull { bars[it].distanceMeters } ?: -1
    } else {
        -1
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProfileCardSurface)
            .border(1.dp, ProfileCardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Distance Trend",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = String.format(Locale.US, "%.1f km", totalWeekKm),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = ProfileWalkColor
                )
            }
            Text(
                text = String.format(Locale.US, "Recent 7 days • Peak %.1f km", peakKm),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.50f)
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
        ) {
            val w = size.width
            val h = size.height
            val padX = 12.dp.toPx()
            val topPad = 10.dp.toPx()
            val bottomPad = 6.dp.toPx()
            val plotW = (w - padX * 2f).coerceAtLeast(1f)
            val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
            val baseY = topPad + plotH

            // Subtle horizontal reference grid lines
            for (i in 0..3) {
                val gy = topPad + (plotH * i / 3f)
                drawLine(
                    color = Color.White.copy(alpha = 0.05f),
                    start = Offset(0f, gy),
                    end = Offset(w, gy),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (bars.isEmpty()) return@Canvas
            val stepX = if (bars.size > 1) plotW / (bars.size - 1) else 0f
            val points = bars.mapIndexed { index, day ->
                val x = padX + stepX * index
                val ratio = if (maxDist > 0.0) (day.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f) else 0f
                val y = baseY - ratio * plotH
                Offset(x, y)
            }

            val linePath = Path().apply {
                points.forEachIndexed { idx, p ->
                    if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, baseY)
                lineTo(points.first().x, baseY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ProfileWalkColor.copy(alpha = 0.30f),
                        ProfileCarColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    startY = topPad,
                    endY = baseY
                )
            )
            drawPath(
                path = linePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(ProfileCarColor, ProfileBikeColor, ProfileWalkColor)
                ),
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            points.forEachIndexed { idx, p ->
                val dotColor = when {
                    idx == peakIndex -> ProfileWalkColor
                    bars[idx].distanceMeters > 0.0 && bars[idx].distanceMeters / maxDist >= 0.35 -> ProfileBikeColor
                    else -> ProfileCarColor
                }
                val dotSize = if (idx == peakIndex) 7.dp.toPx() else 5.5.dp.toPx()
                drawRoundRect(
                    color = dotColor,
                    topLeft = Offset(p.x - dotSize / 2f, p.y - dotSize / 2f),
                    size = Size(dotSize, dotSize),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            bars.forEachIndexed { idx, day ->
                val labelColor = when {
                    idx == peakIndex -> ProfileWalkColor
                    day.isToday -> Color.White
                    day.distanceMeters > 0.0 && day.distanceMeters / maxDist >= 0.35 -> ProfileBikeColor
                    else -> Color.White.copy(alpha = 0.50f)
                }
                Text(
                    text = day.dayLabel,
                    fontSize = 11.sp,
                    fontWeight = if (idx == peakIndex || day.isToday) FontWeight.Bold else FontWeight.Medium,
                    color = labelColor,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
