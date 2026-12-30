package com.example.aste.ui.screens.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.PlusJakartaSansFontFamily

/**
 * Open, borderless 3×2 outlined-icon stats grid separated by inset hairline dividers.
 */
@Composable
fun TripSavedStatsGrid(
    durationText: String,
    avgOrPaceLabel: String,
    avgOrPaceValue: String,
    maxSpeedText: String,
    climbText: String,
    currentStreakDays: Int,
    longestStreakDays: Int,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        StatIconRow(
            left = StatItem(Icons.Outlined.Timer, palette.statDuration, "Duration", durationText),
            right = StatItem(Icons.Outlined.Speed, palette.statAvgSpeed, avgOrPaceLabel, avgOrPaceValue),
            palette = palette
        )
        HorizontalHairline(palette)
        StatIconRow(
            left = StatItem(Icons.Outlined.Bolt, palette.statMaxSpeed, "Max Speed", maxSpeedText),
            right = StatItem(Icons.Outlined.Terrain, palette.statClimb, "Climb", climbText),
            palette = palette
        )
        HorizontalHairline(palette)
        StatIconRow(
            left = StatItem(
                Icons.Outlined.LocalFireDepartment,
                palette.statCurrentStreak,
                "Current Streak",
                "$currentStreakDays day${if (currentStreakDays == 1) "" else "s"}"
            ),
            right = StatItem(
                Icons.Outlined.EmojiEvents,
                palette.statLongestStreak,
                "Longest Streak",
                "$longestStreakDays day${if (longestStreakDays == 1) "" else "s"}"
            ),
            palette = palette
        )
    }
}

private data class StatItem(
    val icon: ImageVector,
    val iconColor: Color,
    val label: String,
    val value: String
)

@Composable
private fun StatIconRow(
    left: StatItem,
    right: StatItem,
    palette: AstePalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatIconCell(
            item = left,
            palette = palette,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 11.dp, horizontal = 6.dp)
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .padding(vertical = 8.dp)
                .background(palette.hairline)
        )
        StatIconCell(
            item = right,
            palette = palette,
            modifier = Modifier
                .weight(1f)
                .padding(start = 18.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
        )
    }
}

@Composable
private fun StatIconCell(
    item: StatItem,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = item.iconColor,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                fontFamily = PlusJakartaSansFontFamily,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = item.value,
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    color = palette.textPrimary,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HorizontalHairline(palette: AstePalette) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .height(1.dp)
            .background(palette.hairline)
    )
}
