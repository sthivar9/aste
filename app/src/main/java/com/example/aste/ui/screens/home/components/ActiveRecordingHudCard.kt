package com.example.aste.ui.screens.home.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.screens.home.HomeAccentAmber
import com.example.aste.ui.screens.home.HomeAccentRed
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import java.util.Locale

@Composable
internal fun ActiveRecordingHudCard(
    viewModel: LocationViewModel,
    activeModeName: String,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    compact: Boolean = false,
    onRequestStop: () -> Unit
) {
    // Scoped collection keeps the 1-second timer tick from recomposing unrelated map controls.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val speedKmH = state.speedKmH?.toDouble() ?: 0.0
    val isWalkMode = activeModeName == "Walk"
    val thirdMetricLabel = if (isWalkMode) "Pace" else "Speed"
    val thirdMetricValue = if (isWalkMode) {
        TripAnalytics.formatPaceMinPerKm(speedKmH)
    } else {
        "${state.speedKmH ?: 0} km/h"
    }
    val altText = if (state.altitudeMeters != null && state.altitudeMeters != 0.0) {
        "${state.altitudeMeters!!.toInt()} m"
    } else {
        "--"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val durationText = formatDuration(state.recordingDurationSeconds, alwaysShowHours = true)
    val distanceText = String.format(Locale.US, "%.2f km", state.recordingDistanceMeters / 1000.0)
    val onTogglePause = {
        if (state.isPaused) viewModel.resumeRecording() else viewModel.pauseRecording()
    }

    if (compact) {
        val compactShape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .shadow(elevation = 10.dp, shape = compactShape, spotColor = palette.shadowColor)
                .clip(compactShape)
                .then(glassModifier)
                .border(width = 1.dp, color = palette.border, shape = compactShape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                RecordingStatusIndicator(
                    isPaused = state.isPaused,
                    label = if (state.isPaused) "Paused" else activeModeName,
                    pulseAlpha = pulseAlpha,
                    palette = palette,
                    fontSizeSp = 11f
                )
                Text(
                    text = "Alt $altText",
                    fontSize = 10.sp,
                    color = palette.contentSecondary,
                    maxLines = 1
                )
            }

            RecordingMetricsRow(
                durationText = durationText,
                distanceText = distanceText,
                thirdMetricLabel = thirdMetricLabel,
                thirdMetricValue = thirdMetricValue,
                palette = palette,
                modifier = Modifier.weight(1f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionPill(
                    icon = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    label = if (state.isPaused) "Resume" else "Pause",
                    contentDescription = if (state.isPaused) "Resume" else "Pause",
                    background = palette.activePill,
                    contentColor = palette.contentPrimary,
                    compact = true,
                    onClick = onTogglePause
                )
                HudActionPill(
                    icon = Icons.Default.Stop,
                    label = "Stop",
                    contentDescription = "Stop trip",
                    background = HomeAccentRed.copy(alpha = 0.90f),
                    contentColor = Color.White,
                    compact = true,
                    onClick = onRequestStop
                )
            }
        }
        return
    }

    val hudShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 10.dp, shape = hudShape, spotColor = palette.shadowColor)
            .clip(hudShape)
            .then(glassModifier)
            .border(width = 1.dp, color = palette.border, shape = hudShape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RecordingStatusIndicator(
                isPaused = state.isPaused,
                label = if (state.isPaused) "Paused • $activeModeName" else "Recording • $activeModeName",
                pulseAlpha = pulseAlpha,
                palette = palette,
                fontSizeSp = 12f
            )
            Text(
                text = "Alt $altText",
                fontSize = 11.sp,
                color = palette.contentSecondary
            )
        }

        RecordingMetricsRow(
            durationText = durationText,
            distanceText = distanceText,
            thirdMetricLabel = thirdMetricLabel,
            thirdMetricValue = thirdMetricValue,
            palette = palette,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HudActionPill(
                icon = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                label = if (state.isPaused) "Resume" else "Pause",
                contentDescription = if (state.isPaused) "Resume" else "Pause",
                background = palette.activePill,
                contentColor = palette.contentPrimary,
                compact = false,
                onClick = onTogglePause,
                modifier = Modifier.weight(1f)
            )
            HudActionPill(
                icon = Icons.Default.Stop,
                label = "Stop",
                contentDescription = "Stop trip",
                background = HomeAccentRed.copy(alpha = 0.90f),
                contentColor = Color.White,
                compact = false,
                onClick = onRequestStop,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RecordingStatusIndicator(
    isPaused: Boolean,
    label: String,
    pulseAlpha: Float,
    palette: FloatingChromePalette,
    fontSizeSp: Float
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (fontSizeSp <= 11f) 6.dp else 7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(if (isPaused) 1f else pulseAlpha)
                .clip(CircleShape)
                .background(if (isPaused) HomeAccentAmber else HomeAccentRed)
        )
        Text(
            text = label,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.contentPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun RecordingMetricsRow(
    durationText: String,
    distanceText: String,
    thirdMetricLabel: String,
    thirdMetricValue: String,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HudMetric(label = "Duration", value = durationText, palette = palette, modifier = Modifier.weight(1f))
        HudMetric(label = "Distance", value = distanceText, palette = palette, modifier = Modifier.weight(1f))
        HudMetric(label = thirdMetricLabel, value = thirdMetricValue, palette = palette, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HudActionPill(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    background: Color,
    contentColor: Color,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconSize: Dp = if (compact) 16.dp else 18.dp
    val spacerWidth: Dp = if (compact) 4.dp else 6.dp
    val verticalPadding: Dp = if (compact) 9.dp else 10.dp

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(background)
            .clickable(onClick = onClick)
            .let { if (compact) it.padding(horizontal = 14.dp, vertical = verticalPadding) else it.padding(vertical = verticalPadding) },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
        Spacer(modifier = Modifier.width(spacerWidth))
        Text(
            text = label,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun HudMetric(
    label: String,
    value: String,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.contentPrimary,
            maxLines = 1
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = palette.contentSecondary,
            maxLines = 1
        )
    }
}
