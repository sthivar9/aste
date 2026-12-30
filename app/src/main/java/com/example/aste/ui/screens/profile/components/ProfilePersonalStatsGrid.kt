package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.PersonalRecords
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatTotalDuration
import java.util.Locale

private data class ProfileStatCellData(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val subtitle: String,
    val accent: Color,
    val targetSession: RideSessionEntity?
)

/**
 * Frameless 2×2 Personal Stats grid with vibrant outlined icons, color-coded uppercase labels,
 * bold tabular values, and inset hairline dividers.
 */
@Composable
internal fun ProfilePersonalStatsGrid(
    records: PersonalRecords,
    avgSpeedKmH: Double,
    bestMaxSpeedKmH: Double,
    countUpFraction: Float,
    onTripSelected: (RideSessionEntity) -> Unit,
    onOriginCaptured: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val longestDurSec = ((records.longestDuration?.durationSeconds ?: 0L) * countUpFraction).toLong()
    val animatedAvgSpeed = avgSpeedKmH * countUpFraction
    val animatedMaxSpeed = bestMaxSpeedKmH * countUpFraction
    val biggestClimbM = ((records.biggestClimb?.elevationGainMeters ?: 0.0) * countUpFraction)

    val topLeft = ProfileStatCellData(
        icon = Icons.Outlined.Timer,
        label = "DURATION",
        value = formatTotalDuration(longestDurSec),
        subtitle = "Longest Trip",
        accent = ProfilePalette.Cyan,
        targetSession = records.longestDuration
    )
    val topRight = ProfileStatCellData(
        icon = Icons.Outlined.Speed,
        label = "AVG SPEED",
        value = "${TripAnalytics.formatSpeedValue(animatedAvgSpeed)} km/h",
        subtitle = "Top Speed ${TripAnalytics.formatSpeedValue(bestMaxSpeedKmH)} km/h",
        accent = ProfilePalette.Green,
        targetSession = records.fastestSpeed
    )
    val bottomLeft = ProfileStatCellData(
        icon = Icons.Outlined.Bolt,
        label = "MAX SPEED",
        value = "${TripAnalytics.formatSpeedValue(animatedMaxSpeed)} km/h",
        subtitle = "Best Effort",
        accent = ProfilePalette.Orange,
        targetSession = records.fastestSpeed
    )
    val bottomRight = ProfileStatCellData(
        icon = Icons.Outlined.Terrain,
        label = "ELEV. GAIN",
        value = String.format(Locale.US, "%.0f m", biggestClimbM),
        subtitle = "Biggest Climb",
        accent = ProfilePalette.Purple,
        targetSession = records.biggestClimb
    )

    Column(modifier = modifier.fillMaxWidth()) {
        StatGridRow(topLeft, topRight, onTripSelected, onOriginCaptured)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ProfilePalette.Hairline)
        )
        StatGridRow(bottomLeft, bottomRight, onTripSelected, onOriginCaptured)
    }
}

@Composable
private fun StatGridRow(
    left: ProfileStatCellData,
    right: ProfileStatCellData,
    onTripSelected: (RideSessionEntity) -> Unit,
    onOriginCaptured: (Offset) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatGridCell(
            data = left,
            onTripSelected = onTripSelected,
            onOriginCaptured = onOriginCaptured,
            modifier = Modifier
                .weight(1f)
                .padding(top = 13.dp, bottom = 13.dp, end = 12.dp)
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .padding(vertical = 10.dp)
                .background(ProfilePalette.Hairline)
        )
        StatGridCell(
            data = right,
            onTripSelected = onTripSelected,
            onOriginCaptured = onOriginCaptured,
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp, top = 13.dp, bottom = 13.dp)
        )
    }
}

@Composable
private fun StatGridCell(
    data: ProfileStatCellData,
    onTripSelected: (RideSessionEntity) -> Unit,
    onOriginCaptured: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val clickModifier = if (data.targetSession != null) {
        Modifier
            .onGloballyPositioned { coords = it }
            .clickable {
                coords?.takeIf { it.isAttached }?.let { onOriginCaptured(it.boundsInRoot().center) }
                onTripSelected(data.targetSession)
            }
    } else {
        Modifier
    }

    Row(
        modifier = modifier.then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = data.icon,
            contentDescription = data.label,
            tint = data.accent,
            modifier = Modifier.size(23.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = data.label,
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = data.accent,
                maxLines = 1
            )
            Text(
                text = data.value,
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = ProfilePalette.TextPrimary,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = data.subtitle,
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = ProfilePalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
