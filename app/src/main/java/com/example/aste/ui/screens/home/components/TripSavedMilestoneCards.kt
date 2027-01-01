package com.example.aste.ui.screens.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.ui.components.TrophyGlowLottie
import com.example.aste.ui.theme.AstePalette
import com.example.aste.utils.AchievementCategory
import com.example.aste.utils.AchievementDefinition
import com.example.aste.utils.PersonalRecordBadge
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class AchievementBadgeVisual(
    val colorArgb: Int,
    val label: String,
    val iconKey: String
)

/**
 * Pure-JVM visual token resolver for every [AchievementDefinition] so tests can
 * verify complete coverage across all badges without Android UI dependencies.
 */
fun resolveAchievementBadgeVisual(def: AchievementDefinition): AchievementBadgeVisual = when (def) {
    AchievementDefinition.FIRST_TRIP -> AchievementBadgeVisual(0xFFA855F7.toInt(), def.title, "medal")
    AchievementDefinition.FIRST_WALK -> AchievementBadgeVisual(0xFF34D399.toInt(), def.title, "walk")
    AchievementDefinition.FIRST_BIKE -> AchievementBadgeVisual(0xFFA855F7.toInt(), def.title, "medal")
    AchievementDefinition.FIRST_CAR -> AchievementBadgeVisual(0xFF3B82F6.toInt(), def.title, "car")
    AchievementDefinition.PIONEER -> AchievementBadgeVisual(0xFF38BDF8.toInt(), def.title, "flag")
    AchievementDefinition.SPEED_STARTER -> AchievementBadgeVisual(0xFFFBBF24.toInt(), def.title, "speed")
    AchievementDefinition.EARLY_BIRD -> AchievementBadgeVisual(0xFFFB923C.toInt(), def.title, "sunrise")
    AchievementDefinition.NIGHT_OWL -> AchievementBadgeVisual(0xFF818CF8.toInt(), def.title, "night")
    AchievementDefinition.WEEKEND_WARRIOR -> AchievementBadgeVisual(0xFFF472B6.toInt(), def.title, "weekend")
    else -> when (def.category) {
        AchievementCategory.TRIP_COUNT -> AchievementBadgeVisual(0xFFA855F7.toInt(), def.title, "award")
        AchievementCategory.DISTANCE -> AchievementBadgeVisual(0xFF38BDF8.toInt(), def.title, "route")
        AchievementCategory.STREAK -> AchievementBadgeVisual(0xFFFBBF24.toInt(), def.title, "fire")
        AchievementCategory.ELEVATION -> AchievementBadgeVisual(0xFF818CF8.toInt(), def.title, "mountain")
        AchievementCategory.SPECIAL -> AchievementBadgeVisual(0xFFFB923C.toInt(), def.title, "trophy")
    }
}

fun transportModeIcon(transportMode: String): ImageVector = when (transportMode) {
    "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
    "Car" -> Icons.Default.DirectionsCar
    else -> Icons.AutoMirrored.Filled.DirectionsWalk
}

private fun iconForKey(iconKey: String): ImageVector = when (iconKey) {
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
 * Sleek milestone card featuring a layered scalloped rosette ribbon medallion.
 */
@Composable
fun FirstInModeRosetteCard(
    transportMode: String,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            RosetteMedallion(
                primaryTint = Color(0xFF67E8F9),
                secondaryTint = Color(0xFFA78BFA),
                icon = transportModeIcon(transportMode),
                iconTint = palette.modeAccent,
                modifier = Modifier.size(56.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "First $transportMode Logged",
                    fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Your baseline is set — future ${transportMode.lowercase()} trips will track personal records against this.",
                    fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

/**
 * Sleek dark-slate personal-records card displaying previous-best → new-best comparisons.
 */
@Composable
fun PersonalRecordsRosetteCard(
    records: List<PersonalRecordBadge>,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (palette.isLight) palette.surface else Color(0xFF161B22),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = 1.dp,
            color = palette.prGold.copy(alpha = if (palette.isLight) 0.22f else 0.18f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            RosetteMedallion(
                primaryTint = Color(0xFFFDE68A),
                secondaryTint = palette.prGold,
                icon = Icons.Default.EmojiEvents,
                iconTint = Color(0xFF92400E),
                modifier = Modifier.size(50.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "New Personal Records",
                    fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                records.forEach { pr ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "${pr.label}: ${pr.previousBestFormatted ?: "none"} to ${pr.newBestFormatted}"
                            },
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = pr.label,
                            fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val comparison = if (pr.previousBestFormatted != null) {
                            "${pr.previousBestFormatted} → ${pr.newBestFormatted}"
                        } else {
                            pr.newBestFormatted
                        }
                        Text(
                            text = comparison,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                                color = palette.prGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RosetteMedallion(
    primaryTint: Color,
    secondaryTint: Color,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.43f
            val outerR = size.minDimension * 0.40f
            val innerR = size.minDimension * 0.28f

            // Ribbon tails behind rosette
            val leftTail = Path().apply {
                moveTo(cx - outerR * 0.55f, cy + outerR * 0.4f)
                lineTo(cx - outerR * 0.78f, size.height * 0.96f)
                lineTo(cx - outerR * 0.35f, size.height * 0.85f)
                lineTo(cx - outerR * 0.1f, size.height * 0.98f)
                lineTo(cx, cy + outerR * 0.55f)
                close()
            }
            val rightTail = Path().apply {
                moveTo(cx + outerR * 0.55f, cy + outerR * 0.4f)
                lineTo(cx + outerR * 0.78f, size.height * 0.96f)
                lineTo(cx + outerR * 0.35f, size.height * 0.85f)
                lineTo(cx + outerR * 0.1f, size.height * 0.98f)
                lineTo(cx, cy + outerR * 0.55f)
                close()
            }
            drawPath(leftTail, color = secondaryTint.copy(alpha = 0.75f))
            drawPath(rightTail, color = primaryTint.copy(alpha = 0.75f))

            // Scalloped rosette petals
            val petals = 14
            val rosette = Path()
            for (i in 0 until petals * 2) {
                val angle = (i * PI / petals).toFloat()
                val r = if (i % 2 == 0) outerR else outerR * 0.86f
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) rosette.moveTo(x, y) else rosette.lineTo(x, y)
            }
            rosette.close()
            drawPath(
                path = rosette,
                brush = Brush.linearGradient(
                    colors = listOf(primaryTint, Color.White.copy(alpha = 0.9f), secondaryTint),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height * 0.85f)
                )
            )
            // Inner crisp disc
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, primaryTint.copy(alpha = 0.55f)),
                    center = Offset(cx, cy),
                    radius = innerR
                ),
                radius = innerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .padding(bottom = 8.dp)
                .size(20.dp)
        )
    }
}

/**
 * Horizontal scrollable carousel of circular outlined achievement medals.
 */
@Composable
fun AchievementsMedalCarousel(
    achievements: List<AchievementEntity>,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Achievements Unlocked",
            fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            items(achievements, key = { it.id }) { entity ->
                val def = AchievementDefinition.fromId(entity.id)
                val visual = def?.let { resolveAchievementBadgeVisual(it) }
                    ?: AchievementBadgeVisual(0xFFA855F7.toInt(), entity.id, "trophy")
                val accent = Color(visual.colorArgb)
                var popped by remember(entity.id) { mutableStateOf(false) }
                LaunchedEffect(entity.id) {
                    delay(120L)
                    popped = true
                }
                val medalScale by animateFloatAsState(
                    targetValue = if (popped) 1f else 0.72f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "savedMedalPop_${entity.id}"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(84.dp)
                        .graphicsLayer {
                            scaleX = medalScale
                            scaleY = medalScale
                        }
                        .semantics {
                            contentDescription = "${visual.label}: ${def?.description.orEmpty()}"
                        }
                ) {
                    Box(
                        modifier = Modifier.size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TrophyGlowLottie(
                            play = popped,
                            modifier = Modifier.size(88.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = if (palette.isLight) 0.14f else 0.16f))
                                .border(width = 2.dp, color = accent, shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconForKey(visual.iconKey),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = visual.label,
                        fontFamily = com.example.aste.ui.theme.PlusJakartaSansFontFamily,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}
