package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.screens.profile.ProfileBikeColor
import com.example.aste.ui.screens.profile.ProfileCarColor
import com.example.aste.ui.screens.profile.ProfileCardBorder
import com.example.aste.ui.screens.profile.ProfileCardSurface
import com.example.aste.ui.screens.profile.ProfileWalkColor
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatTotalDuration
import java.util.Locale

@Composable
internal fun StatsAndGoalCard(
    totalDurSec: Long,
    avgSpeedKmH: Double,
    totalElevGain: Double,
    weeklyCurrentKm: Double,
    weeklyGoalKm: Double,
    onEditGoal: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val progress = (weeklyCurrentKm / weeklyGoalKm.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProfileCardSurface)
            .border(1.dp, ProfileCardBorder, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            ColoredStatColumn(
                label = "Time",
                value = formatTotalDuration(totalDurSec),
                valueColor = ProfileBikeColor,
                modifier = Modifier.weight(1f)
            )
            ColoredStatColumn(
                label = "Avg Speed",
                value = "${TripAnalytics.formatSpeedValue(avgSpeedKmH)} km/h",
                valueColor = ProfileCarColor,
                modifier = Modifier.weight(1.25f)
            )
            ColoredStatColumn(
                label = "Elev. Gain",
                value = String.format(Locale.US, "%.0f m", totalElevGain),
                valueColor = ProfileWalkColor,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEditGoal),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Weekly Goal • Walk + Bike",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Text(
                    text = String.format(Locale.US, "%.1f / %.0f km", weeklyCurrentKm, weeklyGoalKm),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ProfileCarColor
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(ProfileCarColor, ProfileWalkColor)
                                )
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ColoredStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.55f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1
        )
    }
}

@Composable
internal fun CompactPillRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ProfileCardSurface)
            .border(1.dp, ProfileCardBorder, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) Color(0xFF282D3E) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.52f),
                    maxLines = 1
                )
            }
        }
    }
}
