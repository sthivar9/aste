package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.ui.components.TrophyGlowLottie
import com.example.aste.ui.screens.home.components.resolveAchievementBadgeVisual
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.AchievementDefinition
import kotlinx.coroutines.delay

private fun profileAchievementIcon(iconKey: String): ImageVector = when (iconKey) {
    "medal" -> Icons.Default.MilitaryTech
    "walk" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "car" -> Icons.Default.DirectionsCar
    "flag" -> Icons.Default.Flag
    "speed" -> Icons.Default.Speed
    "sunrise" -> Icons.Default.WbTwilight
    "night" -> Icons.Default.NightsStay
    "weekend" -> Icons.Default.Weekend
    "award" -> Icons.Default.WorkspacePremium
    "route" -> Icons.Default.Route
    "fire" -> Icons.Default.LocalFireDepartment
    "mountain" -> Icons.Default.Terrain
    else -> Icons.Default.EmojiEvents
}

/**
 * Frameless horizontal Achievements row displaying unlocked glowing circular badges first,
 * followed by dimmed locked rings with a bottom-right lock badge overlay.
 */
@Composable
internal fun ProfileAchievementsRow(
    achievements: List<AchievementEntity>,
    animateIn: Boolean,
    modifier: Modifier = Modifier
) {
    val unlockedIds = remember(achievements) { achievements.map { it.id }.toSet() }
    val orderedBadges = remember(unlockedIds) {
        val unlocked = AchievementDefinition.entries.filter { it.id in unlockedIds }
        val locked = AchievementDefinition.entries.filter { it.id !in unlockedIds }
        unlocked + locked
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Achievements",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = ProfilePalette.TextPrimary
            )
            Text(
                text = "${unlockedIds.size} / ${AchievementDefinition.entries.size}",
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ProfilePalette.TextSecondary,
                    fontFeatureSettings = "tnum"
                ),
                modifier = Modifier.semantics {
                    contentDescription = "${unlockedIds.size} of ${AchievementDefinition.entries.size} achievements unlocked"
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(
                items = orderedBadges,
                key = { _, def -> def.id }
            ) { index, def ->
                val isUnlocked = def.id in unlockedIds
                val visual = resolveAchievementBadgeVisual(def)
                val colors = ProfilePalette
                val accent = remember(visual.colorArgb, colors.isLight) {
                    if (!colors.isLight) Color(visual.colorArgb)
                    else when (visual.colorArgb) {
                        0xFF22D3EE.toInt(), 0xFF38BDF8.toInt() -> colors.Cyan
                        0xFF10B981.toInt(), 0xFF34D399.toInt() -> colors.Green
                        0xFFFF8A2B.toInt(), 0xFFFB923C.toInt(), 0xFFF59E0B.toInt() -> colors.Orange
                        0xFFA855F7.toInt(), 0xFFA78BFA.toInt() -> colors.Purple
                        0xFFFBBF24.toInt(), 0xFFFACC15.toInt() -> colors.Gold
                        0xFF3B82F6.toInt(), 0xFF60A5FA.toInt() -> colors.Blue
                        else -> Color(visual.colorArgb)
                    }
                }

                // Gentle staggered pop-in for unlocked circles
                var popped by remember(animateIn, def.id) { mutableStateOf(!isUnlocked && animateIn) }
                LaunchedEffect(animateIn, isUnlocked, index) {
                    if (animateIn) {
                        if (isUnlocked) {
                            delay((300 + index.coerceAtMost(8) * 55).toLong())
                        }
                        popped = true
                    }
                }
                val scale by animateFloatAsState(
                    targetValue = if (popped) 1f else 0.72f,
                    animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "badgePop_${def.id}"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(74.dp)
                        .graphicsLayer {
                            scaleX = if (isUnlocked) scale else 1f
                            scaleY = if (isUnlocked) scale else 1f
                        }
                        .semantics {
                            contentDescription = if (isUnlocked) {
                                "${visual.label}, unlocked: ${def.description}"
                            } else {
                                "${visual.label}, locked: ${def.description}"
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.size(64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isUnlocked) {
                            // Subtle Lottie sparkle behind top 3 unlocked badges (keeps 120Hz scroll light)
                            if (index < 3) {
                                TrophyGlowLottie(
                                    play = popped,
                                    modifier = Modifier.size(72.dp)
                                )
                            }
                            // Subtle outer glow ring
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                accent.copy(alpha = if (colors.isLight) 0.20f else 0.28f),
                                                accent.copy(alpha = 0.06f),
                                                Color.Transparent
                                            )
                                        ),
                                        shape = CircleShape
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = if (colors.isLight) 0.10f else 0.14f))
                                    .border(2.dp, accent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = profileAchievementIcon(visual.iconKey),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        } else {
                            // Dimmed locked slate/cool-grey ring + bottom-right lock badge
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(ProfilePalette.Surface)
                                    .border(1.5.dp, ProfilePalette.LockedRing, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = profileAchievementIcon(visual.iconKey),
                                    contentDescription = null,
                                    tint = ProfilePalette.TextMuted.copy(alpha = if (colors.isLight) 0.85f else 0.55f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 2.dp, bottom = 2.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(ProfilePalette.Background)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(ProfilePalette.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Locked",
                                    tint = ProfilePalette.TextSecondary,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = visual.label,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 13.5.sp,
                        fontWeight = if (isUnlocked) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isUnlocked) accent else ProfilePalette.TextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
