package com.example.aste.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.components.AchievementsShelfCard
import com.example.aste.ui.screens.profile.components.CompactPillRow
import com.example.aste.ui.screens.profile.components.DistanceTrendCard
import com.example.aste.ui.screens.profile.components.EditGoalDialog
import com.example.aste.ui.screens.profile.components.EditNameDialog
import com.example.aste.ui.screens.profile.components.ModeBannerGrid
import com.example.aste.ui.screens.profile.components.PersonalRecordsSection
import com.example.aste.ui.screens.profile.components.StatsAndGoalCard
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileStatsCalculator
import com.example.aste.utils.ProfileTimeFilter

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()
    val profileName by viewModel.profileName.collectAsStateWithLifecycle()
    val weeklyGoalKm by viewModel.weeklyGoalKm.collectAsStateWithLifecycle()

    var timeFilterName by rememberSaveable { mutableStateOf(ProfileTimeFilter.ALL.name) }
    // Default to ALL so Walk, Bike, AND Car trips are immediately reflected in stats & PRs.
    var scopeName by rememberSaveable { mutableStateOf(ProfileActivityScope.ALL.name) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showEditGoalDialog by remember { mutableStateOf(false) }

    val timeFilter = remember(timeFilterName) {
        ProfileTimeFilter.entries.firstOrNull { it.name == timeFilterName } ?: ProfileTimeFilter.ALL
    }
    val activityScope = remember(scopeName) {
        ProfileActivityScope.entries.firstOrNull { it.name == scopeName } ?: ProfileActivityScope.ALL
    }

    val dashboard = remember(sessions, timeFilter, activityScope) {
        ProfileStatsAggregator.compute(sessions, timeFilter, activityScope)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Profile",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Tracking & Power Settings",
                        tint = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 108.dp, start = 20.dp, end = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                ProfileHeroHeader(
                    profileName = profileName,
                    filteredCount = dashboard.filteredSessions.size,
                    totalCount = sessions.size,
                    isShowingAll = timeFilter == ProfileTimeFilter.ALL && activityScope == ProfileActivityScope.ALL,
                    activeStreakDays = dashboard.activeStreakDays,
                    onEditName = { showEditNameDialog = true }
                )

                if (sessions.isEmpty()) {
                    ProfileEmptyState(onStartTripClick = onStartTripClick)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactPillRow(
                            options = ProfileTimeFilter.entries.map { it.label },
                            selectedIndex = ProfileTimeFilter.entries.indexOf(timeFilter),
                            onSelect = { idx -> timeFilterName = ProfileTimeFilter.entries[idx].name },
                            modifier = Modifier.weight(1f)
                        )
                        CompactPillRow(
                            options = ProfileActivityScope.entries.map { it.label },
                            selectedIndex = ProfileActivityScope.entries.indexOf(activityScope),
                            onSelect = { idx -> scopeName = ProfileActivityScope.entries[idx].name },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    ModeBannerGrid(breakdown = dashboard.modeBreakdown)

                    if (dashboard.filteredSessions.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(ProfileCardSurface)
                                .border(1.dp, ProfileCardBorder, RoundedCornerShape(18.dp))
                                .padding(vertical = 18.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No trips match ${timeFilter.label} • ${activityScope.label}",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }
                    } else {
                        StatsAndGoalCard(
                            totalDurSec = dashboard.totalDurationSeconds,
                            avgSpeedKmH = dashboard.avgSpeedKmH,
                            totalElevGain = dashboard.totalElevationGainMeters,
                            weeklyCurrentKm = dashboard.weeklyActiveDistKm,
                            weeklyGoalKm = weeklyGoalKm,
                            onEditGoal = { showEditGoalDialog = true }
                        )
                    }

                    DistanceTrendCard(bars = dashboard.weeklyBars)

                    PersonalRecordsSection(
                        records = dashboard.records,
                        onTripSelected = onTripSelected,
                        onOriginCaptured = onTripOriginChanged
                    )

                    AchievementsShelfCard(achievements = achievements)
                }
            }
        }
    }

    if (showEditNameDialog) {
        EditNameDialog(
            currentName = profileName,
            onDismiss = { showEditNameDialog = false },
            onSave = { newName ->
                viewModel.updateProfileName(newName)
                showEditNameDialog = false
            }
        )
    }

    if (showEditGoalDialog) {
        EditGoalDialog(
            currentGoalKm = weeklyGoalKm,
            onDismiss = { showEditGoalDialog = false },
            onSave = { newGoal ->
                viewModel.updateWeeklyGoalKm(newGoal)
                showEditGoalDialog = false
            }
        )
    }
}

@Composable
private fun ProfileHeroHeader(
    profileName: String,
    filteredCount: Int,
    totalCount: Int,
    isShowingAll: Boolean,
    activeStreakDays: Int,
    onEditName: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(Color(0xFF202436))
                .border(1.5.dp, ProfileWalkColor.copy(alpha = 0.65f), CircleShape)
                .clickable(onClick = onEditName),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = ProfileStatsCalculator.initialsFromName(profileName),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(onClick = onEditName)
            ) {
                Text(
                    text = profileName,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit Name",
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(15.dp)
                )
            }
            val tripLabel = if (isShowingAll) {
                "$totalCount trip${if (totalCount != 1) "s" else ""} recorded"
            } else {
                "$filteredCount in view • $totalCount total"
            }
            Text(
                text = tripLabel,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.52f)
            )
        }

        if (activeStreakDays > 0) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ProfileBikeColor.copy(alpha = 0.14f))
                    .border(1.dp, ProfileBikeColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = "Streak",
                    tint = ProfileBikeColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${activeStreakDays}d",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ProfileEmptyState(onStartTripClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "No activity yet",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "Record your first walk, ride, or drive to unlock stats, streaks, and personal records.",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.58f)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = onStartTripClick,
            colors = ButtonDefaults.buttonColors(containerColor = ProfileWalkColor)
        ) {
            Text(
                text = "Start a Trip",
                color = Color(0xFF0B1410),
                fontWeight = FontWeight.Bold
            )
        }
    }
}
