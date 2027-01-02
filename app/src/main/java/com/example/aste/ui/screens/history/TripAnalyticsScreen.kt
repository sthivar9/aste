package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.components.AsteLoadingIndicator
import com.example.aste.ui.components.CombinedSpeedAltitudeGraph
import com.example.aste.ui.components.MapDirectionButton
import com.example.aste.ui.components.SpeedGradientRouteMap
import com.example.aste.ui.screens.history.components.AccelerationStatsSection
import com.example.aste.ui.screens.history.components.AnalyticsPalette
import com.example.aste.ui.screens.history.components.FullscreenTelemetryPill
import com.example.aste.ui.screens.history.components.HighlightsStrip
import com.example.aste.ui.screens.history.components.LocalAnalyticsColors
import com.example.aste.ui.screens.history.components.MapOverlayHeader
import com.example.aste.ui.screens.history.components.MapSquareActionButton
import com.example.aste.ui.screens.history.components.ReplayControlRow
import com.example.aste.ui.screens.history.components.ScrubReadoutBanner
import com.example.aste.ui.screens.history.components.SpeedDistributionSection
import com.example.aste.ui.screens.history.components.ThinGradientSpeedBar
import com.example.aste.ui.screens.history.components.TripShareBottomSheet
import com.example.aste.ui.screens.history.components.TypoStatCell
import com.example.aste.ui.screens.history.components.analyticsColorsFor
import com.example.aste.ui.screens.history.components.shareTripGpx
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.findActivity
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.ui.screens.history.components.MotorTelemetrySection
import com.example.aste.utils.LaunchPerformanceStats
import com.example.aste.utils.SmoothnessStats
import com.example.aste.utils.TrafficFlowStats
import com.example.aste.utils.GpxExporter
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatCompactDuration
import com.mapbox.maps.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val analyticsMapStyles = listOf(
    Style.DARK,
    Style.SATELLITE_STREETS,
    Style.LIGHT
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripAnalyticsScreen(
    session: RideSessionEntity,
    viewModel: LocationViewModel,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    isLightTheme: Boolean = false
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val sheetPeekHeight = (screenHeightDp * 0.42f).coerceIn(290.dp, 396.dp)
    val scope = rememberCoroutineScope()
    val colors = remember(isLightTheme) { analyticsColorsFor(isLightTheme) }

    // Lock the stats drawer strictly to Expanded <-> PartiallyExpanded (no Hidden anchor or swipe-dismiss).
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded),
        confirmValueChange = { target -> target != SheetValue.Hidden }
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)

    var trackPoints by remember(session.id) { mutableStateOf<List<TrackPointEntity>>(emptyList()) }
    var analyticsData by remember(session.id) { mutableStateOf(TripAnalyticsComputedData()) }
    var isLoading by remember(session.id) { mutableStateOf(true) }
    var mapStyleIndex by remember(isLightTheme) {
        mutableIntStateOf(if (isLightTheme) 2 else 0)
    }
    var isMapExpanded by remember { mutableStateOf(false) }

    // Always restore the drawer to its resting peek state when returning from fullscreen.
    LaunchedEffect(isMapExpanded) {
        if (!isMapExpanded) {
            withFrameNanos { }
            if (sheetState.currentValue != SheetValue.PartiallyExpanded ||
                sheetState.targetValue != SheetValue.PartiallyExpanded
            ) {
                try {
                    sheetState.partialExpand()
                } catch (_: IllegalStateException) {
                    // Sheet anchors not attached yet; initial value stays PartiallyExpanded.
                } catch (_: IllegalArgumentException) {
                    // Defensive guard if target anchor is unavailable during first layout.
                }
            }
        }
    }
    var fitTrigger by remember { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var isExportingPng by remember { mutableStateOf(false) }

    val replay = remember(session.id) { TripReplayController() }

    var hasPlayedEntrance by rememberSaveable(session.id) { mutableStateOf(false) }
    val animFraction = remember(session.id) { Animatable(if (hasPlayedEntrance) 1f else 0f) }
    val headerEntrance = remember(session.id) { Animatable(if (hasPlayedEntrance) 1f else 0f) }
    val statsEntrance = remember(session.id) { Animatable(if (hasPlayedEntrance) 1f else 0f) }
    val distEntrance = remember(session.id) { Animatable(if (hasPlayedEntrance) 1f else 0f) }
    val countUpSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val entranceSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(session.id) {
        if (hasPlayedEntrance) {
            animFraction.snapTo(1f)
            headerEntrance.snapTo(1f)
            statsEntrance.snapTo(1f)
            distEntrance.snapTo(1f)
            return@LaunchedEffect
        }
        try {
            coroutineScope {
                launch { animFraction.animateTo(targetValue = 1f, animationSpec = countUpSpec) }
                launch { headerEntrance.animateTo(targetValue = 1f, animationSpec = entranceSpec) }
                launch {
                    delay(50L)
                    statsEntrance.animateTo(targetValue = 1f, animationSpec = entranceSpec)
                }
                launch {
                    delay(100L)
                    distEntrance.animateTo(targetValue = 1f, animationSpec = entranceSpec)
                }
            }
        } finally {
            withContext(NonCancellable) {
                animFraction.snapTo(1f)
                headerEntrance.snapTo(1f)
                statsEntrance.snapTo(1f)
                distEntrance.snapTo(1f)
                hasPlayedEntrance = true
            }
        }
    }

    var activeSession by remember(session.id) { mutableStateOf(session) }
    LaunchedEffect(session) {
        if (session.id == activeSession.id) {
            activeSession = session
        }
    }

    LaunchedEffect(session.id) {
        isLoading = true
        val details = viewModel.getSessionDetails(session.id)
        details.first?.let { activeSession = it }
        val loadedPoints = details.second
        val computed = withContext(Dispatchers.Default) {
            computeTripAnalyticsData(
                trackPoints = loadedPoints,
                transportMode = session.transportMode,
                fallbackDurationSeconds = session.durationSeconds
            )
        }
        trackPoints = loadedPoints
        analyticsData = computed
        replay.bindTripDuration(computed.enrichedPoints)
        isLoading = false
    }

    // Automatically refresh elevation curve & climb stats when Open-Meteo DEM enrichment finishes.
    LaunchedEffect(session.id, viewModel) {
        viewModel.elevationUpdatedSessionId.collect { updatedId ->
            if (updatedId == session.id) {
                val details = viewModel.getSessionDetails(session.id)
                details.first?.let { activeSession = it }
                val refreshedPoints = details.second
                val computed = withContext(Dispatchers.Default) {
                    computeTripAnalyticsData(
                        trackPoints = refreshedPoints,
                        transportMode = session.transportMode,
                        fallbackDurationSeconds = session.durationSeconds
                    )
                }
                trackPoints = refreshedPoints
                analyticsData = computed
                replay.bindTripDuration(computed.enrichedPoints)
            }
        }
    }

    val enrichedPoints = analyticsData.enrichedPoints
    val speedRange = analyticsData.speedRange
    val speedDistribution = analyticsData.speedDistribution
    val hasElevation = analyticsData.hasElevation
    val movingStats = analyticsData.movingStats
    val tripPeaks = analyticsData.tripPeaks
    val highlights = analyticsData.highlights
    val stationaryRanges = analyticsData.stationaryRanges

    val isMotorTrip = activeSession.transportMode == "Car" || activeSession.transportMode == "Bike"
    val launchStats = remember(enrichedPoints, isMotorTrip) {
        if (isMotorTrip) TripAnalytics.computeLaunchPerformance(enrichedPoints) else LaunchPerformanceStats()
    }
    val trafficFlowStats = remember(enrichedPoints, isMotorTrip) {
        if (isMotorTrip) TripAnalytics.computeTrafficFlowStats(enrichedPoints) else TrafficFlowStats()
    }
    val smoothnessStats = remember(
        enrichedPoints,
        analyticsData.accelerationStats,
        activeSession.distanceMeters,
        isMotorTrip
    ) {
        if (isMotorTrip) {
            TripAnalytics.computeSmoothnessStats(
                accelStats = analyticsData.accelerationStats,
                distanceMeters = activeSession.distanceMeters,
                pointCount = enrichedPoints.size
            )
        } else {
            SmoothnessStats()
        }
    }

    // Keep Max Speed 100% consistent across both the legend and the stats grid
    val unifiedMaxSpeedKmH = remember(activeSession.maxSpeedKmH, speedRange.actualMaxKmH) {
        maxOf(activeSession.maxSpeedKmH, speedRange.actualMaxKmH)
    }

    // Frame-synced real-time playback driven strictly by actual GPS timestamps
    LaunchedEffect(replay.isReplaying, replay.speedMultiplier, replay.skipStopsEnabled, enrichedPoints.size) {
        if (!replay.isReplaying || enrichedPoints.size < 2) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (replay.isReplaying && replay.replayProgress < 1f) {
            val nowNanos = withFrameNanos { it }
            val dtNanos = (nowNanos - lastNanos).coerceAtLeast(0L)
            lastNanos = nowNanos
            replay.stepRealtime(
                dtNanos = dtNanos,
                points = enrichedPoints,
                stationaryRanges = stationaryRanges
            )
        }
    }

    val replaySample = remember(
        enrichedPoints,
        replay.currentElapsedMs,
        replay.isReplayActive,
        replay.smoothedHeadingDegrees
    ) {
        if (replay.isReplayActive && enrichedPoints.size >= 2) {
            TripAnalytics.sampleAtElapsedMs(
                points = enrichedPoints,
                elapsedMs = replay.currentElapsedMs,
                lastValidBearing = replay.smoothedHeadingDegrees
            )
        } else {
            null
        }
    }

    val activePoint = replay.selectedPointIndex?.let { enrichedPoints.getOrNull(it) }
    val currentStyleUri = analyticsMapStyles[mapStyleIndex]
    val useDarkMapOverlay = currentStyleUri == Style.DARK || currentStyleUri == Style.SATELLITE_STREETS
    val isSheetExpanded = !isMapExpanded && sheetState.targetValue == SheetValue.Expanded
    val solidHeaderProgress = if (isSheetExpanded) 1f else 0f

    // Sync system status/navigation bar icon colors immediately (no flicker on entry/theme switch)
    if (!view.isInEditMode) {
        val useLightStatusIcons = colors.isLight && (!useDarkMapOverlay || isSheetExpanded)
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowInsetsControllerCompat(window, view)
            controller.isAppearanceLightStatusBars = useLightStatusIcons
            controller.isAppearanceLightNavigationBars = colors.isLight
        }
    }

    val tripTitle = remember(activeSession.title, activeSession.transportMode) {
        activeSession.title?.takeIf { it.isNotBlank() } ?: "${activeSession.transportMode} Trip"
    }
    val dateSubtitle = remember(activeSession.startTimeMillis) {
        DateFormat.format("MMM dd, yyyy • hh:mm a", Date(activeSession.startTimeMillis)).toString()
    }
    val gpxFileName = remember(activeSession.transportMode, activeSession.startTimeMillis) {
        GpxExporter.buildExportFileName(activeSession)
    }
    val modeIcon = when (activeSession.transportMode) {
        "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
        "Car" -> Icons.Default.DirectionsCar
        else -> Icons.AutoMirrored.Filled.DirectionsWalk
    }

    val topPaddingPx = with(density) { 112.dp.toPx().toDouble() }
    val bottomPaddingPx = with(density) {
        when {
            isMapExpanded && replay.isReplayActive -> 218.dp.toPx().toDouble()
            isMapExpanded -> 140.dp.toPx().toDouble()
            replay.isReplayActive -> (sheetPeekHeight + 132.dp).toPx().toDouble()
            else -> (sheetPeekHeight + 48.dp).toPx().toDouble()
        }
    }
    val anim = if (hasPlayedEntrance) 1f else animFraction.value

    BackHandler {
        when {
            showShareSheet -> showShareSheet = false
            isMapExpanded -> isMapExpanded = false
            sheetState.currentValue == SheetValue.Expanded -> scope.launch { sheetState.partialExpand() }
            else -> onBack()
        }
    }

    CompositionLocalProvider(LocalAnalyticsColors provides colors) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.background)
        ) {
            if (isMapExpanded) {
                Box(modifier = Modifier.fillMaxSize()) {
                    SpeedGradientRouteMap(
                        points = enrichedPoints,
                        speedRange = speedRange,
                        styleUri = currentStyleUri,
                        selectedPointIndex = replay.selectedPointIndex,
                        peaks = tripPeaks,
                        replaySample = replaySample,
                        followReplayCamera = replay.followReplayCamera,
                        isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                        onManualRotate = { replay.isAlignedToTravelDirection = false },
                        onBearingChanged = { replay.mapBearingDegrees = it },
                        fitTrigger = fitTrigger,
                        topPaddingPx = topPaddingPx,
                        bottomPaddingPx = bottomPaddingPx,
                        isLightTheme = colors.isLight,
                        smoothedHeadingDegrees = replay.smoothedHeadingDegrees,
                        modifier = Modifier.fillMaxSize()
                    )

                    MapOverlayHeader(
                        title = tripTitle,
                        subtitle = dateSubtitle,
                        transportMode = activeSession.transportMode,
                        modeIcon = modeIcon,
                        onBack = { isMapExpanded = false },
                        onShare = { showShareSheet = true },
                        menuExpanded = showOverflowMenu,
                        onMenuExpandedChange = { showOverflowMenu = it },
                        onDeleteClick = { showDeleteDialog = true },
                        solidHeaderProgress = 0f,
                        useDarkMapOverlay = useDarkMapOverlay
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (!replay.isReplayActive && enrichedPoints.size >= 2) {
                                Arrangement.SpaceBetween
                            } else {
                                Arrangement.End
                            },
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (!replay.isReplayActive && enrichedPoints.size >= 2) {
                                MapSquareActionButton(
                                    icon = Icons.Outlined.PlayArrow,
                                    contentDescription = "Replay trip",
                                    onClick = { replay.toggle(enrichedPoints.size) },
                                    tint = colors.green
                                )
                            }

                            MapControlCluster(
                                isReplayActive = replay.isReplayActive,
                                followCamera = replay.followReplayCamera,
                                mapBearingDegrees = replay.mapBearingDegrees,
                                isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                                isMapExpanded = true,
                                onToggleFollow = replay::toggleFollowCamera,
                                onToggleDirection = replay::toggleDirectionAlignment,
                                onFitRoute = { fitTrigger++ },
                                onCycleStyle = { mapStyleIndex = (mapStyleIndex + 1) % analyticsMapStyles.size },
                                onToggleFullscreen = { isMapExpanded = false }
                            )
                        }

                        // Compact floating live telemetry pill directly above replay bar in fullscreen
                        AnimatedVisibility(
                            visible = replay.isReplayActive && replaySample != null,
                            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            replaySample?.let { sample ->
                                FullscreenTelemetryPill(
                                    speedKmH = sample.speedKmH,
                                    distanceMeters = sample.distanceMeters,
                                    elapsedSeconds = sample.elapsedSeconds,
                                    altitudeMeters = sample.altitudeMeters,
                                    hasElevation = hasElevation
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colors.floatingSurface,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnimatedVisibility(visible = replay.isReplayActive && enrichedPoints.size >= 2) {
                                    ReplayControlRow(
                                        isReplaying = replay.isReplaying,
                                        isReplayActive = replay.isReplayActive,
                                        progress = replay.replayProgress,
                                        speedMultiplier = replay.speedMultiplier,
                                        skipStopsEnabled = replay.skipStopsEnabled,
                                        elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                        totalSeconds = enrichedPoints.last().elapsedSeconds,
                                        onTogglePlay = { replay.toggle(enrichedPoints.size) },
                                        onSeek = { progress ->
                                            val sample = TripAnalytics.sampleAtProgress(enrichedPoints, progress)
                                            replay.seek(
                                                newProgress = progress,
                                                pointCount = enrichedPoints.size,
                                                nearestPointIndex = sample?.nearestIndex,
                                                headingDegrees = sample?.bearingDegrees
                                            )
                                        },
                                        onSelectSpeed = replay::setSpeedMultiplier,
                                        onToggleSkipStops = replay::toggleSkipStops,
                                        onStopReplay = replay::stop
                                    )
                                }
                                ThinGradientSpeedBar(
                                    speedRange = speedRange,
                                    displayMaxSpeedKmH = unifiedMaxSpeedKmH
                                )
                            }
                        }
                    }
                }
            } else {
                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = sheetPeekHeight,
                    sheetContainerColor = colors.background,
                    sheetContentColor = colors.textPrimary,
                    containerColor = colors.background,
                    sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    sheetShadowElevation = if (colors.isLight) 10.dp else 14.dp,
                    sheetDragHandle = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (colors.isLight) Color(0xFFCBD5E1) else Color.White.copy(alpha = 0.22f))
                            )
                        }
                    },
                    sheetContent = {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = screenHeightDp * 0.86f),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 44.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item(key = "header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .hoistedEntrance(
                                            progress = { headerEntrance.value },
                                            alreadyShown = hasPlayedEntrance
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tripTitle,
                                            fontFamily = PlusJakartaSansFontFamily,
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.4).sp,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val effortLabel = when (activeSession.effortLevel) {
                                            1 -> "Easy"
                                            2 -> "Light"
                                            3 -> "Steady"
                                            4 -> "Hard"
                                            5 -> "Max"
                                            else -> null
                                        }
                                        if (effortLabel != null || !activeSession.note.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (effortLabel != null) {
                                                    val modeAccent = colors.modeAccent(activeSession.transportMode)
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = modeAccent.copy(alpha = 0.12f),
                                                        border = BorderStroke(1.dp, modeAccent.copy(alpha = 0.32f))
                                                    ) {
                                                        Text(
                                                            text = "$effortLabel effort",
                                                            fontFamily = PlusJakartaSansFontFamily,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = modeAccent,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                activeSession.note?.takeIf { it.isNotBlank() }?.let { note ->
                                                    Text(
                                                        text = note,
                                                        fontFamily = PlusJakartaSansFontFamily,
                                                        fontSize = 12.sp,
                                                        color = colors.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            text = String.format(Locale.US, "%.2f", (activeSession.distanceMeters / 1000.0) * anim),
                                            style = TextStyle(
                                                fontFamily = PlusJakartaSansFontFamily,
                                                fontSize = 31.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = colors.modeAccent(activeSession.transportMode),
                                                letterSpacing = (-0.6).sp,
                                                fontFeatureSettings = "tnum"
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "km",
                                            fontFamily = PlusJakartaSansFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textSecondary,
                                            modifier = Modifier.padding(bottom = 5.dp)
                                        )
                                    }
                                }
                            }

                            item(key = "speedBar") {
                                ThinGradientSpeedBar(
                                    speedRange = speedRange,
                                    displayMaxSpeedKmH = unifiedMaxSpeedKmH
                                )
                            }

                            item(key = "statsGrid") {
                                val excludeStops = movingStats.movingAvgSpeedKmH > 0.0 && movingStats.stoppedSeconds >= 5L
                                val displayAvgSpd = if (excludeStops) movingStats.movingAvgSpeedKmH else activeSession.avgSpeedKmH
                                val avgLabel = if (excludeStops) "Avg Moving" else "Avg Speed"

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .hoistedEntrance(
                                            progress = { statsEntrance.value },
                                            alreadyShown = hasPlayedEntrance
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        TypoStatCell(
                                            label = "Moving Time",
                                            value = formatCompactDuration((movingStats.movingSeconds * anim).toLong()),
                                            unit = "",
                                            icon = Icons.Outlined.Timer,
                                            accent = colors.cyan,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TypoStatCell(
                                            label = "Total Time",
                                            value = formatCompactDuration((activeSession.durationSeconds * anim).toLong()),
                                            unit = "",
                                            icon = Icons.Outlined.Schedule,
                                            accent = colors.blue,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TypoStatCell(
                                            label = "Stopped",
                                            value = formatCompactDuration((movingStats.stoppedSeconds * anim).toLong()),
                                            unit = "",
                                            icon = Icons.Outlined.PauseCircle,
                                            accent = colors.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        TypoStatCell(
                                            label = avgLabel,
                                            value = TripAnalytics.formatSpeedValue(displayAvgSpd * anim),
                                            unit = "km/h",
                                            icon = Icons.Outlined.Speed,
                                            accent = colors.green,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TypoStatCell(
                                            label = "Max Speed",
                                            value = TripAnalytics.formatSpeedValue(unifiedMaxSpeedKmH * anim),
                                            unit = "km/h",
                                            icon = Icons.Outlined.Bolt,
                                            accent = colors.orange,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (activeSession.transportMode == "Walk") {
                                            val paceValue = if (displayAvgSpd > 0.0) {
                                                val totalSec = Math.round(3600.0 / displayAvgSpd).coerceAtLeast(0L)
                                                String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
                                            } else "--:--"
                                            TypoStatCell(
                                                label = "Avg Pace",
                                                value = paceValue,
                                                unit = "min/km",
                                                icon = Icons.Outlined.Terrain,
                                                accent = colors.purple,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            TypoStatCell(
                                                label = "Elev. Gain",
                                                value = if (hasElevation) String.format(Locale.US, "%.0f", activeSession.elevationGainMeters * anim) else "--",
                                                unit = if (hasElevation) "m" else "",
                                                icon = Icons.Outlined.Terrain,
                                                accent = colors.purple,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }

                            if (!isLoading && highlights.isNotEmpty()) {
                                item(key = "highlights") {
                                    HighlightsStrip(
                                        highlights = highlights,
                                        onHighlightClick = { highlight ->
                                            highlight.targetIndex?.let { idx ->
                                                val elapsedMs = enrichedPoints.getOrNull(idx)?.let {
                                                    it.point.timestampMillis - enrichedPoints.first().point.timestampMillis
                                                }
                                                replay.jumpToIndex(idx, enrichedPoints.size, elapsedMs)
                                            }
                                        }
                                    )
                                }
                            }

                            item(key = "dividerTop") { HorizontalDivider(color = colors.hairline) }

                            item(key = "scrubBanner") {
                                AnimatedVisibility(visible = replaySample != null || activePoint != null) {
                                    ScrubReadoutBanner(
                                        speedKmH = replaySample?.speedKmH ?: activePoint?.effectiveSpeedKmH ?: 0.0,
                                        altitudeMeters = replaySample?.altitudeMeters ?: activePoint?.point?.altitudeMeters ?: 0.0,
                                        hasElevation = hasElevation,
                                        distanceKm = (replaySample?.distanceMeters ?: activePoint?.cumulativeDistanceMeters ?: 0.0) / 1000.0,
                                        elapsedSeconds = replaySample?.elapsedSeconds ?: activePoint?.elapsedSeconds ?: 0L,
                                        onClear = replay::stop
                                    )
                                }
                            }

                            if (!isLoading && enrichedPoints.size >= 2) {
                                item(key = "speedDistribution") {
                                    Box(
                                        modifier = Modifier.hoistedEntrance(
                                            progress = { distEntrance.value },
                                            alreadyShown = hasPlayedEntrance
                                        )
                                    ) {
                                        SpeedDistributionSection(
                                            distribution = speedDistribution,
                                            speedRange = speedRange,
                                            animFraction = anim
                                        )
                                    }
                                }
                                if ((activeSession.transportMode == "Car" || activeSession.transportMode == "Bike") &&
                                    analyticsData.accelerationStats.hasData
                                ) {
                                    item(key = "accelDivider") {
                                        HorizontalDivider(color = colors.hairline)
                                    }
                                    item(key = "accelStats") {
                                        AccelerationStatsSection(
                                            stats = analyticsData.accelerationStats,
                                            animFraction = anim,
                                            onJumpToIndex = { idx ->
                                                val elapsedMs = enrichedPoints.getOrNull(idx)?.let {
                                                    it.point.timestampMillis - enrichedPoints.first().point.timestampMillis
                                                }
                                                replay.jumpToIndex(idx, enrichedPoints.size, elapsedMs)
                                            }
                                        )
                                    }
                                }
                                if (isMotorTrip && (launchStats.hasData || trafficFlowStats.hasData || smoothnessStats.hasData)) {
                                    item(key = "motorTelemetryDivider") {
                                        HorizontalDivider(color = colors.hairline)
                                    }
                                    item(key = "motorTelemetry") {
                                        MotorTelemetrySection(
                                            launchStats = launchStats,
                                            trafficFlowStats = trafficFlowStats,
                                            smoothnessStats = smoothnessStats,
                                            animFraction = anim,
                                            onJumpToIndex = { idx ->
                                                val firstTs = enrichedPoints.firstOrNull()?.point?.timestampMillis
                                                val elapsedMs = if (firstTs != null) {
                                                    enrichedPoints.getOrNull(idx)?.let { it.point.timestampMillis - firstTs }
                                                } else {
                                                    null
                                                }
                                                replay.jumpToIndex(idx, enrichedPoints.size, elapsedMs)
                                            }
                                        )
                                    }
                                }
                                item(key = "chartDivider") { HorizontalDivider(color = colors.hairline) }
                            }

                            item(key = "chart") {
                                CombinedSpeedAltitudeGraph(
                                    points = enrichedPoints,
                                    hasElevation = hasElevation,
                                    peaks = tripPeaks,
                                    selectedIndex = replay.selectedPointIndex,
                                    onScrubIndexChanged = { idx ->
                                        val elapsedMs = idx?.let { enrichedPoints.getOrNull(it) }?.let {
                                            it.point.timestampMillis - enrichedPoints.first().point.timestampMillis
                                        }
                                        replay.jumpToIndex(idx, enrichedPoints.size, elapsedMs)
                                    },
                                    isLightTheme = colors.isLight
                                )
                            }

                            item(key = "bottomSpacer") { Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp)) }
                        }
                    }
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.background)) {
                        val containerHeightPx = constraints.maxHeight.toFloat()
                        val peekHeightPx = with(density) { sheetPeekHeight.toPx() }
                        val headerClearancePx = with(density) { 108.dp.toPx() }
                        val fadeStartPx = with(density) { 260.dp.toPx() }
                        val fadeEndPx = with(density) { 160.dp.toPx() }

                        // Distance from bottom of screen to the drawer's live top edge,
                        // clamped so controls never slip below peek or collide with header.
                        val visibleSheetHeightPx: () -> Float = {
                            val rawOffset = runCatching { sheetState.requireOffset() }.getOrNull()
                            val heightFromBottom = if (rawOffset != null && rawOffset.isFinite()) {
                                containerHeightPx - rawOffset
                            } else {
                                peekHeightPx
                            }
                            heightFromBottom.coerceIn(
                                peekHeightPx,
                                (containerHeightPx - headerClearancePx).coerceAtLeast(peekHeightPx)
                            )
                        }
                        val controlsAlpha: () -> Float = {
                            val rawOffset = runCatching { sheetState.requireOffset() }.getOrNull()
                            if (rawOffset == null || !rawOffset.isFinite()) {
                                1f
                            } else {
                                ((rawOffset - fadeEndPx) / (fadeStartPx - fadeEndPx)).coerceIn(0f, 1f)
                            }
                        }

                        if (isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colors.background),
                                contentAlignment = Alignment.Center
                            ) {
                                AsteLoadingIndicator(
                                    color = colors.modeAccent(activeSession.transportMode),
                                    modifier = Modifier
                                        .padding(bottom = sheetPeekHeight)
                                        .size(48.dp)
                                )
                            }
                        } else {
                            SpeedGradientRouteMap(
                                points = enrichedPoints,
                                speedRange = speedRange,
                                styleUri = currentStyleUri,
                                selectedPointIndex = replay.selectedPointIndex,
                                peaks = tripPeaks,
                                replaySample = replaySample,
                                followReplayCamera = replay.followReplayCamera,
                                isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                                onManualRotate = { replay.isAlignedToTravelDirection = false },
                                onBearingChanged = { replay.mapBearingDegrees = it },
                                fitTrigger = fitTrigger,
                                topPaddingPx = topPaddingPx,
                                bottomPaddingPx = bottomPaddingPx,
                                isLightTheme = colors.isLight,
                                smoothedHeadingDegrees = replay.smoothedHeadingDegrees,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        MapOverlayHeader(
                            title = tripTitle,
                            subtitle = dateSubtitle,
                            transportMode = activeSession.transportMode,
                            modeIcon = modeIcon,
                            onBack = onBack,
                            onShare = { showShareSheet = true },
                            menuExpanded = showOverflowMenu,
                            onMenuExpandedChange = { showOverflowMenu = it },
                            onDeleteClick = { showDeleteDialog = true },
                            solidHeaderProgress = solidHeaderProgress,
                            useDarkMapOverlay = useDarkMapOverlay
                        )

                        if (!isLoading) {
                            AnimatedVisibility(
                                visible = replay.isReplayActive && enrichedPoints.size >= 2,
                                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                    slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                    slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .offset { IntOffset(0, -visibleSheetHeightPx().roundToInt()) }
                                    .graphicsLayer { alpha = controlsAlpha() }
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = 12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.floatingSurface,
                                    border = BorderStroke(1.dp, colors.border)
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        ReplayControlRow(
                                            isReplaying = replay.isReplaying,
                                            isReplayActive = replay.isReplayActive,
                                            progress = replay.replayProgress,
                                            speedMultiplier = replay.speedMultiplier,
                                            skipStopsEnabled = replay.skipStopsEnabled,
                                            elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                            totalSeconds = enrichedPoints.lastOrNull()?.elapsedSeconds ?: 0L,
                                            onTogglePlay = { replay.toggle(enrichedPoints.size) },
                                            onSeek = { progress ->
                                                val sample = TripAnalytics.sampleAtProgress(enrichedPoints, progress)
                                                replay.seek(
                                                    newProgress = progress,
                                                    pointCount = enrichedPoints.size,
                                                    nearestPointIndex = sample?.nearestIndex,
                                                    headingDegrees = sample?.bearingDegrees
                                                )
                                            },
                                            onSelectSpeed = replay::setSpeedMultiplier,
                                            onToggleSkipStops = replay::toggleSkipStops,
                                            onStopReplay = replay::stop
                                        )
                                    }
                                }
                            }

                            if (!replay.isReplayActive && enrichedPoints.size >= 2) {
                                MapSquareActionButton(
                                    icon = Icons.Outlined.PlayArrow,
                                    contentDescription = "Replay trip",
                                    onClick = { replay.toggle(enrichedPoints.size) },
                                    tint = colors.green,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .offset { IntOffset(0, -visibleSheetHeightPx().roundToInt()) }
                                        .graphicsLayer { alpha = controlsAlpha() }
                                        .padding(start = 16.dp, bottom = 16.dp)
                                )
                            }

                            MapControlCluster(
                                isReplayActive = replay.isReplayActive,
                                followCamera = replay.followReplayCamera,
                                mapBearingDegrees = replay.mapBearingDegrees,
                                isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                                isMapExpanded = false,
                                onToggleFollow = replay::toggleFollowCamera,
                                onToggleDirection = replay::toggleDirectionAlignment,
                                onFitRoute = { fitTrigger++ },
                                onCycleStyle = { mapStyleIndex = (mapStyleIndex + 1) % analyticsMapStyles.size },
                                onToggleFullscreen = { isMapExpanded = true },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset { IntOffset(0, -visibleSheetHeightPx().roundToInt()) }
                                    .graphicsLayer { alpha = controlsAlpha() }
                                    .padding(
                                        end = 16.dp,
                                        bottom = if (replay.isReplayActive) 124.dp else 16.dp
                                    )
                            )
                        }
                    }
                }
            }

            if (showShareSheet) {
                TripShareBottomSheet(
                    gpxFileName = gpxFileName,
                    isExportingPng = isExportingPng,
                    onDismiss = { if (!isExportingPng) showShareSheet = false },
                    onShareSummaryCard = {
                        scope.launch {
                            isExportingPng = true
                            val result = viewModel.exportSummaryCardForSession(
                                session = activeSession,
                                trackPoints = trackPoints,
                                isLight = colors.isLight,
                                mapStyleUri = currentStyleUri
                            )
                            isExportingPng = false
                            showShareSheet = false
                            result.onSuccess { intent -> context.startActivity(intent) }
                                .onFailure { err ->
                                    Toast.makeText(context, "Share failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    onExportGpx = {
                        showShareSheet = false
                        shareTripGpx(context, activeSession, trackPoints)
                    }
                )
            }

            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    containerColor = colors.surface,
                    title = {
                        Text(
                            text = "Delete Trip?",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    },
                    text = {
                        Text(
                            text = "This ${activeSession.transportMode} trip will be permanently deleted.",
                            fontFamily = PlusJakartaSansFontFamily,
                            color = colors.textSecondary
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.deleteTrip(activeSession.id)
                            showDeleteDialog = false
                            onDeleted()
                        }) {
                            Text(
                                "Delete",
                                fontFamily = PlusJakartaSansFontFamily,
                                color = colors.red,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteDialog = false }) {
                            Text(
                                "Cancel",
                                fontFamily = PlusJakartaSansFontFamily,
                                color = colors.textSecondary
                            )
                        }
                    }
                )
            }
        }
    }
}

/**
 * Single consolidated floating right-side control cluster (Follow, Align Direction, Fit Route, Map Style, Fullscreen)
 * eliminating duplicate crosshair/recenter buttons across the map and replay bar.
 */
@Composable
private fun MapControlCluster(
    isReplayActive: Boolean,
    followCamera: Boolean,
    mapBearingDegrees: Double,
    isAlignedToTravelDirection: Boolean,
    isMapExpanded: Boolean,
    onToggleFollow: () -> Unit,
    onToggleDirection: () -> Unit,
    onFitRoute: () -> Unit,
    onCycleStyle: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AnalyticsPalette
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isReplayActive) {
            MapSquareActionButton(
                icon = Icons.Outlined.MyLocation,
                contentDescription = if (followCamera) "Stop following replay dot" else "Follow replay dot",
                isActive = followCamera,
                activeTint = colors.green,
                onClick = onToggleFollow
            )
        }
        MapDirectionButton(
            bearingDegrees = mapBearingDegrees,
            isAlignedToTravelDirection = isAlignedToTravelDirection,
            onClick = onToggleDirection,
            size = 40.dp,
            shape = RoundedCornerShape(12.dp),
            backgroundModifier = Modifier.background(colors.floatingSurface),
            borderColor = if (isAlignedToTravelDirection) colors.green.copy(alpha = 0.65f) else colors.border,
            iconColor = if (isAlignedToTravelDirection) colors.green else colors.textPrimary,
            inactiveIconColor = colors.textSecondary,
            activeFillColor = colors.green.copy(alpha = if (colors.isLight) 0.14f else 0.18f),
            monochrome = true
        )
        MapSquareActionButton(
            icon = Icons.Outlined.FitScreen,
            contentDescription = "Fit route",
            onClick = onFitRoute
        )
        MapSquareActionButton(
            icon = Icons.Outlined.Layers,
            contentDescription = "Switch map style",
            onClick = onCycleStyle
        )
        MapSquareActionButton(
            icon = if (isMapExpanded) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
            contentDescription = if (isMapExpanded) "Exit fullscreen" else "Expand map",
            onClick = onToggleFullscreen
        )
    }
}

private fun Modifier.hoistedEntrance(
    progress: () -> Float,
    alreadyShown: Boolean,
    offsetDp: Float = 16f
): Modifier = graphicsLayer {
    if (alreadyShown) {
        alpha = 1f
        translationY = 0f
    } else {
        val p = progress().coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * offsetDp.dp.toPx()
    }
}
