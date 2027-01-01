package com.example.aste.ui.screens.home.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.MapDirectionButton
import com.example.aste.ui.screens.home.Map3dToggleButton
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import kotlinx.coroutines.flow.StateFlow

/**
 * Unified portrait (vertical [Column]) and compact-landscape (horizontal [Row])
 * stack for altitude badge, 3D toggle, compass/heading toggle, and recenter action.
 */
@Composable
internal fun HomeMapActionStack(
    isCompactHeight: Boolean,
    showAltitudeBadge: Boolean,
    altitudeMeters: Double?,
    is3dEnabled: Boolean,
    currentMapBearing: Double,
    isHeadingFollowEnabled: Boolean,
    isCompassHeading: Boolean,
    isFollowingUser: Boolean,
    hasLocation: Boolean,
    buttonSize: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    onToggle3d: () -> Unit,
    onDirectionClick: () -> Unit,
    onRecenterClick: () -> Unit,
    modifier: Modifier = Modifier,
    altitudeIntFlow: StateFlow<Int?>? = null
) {
    val content: @Composable () -> Unit = {
        if (altitudeIntFlow != null && showAltitudeBadge) {
            LiveAltitudeCircleBadge(
                altitudeFlow = altitudeIntFlow,
                size = buttonSize,
                palette = palette,
                glassModifier = glassModifier
            )
        } else if (showAltitudeBadge && altitudeMeters != null) {
            AltitudeCircleBadge(
                altitudeMeters = altitudeMeters,
                size = buttonSize,
                palette = palette,
                glassModifier = glassModifier
            )
        }

        Map3dToggleButton(
            is3dEnabled = is3dEnabled,
            size = buttonSize,
            palette = palette,
            glassModifier = glassModifier,
            onClick = onToggle3d
        )

        MapDirectionButton(
            bearingDegrees = currentMapBearing,
            isAlignedToTravelDirection = isHeadingFollowEnabled,
            isCompassHeading = isCompassHeading,
            onClick = onDirectionClick,
            size = buttonSize,
            shape = CircleShape,
            backgroundModifier = glassModifier,
            borderColor = palette.border,
            iconColor = palette.contentPrimary,
            inactiveIconColor = palette.contentSecondary,
            activeFillColor = palette.activePill,
            shadowColor = palette.shadowColor,
            monochrome = true
        )

        RecenterCircleButton(
            isFollowingUser = isFollowingUser,
            hasLocation = hasLocation,
            size = buttonSize,
            palette = palette,
            glassModifier = glassModifier,
            onClick = onRecenterClick
        )
    }

    if (isCompactHeight) {
        // Horizontal row keeps landscape vertical budget small so the HUD never clips Pause/Stop
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { content() }
    } else {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { content() }
    }
}

@Composable
internal fun LiveAltitudeCircleBadge(
    altitudeFlow: StateFlow<Int?>,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val altInt by altitudeFlow.collectAsStateWithLifecycle()
    altInt?.let { alt ->
        AltitudeCircleBadge(
            altitudeMeters = alt.toDouble(),
            size = size,
            palette = palette,
            glassModifier = glassModifier
        )
    }
}

@Composable
internal fun AltitudeCircleBadge(
    altitudeMeters: Double,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(glassModifier)
            .border(1.dp, palette.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${altitudeMeters.toInt()}",
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = if (size <= 40.dp) 11.sp else 12.5.sp,
                    lineHeight = if (size <= 40.dp) 12.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.contentPrimary,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "m",
                fontSize = if (size <= 40.dp) 8.sp else 9.sp,
                lineHeight = if (size <= 40.dp) 9.sp else 10.sp,
                fontWeight = FontWeight.Medium,
                color = palette.contentSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun RecenterCircleButton(
    isFollowingUser: Boolean,
    hasLocation: Boolean,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    onClick: () -> Unit
) {
    val interactionSource = rememberPressInteractionSource()
    Box(
        modifier = Modifier
            .size(size)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .then(glassModifier)
            .background(if (isFollowingUser) palette.activePill else Color.Transparent)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!hasLocation) {
            CircularProgressIndicator(
                modifier = Modifier.size(if (size <= 40.dp) 18.dp else 20.dp),
                color = palette.contentPrimary,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                imageVector = if (isFollowingUser) Icons.Default.MyLocation else Icons.Default.LocationSearching,
                contentDescription = "Recenter on my location",
                tint = if (isFollowingUser) palette.contentPrimary else palette.contentSecondary,
                modifier = Modifier.size(if (size <= 40.dp) 18.dp else 22.dp)
            )
        }
    }
}

@Composable
internal fun FloatingCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val interactionSource = rememberPressInteractionSource()
    // Single flattened glass circle matching GpsStatusPill and ModeChipSelector
    Box(
        modifier = Modifier
            .size(40.dp)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .then(glassModifier)
            .border(1.dp, palette.border, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.contentPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}
