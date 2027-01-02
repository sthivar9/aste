package com.example.aste.ui.screens.home.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.aste.data.model.GpsSignalQuality
import com.example.aste.data.model.classifyGpsQuality
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.rememberFloatingChromePalette
import com.example.aste.ui.screens.home.HomeAccentAmber
import com.example.aste.ui.screens.home.HomeAccentGreen
import com.example.aste.ui.screens.home.HomeAccentRed
import com.example.aste.ui.viewmodel.LocationViewModel
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun LiveGpsStatusPill(
    gpsBadgeFlow: StateFlow<LocationViewModel.GpsBadgeState>,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val gpsBadge by gpsBadgeFlow.collectAsStateWithLifecycle()
    val quality = classifyGpsQuality(gpsBadge.isGpsAvailable, gpsBadge.gpsAccuracyMeters)
    GpsStatusPill(
        quality = quality,
        accuracyMeters = gpsBadge.gpsAccuracyMeters,
        palette = palette,
        glassModifier = glassModifier
    )
}

@Composable
internal fun GpsStatusPill(
    quality: GpsSignalQuality,
    accuracyMeters: Float?,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = when (quality) {
            GpsSignalQuality.STRONG -> HomeAccentGreen
            GpsSignalQuality.WEAK -> HomeAccentAmber
            GpsSignalQuality.LOST -> HomeAccentRed
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "gpsDotColor"
    )
    val label = when {
        quality == GpsSignalQuality.LOST -> "No GPS"
        accuracyMeters != null -> "${accuracyMeters.toInt()}m"
        else -> "GPS"
    }

    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .then(glassModifier)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .padding(horizontal = 12.dp),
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
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.contentPrimary
        )
    }
}

private val TransportModeItems = listOf(
    Icons.AutoMirrored.Filled.DirectionsWalk to "Walk",
    Icons.AutoMirrored.Filled.DirectionsBike to "Bike",
    Icons.Default.DirectionsCar to "Car"
)

private val ModeSlotWidth = 40.dp

@Composable
internal fun ModeChipSelector(
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    showVehiclePickerIndicator: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, TransportModeItems.lastIndex)
    // GPU-only sliding pill highlight: animated offset is read strictly inside graphicsLayer
    val animatedIndexState = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "modeChipSlide"
    )
    val disabledAlphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.7f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "modeChipAlpha"
    )

    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .then(glassModifier)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .graphicsLayer { alpha = disabledAlphaState.value }
            .padding(3.dp)
    ) {
        // Sliding active pill background behind the 3 mode icons
        Box(
            modifier = Modifier
                .width(ModeSlotWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = animatedIndexState.value * ModeSlotWidth.toPx()
                }
                .clip(RoundedCornerShape(percent = 50))
                .background(palette.activePill)
        )

        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportModeItems.forEachIndexed { index, (icon, label) ->
                val selected = index == safeIndex
                val showChevron = selected && showVehiclePickerIndicator
                val tint by animateColorAsState(
                    targetValue = if (selected) palette.contentPrimary else palette.contentSecondary,
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "modeIconTint_$index"
                )
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .width(ModeSlotWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (index != safeIndex || showChevron) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (showChevron) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = "$label (tap to switch vehicle)",
                                tint = tint,
                                modifier = Modifier.size(16.dp)
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = tint.copy(alpha = 0.78f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LiquidGlassStatusBadge(
    message: String,
    iconColor: Color,
    modifier: Modifier = Modifier,
    palette: FloatingChromePalette = rememberFloatingChromePalette(isLightChrome = false),
    glassModifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = shape,
                spotColor = palette.shadowColor,
                ambientColor = palette.shadowColor
            )
            .clip(shape)
            .then(glassModifier)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = shape
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.contentPrimary
            )
        }
    }
}