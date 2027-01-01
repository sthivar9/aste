package com.example.aste.ui.screens.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.screens.profile.components.EditNameDialog
import com.example.aste.ui.screens.profile.components.LocalProfileColors
import com.example.aste.ui.screens.profile.components.ProfileAchievementsRow
import com.example.aste.ui.screens.profile.components.ProfileActivityBreakdown
import com.example.aste.ui.screens.profile.components.ProfileAthleteHeader
import com.example.aste.ui.screens.profile.components.ProfileDistanceTrendChart
import com.example.aste.ui.screens.profile.components.ProfileFilterBar
import com.example.aste.ui.screens.profile.components.ProfilePalette
import com.example.aste.ui.screens.profile.components.ProfilePersonalStatsGrid
import com.example.aste.ui.screens.profile.components.ProfileStaggeredSection
import com.example.aste.ui.screens.profile.components.ProfileTopBar
import com.example.aste.ui.screens.profile.components.profileColorsFor
import com.example.aste.ui.theme.AsteTheme
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileTimeFilter

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    isLightTheme: Boolean = false
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()
    val profileName by viewModel.profileName.collectAsStateWithLifecycle()

    ProfileScreenContent(
        modifier = modifier,
        sessions = sessions,
        achievements = achievements,
        profileName = profileName,
        onUpdateProfileName = viewModel::updateProfileName,
        onTripSelected = onTripSelected,
        onTripOriginChanged = onTripOriginChanged,
        onStartTripClick = onStartTripClick,
        onOpenSettings = onOpenSettings,
        isLightTheme = isLightTheme
    )
}

@Composable
fun ProfileScreenContent(
    sessions: List<RideSessionEntity>,
    achievements: List<AchievementEntity>,
    profileName: String,
    modifier: Modifier = Modifier,
    onUpdateProfileName: (String) -> Unit = {},
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    isLightTheme: Boolean = false
) {
    val colors = remember(isLightTheme) { profileColorsFor(isLightTheme) }

    var timeFilterName by rememberSaveable { mutableStateOf(ProfileTimeFilter.ALL.name) }
    var scopeName by rememberSaveable { mutableStateOf(ProfileActivityScope.ALL.name) }
    var showEditNameDialog by rememberSaveable { mutableStateOf(false) }

    // Startup animation flag — plays once per entry and survives configuration changes
    val isPreview = LocalInspectionMode.current
    var hasEntered by rememberSaveable { mutableStateOf(isPreview) }
    LaunchedEffect(Unit) {
        if (!hasEntered) hasEntered = true
    }

    val countUpFraction by animateFloatAsState(
        targetValue = if (hasEntered) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "profileCountUp"
    )

    val timeFilter = remember(timeFilterName) {
        ProfileTimeFilter.entries.firstOrNull { it.name == timeFilterName } ?: ProfileTimeFilter.ALL
    }
    val activityScope = remember(scopeName) {
        ProfileActivityScope.entries.firstOrNull { it.name == scopeName } ?: ProfileActivityScope.ALL
    }

    val dashboard = remember(sessions, timeFilter, activityScope) {
        ProfileStatsAggregator.compute(sessions, timeFilter, activityScope)
    }

    CompositionLocalProvider(LocalProfileColors provides colors) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.Background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                ProfileTopBar(onOpenSettings = onOpenSettings)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // 1. Athlete Header
                    ProfileStaggeredSection(
                        visible = hasEntered,
                        delayMillis = 0,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
                    ) {
                        ProfileAthleteHeader(
                            profileName = profileName,
                            totalTrips = sessions.size,
                            athleteLevel = dashboard.athleteLevel,
                            allTimeDistanceMeters = dashboard.allTimeDistanceMeters,
                            allTimeDurationSeconds = dashboard.allTimeDurationSeconds,
                            animateIn = hasEntered,
                            countUpFraction = countUpFraction,
                            onEditName = { showEditNameDialog = true }
                        )
                    }

                    if (sessions.isEmpty()) {
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 60,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            ProfileEmptyState(onStartTripClick = onStartTripClick)
                        }
                    } else {
                        // 2. Time & Mode Filter Bar
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 60,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            ProfileFilterBar(
                                selectedTimeFilter = timeFilter,
                                selectedScope = activityScope,
                                onTimeFilterSelected = { filter -> timeFilterName = filter.name },
                                onToggleActiveScope = {
                                    scopeName = if (activityScope == ProfileActivityScope.ACTIVE) {
                                        ProfileActivityScope.ALL.name
                                    } else {
                                        ProfileActivityScope.ACTIVE.name
                                    }
                                }
                            )
                        }

                        // 3. Distance Trend Chart (Vico cubic bezier)
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 120,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            ProfileDistanceTrendChart(
                                bars = dashboard.weeklyBars,
                                animateIn = hasEntered,
                                countUpFraction = countUpFraction
                            )
                        }

                        // 4. 3-Column Activity Breakdown (hairline grouped inside staggered alpha)
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 180,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                SectionHairline()
                                ProfileActivityBreakdown(
                                    breakdown = dashboard.modeBreakdown,
                                    countUpFraction = countUpFraction
                                )
                            }
                        }

                        // 5. 2x2 Personal Stats Grid (hairline grouped inside staggered alpha)
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 240,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                SectionHairline()
                                ProfilePersonalStatsGrid(
                                    records = dashboard.records,
                                    avgSpeedKmH = dashboard.avgSpeedKmH,
                                    bestMaxSpeedKmH = dashboard.bestMaxSpeedKmH,
                                    countUpFraction = countUpFraction,
                                    onTripSelected = onTripSelected,
                                    onOriginCaptured = onTripOriginChanged
                                )
                            }
                        }

                        // 6. Achievements Horizontal Row (full-bleed horizontal scroll)
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 300
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                SectionHairline(modifier = Modifier.padding(horizontal = 20.dp))
                                ProfileAchievementsRow(
                                    achievements = achievements,
                                    animateIn = hasEntered
                                )
                            }
                        }
                    }

                    // Generous clearance above the floating bottom navigation bar + system gesture bar
                    Spacer(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .height(112.dp)
                    )
                }
            }
        }

        if (showEditNameDialog) {
            EditNameDialog(
                currentName = profileName,
                onDismiss = { showEditNameDialog = false },
                onSave = { newName ->
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty()) {
                        onUpdateProfileName(trimmed)
                    }
                    showEditNameDialog = false
                }
            )
        }
    }
}

@Composable
private fun SectionHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ProfilePalette.Hairline)
    )
}

@Composable
private fun ProfileEmptyState(
    onStartTripClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "No activity yet",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = ProfilePalette.TextPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Record your first walk, ride, or drive to unlock stats, charts, and badges.",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 13.sp,
            color = ProfilePalette.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = onStartTripClick,
            colors = ButtonDefaults.buttonColors(containerColor = ProfilePalette.Green)
        ) {
            Text(
                text = "Start a Trip",
                fontFamily = PlusJakartaSansFontFamily,
                color = ProfilePalette.OnGreenButton,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ProfileScreenPreview() {
    val now = remember { System.currentTimeMillis() }
    val sampleSessions = remember(now) {
        listOf(
            RideSessionEntity(
                id = 1L,
                transportMode = "Walk",
                startTimeMillis = now - 86400000L * 2,
                endTimeMillis = now - 86400000L * 2 + 1800000L,
                durationSeconds = 1800L,
                distanceMeters = 2500.0,
                avgSpeedKmH = 5.0,
                maxSpeedKmH = 7.2,
                minElevationMeters = 10.0,
                maxElevationMeters = 45.0,
                elevationGainMeters = 35.0,
                routeGeoJson = "",
                title = "Evening Walk"
            ),
            RideSessionEntity(
                id = 2L,
                transportMode = "Bike",
                startTimeMillis = now - 86400000L,
                endTimeMillis = now - 86400000L + 3600000L,
                durationSeconds = 3600L,
                distanceMeters = 15000.0,
                avgSpeedKmH = 15.0,
                maxSpeedKmH = 24.5,
                minElevationMeters = 20.0,
                maxElevationMeters = 120.0,
                elevationGainMeters = 100.0,
                routeGeoJson = "",
                title = "Morning Cycle"
            ),
            RideSessionEntity(
                id = 3L,
                transportMode = "Car",
                startTimeMillis = now - 3600000L,
                endTimeMillis = now,
                durationSeconds = 3600L,
                distanceMeters = 45000.0,
                avgSpeedKmH = 45.0,
                maxSpeedKmH = 75.0,
                minElevationMeters = 50.0,
                maxElevationMeters = 80.0,
                elevationGainMeters = 30.0,
                routeGeoJson = "",
                title = "Highway Drive"
            )
        )
    }
    val sampleAchievements = remember(now) {
        listOf(
            AchievementEntity(
                id = "first_trip",
                unlockedAtMillis = now - 86400000L * 2,
                sessionId = 1L
            ),
            AchievementEntity(
                id = "first_walk",
                unlockedAtMillis = now - 86400000L * 2,
                sessionId = 1L
            ),
            AchievementEntity(
                id = "first_bike",
                unlockedAtMillis = now - 86400000L,
                sessionId = 2L
            )
        )
    }

    AsteTheme {
        ProfileScreenContent(
            sessions = sampleSessions,
            achievements = sampleAchievements,
            profileName = "Alex Morgan"
        )
    }
}