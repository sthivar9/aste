package com.example.aste.ui.screens.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.R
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
import kotlin.math.roundToInt

private val WalkColor = Color(0xFF00E676)
private val BikeColor = Color(0xFFFFB300)
private val CarColor = Color(0xFF4FC3F7)
private val CardSurface = Color(0xFF151924)
private val CardBorder = Color.White.copy(alpha = 0.06f)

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
                // 2. Clean Time-Range & Scope Filters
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

                // 3. Mode Showcase Banner Cards (1 featured full-width + 2 side-by-side)
                ModeBannerGrid(breakdown = modeBreakdown)

                // 4. Stats Summary + Weekly Goal Card
                if (filteredSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(CardSurface)
                            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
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
                        totalDurSec = totalDurSec,
                        avgSpeedKmH = avgSpeedKmH,
                        totalElevGain = totalElevGain,
                        weeklyCurrentKm = weeklyActiveDistKm,
                        weeklyGoalKm = weeklyGoalKm,
                        onEditGoal = { showEditGoalDialog = true }
                    )
                }

                // 5. Distance Trend Line/Area Chart Card
                DistanceTrendCard(bars = weeklyBars)

                // 6. Personal Records (2x2 Grid + full-width Biggest Climb)
                val gridPrItems = buildList {
                    records.longestDistance?.let {
                        add(
                            PrCardData(
                                label = "Longest Distance",
                                value = String.format(Locale.US, "%.2f km", it.distanceMeters / 1000.0),
                                icon = Icons.Default.EmojiEvents,
                                accentColor = WalkColor,
                                session = it
                            )
                        )
                    }
                    records.fastestSpeed?.let {
                        add(
                            PrCardData(
                                label = "Top Speed",
                                value = "${TripAnalytics.formatSpeedValue(it.maxSpeedKmH)} km/h",
                                icon = Icons.Default.Bolt,
                                accentColor = BikeColor,
                                session = it
                            )
                        )
                    }
                    records.bestWalkPace?.let {
                        add(
                            PrCardData(
                                label = "Best Walk Pace",
                                value = TripAnalytics.formatPaceMinPerKm(it.avgSpeedKmH),
                                icon = Icons.Default.Speed,
                                accentColor = WalkColor,
                                session = it
                            )
                        )
                    }
                    records.longestDuration?.let {
                        add(
                            PrCardData(
                                label = "Longest Trip",
                                value = formatDuration(it.durationSeconds),
                                icon = Icons.Default.Timer,
                                accentColor = BikeColor,
                                session = it
                            )
                        )
                    }
                }

                if (gridPrItems.isNotEmpty() || records.biggestClimb != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionTitle("Personal Records")

                        gridPrItems.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { item ->
                                    PersonalRecordTile(
                                        data = item,
                                        onClick = { onTripSelected(item.session) },
                                        onOriginCaptured = onTripOriginChanged,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        records.biggestClimb?.let { climb ->
                            BiggestClimbTile(
                                session = climb,
                                onClick = { onTripSelected(climb) },
                                onOriginCaptured = onTripOriginChanged
                            )
                        }
                    }
                }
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

private data class PrCardData(
    val label: String,
    val value: String,
    val icon: ImageVector,
    val accentColor: Color,
    val session: RideSessionEntity
)

private data class ModeVisual(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val tintBg: Color,
    val bannerRes: Int,
    val bannerAlignment: BiasAlignment
)

private fun modeVisualFor(mode: String): ModeVisual = when (mode) {
    "Bike" -> ModeVisual(
        title = "Biking",
        icon = Icons.AutoMirrored.Filled.DirectionsBike,
        accent = BikeColor,
        tintBg = Color(0xFF1F1912),
        bannerRes = R.drawable.trip_card_bike,
        bannerAlignment = BiasAlignment(0f, -0.05f)
    )
    "Car" -> ModeVisual(
        title = "Driving",
        icon = Icons.Default.DirectionsCar,
        accent = CarColor,
        tintBg = Color(0xFF111D29),
        bannerRes = R.drawable.trip_card_car,
        bannerAlignment = BiasAlignment(0f, 0.68f)
    )
    else -> ModeVisual(
        title = "Walking",
        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
        accent = WalkColor,
        tintBg = Color(0xFF10241B),
        bannerRes = R.drawable.trip_card_walk,
        bannerAlignment = BiasAlignment(0f, -0.30f)
    )
}

@Composable
private fun ModeBannerGrid(breakdown: List<ModeSummary>) {
    val totalDist = breakdown.sumOf { it.distanceMeters }
    // Ensure all 3 modes exist and put the highest-distance mode in the featured top slot.
    val byMode = breakdown.associateBy { it.mode }
    val allModes = listOf("Walk", "Bike", "Car").map { mode ->
        byMode[mode] ?: ModeSummary(
            mode = mode,
            count = 0,
            distanceMeters = 0.0,
            durationSeconds = 0L,
            avgSpeedKmH = 0.0
        )
    }.sortedByDescending { it.distanceMeters }

    val featured = allModes.first()
    val secondary = allModes.drop(1)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FeaturedModeBannerCard(
            summary = featured,
            totalDistMeters = totalDist
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            secondary.forEach { summary ->
                SecondaryModeBannerCard(
                    summary = summary,
                    totalDistMeters = totalDist,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FeaturedModeBannerCard(
    summary: ModeSummary,
    totalDistMeters: Double
) {
    val visual = modeVisualFor(summary.mode)
    val shape = RoundedCornerShape(18.dp)
    val pct = if (totalDistMeters > 0.0 && summary.distanceMeters > 0.0) {
        ((summary.distanceMeters / totalDistMeters) * 100.0).roundToInt()
    } else {
        0
    }
    val metaLine = buildString {
        append("${summary.count} trip${if (summary.count != 1) "s" else ""}")
        append(" • ${formatTotalDuration(summary.durationSeconds)}")
        if (summary.avgSpeedKmH >= 0.5) {
            if (summary.mode == "Walk") {
                append(" • ${TripAnalytics.formatPaceMinPerKm(summary.avgSpeedKmH)}")
            } else {
                append(" • ${TripAnalytics.formatSpeedValue(summary.avgSpeedKmH)} km/h")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp)
            .clip(shape)
            .background(visual.tintBg)
    ) {
        Image(
            painter = painterResource(id = visual.bannerRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = visual.bannerAlignment,
            alpha = 0.52f,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .fillMaxHeight()
                .align(Alignment.CenterEnd)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to visual.tintBg,
                        0.32f to visual.tintBg,
                        0.56f to visual.tintBg.copy(alpha = 0.78f),
                        0.82f to visual.tintBg.copy(alpha = 0.34f),
                        1.0f to visual.tintBg.copy(alpha = 0.28f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = visual.title,
                    tint = visual.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (pct > 0) "${visual.title} • $pct%" else visual.title,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = visual.accent
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = String.format(Locale.US, "%.1f", summary.distanceMeters / 1000.0),
                    fontSize = 32.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "km",
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Text(
                text = metaLine,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, visual.accent.copy(alpha = 0.16f), shape)
        )
    }
}

@Composable
private fun SecondaryModeBannerCard(
    summary: ModeSummary,
    totalDistMeters: Double,
    modifier: Modifier = Modifier
) {
    val visual = modeVisualFor(summary.mode)
    val shape = RoundedCornerShape(16.dp)
    val pct = if (totalDistMeters > 0.0 && summary.distanceMeters > 0.0) {
        ((summary.distanceMeters / totalDistMeters) * 100.0).roundToInt()
    } else {
        0
    }
    val metaLine = "${summary.count} trip${if (summary.count != 1) "s" else ""} • ${formatTotalDuration(summary.durationSeconds)}"

    Box(
        modifier = modifier
            .height(98.dp)
            .clip(shape)
            .background(visual.tintBg)
    ) {
        Image(
            painter = painterResource(id = visual.bannerRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = visual.bannerAlignment,
            alpha = 0.48f,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to visual.tintBg.copy(alpha = 0.96f),
                        0.45f to visual.tintBg.copy(alpha = 0.78f),
                        1.0f to visual.tintBg.copy(alpha = 0.34f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = visual.title,
                    tint = visual.accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (pct > 0) "${visual.title} • $pct%" else visual.title,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = visual.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f km", summary.distanceMeters / 1000.0),
                fontSize = 20.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = metaLine,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = Color.White.copy(alpha = 0.70f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, visual.accent.copy(alpha = 0.16f), shape)
        )
    }
}

@Composable
private fun StatsAndGoalCard(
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
            .background(CardSurface)
            .border(1.dp, CardBorder, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            ColoredStatColumn(
                label = "Time",
                value = formatTotalDuration(totalDurSec),
                valueColor = BikeColor,
                modifier = Modifier.weight(1f)
            )
            ColoredStatColumn(
                label = "Avg Speed",
                value = "${TripAnalytics.formatSpeedValue(avgSpeedKmH)} km/h",
                valueColor = CarColor,
                modifier = Modifier.weight(1.25f)
            )
            ColoredStatColumn(
                label = "Elev. Gain",
                value = String.format(Locale.US, "%.0f m", totalElevGain),
                valueColor = WalkColor,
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
                    color = CarColor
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
                                    colors = listOf(CarColor, WalkColor)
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
private fun CompactPillRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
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

@Composable
private fun DistanceTrendCard(bars: List<DailyActivity>) {
    val shape = RoundedCornerShape(18.dp)
    val maxDist = bars.maxOfOrNull { it.distanceMeters }?.coerceAtLeast(1.0) ?: 1.0
    val peakKm = (bars.maxOfOrNull { it.distanceMeters } ?: 0.0) / 1000.0
    val totalWeekKm = bars.sumOf { it.distanceMeters } / 1000.0
    val peakIndex = if (bars.any { it.distanceMeters > 0.0 }) {
        bars.indices.maxByOrNull { bars[it].distanceMeters } ?: -1
    } else {
        -1
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, CardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Distance Trend",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = String.format(Locale.US, "%.1f km", totalWeekKm),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = WalkColor
                )
            }
            Text(
                text = String.format(Locale.US, "Recent 7 days • Peak %.1f km", peakKm),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.50f)
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
        ) {
            val w = size.width
            val h = size.height
            val padX = 12.dp.toPx()
            val topPad = 10.dp.toPx()
            val bottomPad = 6.dp.toPx()
            val plotW = (w - padX * 2f).coerceAtLeast(1f)
            val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
            val baseY = topPad + plotH

            // Subtle horizontal reference grid lines
            for (i in 0..3) {
                val gy = topPad + (plotH * i / 3f)
                drawLine(
                    color = Color.White.copy(alpha = 0.05f),
                    start = Offset(0f, gy),
                    end = Offset(w, gy),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (bars.isEmpty()) return@Canvas
            val stepX = if (bars.size > 1) plotW / (bars.size - 1) else 0f
            val points = bars.mapIndexed { index, day ->
                val x = padX + stepX * index
                val ratio = if (maxDist > 0.0) (day.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f) else 0f
                val y = baseY - ratio * plotH
                Offset(x, y)
            }

            val linePath = Path().apply {
                points.forEachIndexed { idx, p ->
                    if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, baseY)
                lineTo(points.first().x, baseY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        WalkColor.copy(alpha = 0.30f),
                        CarColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    startY = topPad,
                    endY = baseY
                )
            )
            drawPath(
                path = linePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(CarColor, BikeColor, WalkColor)
                ),
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            points.forEachIndexed { idx, p ->
                val dotColor = when {
                    idx == peakIndex -> WalkColor
                    bars[idx].distanceMeters > 0.0 && bars[idx].distanceMeters / maxDist >= 0.35 -> BikeColor
                    else -> CarColor
                }
                val dotSize = if (idx == peakIndex) 7.dp.toPx() else 5.5.dp.toPx()
                drawRoundRect(
                    color = dotColor,
                    topLeft = Offset(p.x - dotSize / 2f, p.y - dotSize / 2f),
                    size = Size(dotSize, dotSize),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            bars.forEachIndexed { idx, day ->
                val labelColor = when {
                    idx == peakIndex -> WalkColor
                    day.isToday -> Color.White
                    day.distanceMeters > 0.0 && day.distanceMeters / maxDist >= 0.35 -> BikeColor
                    else -> Color.White.copy(alpha = 0.50f)
                }
                Text(
                    text = day.dayLabel,
                    fontSize = 11.sp,
                    fontWeight = if (idx == peakIndex || day.isToday) FontWeight.Bold else FontWeight.Medium,
                    color = labelColor,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PersonalRecordTile(
    data: PrCardData,
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var tileCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .onGloballyPositioned { tileCoords = it }
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, CardBorder, shape)
            .clickable {
                tileCoords?.takeIf { it.isAttached }?.let { coords ->
                    onOriginCaptured(coords.boundsInRoot().center)
                }
                onClick()
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = data.icon,
                contentDescription = data.label,
                tint = data.accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = data.session.transportMode,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = data.accentColor
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = data.value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = data.label,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.52f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BiggestClimbTile(
    session: RideSessionEntity,
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit = {}
) {
    var tileCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { tileCoords = it }
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, CardBorder, shape)
            .clickable {
                tileCoords?.takeIf { it.isAttached }?.let { coords ->
                    onOriginCaptured(coords.boundsInRoot().center)
                }
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFFBC02D)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Terrain,
                contentDescription = "Biggest Climb",
                tint = Color(0xFF151924),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Biggest Climb",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = session.transportMode,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = BikeColor
            )
        }
        Text(
            text = String.format(Locale.US, "%.0f m", session.elevationGainMeters),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = BikeColor
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White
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
