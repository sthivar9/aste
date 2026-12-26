package com.example.aste.ui.screens.history.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.utils.SpeedDistribution
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripHighlight
import com.example.aste.utils.formatDuration
import java.util.Locale

@Composable
internal fun HighlightsStrip(
    highlights: List<TripHighlight>,
    onHighlightClick: (TripHighlight) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        highlights.forEach { item ->
            val (icon, accent) = when (item.title) {
                "Top Speed" -> Icons.Default.Bolt to Color(0xFFFF5722)
                "Highest Point" -> Icons.Default.Terrain to Color(0xFF00C853)
                "Stopped" -> Icons.Default.Timer to Color(0xFFFFB74D)
                else -> Icons.Default.PlayArrow to Color(0xFF448AFF)
            }
            val clickable = item.targetIndex != null
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                    .then(
                        if (clickable) Modifier.clickable { onHighlightClick(item) } else Modifier
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = item.title,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${item.title}: ",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
                Text(
                    text = item.value,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
internal fun ThinGradientSpeedBar(speedRange: SpeedRange) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(TripAnalytics.COLOR_GREEN),
                            Color(TripAnalytics.COLOR_YELLOW),
                            Color(TripAnalytics.COLOR_ORANGE),
                            Color(TripAnalytics.COLOR_RED)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Min Speed ${TripAnalytics.formatSpeedValue(speedRange.minKmH)} km/h",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color(TripAnalytics.COLOR_GREEN)
            )
            Text(
                text = "Max Speed ${TripAnalytics.formatSpeedValue(speedRange.maxKmH)} km/h",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color(TripAnalytics.COLOR_RED)
            )
        }

        if (speedRange.isDerivedFromPosition) {
            Text(
                text = "Derived from GPS distance/time",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
internal fun TypoStatCell(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.50f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.52f),
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

@Composable
internal fun ScrubReadoutBanner(
    speedKmH: Double,
    altitudeMeters: Double,
    hasElevation: Boolean,
    distanceKm: Double,
    elapsedSeconds: Long,
    onClear: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1E2130))
            .border(1.dp, Color(TripAnalytics.COLOR_YELLOW).copy(alpha = 0.45f), shape)
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MiniStat("Speed", "${TripAnalytics.formatSpeedValue(speedKmH)} km/h")
            MiniStat("Dist", String.format(Locale.US, "%.2f km", distanceKm))
            MiniStat("Time", formatDuration(elapsedSeconds))
            if (hasElevation) {
                MiniStat("Alt", String.format(Locale.US, "%.0f m", altitudeMeters))
            }
        }
        IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear selection",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(text = label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.55f))
    }
}

@Composable
internal fun SpeedDistributionSection(
    distribution: SpeedDistribution,
    speedRange: SpeedRange,
    animFraction: Float
) {
    val t1 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) / 3.0
    val t2 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) * 2.0 / 3.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Speed Distribution",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF2C3044))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animFraction.coerceIn(0f, 1f))
            ) {
                if (distribution.slowPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.slowPercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_GREEN))
                    )
                }
                if (distribution.moderatePercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.moderatePercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_ORANGE))
                    )
                }
                if (distribution.fastPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.fastPercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_RED))
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_GREEN),
                title = "Slow ${distribution.slowPercent}%",
                range = "≤ ${TripAnalytics.formatSpeedValue(t1)} km/h"
            )
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_ORANGE),
                title = "Steady ${distribution.moderatePercent}%",
                range = "${TripAnalytics.formatSpeedValue(t1)}–${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_RED),
                title = "Fast ${distribution.fastPercent}%",
                range = "> ${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
        }
    }
}

@Composable
private fun ZoneLegend(color: Color, title: String, range: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
        Text(
            text = range,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.55f)
        )
    }
}

@Composable
internal fun AccelerationStatsSection(
    stats: com.example.aste.utils.AccelerationStats,
    animFraction: Float,
    onJumpToIndex: (Int) -> Unit
) {
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Acceleration & Braking",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Color(0xFF171A26))
                .border(1.dp, Color.White.copy(alpha = 0.08f), cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TypoStatCell(
                    label = "Peak Accel",
                    value = "+${TripAnalytics.formatAccelerationValue(stats.peakAccelerationMs2 * animFraction)}",
                    unit = "m/s²",
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (stats.peakAccelIndex != null) {
                                Modifier.clickable { onJumpToIndex(stats.peakAccelIndex) }
                            } else {
                                Modifier
                            }
                        )
                )
                TypoStatCell(
                    label = "Peak Braking",
                    value = "-${TripAnalytics.formatAccelerationValue(stats.peakDecelerationMs2 * animFraction)}",
                    unit = "m/s²",
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (stats.peakDecelIndex != null) {
                                Modifier.clickable { onJumpToIndex(stats.peakDecelIndex) }
                            } else {
                                Modifier
                            }
                        )
                )
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                TypoStatCell(
                    label = "Avg Accel",
                    value = "+${TripAnalytics.formatAccelerationValue(stats.avgAccelerationMs2 * animFraction)}",
                    unit = "m/s²",
                    modifier = Modifier.weight(1f)
                )
                TypoStatCell(
                    label = "Avg Braking",
                    value = "-${TripAnalytics.formatAccelerationValue(stats.avgDecelerationMs2 * animFraction)}",
                    unit = "m/s²",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EventCountPill(
                    label = "Hard Accel",
                    count = stats.hardAccelCount,
                    accent = Color(TripAnalytics.COLOR_ORANGE),
                    modifier = Modifier.weight(1f)
                )
                EventCountPill(
                    label = "Hard Braking",
                    count = stats.hardBrakeCount,
                    accent = Color(TripAnalytics.COLOR_RED),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EventCountPill(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "$count",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}
