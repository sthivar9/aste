package com.example.aste.ui.screens.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.example.aste.data.db.entity.VehicleEntity
import com.example.aste.ui.screens.profile.components.EditNameDialog
import com.example.aste.ui.screens.profile.components.LocalProfileColors
import com.example.aste.ui.screens.profile.components.ProfileAchievementsRow
import com.example.aste.ui.screens.profile.components.ProfileActivityBreakdown
import com.example.aste.ui.screens.profile.components.ProfileAthleteHeader
import com.example.aste.ui.screens.profile.components.ProfileDistanceTrendChart
import com.example.aste.ui.screens.profile.components.ProfileFilterBar
import com.example.aste.ui.screens.profile.components.ProfileGarageSection
import com.example.aste.ui.screens.profile.components.ProfilePalette
import com.example.aste.ui.screens.profile.components.ProfilePersonalStatsGrid
import com.example.aste.ui.screens.profile.components.ProfileStaggeredSection
import com.example.aste.ui.screens.profile.components.ProfileTopBar
import com.example.aste.ui.screens.profile.components.VehicleEditorDialog
import com.example.aste.ui.screens.profile.components.profileColorsFor
import com.example.aste.ui.theme.AsteTheme
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.ui.viewmodel.VehicleWithStats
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
    onOpenSettings: () -> Unit = {},
    isLightTheme: Boolean = false
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()
    val profileName by viewModel.profileName.collectAsStateWithLifecycle()
    val vehiclesWithStats by viewModel.vehiclesWithStats.collectAsStateWithLifecycle()

    ProfileScreenContent(
        modifier = modifier,
        sessions = sessions,
        achievements = achievements,
        profileName = profileName,
        vehiclesWithStats = vehiclesWithStats,
        onUpdateProfileName = viewModel::updateProfileName,
        onAddVehicle = viewModel::addVehicle,
        onUpdateVehicle = viewModel::updateVehicle,
        onDeleteVehicle = viewModel::deleteVehicle,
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
    vehiclesWithStats: List<VehicleWithStats> = emptyList(),
    onUpdateProfileName: (String) -> Unit = {},
    onAddVehicle: (name: String, type: String, initialOdometerKm: Double, makeDefault: Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateVehicle: (vehicle: VehicleEntity, newName: String, newType: String, newInitialOdometerKm: Double, makeDefault: Boolean) -> Unit = { _, _, _, _, _ -> },
    onDeleteVehicle: (Long) -> Unit = {},
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    isLightTheme: Boolean = false
) {
    val colors = remember(isLightTheme) { profileColorsFor(isLightTheme) }

    var timeFilterName by rememberSaveable { mutableStateOf(ProfileTimeFilter.ALL.name) }
    var scopeName by rememberSaveable { mutableStateOf(ProfileActivityScope.ALL.name) }
    var selectedVehicleFilterId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showEditNameDialog by rememberSaveable { mutableStateOf(false) }
    var showAddVehicleDialog by remember { mutableStateOf(false) }
    var editingVehicle by remember { mutableStateOf<VehicleEntity?>(null) }

    // Clear vehicle filter automatically if that vehicle was deleted
    LaunchedEffect(vehiclesWithStats, selectedVehicleFilterId) {
        if (selectedVehicleFilterId != null &&
            vehiclesWithStats.none { it.vehicle.id == selectedVehicleFilterId }
        ) {
            selectedVehicleFilterId = null
        }
    }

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

    // All-time header stats always reflect full database history;
    // dashboard stats narrow down when a specific vehicle is selected from the Garage.
    val allTimeDashboard = remember(sessions) {
        ProfileStatsAggregator.compute(sessions, ProfileTimeFilter.ALL, ProfileActivityScope.ALL)
    }
    val scopedVehicleSessions = remember(sessions, selectedVehicleFilterId) {
        if (selectedVehicleFilterId == null) {
            sessions
        } else {
            sessions.filter { it.vehicleId == selectedVehicleFilterId }
        }
    }
    val dashboard = remember(scopedVehicleSessions, timeFilter, activityScope) {
        ProfileStatsAggregator.compute(scopedVehicleSessions, timeFilter, activityScope)
    }
    val matchingTripCount = remember(scopedVehicleSessions, timeFilter, activityScope) {
        ProfileStatsCalculator.filterSessions(scopedVehicleSessions, timeFilter, activityScope).size
    }
    val selectedVehicleName = remember(vehiclesWithStats, selectedVehicleFilterId) {
        vehiclesWithStats.firstOrNull { it.vehicle.id == selectedVehicleFilterId }?.vehicle?.name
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
                    // 1. Driver / Rider Header (always live all-time DB totals)
                    ProfileStaggeredSection(
                        visible = hasEntered,
                        delayMillis = 0,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
                    ) {
                        ProfileAthleteHeader(
                            profileName = profileName,
                            totalTrips = sessions.size,
                            athleteLevel = allTimeDashboard.athleteLevel,
                            allTimeDistanceMeters = allTimeDashboard.allTimeDistanceMeters,
                            allTimeDurationSeconds = allTimeDashboard.allTimeDurationSeconds,
                            animateIn = hasEntered,
                            countUpFraction = countUpFraction,
                            onEditName = { showEditNameDialog = true }
                        )
                    }

                    // 2. Vehicle Garage (always accessible even before recording first trip)
                    ProfileStaggeredSection(
                        visible = hasEntered,
                        delayMillis = 40
                    ) {
                        ProfileGarageSection(
                            vehiclesWithStats = vehiclesWithStats,
                            selectedFilterVehicleId = selectedVehicleFilterId,
                            onToggleVehicleFilter = { vehicleId ->
                                if (selectedVehicleFilterId == vehicleId) {
                                    selectedVehicleFilterId = null
                                } else {
                                    selectedVehicleFilterId = vehicleId
                                    val clickedType = vehiclesWithStats
                                        .firstOrNull { it.vehicle.id == vehicleId }
                                        ?.vehicle
                                        ?.type
                                    scopeName = when (clickedType) {
                                        "Bike" -> ProfileActivityScope.BIKE.name
                                        "Car" -> ProfileActivityScope.CAR.name
                                        else -> ProfileActivityScope.ALL.name
                                    }
                                }
                            },
                            onAddVehicleClick = { showAddVehicleDialog = true },
                            onEditVehicleClick = { vehicle -> editingVehicle = vehicle }
                        )
                    }

                    if (sessions.isEmpty()) {
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 80,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            ProfileEmptyState(onStartTripClick = onStartTripClick)
                        }
                    } else {
                        // 3. Time & Vehicle Mode Filter Bar
                        ProfileStaggeredSection(
                            visible = hasEntered,
                            delayMillis = 80,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            ProfileFilterBar(
                                selectedTimeFilter = timeFilter,
                                selectedScope = activityScope,
                                onTimeFilterSelected = { filter -> timeFilterName = filter.name },
                                onCycleScope = {
                                    selectedVehicleFilterId = null
                                    scopeName = when (activityScope) {
                                        ProfileActivityScope.ALL -> ProfileActivityScope.BIKE.name
                                        ProfileActivityScope.BIKE -> ProfileActivityScope.CAR.name
                                        else -> ProfileActivityScope.ALL.name
                                    }
                                }
                            )
                        }

                        // Inline notice when the active filter has 0 matching trips
                        if (matchingTripCount == 0) {
                            ProfileStaggeredSection(
                                visible = hasEntered,
                                delayMillis = 100,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            ) {
                                val filterDescriptor = buildString {
                                    if (selectedVehicleName != null) {
                                        append(selectedVehicleName)
                                    } else {
                                        append(activityScope.label)
                                    }
                                    append(" · ")
                                    append(timeFilter.label)
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ProfilePalette.Surface,
                                    border = BorderStroke(1.dp, ProfilePalette.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No trips recorded for $filterDescriptor yet.",
                                        fontFamily = PlusJakartaSansFontFamily,
                                        fontSize = 12.5.sp,
                                        color = ProfilePalette.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }

                        // 4. Distance Trend Chart (Vico cubic bezier)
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

                        // 5. 3-Column Activity Breakdown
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

                        // 6. 2x2 Motor Personal Records Grid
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

                        // 7. Achievements Horizontal Row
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

                    // Clearance above floating bottom navigation bar + system gesture bar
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

        if (showAddVehicleDialog) {
            VehicleEditorDialog(
                existingVehicle = null,
                onDismiss = { showAddVehicleDialog = false },
                onSave = { name, type, initialOdo, makeDefault ->
                    onAddVehicle(name, type, initialOdo, makeDefault)
                    showAddVehicleDialog = false
                }
            )
        }

        editingVehicle?.let { vehicle ->
            VehicleEditorDialog(
                existingVehicle = vehicle,
                onDismiss = { editingVehicle = null },
                onSave = { name, type, initialOdo, makeDefault ->
                    onUpdateVehicle(vehicle, name, type, initialOdo, makeDefault)
                    editingVehicle = null
                },
                onDelete = { id ->
                    onDeleteVehicle(id)
                    editingVehicle = null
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
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "No trips recorded yet",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = ProfilePalette.TextPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Start your first ride or drive to log live telemetry, top speeds, and odometer stats.",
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
private fun ProfileScreenPreview() {
    val now = remember { System.currentTimeMillis() }
    val sampleVehicles = remember(now) {
        listOf(
            VehicleWithStats(
                vehicle = VehicleEntity(id = 1L, name = "Chevrolet Beat", type = "Car", initialOdometerKm = 107539.0, isDefault = true),
                tripCount = 12,
                trackedDistanceKm = 184.5,
                liveOdometerKm = 107723.5,
                topSpeedKmH = 98.0
            ),
            VehicleWithStats(
                vehicle = VehicleEntity(id = 2L, name = "Motorbike", type = "Bike", initialOdometerKm = 14200.0, isDefault = true),
                tripCount = 8,
                trackedDistanceKm = 96.2,
                liveOdometerKm = 14296.2,
                topSpeedKmH = 95.0
            )
        )
    }
    val sampleSessions = remember(now) {
        listOf(
            RideSessionEntity(
                id = 1L,
                transportMode = "Bike",
                startTimeMillis = now - 86400000L,
                endTimeMillis = now - 86400000L + 3600000L,
                durationSeconds = 3600L,
                distanceMeters = 32000.0,
                avgSpeedKmH = 42.0,
                maxSpeedKmH = 95.0,
                minElevationMeters = 20.0,
                maxElevationMeters = 340.0,
                elevationGainMeters = 320.0,
                routeGeoJson = "",
                title = "Ghat Run",
                vehicleId = 2L
            ),
            RideSessionEntity(
                id = 2L,
                transportMode = "Car",
                startTimeMillis = now - 3600000L,
                endTimeMillis = now,
                durationSeconds = 3600L,
                distanceMeters = 45000.0,
                avgSpeedKmH = 48.0,
                maxSpeedKmH = 98.0,
                minElevationMeters = 50.0,
                maxElevationMeters = 110.0,
                elevationGainMeters = 60.0,
                routeGeoJson = "",
                title = "Highway Drive",
                vehicleId = 1L
            )
        )
    }

    AsteTheme {
        ProfileScreenContent(
            sessions = sampleSessions,
            achievements = emptyList(),
            profileName = "Driver",
            vehiclesWithStats = sampleVehicles
        )
    }
}