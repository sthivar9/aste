package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.components.CombinedSpeedAltitudeGraph
import com.example.aste.ui.components.MapDirectionButton
import com.example.aste.ui.components.SpeedGradientRouteMap
import com.example.aste.ui.screens.history.components.HighlightsStrip
import com.example.aste.ui.screens.history.components.MapOverlayHeader
import com.example.aste.ui.screens.history.components.MapSquareActionButton
import com.example.aste.ui.screens.history.components.ReplayControlRow
import com.example.aste.ui.screens.history.components.ScrubReadoutBanner
import com.example.aste.ui.screens.history.components.SpeedDistributionSection
import com.example.aste.ui.screens.history.components.ThinGradientSpeedBar
import com.example.aste.ui.screens.history.components.TypoStatCell
import com.example.aste.ui.screens.history.components.shareTripGpx
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import com.mapbox.maps.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

private val analyticsMapStyles = listOf(
    Style.DARK to "Dark",
    Style.SATELLITE_STREETS to "Satellite",
    Style.LIGHT to "Light"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripAnalyticsScreen(
    session: RideSessionEntity,
    viewModel: LocationViewModel,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val sheetPeekHeight = (screenHeightDp * 0.42f).coerceIn(290.dp, 390.dp)
    val scope = rememberCoroutineScope()

    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        skipHiddenState = true
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)

    var trackPoints by remember(session.id) { mutableStateOf<List<TrackPointEntity>>(emptyList()) }
    var analyticsData by remember(session.id) { mutableStateOf(TripAnalyticsComputedData()) }
    var isLoading by remember(session.id) { mutableStateOf(true) }
    var mapStyleIndex by remember { mutableIntStateOf(0) }
    var isMapExpanded by remember { mutableStateOf(false) }
    var fitTrigger by remember { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val replay = remember(session.id) { TripReplayController() }

    // Subtle opening count-up animation fraction (0f -> 1f in 550ms)
    val animFraction = remember(session.id) { Animatable(0f) }
    LaunchedEffect(session.id) {
        animFraction.snapTo(0f)
        animFraction.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
        )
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
        isLoading = false
    }

    // Automatically refresh the elevation curve and climb stats when Open-Meteo DEM enrichment finishes.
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

    val replaySample = remember(enrichedPoints, replay.replayProgress, replay.isReplayActive) {
        if (replay.isReplayActive && enrichedPoints.size >= 2) {
            TripAnalytics.sampleAtProgress(enrichedPoints, replay.replayProgress)
        } else {
            null
        }
    }

    // Drive smooth 60fps replay playback via frame clock
    LaunchedEffect(replay.isReplaying, replay.speedMultiplier, enrichedPoints.size) {
        if (!replay.isReplaying || enrichedPoints.size < 2) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (replay.isReplaying && replay.replayProgress < 1f) {
            val nowNanos = withFrameNanos { it }
            val dtSec = (nowNanos - lastNanos) / 1_000_000_000f
            lastNanos = nowNanos
            replay.stepFrame(dtSec) { progress ->
                TripAnalytics.sampleAtProgress(enrichedPoints, progress)?.nearestIndex
            }
        }
    }

    val activePoint = replay.selectedPointIndex?.let { enrichedPoints.getOrNull(it) }
    val currentStylePair = analyticsMapStyles[mapStyleIndex]
    val dateSubtitle = remember(session.startTimeMillis) {
        DateFormat.format("MMM dd, yyyy • hh:mm a", Date(session.startTimeMillis)).toString()
    }
    val modeIcon = when (session.transportMode) {
        "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
        "Car" -> Icons.Default.DirectionsCar
        else -> Icons.AutoMirrored.Filled.DirectionsWalk
    }

    val topPaddingPx = with(density) { 120.dp.toPx().toDouble() }
    val bottomPaddingPx = with(density) {
        when {
            isMapExpanded && replay.isReplayActive -> 230.dp.toPx().toDouble()
            isMapExpanded -> 170.dp.toPx().toDouble()
            else -> (sheetPeekHeight + 48.dp).toPx().toDouble()
        }
    }
    val anim = animFraction.value

    BackHandler {
        when {
            isMapExpanded -> isMapExpanded = false
            sheetState.currentValue == SheetValue.Expanded -> scope.launch { sheetState.partialExpand() }
            else -> onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
    ) {
        if (isMapExpanded) {
            Box(modifier = Modifier.fillMaxSize()) {
                SpeedGradientRouteMap(
                    points = enrichedPoints,
                    speedRange = speedRange,
                    styleUri = currentStylePair.first,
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
                    modifier = Modifier.fillMaxSize()
                )

                MapOverlayHeader(
                    title = session.title?.takeIf { it.isNotBlank() } ?: "${session.transportMode} Trip",
                    subtitle = dateSubtitle,
                    modeIcon = modeIcon,
                    onBack = { isMapExpanded = false },
                    onShare = { shareTripGpx(context, session, trackPoints) },
                    menuExpanded = showOverflowMenu,
                    onMenuExpandedChange = { showOverflowMenu = it },
                    currentStyleLabel = currentStylePair.second,
                    onCycleStyle = { mapStyleIndex = (mapStyleIndex + 1) % analyticsMapStyles.size },
                    onFitRoute = { fitTrigger++ },
                    onDeleteClick = { showDeleteDialog = true }
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                icon = Icons.Default.PlayArrow,
                                contentDescription = "Replay trip",
                                onClick = { replay.toggle(enrichedPoints.size) },
                                tint = Color(TripAnalytics.COLOR_GREEN)
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MapDirectionButton(
                                bearingDegrees = replay.mapBearingDegrees,
                                isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                                onClick = replay::toggleDirectionAlignment,
                                size = 40.dp,
                                shape = RoundedCornerShape(10.dp)
                            )
                            MapSquareActionButton(
                                icon = Icons.Default.FullscreenExit,
                                contentDescription = "Exit fullscreen",
                                onClick = { isMapExpanded = false }
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF12141E).copy(alpha = 0.90f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(visible = replay.isReplayActive && enrichedPoints.size >= 2) {
                            ReplayControlRow(
                                isReplaying = replay.isReplaying,
                                isReplayActive = replay.isReplayActive,
                                progress = replay.replayProgress,
                                speedMultiplier = replay.speedMultiplier,
                                followCamera = replay.followReplayCamera,
                                elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                totalSeconds = enrichedPoints.last().elapsedSeconds,
                                onTogglePlay = { replay.toggle(enrichedPoints.size) },
                                onSeek = { progress ->
                                    replay.seek(
                                        newProgress = progress,
                                        pointCount = enrichedPoints.size,
                                        nearestPointIndex = TripAnalytics.sampleAtProgress(enrichedPoints, progress)?.nearestIndex
                                    )
                                },
                                onCycleSpeed = replay::cycleSpeed,
                                onToggleFollow = replay::toggleFollowCamera,
                                onStopReplay = replay::stop
                            )
                        }
                        ThinGradientSpeedBar(speedRange = speedRange)
                    }
                }
            }
        } else {
            BottomSheetScaffold(
                scaffoldState = scaffoldState,
                sheetPeekHeight = sheetPeekHeight,
                sheetContainerColor = Color(0xFF12141E),
                sheetContentColor = Color.White,
                sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                sheetShadowElevation = 12.dp,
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
                                .background(Color.White.copy(alpha = 0.22f))
                        )
                    }
                },
                sheetContent = {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = screenHeightDp * 0.86f),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title?.takeIf { it.isNotBlank() } ?: "${session.transportMode} Trip",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val effortLabel = when (session.effortLevel) {
                                        1 -> "Easy"
                                        2 -> "Light"
                                        3 -> "Steady"
                                        4 -> "Hard"
                                        5 -> "Max"
                                        else -> null
                                    }
                                    val dateText = DateFormat.format("yyyy/MM/dd HH:mm", Date(session.startTimeMillis)).toString()
                                    Text(
                                        text = if (effortLabel != null) "$dateText • $effortLabel" else dateText,
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.52f)
                                    )
                                    session.note?.takeIf { it.isNotBlank() }?.let { note ->
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = note,
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.72f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = String.format(Locale.US, "%.2f", (session.distanceMeters / 1000.0) * anim),
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        letterSpacing = (-0.5).sp
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "km",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(bottom = 5.dp)
                                    )
                                }
                            }
                        }

                        item { ThinGradientSpeedBar(speedRange = speedRange) }

                        item {
                            val displayAvgSpd = if (movingStats.movingAvgSpeedKmH > 0.0) {
                                movingStats.movingAvgSpeedKmH
                            } else {
                                session.avgSpeedKmH
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TypoStatCell("Moving Time", formatDuration((movingStats.movingSeconds * anim).toLong(), alwaysShowHours = true), "", Modifier.weight(1f))
                                    TypoStatCell("Total Time", formatDuration((session.durationSeconds * anim).toLong(), alwaysShowHours = true), "", Modifier.weight(1f))
                                    TypoStatCell("Stopped", formatDuration((movingStats.stoppedSeconds * anim).toLong()), "", Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TypoStatCell("Avg Speed", TripAnalytics.formatSpeedValue(displayAvgSpd * anim), "km/h", Modifier.weight(1f))
                                    TypoStatCell("Max Speed", TripAnalytics.formatSpeedValue(session.maxSpeedKmH * anim), "km/h", Modifier.weight(1f))
                                    if (session.transportMode == "Walk") {
                                        TypoStatCell(
                                            label = "Avg Pace",
                                            value = TripAnalytics.formatPaceMinPerKm(displayAvgSpd).replace(" /km", ""),
                                            unit = if (displayAvgSpd >= 0.5) "/km" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        TypoStatCell(
                                            label = "Elev. Gain",
                                            value = if (hasElevation) String.format(Locale.US, "%.0f", activeSession.elevationGainMeters * anim) else "--",
                                            unit = if (hasElevation) "m" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        if (!isLoading && highlights.isNotEmpty()) {
                            item {
                                HighlightsStrip(
                                    highlights = highlights,
                                    onHighlightClick = { highlight ->
                                        highlight.targetIndex?.let { idx ->
                                            replay.jumpToIndex(idx, enrichedPoints.size)
                                        }
                                    }
                                )
                            }
                        }

                        item { HorizontalDivider(color = Color.White.copy(alpha = 0.08f)) }

                        item {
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
                            item {
                                SpeedDistributionSection(
                                    distribution = speedDistribution,
                                    speedRange = speedRange,
                                    animFraction = anim
                                )
                            }
                            if ((session.transportMode == "Car" || session.transportMode == "Bike") &&
                                analyticsData.accelerationStats.hasData
                            ) {
                                item {
                                    com.example.aste.ui.screens.history.components.AccelerationStatsSection(
                                        stats = analyticsData.accelerationStats,
                                        animFraction = anim,
                                        onJumpToIndex = { idx ->
                                            replay.jumpToIndex(idx, enrichedPoints.size)
                                        }
                                    )
                                }
                            }
                            item { HorizontalDivider(color = Color.White.copy(alpha = 0.08f)) }
                        }

                        item {
                            CombinedSpeedAltitudeGraph(
                                points = enrichedPoints,
                                hasElevation = hasElevation,
                                peaks = tripPeaks,
                                selectedIndex = replay.selectedPointIndex,
                                onScrubIndexChanged = { idx ->
                                    replay.jumpToIndex(idx, enrichedPoints.size)
                                }
                            )
                        }

                        item { Spacer(modifier = Modifier.navigationBarsPadding()) }
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF141622)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.padding(bottom = sheetPeekHeight)
                            )
                        }
                    } else {
                        SpeedGradientRouteMap(
                            points = enrichedPoints,
                            speedRange = speedRange,
                            styleUri = currentStylePair.first,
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
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    MapOverlayHeader(
                        title = session.title?.takeIf { it.isNotBlank() } ?: "${session.transportMode} Trip",
                        subtitle = dateSubtitle,
                        modeIcon = modeIcon,
                        onBack = onBack,
                        onShare = { shareTripGpx(context, session, trackPoints) },
                        menuExpanded = showOverflowMenu,
                        onMenuExpandedChange = { showOverflowMenu = it },
                        currentStyleLabel = currentStylePair.second,
                        onCycleStyle = { mapStyleIndex = (mapStyleIndex + 1) % analyticsMapStyles.size },
                        onFitRoute = { fitTrigger++ },
                        onDeleteClick = { showDeleteDialog = true }
                    )

                    if (!isLoading) {
                        if (replay.isReplayActive && enrichedPoints.size >= 2) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = sheetPeekHeight + 12.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF12141E).copy(alpha = 0.92f))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                ReplayControlRow(
                                    isReplaying = replay.isReplaying,
                                    isReplayActive = replay.isReplayActive,
                                    progress = replay.replayProgress,
                                    speedMultiplier = replay.speedMultiplier,
                                    followCamera = replay.followReplayCamera,
                                    elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                    totalSeconds = enrichedPoints.last().elapsedSeconds,
                                    onTogglePlay = { replay.toggle(enrichedPoints.size) },
                                    onSeek = { progress ->
                                        replay.seek(
                                            newProgress = progress,
                                            pointCount = enrichedPoints.size,
                                            nearestPointIndex = TripAnalytics.sampleAtProgress(enrichedPoints, progress)?.nearestIndex
                                        )
                                    },
                                    onCycleSpeed = replay::cycleSpeed,
                                    onToggleFollow = replay::toggleFollowCamera,
                                    onStopReplay = replay::stop
                                )
                            }
                        }

                        if (!replay.isReplayActive && enrichedPoints.size >= 2) {
                            MapSquareActionButton(
                                icon = Icons.Default.PlayArrow,
                                contentDescription = "Replay trip",
                                onClick = { replay.toggle(enrichedPoints.size) },
                                tint = Color(TripAnalytics.COLOR_GREEN),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 16.dp, bottom = sheetPeekHeight + 16.dp)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = 16.dp,
                                    bottom = if (replay.isReplayActive) sheetPeekHeight + 92.dp else sheetPeekHeight + 16.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MapDirectionButton(
                                bearingDegrees = replay.mapBearingDegrees,
                                isAlignedToTravelDirection = replay.isAlignedToTravelDirection,
                                onClick = replay::toggleDirectionAlignment,
                                size = 40.dp,
                                shape = RoundedCornerShape(10.dp)
                            )
                            MapSquareActionButton(
                                icon = Icons.Default.Fullscreen,
                                contentDescription = "Expand map",
                                onClick = { isMapExpanded = true }
                            )
                        }
                    }
                }
            }
        }

        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                containerColor = Color(0xFF1A1C28),
                title = { Text(text = "Delete Trip?", fontWeight = FontWeight.Bold, color = Color.White) },
                text = {
                    Text(
                        text = "This ${session.transportMode} trip will be permanently deleted.",
                        color = Color.White.copy(alpha = 0.75f)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteTrip(session.id)
                        showDeleteDialog = false
                        onDeleted()
                    }) {
                        Text("Delete", color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                    }
                }
            )
        }
    }
}
