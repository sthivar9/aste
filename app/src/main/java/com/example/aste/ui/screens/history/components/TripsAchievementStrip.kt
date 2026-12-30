package com.example.aste.ui.screens.history.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.TripTileBadge

fun tripBadgeIcon(iconKey: String): ImageVector = when (iconKey) {
    "trophy" -> Icons.Default.EmojiEvents
    "medal" -> Icons.Default.MilitaryTech
    "bike" -> Icons.AutoMirrored.Filled.DirectionsBike
    "walk" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "car" -> Icons.Default.DirectionsCar
    "bolt" -> Icons.Default.Bolt
    "speed" -> Icons.Default.Speed
    "mountain" -> Icons.Default.Terrain
    "fire" -> Icons.Default.LocalFireDepartment
    "night" -> Icons.Default.NightsStay
    "sunrise" -> Icons.Default.WbTwilight
    "weekend" -> Icons.Default.Weekend
    "flag" -> Icons.Default.Flag
    "route" -> Icons.Default.Route
    "timer" -> Icons.Default.Timer
    else -> Icons.Default.EmojiEvents
}

/**
 * Compact Achievements pill strip with subtle translucent tinted pills and thin borders.
 */
@Composable
fun TripsAchievementStrip(
    pills: List<TripTileBadge>,
    palette: AstePalette,
    onViewAllClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (pills.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EmojiEvents,
                    contentDescription = null,
                    tint = palette.prGold,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Achievements",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.1).sp,
                    color = palette.textPrimary
                )
            }
            Row(
                modifier = Modifier
                    .clickable(onClick = onViewAllClick)
                    .padding(vertical = 2.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "View all",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF818CF8)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "View all achievements",
                    tint = Color(0xFF818CF8),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(pills, key = { it.id }) { pill ->
                val accent = Color(pill.tone.colorArgb)
                Surface(
                    color = accent.copy(alpha = if (palette.isLight) 0.10f else 0.12f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(0.8.dp, accent.copy(alpha = if (palette.isLight) 0.36f else 0.40f)),
                    modifier = Modifier.semantics { contentDescription = "Unlocked achievement: ${pill.label}" }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = tripBadgeIcon(pill.iconKey),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = pill.label,
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (palette.isLight) palette.textPrimary else Color(0xFFF0F6FC),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
