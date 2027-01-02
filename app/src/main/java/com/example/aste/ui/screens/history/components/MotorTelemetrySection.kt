package com.example.aste.ui.screens.history.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.LaunchPerformanceStats
import com.example.aste.utils.LaunchRun
import com.example.aste.utils.SmoothnessStats
import com.example.aste.utils.TrafficFlowStats
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatCompactDuration
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Motor-focused telemetry block for Bike & Car trips:
 * - Smoothness Score badge (0–100) with hard-event density
 * - Tappable 0–60 km/h & 0–100 km/h launch tiles (jumps map/scrubber to the run)
 * - 4-zone Traffic Flow bar (Stopped / Traffic / City / Cruising)
 */
@Composable
internal fun MotorTelemetrySection(
    launchStats: LaunchPerformanceStats,
    trafficFlowStats: TrafficFlowStats,
    smoothnessStats: SmoothnessStats,
    animFraction: Float,
    onJumpToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    val anim = animFraction.coerceIn(0f, 1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section header + Smoothness Score pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MOTOR TELEMETRY",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.0.sp,
                color = colors.textSecondary
            )

            if (smoothnessStats.hasData) {
                val scoreColor = when {
                    smoothnessStats.score >= 90 -> colors.green
                    smoothnessStats.score >= 75 -> colors.cyan
                    smoothnessStats.score >= 55 -> colors.orange
                    else -> colors.red
                }
                val displayScore = (smoothnessStats.score * anim).roundToInt()

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = scoreColor.copy(alpha = if (colors.isLight) 0.12f else 0.16f),
                    border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.38f))
                ) {
                    Text(
                        text = "$displayScore · ${smoothnessStats.label}",
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // 0–60 and 0–100 km/h Launch Performance tiles
        if (launchStats.hasData) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LaunchTile(
                    label = "0–60 KM/H",
                    run = launchStats.best0To60,
                    icon = Icons.Outlined.Bolt,
                    accent = colors.orange,
                    anim = anim,
                    onJumpToIndex = onJumpToIndex,
                    modifier = Modifier.weight(1f)
                )
                LaunchTile(
                    label = "0–100 KM/H",
                    run = launchStats.best0To100,
                    icon = Icons.Outlined.Speed,
                    accent = colors.cyan,
                    anim = anim,
                    onJumpToIndex = onJumpToIndex,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Traffic Flow Breakdown (Stopped / Traffic / City / Cruising)
        if (trafficFlowStats.hasData) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "TRAFFIC FLOW",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = colors.textSecondary
                )

                // Proportional 4-segment pill bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surface),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (trafficFlowStats.stoppedSeconds > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(trafficFlowStats.stoppedSeconds.toFloat())
                                .fillMaxHeight()
                                .background(colors.red)
                        )
                    }
                    if (trafficFlowStats.trafficSeconds > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(trafficFlowStats.trafficSeconds.toFloat())
                                .fillMaxHeight()
                                .background(colors.orange)
                        )
                    }
                    if (trafficFlowStats.citySeconds > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(trafficFlowStats.citySeconds.toFloat())
                                .fillMaxHeight()
                                .background(colors.cyan)
                        )
                    }
                    if (trafficFlowStats.cruisingSeconds > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(trafficFlowStats.cruisingSeconds.toFloat())
                                .fillMaxHeight()
                                .background(colors.green)
                        )
                    }
                }

                // 2x2 Legend grid with % and duration
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TrafficLegendItem(
                            dotColor = colors.red,
                            label = "Stopped (<2)",
                            percent = trafficFlowStats.stoppedPercent,
                            durationSec = trafficFlowStats.stoppedSeconds,
                            modifier = Modifier.weight(1f)
                        )
                        TrafficLegendItem(
                            dotColor = colors.orange,
                            label = "Traffic (2–30)",
                            percent = trafficFlowStats.trafficPercent,
                            durationSec = trafficFlowStats.trafficSeconds,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TrafficLegendItem(
                            dotColor = colors.cyan,
                            label = "City (30–50)",
                            percent = trafficFlowStats.cityPercent,
                            durationSec = trafficFlowStats.citySeconds,
                            modifier = Modifier.weight(1f)
                        )
                        TrafficLegendItem(
                            dotColor = colors.green,
                            label = "Cruising (50+)",
                            percent = trafficFlowStats.cruisingPercent,
                            durationSec = trafficFlowStats.cruisingSeconds,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Smoothness context footnote
        if (smoothnessStats.hasData) {
            Text(
                text = String.format(
                    Locale.US,
                    "Smoothness based on %.1f hard accel/brake events per 10 km",
                    smoothnessStats.hardEventsPer10Km
                ),
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun LaunchTile(
    label: String,
    run: LaunchRun?,
    icon: ImageVector,
    accent: Color,
    anim: Float,
    onJumpToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    val clickModifier = if (run != null) {
        Modifier.clickable { onJumpToIndex(run.endIndex) }
    } else {
        Modifier
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (run != null) accent.copy(alpha = 0.30f) else colors.border
        ),
        modifier = modifier.then(clickModifier)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (run != null) accent else colors.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = label,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = if (run != null) accent else colors.textSecondary,
                    maxLines = 1
                )
            }
            Text(
                text = if (run != null) TripAnalytics.formatLaunchTime(run.durationSeconds * anim) else "—",
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (run != null) colors.textPrimary else colors.textSecondary,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1
            )
            Text(
                text = if (run != null) "Tap to locate" else "Not reached",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TrafficLegendItem(
    dotColor: Color,
    label: String,
    percent: Int,
    durationSec: Long,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 11.sp,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$percent% · ${formatCompactDuration(durationSec)}",
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1
        )
    }
}