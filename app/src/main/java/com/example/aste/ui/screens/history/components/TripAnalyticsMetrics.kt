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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.AccelerationStats
import com.example.aste.utils.SpeedDistribution
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripHighlight
import com.example.aste.utils.formatCompactDuration
import java.util.Locale

@Composable
internal fun HighlightsStrip(
    highlights: List<TripHighlight>,
    onHighlightClick: (TripHighlight) -> Unit
) {
    val colors = AnalyticsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        highlights.forEach { item ->
            val (icon, accent) = when (item.title) {
                "Top Speed" -> Icons.Outlined.Bolt to colors.orange
                "Highest Point" -> Icons.Outlined.Terrain to colors.green
                "Stopped" -> Icons.Outlined.Timer to (if (colors.isLight) Color(0xFFD97706) else Color(0xFFFBBF24))
                else -> Icons.Outlined.PlayArrow to colors.blue
            }
            val clickable = item.targetIndex != null
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent.copy(alpha = if (colors.isLight) 0.10f else 0.13f))
                    .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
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
                    text = "${item.title}:",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
                Text(
                    text = item.value,
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
    }
}

@Composable
internal fun ThinGradientSpeedBar(
    speedRange: SpeedRange,
    displayMaxSpeedKmH: Double = speedRange.actualMaxKmH
) {
    val colors = AnalyticsPalette
    val isCapped = displayMaxSpeedKmH > speedRange.maxKmH + 0.5
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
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
                text = "Min ${TripAnalytics.formatSpeedValue(speedRange.minKmH)} km/h",
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.green,
                    fontFeatureSettings = "tnum"
                )
            )
            Text(
                text = if (isCapped) {
                    "Scale ${TripAnalytics.formatSpeedValue(speedRange.maxKmH)} • Max ${TripAnalytics.formatSpeedValue(displayMaxSpeedKmH)} km/h"
                } else {
                    "Max ${TripAnalytics.formatSpeedValue(displayMaxSpeedKmH)} km/h"
                },
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.red,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        if (speedRange.isDerivedFromPosition) {
            Text(
                text = "Derived from GPS distance/time",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.sp,
                color = colors.textMuted
            )
        }
    }
}

@Composable
internal fun TypoStatCell(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = AnalyticsPalette.textSecondary
) {
    val colors = AnalyticsPalette
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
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
    val colors = AnalyticsPalette
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.border, shape)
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
            MiniStat("Time", formatCompactDuration(elapsedSeconds))
            if (hasElevation) {
                MiniStat("Alt", String.format(Locale.US, "%.0f m", altitudeMeters))
            }
        }
        IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Clear selection",
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    val colors = AnalyticsPalette
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                fontFeatureSettings = "tnum"
            )
        )
        Text(
            text = label,
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 9.5.sp,
            color = colors.textSecondary
        )
    }
}

@Composable
internal fun SpeedDistributionSection(
    distribution: SpeedDistribution,
    speedRange: SpeedRange,
    animFraction: Float
) {
    val colors = AnalyticsPalette
    val t1 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) / 3.0
    val t2 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) * 2.0 / 3.0

    val yellowSegmentColor = if (colors.isLight) Color(0xFFEAB308) else Color(TripAnalytics.COLOR_YELLOW)
    val greenSegmentColor = colors.green
    val redSegmentColor = colors.red

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Speed Distribution",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary
        )

        // Subtle 2dp gaps + rounded corners between Green, Yellow, and Red segments
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animFraction.coerceIn(0f, 1f)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (distribution.slowPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.slowPercent.toFloat())
                            .clip(RoundedCornerShape(4.dp))
                            .background(greenSegmentColor)
                    )
                }
                if (distribution.moderatePercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.moderatePercent.toFloat())
                            .clip(RoundedCornerShape(4.dp))
                            .background(yellowSegmentColor)
                    )
                }
                if (distribution.fastPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.fastPercent.toFloat())
                            .clip(RoundedCornerShape(4.dp))
                            .background(redSegmentColor)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ZoneLegend(
                color = greenSegmentColor,
                title = "Slow ${distribution.slowPercent}%",
                range = "≤ ${TripAnalytics.formatSpeedValue(t1)} km/h"
            )
            ZoneLegend(
                color = yellowSegmentColor,
                title = "Steady ${distribution.moderatePercent}%",
                range = "${TripAnalytics.formatSpeedValue(t1)}–${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
            ZoneLegend(
                color = redSegmentColor,
                title = "Fast ${distribution.fastPercent}%",
                range = "> ${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
        }
    }
}

@Composable
private fun ZoneLegend(color: Color, title: String, range: String) {
    val colors = AnalyticsPalette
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
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        Text(
            text = range,
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 9.5.sp,
                color = colors.textSecondary,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

@Composable
internal fun AccelerationStatsSection(
    stats: AccelerationStats,
    animFraction: Float,
    onJumpToIndex: (Int) -> Unit
) {
    val colors = AnalyticsPalette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Acceleration & Braking",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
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
                    warningAccent = colors.orange,
                    modifier = Modifier.weight(1f)
                )
                EventCountPill(
                    label = "Hard Braking",
                    count = stats.hardBrakeCount,
                    warningAccent = colors.red,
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
    warningAccent: Color,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    val active = count > 0
    val bg = if (active) warningAccent.copy(alpha = if (colors.isLight) 0.11f else 0.14f) else colors.surfaceElevated
    val borderColor = if (active) warningAccent.copy(alpha = 0.36f) else colors.border
    val countColor = if (active) warningAccent else colors.textMuted
    val labelColor = if (active) colors.textPrimary else colors.textSecondary

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "$count",
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = countColor,
                fontFeatureSettings = "tnum"
            )
        )
    }
}
