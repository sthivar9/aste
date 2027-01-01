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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
    val colors = remember(isLightTheme) { profileColorsFor(isLightTheme) }

    var timeFilterName by rememberSaveable { mutableStateOf(ProfileTimeFilter.ALL.name) }
    var scopeName by rememberSaveable { mutableStateOf(ProfileActivityScope.ALL.name) }
    var showEditNameDialog by remember { mutableStateOf(false) }

    // Startup animation flag — plays once each time Profile enters composition
    var hasEntered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { hasEntered = true }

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
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding(),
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
                        ProfileEmptyState(
                            onStartTripClick = onStartTripClick,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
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

                    // Generous clearance above the floating bottom navigation bar
                    Spacer(modifier = Modifier.height(112.dp))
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
            color = ProfilePalette.TextPrimary
        )
        Text(
            text = "Record your first walk, ride, or drive to unlock stats, charts, and badges.",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 13.sp,
            color = ProfilePalette.TextSecondary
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
