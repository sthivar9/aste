package com.example.aste.ui.screens.history.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.screens.history.REPLAY_SPEED_MULTIPLIERS
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatCompactDuration
import java.util.Locale

@Composable
internal fun ReplayControlRow(
    isReplaying: Boolean,
    isReplayActive: Boolean,
    progress: Float,
    speedMultiplier: Int,
    skipStopsEnabled: Boolean,
    elapsedSeconds: Long,
    totalSeconds: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSelectSpeed: (Int) -> Unit,
    onToggleSkipStops: () -> Unit,
    onStopReplay: () -> Unit
) {
    val colors = AnalyticsPalette
    val haptics = LocalHapticFeedback.current
    val playInteraction = rememberPressInteractionSource()
    val iconEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val iconSpatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .pressScale(playInteraction)
                    .clip(CircleShape)
                    .background(colors.green)
                    .clickable(
                        interactionSource = playInteraction,
                        indication = LocalIndication.current
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePlay()
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isReplaying,
                    transitionSpec = {
                        (fadeIn(iconEffects) + scaleIn(initialScale = 0.8f, animationSpec = iconSpatial)) togetherWith
                            (fadeOut(iconEffects) + scaleOut(targetScale = 0.8f, animationSpec = iconSpatial))
                    },
                    label = "replayPlayPauseMorph"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (playing) "Pause replay" else "Play replay",
                        tint = colors.onGreen,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                val sliderState = remember { SliderState(value = progress) }
                LaunchedEffect(progress) {
                    if (kotlin.math.abs(sliderState.value - progress) > 0.001f) {
                        sliderState.value = progress
                    }
                }
                Slider(
                    state = sliderState,
                    onValueChange = { newValue ->
                        sliderState.value = newValue
                        onSeek(newValue)
                    },
                    onValueChangeFinished = null,
                    modifier = Modifier.height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = if (colors.isLight) colors.green else Color.White,
                        activeTrackColor = colors.green,
                        inactiveTrackColor = if (colors.isLight) Color(0xFFCBD5E1) else Color.White.copy(alpha = 0.16f)
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatCompactDuration(elapsedSeconds),
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Text(
                        text = "${speedMultiplier}x Real-Time",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textMuted
                    )
                    Text(
                        text = formatCompactDuration(totalSeconds),
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }

            if (isReplayActive) {
                IconButton(onClick = onStopReplay, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Exit replay",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Bottom controls strip: 1x | 2x | 4x | 8x speed pills + Skip Stops toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                REPLAY_SPEED_MULTIPLIERS.forEach { mult ->
                    val selected = mult == speedMultiplier
                    val chipInteraction = rememberPressInteractionSource()
                    val bg by animateColorAsState(
                        targetValue = if (selected) colors.blue else colors.surfaceElevated,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "speedBg_$mult"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) Color.White else colors.textSecondary,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "speedFg_$mult"
                    )
                    Box(
                        modifier = Modifier
                            .pressScale(chipInteraction)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .border(
                                width = 1.dp,
                                color = if (selected) Color.Transparent else colors.border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = LocalIndication.current
                            ) {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSpeed(mult)
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mult}x",
                            style = TextStyle(
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = fg,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }

            // Skip Stops toggle chip
            val skipInteraction = rememberPressInteractionSource()
            val skipBg by animateColorAsState(
                targetValue = if (skipStopsEnabled) colors.green.copy(alpha = if (colors.isLight) 0.14f else 0.18f) else colors.surfaceElevated,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "skipBg"
            )
            val skipFg by animateColorAsState(
                targetValue = if (skipStopsEnabled) colors.green else colors.textSecondary,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "skipFg"
            )
            Row(
                modifier = Modifier
                    .pressScale(skipInteraction)
                    .clip(RoundedCornerShape(999.dp))
                    .background(skipBg)
                    .border(
                        width = 1.dp,
                        color = if (skipStopsEnabled) colors.green.copy(alpha = 0.45f) else colors.border,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable(
                        interactionSource = skipInteraction,
                        indication = LocalIndication.current
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSkipStops()
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FastForward,
                    contentDescription = null,
                    tint = skipFg,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Skip Stops",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = if (skipStopsEnabled) FontWeight.Bold else FontWeight.Medium,
                    color = skipFg
                )
            }
        }
    }
}

/**
 * Compact floating live telemetry pill shown right above the replay bar in fullscreen mode.
 * Isolated into its own composable so Mapbox never recomposes as numbers tick.
 */
@Composable
internal fun FullscreenTelemetryPill(
    speedKmH: Double,
    distanceMeters: Double,
    elapsedSeconds: Long,
    altitudeMeters: Double,
    hasElevation: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = colors.floatingSurface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TelemetryDatum("${TripAnalytics.formatSpeedValue(speedKmH)} km/h", colors.blue)
            TelemetryDivider()
            TelemetryDatum(String.format(Locale.US, "%.2f km", distanceMeters / 1000.0), colors.textPrimary)
            TelemetryDivider()
            TelemetryDatum(formatCompactDuration(elapsedSeconds), colors.textPrimary)
            if (hasElevation) {
                TelemetryDivider()
                TelemetryDatum(String.format(Locale.US, "%.0f m", altitudeMeters), colors.green)
            }
        }
    }
}

@Composable
private fun TelemetryDatum(text: String, color: Color) {
    Text(
        text = text,
        style = TextStyle(
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            fontFeatureSettings = "tnum"
        ),
        maxLines = 1,
        softWrap = false
    )
}

@Composable
private fun TelemetryDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(12.dp)
            .background(AnalyticsPalette.hairline)
    )
}
