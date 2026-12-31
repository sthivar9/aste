package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.ModeSummary
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatTotalDuration
import java.util.Locale
import kotlin.math.roundToInt

private data class BreakdownModeMeta(
    val modeKey: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color
)

/**
 * Frameless 3-column activity breakdown for Biking, Walking, and Driving separated by thin dividers.
 */
@Composable
internal fun ProfileActivityBreakdown(
    breakdown: List<ModeSummary>,
    countUpFraction: Float,
    modifier: Modifier = Modifier
) {
    val colors = ProfilePalette
    val orderedModes = listOf(
        BreakdownModeMeta("Bike", "Biking", Icons.AutoMirrored.Filled.DirectionsBike, colors.BikeAccent),
        BreakdownModeMeta("Walk", "Walking", Icons.AutoMirrored.Filled.DirectionsWalk, colors.WalkAccent),
        BreakdownModeMeta("Car", "Driving", Icons.Default.DirectionsCar, colors.CarAccent)
    )
    val byMode = breakdown.associateBy { it.mode }
    val totalDistM = breakdown.sumOf { it.distanceMeters }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        orderedModes.forEachIndexed { idx, meta ->
            val summary = byMode[meta.modeKey] ?: ModeSummary(
                mode = meta.modeKey,
                count = 0,
                distanceMeters = 0.0,
                durationSeconds = 0L,
                avgSpeedKmH = 0.0
            )
            val pct = if (totalDistM > 0.0 && summary.distanceMeters > 0.0) {
                ((summary.distanceMeters / totalDistM) * 100.0).roundToInt()
            } else {
                0
            }
            val animatedKm = (summary.distanceMeters / 1000.0) * countUpFraction
            val isActiveMode = meta.modeKey != "Car"
            val labelText = if (isActiveMode && pct > 0) "${meta.label} $pct%" else meta.label

            val metaText = buildString {
                append("${summary.count} trip${if (summary.count != 1) "s" else ""}")
                append(" • ${formatTotalDuration(summary.durationSeconds)}")
                if (summary.avgSpeedKmH >= 0.5) {
                    append(" • ${TripAnalytics.formatSpeedValue(summary.avgSpeedKmH)} km/h")
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = if (idx == 0) 0.dp else 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = meta.icon,
                        contentDescription = meta.label,
                        tint = meta.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = labelText,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = meta.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = String.format(Locale.US, "%.1f km", animatedKm),
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 19.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = ProfilePalette.TextPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )

                Text(
                    text = metaText,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = ProfilePalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (idx < orderedModes.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp)
                        .background(ProfilePalette.Hairline)
                )
            }
        }
    }
}
