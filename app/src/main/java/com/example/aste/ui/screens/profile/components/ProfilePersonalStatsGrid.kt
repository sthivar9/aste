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
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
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
 * Frameless 2×2 motor-telemetry Personal Records grid with vibrant outlined icons,
 * color-coded uppercase labels, bold tabular values, and inset hairline dividers.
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
    val hasSpeedRecord = bestMaxSpeedKmH > 0.0
    val longestRunSession = records.longestDistance
    val longestClimbSession = records.biggestClimb
    val longestDurSession = records.longestDuration

    val animatedMaxSpeed = bestMaxSpeedKmH * countUpFraction
    val animatedAvgSpeed = avgSpeedKmH * countUpFraction
    val animatedLongestMeters = (longestRunSession?.distanceMeters ?: 0.0) * countUpFraction
    val animatedBiggestClimbM = (longestClimbSession?.elevationGainMeters ?: 0.0) * countUpFraction

    val topSpeedSubtitle = records.fastestSpeed?.let { session ->
        val label = session.title?.trim()?.ifEmpty { "Peak Effort" } ?: "Peak Effort"
        "${session.transportMode} · $label"
    } ?: "No top speed yet"

    val longestRunValue = if (longestRunSession != null) {
        if (animatedLongestMeters >= 1000.0) {
            String.format(Locale.US, "%.1f km", animatedLongestMeters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", animatedLongestMeters)
        }
    } else {
        "—"
    }
    val longestRunSubtitle = longestRunSession?.let { session ->
        "${session.transportMode} · ${formatTotalDuration(session.durationSeconds)}"
    } ?: "No distance record"

    val avgSpeedSubtitle = longestDurSession?.let { session ->
        "Longest ${formatTotalDuration(session.durationSeconds)}"
    } ?: "Overall Average"

    val biggestClimbSubtitle = longestClimbSession?.let { session ->
        if (session.maxElevationMeters > 0.0) {
            String.format(Locale.US, "%s · Peak %.0f m", session.transportMode, session.maxElevationMeters)
        } else {
            "${session.transportMode} · Elevation Gain"
        }
    } ?: "No climb recorded"

    val topLeft = ProfileStatCellData(
        icon = Icons.Outlined.Bolt,
        label = "TOP SPEED",
        value = if (hasSpeedRecord) "${TripAnalytics.formatSpeedValue(animatedMaxSpeed)} km/h" else "—",
        subtitle = topSpeedSubtitle,
        accent = ProfilePalette.Orange,
        targetSession = records.fastestSpeed
    )
    val topRight = ProfileStatCellData(
        icon = Icons.Outlined.Route,
        label = "LONGEST RUN",
        value = longestRunValue,
        subtitle = longestRunSubtitle,
        accent = ProfilePalette.Cyan,
        targetSession = longestRunSession
    )
    val bottomLeft = ProfileStatCellData(
        icon = Icons.Outlined.Speed,
        label = "AVG SPEED",
        value = if (avgSpeedKmH > 0.0) "${TripAnalytics.formatSpeedValue(animatedAvgSpeed)} km/h" else "—",
        subtitle = avgSpeedSubtitle,
        accent = ProfilePalette.Green,
        targetSession = longestDurSession
    )
    val bottomRight = ProfileStatCellData(
        icon = Icons.Outlined.Terrain,
        label = "BIGGEST CLIMB",
        value = if (longestClimbSession != null) String.format(Locale.US, "%.0f m", animatedBiggestClimbM) else "—",
        subtitle = biggestClimbSubtitle,
        accent = ProfilePalette.Purple,
        targetSession = longestClimbSession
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