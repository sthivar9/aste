package com.example.aste.ui.screens.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.model.GpsSignalQuality
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.rememberFloatingChromePalette
import com.example.aste.ui.screens.home.HomeAccentAmber
import com.example.aste.ui.screens.home.HomeAccentGreen
import com.example.aste.ui.screens.home.HomeAccentRed

@Composable
internal fun GpsStatusPill(
    quality: GpsSignalQuality,
    accuracyMeters: Float?,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val dotColor = when (quality) {
        GpsSignalQuality.STRONG -> HomeAccentGreen
        GpsSignalQuality.WEAK -> HomeAccentAmber
        GpsSignalQuality.LOST -> HomeAccentRed
    }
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

@Composable
internal fun ModeChipSelector(
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .then(glassModifier)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .alpha(if (enabled) 1f else 0.7f)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        TransportModeItems.forEachIndexed { index, (icon, label) ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (selected) palette.activePill else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(index) }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) palette.contentPrimary else palette.contentSecondary,
                    modifier = Modifier.size(18.dp)
                )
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
