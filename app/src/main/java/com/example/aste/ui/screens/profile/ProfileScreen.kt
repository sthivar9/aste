package com.example.aste.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.DailyActivity
import com.example.aste.utils.ModeSummary
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileStatsCalculator
import com.example.aste.utils.ProfileTimeFilter
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripStatsCalculator
import com.example.aste.utils.formatDuration
import com.example.aste.utils.formatTotalDuration
import java.util.Locale

private val WalkColor = Color(0xFF00E676)
private val BikeColor = Color(0xFFFF9100)
private val CarColor = Color(0xFF4FC3F7)

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val sessions by viewModel.sessions.collectAsState()
    val profileName by viewModel.profileName.collectAsState()
    val weeklyGoalKm by viewModel.weeklyGoalKm.collectAsState()

    var timeFilterName by rememberSaveable { mutableStateOf(ProfileTimeFilter.ALL.name) }
    // Default to ALL so Walk, Bike, AND Car trips are immediately reflected in stats & PRs.
    var scopeName by rememberSaveable { mutableStateOf(ProfileActivityScope.ALL.name) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showEditGoalDialog by remember { mutableStateOf(false) }

    val timeFilter = remember(timeFilterName) {
        ProfileTimeFilter.entries.firstOrNull { it.name == timeFilterName } ?: ProfileTimeFilter.ALL
    }
    val activityScope = remember(scopeName) {
        ProfileActivityScope.entries.firstOrNull { it.name == scopeName } ?: ProfileActivityScope.ACTIVE
    }

    val filteredSessions = remember(sessions, timeFilter, activityScope) {
        ProfileStatsCalculator.filterSessions(sessions, timeFilter, activityScope)
    }

    val scopedAllTimeSessions = remember(sessions, activityScope) {
        ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.ALL, activityScope)
    }

    val weeklyBars = remember(scopedAllTimeSessions) {
        ProfileStatsCalculator.computeWeeklyBars(scopedAllTimeSessions)
    }
    val activeStreak = remember(sessions) {
        val activeOnly = ProfileStatsCalculator.filterSessions(
            sessions, ProfileTimeFilter.ALL, ProfileActivityScope.ACTIVE
        )
        ProfileStatsCalculator.computeActiveStreakDays(activeOnly)
    }
    val weeklyActiveDistKm = remember(sessions) {
        ProfileStatsCalculator.computeWeeklyActiveDistanceKm(sessions)
    }
    val records = remember(filteredSessions) {
        ProfileStatsCalculator.computePersonalRecords(filteredSessions)
    }
    val modeBreakdown = remember(sessions, timeFilter) {
        val timeFiltered = ProfileStatsCalculator.filterSessions(
            sessions, timeFilter, ProfileActivityScope.ALL
        )
        ProfileStatsCalculator.computeModeBreakdown(timeFiltered)
    }

    val totalDistM = filteredSessions.sumOf { it.distanceMeters }
    val totalDistKm = totalDistM / 1000.0
    val totalDurSec = filteredSessions.sumOf { it.durationSeconds }
    val avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(totalDistM, totalDurSec)
    val bestMaxSpd = filteredSessions.maxOfOrNull { it.maxSpeedKmH } ?: 0.0
    val totalElevGain = filteredSessions.sumOf { it.elevationGainMeters }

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
            // Clean flat top header (no floating glass card or map burger menu)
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
                // 1. Clean Hero Profile Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF202436))
                        .border(1.5.dp, WalkColor.copy(alpha = 0.65f), CircleShape)
                        .clickable { showEditNameDialog = true },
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
                        modifier = Modifier.clickable { showEditNameDialog = true }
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
                    val tripLabel = if (timeFilter == ProfileTimeFilter.ALL && activityScope == ProfileActivityScope.ALL) {
                        "${sessions.size} trip${if (sessions.size != 1) "s" else ""} recorded"
                    } else {
                        "${filteredSessions.size} in view • ${sessions.size} total"
                    }
                    Text(
                        text = tripLabel,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.52f)
                    )
                }

                if (activeStreak > 0) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(BikeColor.copy(alpha = 0.14f))
                            .border(1.dp, BikeColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = "Streak",
                            tint = BikeColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${activeStreak}d",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            if (sessions.isEmpty()) {
                // Clean Empty State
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
                        colors = ButtonDefaults.buttonColors(containerColor = WalkColor)
                    ) {
                        Text(
                            text = "Start a Trip",
                            color = Color(0xFF0B1410),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                // 2. Weekly Active Goal Bar (tap to edit)
                WeeklyGoalStrip(
                    currentKm = weeklyActiveDistKm,
                    goalKm = weeklyGoalKm,
                    onClick = { showEditGoalDialog = true }
                )

                // 3. Clean Time-Range & Scope Filters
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

                // 4. Clean 3-Column Typographic Stats Grid (matching TripAnalyticsScreen)
                if (filteredSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF191C29))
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
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ProfileStatCell(
                            label = "Distance",
                            value = String.format(Locale.US, "%.1f", totalDistKm),
                            unit = "km",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatCell(
                            label = "Time",
                            value = formatTotalDuration(totalDurSec),
                            unit = "",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatCell(
                            label = "Trips",
                            value = "${filteredSessions.size}",
                            unit = "",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ProfileStatCell(
                            label = "Avg Speed",
                            value = TripAnalytics.formatSpeedValue(avgSpeedKmH),
                            unit = "km/h",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatCell(
                            label = "Best Speed",
                            value = TripAnalytics.formatSpeedValue(bestMaxSpd),
                            unit = "km/h",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatCell(
                            label = "Elev. Gain",
                            value = String.format(Locale.US, "%.0f", totalElevGain),
                            unit = "m",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // 5. Minimal 7-Day Activity Bar Chart
                WeeklyActivityChart(
                    bars = weeklyBars,
                    accentColor = when (activityScope) {
                        ProfileActivityScope.DRIVE -> CarColor
                        else -> WalkColor
                    }
                )

                // 6. Personal Records (tappable to open TripAnalyticsScreen)
                val prItems = buildList {
                    records.longestDistance?.let {
                        add(
                            Triple(
                                "Longest Distance",
                                String.format(Locale.US, "%.2f km", it.distanceMeters / 1000.0),
                                it
                            )
                        )
                    }
                    records.fastestSpeed?.let {
                        add(
                            Triple(
                                "Top Speed",
                                "${TripAnalytics.formatSpeedValue(it.maxSpeedKmH)} km/h",
                                it
                            )
                        )
                    }
                    records.bestWalkPace?.let {
                        add(
                            Triple(
                                "Best Walk Pace",
                                TripAnalytics.formatPaceMinPerKm(it.avgSpeedKmH),
                                it
                            )
                        )
                    }
                    records.longestDuration?.let {
                        add(
                            Triple(
                                "Longest Trip",
                                formatDuration(it.durationSeconds),
                                it
                            )
                        )
                    }
                    records.biggestClimb?.let {
                        add(
                            Triple(
                                "Biggest Climb",
                                String.format(Locale.US, "%.0f m", it.elevationGainMeters),
                                it
                            )
                        )
                    }
                }

                if (prItems.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionTitle("Personal Records")
                        Spacer(modifier = Modifier.height(4.dp))
                        prItems.forEach { (label, value, trip) ->
                            RecordRow(
                                label = label,
                                mode = trip.transportMode,
                                value = value,
                                onClick = { onTripSelected(trip) }
                            )
                        }
                    }
                }

                // 7. Proportional Activity Breakdown
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                ActivityBreakdownSection(breakdown = modeBreakdown)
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
private fun WeeklyGoalStrip(
    currentKm: Double,
    goalKm: Double,
    onClick: () -> Unit
) {
    val progress = (currentKm / goalKm.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Weekly Active Goal (Walk + Bike)",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.58f)
            )
            Text(
                text = String.format(Locale.US, "%.1f / %.0f km", currentKm, goalKm),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .clip(RoundedCornerShape(3.dp))
                    .background(WalkColor)
            )
        }
    }
}

@Composable
private fun CompactPillRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF191C29))
            .padding(3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) Color(0xFF2E3347) else Color.Transparent)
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

@Composable
private fun ProfileStatCell(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.50f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.52f),
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun WeeklyActivityChart(
    bars: List<DailyActivity>,
    accentColor: Color
) {
    val maxDist = bars.maxOfOrNull { it.distanceMeters }?.coerceAtLeast(1.0) ?: 1.0
    val totalWeekKm = bars.sumOf { it.distanceMeters } / 1000.0

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("Last 7 Days")
            Text(
                text = String.format(Locale.US, "%.1f km", totalWeekKm),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.72f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            bars.forEach { day ->
                val ratio = (day.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f)
                val barHeight = if (day.distanceMeters > 0.0) (ratio * 54f).coerceAtLeast(6f).dp else 4.dp
                val barColor = when {
                    day.distanceMeters <= 0.0 -> Color.White.copy(alpha = 0.12f)
                    day.isToday -> accentColor
                    else -> accentColor.copy(alpha = 0.58f)
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(barHeight)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = day.dayLabel,
                        fontSize = 10.sp,
                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (day.isToday) Color.White else Color.White.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordRow(
    label: String,
    mode: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )
            Text(
                text = mode,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.48f)
            )
        }
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "View trip",
            tint = Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ActivityBreakdownSection(breakdown: List<ModeSummary>) {
    val totalDist = breakdown.sumOf { it.distanceMeters }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Activity Breakdown")

        if (totalDist > 0.0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                breakdown.forEach { summary ->
                    if (summary.distanceMeters > 0.0) {
                        val color = when (summary.mode) {
                            "Walk" -> WalkColor
                            "Bike" -> BikeColor
                            else -> CarColor
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .weight((summary.distanceMeters / totalDist).toFloat().coerceAtLeast(0.01f))
                                .background(color)
                        )
                    }
                }
            }
        }

        breakdown.forEach { summary ->
            val (icon, title, color) = when (summary.mode) {
                "Bike" -> Triple(Icons.AutoMirrored.Filled.DirectionsBike, "Biking", BikeColor)
                "Car" -> Triple(Icons.Default.DirectionsCar, "Driving", CarColor)
                else -> Triple(Icons.AutoMirrored.Filled.DirectionsWalk, "Walking", WalkColor)
            }
            ModeBreakdownRow(
                icon = icon,
                title = title,
                summary = summary,
                color = color
            )
        }
    }
}

@Composable
private fun ModeBreakdownRow(
    icon: ImageVector,
    title: String,
    summary: ModeSummary,
    color: Color
) {
    val secondary = buildString {
        append("${summary.count} trip${if (summary.count != 1) "s" else ""}")
        if (summary.durationSeconds > 0L) {
            append(" • ${formatTotalDuration(summary.durationSeconds)}")
        }
        if (summary.avgSpeedKmH >= 0.5) {
            if (summary.mode == "Walk") {
                append(" • ${TripAnalytics.formatPaceMinPerKm(summary.avgSpeedKmH)}")
            } else {
                append(" • ${TripAnalytics.formatSpeedValue(summary.avgSpeedKmH)} km/h")
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                text = secondary,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.50f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = String.format(Locale.US, "%.1f km", summary.distanceMeters / 1000.0),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White.copy(alpha = 0.85f)
    )
}

@Composable
private fun EditNameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1C28),
        title = { Text("Display Name", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 32) text = it },
                singleLine = true,
                placeholder = { Text("Your name") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = WalkColor,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) {
                Text("Save", color = WalkColor, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}

@Composable
private fun EditGoalDialog(
    currentGoalKm: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.0f", currentGoalKm)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1C28),
        title = { Text("Weekly Goal (km)", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 5) text = it.filter { ch -> ch.isDigit() || ch == '.' } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                placeholder = { Text("25") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = WalkColor,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                )
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = text.toDoubleOrNull() ?: currentGoalKm
                onSave(parsed)
            }) {
                Text("Save", color = WalkColor, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}
