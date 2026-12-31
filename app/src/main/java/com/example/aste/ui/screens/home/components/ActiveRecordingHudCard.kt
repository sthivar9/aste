package com.example.aste.ui.screens.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.screens.home.HomeAccentAmber
import com.example.aste.ui.screens.home.HomeAccentRed
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import com.example.aste.ui.theme.rememberPressMorphShape
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import kotlinx.coroutines.flow.StateFlow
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
    // Collect ONLY low-frequency recording status here; high-frequency timer/distance/speed/altitude
    // live inside tiny standalone leaf composables below so even HUD chrome skips per-second recomposition.
    val status by viewModel.recordingStatusState.collectAsStateWithLifecycle()
    val onTogglePause = {
        if (status.isPaused) viewModel.resumeRecording() else viewModel.pauseRecording()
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
                    isPaused = status.isPaused,
                    label = if (status.isPaused) "Paused" else activeModeName,
                    palette = palette,
                    fontSizeSp = 11f
                )
                LiveRecordingAltitudeText(
                    altitudeFlow = viewModel.liveAltitudeIntMeters,
                    palette = palette,
                    fontSizeSp = 10f
                )
            }

            LiveRecordingMetricsRow(
                durationFlow = viewModel.recordingDurationSeconds,
                distanceFlow = viewModel.recordingDistanceMeters,
                speedFlow = viewModel.liveSpeedKmH,
                isWalkMode = activeModeName == "Walk",
                palette = palette,
                modifier = Modifier.weight(1f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PauseResumeActionPill(
                    isPaused = status.isPaused,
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
                isPaused = status.isPaused,
                label = if (status.isPaused) "Paused • $activeModeName" else "Recording • $activeModeName",
                palette = palette,
                fontSizeSp = 12f
            )
            LiveRecordingAltitudeText(
                altitudeFlow = viewModel.liveAltitudeIntMeters,
                palette = palette,
                fontSizeSp = 11f
            )
        }

        LiveRecordingMetricsRow(
            durationFlow = viewModel.recordingDurationSeconds,
            distanceFlow = viewModel.recordingDistanceMeters,
            speedFlow = viewModel.liveSpeedKmH,
            isWalkMode = activeModeName == "Walk",
            palette = palette,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PauseResumeActionPill(
                isPaused = status.isPaused,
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
private fun LiveRecordingAltitudeText(
    altitudeFlow: StateFlow<Int?>,
    palette: FloatingChromePalette,
    fontSizeSp: Float
) {
    val altInt by altitudeFlow.collectAsStateWithLifecycle()
    val altText = if (altInt != null) "$altInt m" else "--"
    Text(
        text = "Alt $altText",
        fontSize = fontSizeSp.sp,
        color = palette.contentSecondary,
        maxLines = 1,
        softWrap = false
    )
}

@Composable
private fun LiveRecordingMetricsRow(
    durationFlow: StateFlow<Long>,
    distanceFlow: StateFlow<Double>,
    speedFlow: StateFlow<Int?>,
    isWalkMode: Boolean,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiveRecordingDurationMetric(
            durationFlow = durationFlow,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        LiveRecordingDistanceMetric(
            distanceFlow = distanceFlow,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        LiveRecordingSpeedMetric(
            speedFlow = speedFlow,
            isWalkMode = isWalkMode,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LiveRecordingDurationMetric(
    durationFlow: StateFlow<Long>,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    val seconds by durationFlow.collectAsStateWithLifecycle()
    HudMetric(
        label = "Duration",
        value = formatDuration(seconds, alwaysShowHours = true),
        palette = palette,
        modifier = modifier
    )
}

@Composable
private fun LiveRecordingDistanceMetric(
    distanceFlow: StateFlow<Double>,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    val meters by distanceFlow.collectAsStateWithLifecycle()
    HudMetric(
        label = "Distance",
        value = String.format(Locale.US, "%.2f km", meters / 1000.0),
        palette = palette,
        modifier = modifier
    )
}

@Composable
private fun LiveRecordingSpeedMetric(
    speedFlow: StateFlow<Int?>,
    isWalkMode: Boolean,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    val speedKmHInt by speedFlow.collectAsStateWithLifecycle()
    val label = if (isWalkMode) "Pace" else "Speed"
    val value = if (isWalkMode) {
        TripAnalytics.formatPaceMinPerKm((speedKmHInt ?: 0).toDouble())
    } else {
        "${speedKmHInt ?: 0} km/h"
    }
    HudMetric(label = label, value = value, palette = palette, modifier = modifier)
}

@Composable
private fun RecordingStatusIndicator(
    isPaused: Boolean,
    label: String,
    palette: FloatingChromePalette,
    fontSizeSp: Float
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (fontSizeSp <= 11f) 6.dp else 7.dp)
    ) {
        if (isPaused) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(HomeAccentAmber)
            )
        } else {
            val infiniteTransition = rememberInfiniteTransition(label = "recBreath")
            val pulseAlphaState = infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0.32f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 750),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "recDotAlpha"
            )
            val pulseScaleState = infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 1.24f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 750),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "recDotScale"
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        val s = pulseScaleState.value
                        alpha = pulseAlphaState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(HomeAccentRed)
            )
        }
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
private fun PauseResumeActionPill(
    isPaused: Boolean,
    background: Color,
    contentColor: Color,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconSize: Dp = if (compact) 16.dp else 18.dp
    val spacerWidth: Dp = if (compact) 4.dp else 6.dp
    val verticalPadding: Dp = if (compact) 9.dp else 10.dp
    val interactionSource = rememberPressInteractionSource()
    val pillShape = rememberPressMorphShape(
        interactionSource = interactionSource,
        restCornerRadius = if (compact) 18.dp else 20.dp,
        pressedCornerRadius = 10.dp
    )

    Box(
        modifier = modifier
            .pressScale(interactionSource)
            .clip(pillShape)
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .let { if (compact) it.padding(horizontal = 14.dp, vertical = verticalPadding) else it.padding(vertical = verticalPadding) },
        contentAlignment = Alignment.Center
    ) {
        val swapEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val swapSpatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = isPaused,
            transitionSpec = {
                (fadeIn(swapEffects) +
                    scaleIn(initialScale = 0.86f, animationSpec = swapSpatial)) togetherWith
                    (fadeOut(swapEffects) +
                        scaleOut(targetScale = 0.86f, animationSpec = swapSpatial))
            },
            label = "pauseResumeSwap"
        ) { paused ->
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = if (paused) "Resume" else "Pause",
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
                Spacer(modifier = Modifier.width(spacerWidth))
                Text(
                    text = if (paused) "Resume" else "Pause",
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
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
    val interactionSource = rememberPressInteractionSource()
    val pillShape = rememberPressMorphShape(
        interactionSource = interactionSource,
        restCornerRadius = if (compact) 18.dp else 20.dp,
        pressedCornerRadius = 10.dp
    )

    Row(
        modifier = modifier
            .pressScale(interactionSource)
            .clip(pillShape)
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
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
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.contentPrimary,
                fontFeatureSettings = "tnum"
            ),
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
