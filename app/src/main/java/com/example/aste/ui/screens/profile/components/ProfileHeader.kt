package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.formatTotalDuration
import java.util.Locale

@Composable
internal fun ProfileTopBar(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Profile",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
            color = ProfilePalette.TextPrimary
        )
        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = "Tracking & Power Settings",
                tint = ProfilePalette.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun ProfileAthleteHeader(
    profileName: String,
    totalTrips: Int,
    athleteLevel: Int,
    allTimeDistanceMeters: Double,
    allTimeDurationSeconds: Long,
    animateIn: Boolean,
    countUpFraction: Float,
    onEditName: () -> Unit,
    modifier: Modifier = Modifier
) {
    val avatarScale by animateFloatAsState(
        targetValue = if (animateIn) 1f else 0.78f,
        animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "avatarRingScale"
    )
    var badgeVisible by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(animateIn) {
        if (animateIn) {
            kotlinx.coroutines.delay(180L)
            badgeVisible = true
        }
    }
    val badgeScale by animateFloatAsState(
        targetValue = if (badgeVisible) 1f else 0f,
        animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "avatarStarScale"
    )

    val animatedDistKm = (allTimeDistanceMeters / 1000.0) * countUpFraction
    val animatedDurSec = (allTimeDurationSeconds * countUpFraction).toLong()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Glowing cyan circular avatar with runner icon + overlapping blue star badge
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .graphicsLayer {
                        scaleX = avatarScale
                        scaleY = avatarScale
                    }
                    .clickable(onClick = onEditName),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    ProfilePalette.Cyan.copy(alpha = 0.28f),
                                    ProfilePalette.Cyan.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(ProfilePalette.Surface)
                        .border(2.dp, ProfilePalette.Cyan, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                        contentDescription = "Athlete avatar",
                        tint = ProfilePalette.Cyan,
                        modifier = Modifier.size(30.dp)
                    )
                }
                // Small blue star badge overlapping bottom-right
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 1.dp, bottom = 1.dp)
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        }
                        .clip(CircleShape)
                        .background(ProfilePalette.Background)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(ProfilePalette.Blue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable(onClick = onEditName)
                ) {
                    Text(
                        text = profileName,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 21.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        color = ProfilePalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit Name",
                        tint = ProfilePalette.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = "Verified Athlete",
                        tint = ProfilePalette.CarAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Text(
                    text = "Active Member • $totalTrips trip${if (totalTrips != 1) "s" else ""} recorded",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ProfilePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Row of 4 compact pills: Level, total distance, total time, PRO
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Gold Level pill
            Surface(
                color = ProfilePalette.GoldSoft,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ProfilePalette.Gold.copy(alpha = 0.36f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EmojiEvents,
                        contentDescription = null,
                        tint = ProfilePalette.Gold,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Level $athleteLevel",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ProfilePalette.Gold
                    )
                }
            }

            // Dark slate total distance pill
            CompactSlatePill(
                text = String.format(Locale.US, "%.1f km", animatedDistKm)
            )

            // Dark slate total time pill
            CompactSlatePill(
                text = formatTotalDuration(animatedDurSec)
            )

            // Blue-accented PRO pill
            Surface(
                color = ProfilePalette.BlueSoft,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ProfilePalette.Blue.copy(alpha = 0.42f))
            ) {
                Text(
                    text = "PRO",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = ProfilePalette.ProText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactSlatePill(text: String) {
    Surface(
        color = ProfilePalette.Surface,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, ProfilePalette.Hairline)
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ProfilePalette.TextPrimary,
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
