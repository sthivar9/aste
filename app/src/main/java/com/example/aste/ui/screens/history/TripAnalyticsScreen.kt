package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.GpxExporter
import com.example.aste.utils.SpeedDistribution
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripHighlight
import com.example.aste.utils.formatDuration
import com.mapbox.maps.Style
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

private val analyticsMapStyles = listOf(
    Style.DARK to "Dark",
    Style.SATELLITE_STREETS to "Satellite",
    Style.LIGHT to "Light"
)

private val replaySpeedMultipliers = listOf(1, 2, 5, 10)
private const val BASE_REPLAY_DURATION_SEC = 18f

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
    var isLoading by remember(session.id) { mutableStateOf(true) }
    var selectedPointIndex by remember(session.id) { mutableStateOf<Int?>(null) }
    var mapStyleIndex by remember { mutableIntStateOf(0) }
    var isMapExpanded by remember { mutableStateOf(false) }
    var fitTrigger by remember { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // Trip Replay state
    var isReplaying by remember(session.id) { mutableStateOf(false) }
    var replayProgress by remember(session.id) { mutableFloatStateOf(0f) }
    var isReplayActive by remember(session.id) { mutableStateOf(false) }
    var replaySpeedIndex by remember { mutableIntStateOf(0) }
    var followReplayCamera by remember { mutableStateOf(false) }
    var isAlignedToTravelDirection by remember { mutableStateOf(false) }
    var mapBearingDegrees by remember { mutableDoubleStateOf(0.0) }
    val replaySpeed = replaySpeedMultipliers[replaySpeedIndex]

    // Subtle opening count-up animation fraction (0f -> 1f in 550ms)
    val animFraction = remember(session.id) { Animatable(0f) }
    LaunchedEffect(session.id) {
        animFraction.snapTo(0f)
        animFraction.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(session.id) {
        isLoading = true
        val details = viewModel.getSessionDetails(session.id)
        trackPoints = details.second
        isLoading = false
    }

    val (enrichedPoints, isDerivedSpeed) = remember(trackPoints) {
        TripAnalytics.enrichTrackPoints(trackPoints)
    }
    val speedRange = remember(enrichedPoints, isDerivedSpeed) {
        TripAnalytics.computeRelativeSpeedRange(enrichedPoints, isDerivedSpeed)
    }
    val speedDistribution = remember(enrichedPoints, speedRange) {
        TripAnalytics.computeSpeedDistribution(enrichedPoints, speedRange)
    }
    val hasElevation = remember(trackPoints) {
        TripAnalytics.hasValidElevationData(trackPoints)
    }
    val movingStats = remember(enrichedPoints, session.transportMode, session.durationSeconds) {
        TripAnalytics.computeMovingTimeStats(
            points = enrichedPoints,
            mode = session.transportMode,
            fallbackTotalSeconds = session.durationSeconds
        )
    }
    val tripPeaks = remember(enrichedPoints, hasElevation) {
        TripAnalytics.findTripPeaks(enrichedPoints, hasElevation)
    }
    val highlights = remember(enrichedPoints, movingStats, tripPeaks, hasElevation) {
        TripAnalytics.computeHighlights(enrichedPoints, movingStats, tripPeaks, hasElevation)
    }

    val replaySample = remember(enrichedPoints, replayProgress, isReplayActive) {
        if (isReplayActive && enrichedPoints.size >= 2) {
            TripAnalytics.sampleAtProgress(enrichedPoints, replayProgress)
        } else {
            null
        }
    }

    // Drive smooth 60fps replay playback via frame clock
    LaunchedEffect(isReplaying, replaySpeed, enrichedPoints.size) {
        if (!isReplaying || enrichedPoints.size < 2) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (isReplaying && replayProgress < 1f) {
            val nowNanos = withFrameNanos { it }
            val dtSec = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastNanos = nowNanos
            val deltaProgress = dtSec * (replaySpeed / BASE_REPLAY_DURATION_SEC)
            val next = (replayProgress + deltaProgress).coerceIn(0f, 1f)
            replayProgress = next
            selectedPointIndex = TripAnalytics.sampleAtProgress(enrichedPoints, next)?.nearestIndex
            if (next >= 1f) {
                isReplaying = false
            }
        }
    }

    fun toggleReplay() {
        if (enrichedPoints.size < 2) return
        if (isReplaying) {
            isReplaying = false
        } else {
            if (!isReplayActive || replayProgress >= 1f) {
                replayProgress = 0f
            }
            isReplayActive = true
            isReplaying = true
        }
    }

    fun seekReplay(newProgress: Float) {
        if (enrichedPoints.size < 2) return
        isReplaying = false
        isReplayActive = true
        val clamped = newProgress.coerceIn(0f, 1f)
        replayProgress = clamped
        selectedPointIndex = TripAnalytics.sampleAtProgress(enrichedPoints, clamped)?.nearestIndex
    }

    fun stopReplay() {
        isReplaying = false
        isReplayActive = false
        replayProgress = 0f
        selectedPointIndex = null
        followReplayCamera = false
    }

    val activePoint = selectedPointIndex?.let { enrichedPoints.getOrNull(it) }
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
            isMapExpanded && isReplayActive -> 230.dp.toPx().toDouble()
            isMapExpanded -> 170.dp.toPx().toDouble()
            else -> (sheetPeekHeight + 48.dp).toPx().toDouble()
        }
    }

    val anim = animFraction.value

    BackHandler {
        when {
            isMapExpanded -> isMapExpanded = false
            sheetState.currentValue == SheetValue.Expanded -> {
                scope.launch { sheetState.partialExpand() }
            }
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
                    selectedPointIndex = selectedPointIndex,
                    peaks = tripPeaks,
                    replaySample = replaySample,
                    followReplayCamera = followReplayCamera,
                    isAlignedToTravelDirection = isAlignedToTravelDirection,
                    onManualRotate = { isAlignedToTravelDirection = false },
                    onBearingChanged = { mapBearingDegrees = it },
                    fitTrigger = fitTrigger,
                    topPaddingPx = topPaddingPx,
                    bottomPaddingPx = bottomPaddingPx,
                    modifier = Modifier.fillMaxSize()
                )

                MapOverlayHeader(
                    title = "${session.transportMode} Trip",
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

                // Unified bottom stack so Replay / Exit Fullscreen always sit cleanly 12.dp above the bottom bar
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
                        horizontalArrangement = if (!isReplayActive && enrichedPoints.size >= 2) {
                            Arrangement.SpaceBetween
                        } else {
                            Arrangement.End
                        },
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (!isReplayActive && enrichedPoints.size >= 2) {
                            MapSquareActionButton(
                                icon = Icons.Default.PlayArrow,
                                contentDescription = "Replay trip",
                                onClick = { toggleReplay() },
                                tint = Color(TripAnalytics.COLOR_GREEN)
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MapDirectionButton(
                                bearingDegrees = mapBearingDegrees,
                                isAlignedToTravelDirection = isAlignedToTravelDirection,
                                onClick = { isAlignedToTravelDirection = !isAlignedToTravelDirection },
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
                        AnimatedVisibility(visible = isReplayActive && enrichedPoints.size >= 2) {
                            ReplayControlRow(
                                isReplaying = isReplaying,
                                isReplayActive = isReplayActive,
                                progress = replayProgress,
                                speedMultiplier = replaySpeed,
                                followCamera = followReplayCamera,
                                elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                totalSeconds = enrichedPoints.last().elapsedSeconds,
                                onTogglePlay = { toggleReplay() },
                                onSeek = { seekReplay(it) },
                                onCycleSpeed = {
                                    replaySpeedIndex = (replaySpeedIndex + 1) % replaySpeedMultipliers.size
                                },
                                onToggleFollow = { followReplayCamera = !followReplayCamera },
                                onStopReplay = { stopReplay() }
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
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 4.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 1. Title + Date on left, Animated HERO Distance on right
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${session.transportMode} Trip",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = DateFormat.format(
                                            "yyyy/MM/dd HH:mm",
                                            Date(session.startTimeMillis)
                                        ).toString(),
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.52f)
                                    )
                                }

                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%.2f",
                                            (session.distanceMeters / 1000.0) * anim
                                        ),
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

                        // 2. Thin Green -> Yellow -> Orange -> Red Gradient Bar + Min / Max Speed
                        item {
                            ThinGradientSpeedBar(speedRange = speedRange)
                        }

                        // 3. Moving / Total / Stopped Time + Avg / Max / Pace or Elev (animated count-up)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TypoStatCell(
                                        label = "Moving Time",
                                        value = formatDuration(
                                            (movingStats.movingSeconds * anim).toLong(),
                                            alwaysShowHours = true
                                        ),
                                        unit = "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Total Time",
                                        value = formatDuration(
                                            (session.durationSeconds * anim).toLong(),
                                            alwaysShowHours = true
                                        ),
                                        unit = "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Stopped",
                                        value = formatDuration((movingStats.stoppedSeconds * anim).toLong()),
                                        unit = "",
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                val displayAvgSpd = if (movingStats.movingAvgSpeedKmH > 0.0) {
                                    movingStats.movingAvgSpeedKmH
                                } else {
                                    session.avgSpeedKmH
                                }

                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TypoStatCell(
                                        label = "Avg Speed",
                                        value = TripAnalytics.formatSpeedValue(displayAvgSpd * anim),
                                        unit = "km/h",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Max Speed",
                                        value = TripAnalytics.formatSpeedValue(session.maxSpeedKmH * anim),
                                        unit = "km/h",
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (session.transportMode == "Walk") {
                                        TypoStatCell(
                                            label = "Avg Pace",
                                            value = TripAnalytics.formatPaceMinPerKm(displayAvgSpd)
                                                .replace(" /km", ""),
                                            unit = if (displayAvgSpd >= 0.5) "/km" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        TypoStatCell(
                                            label = "Elev. Gain",
                                            value = if (hasElevation) {
                                                String.format(
                                                    Locale.US,
                                                    "%.0f",
                                                    session.elevationGainMeters * anim
                                                )
                                            } else {
                                                "--"
                                            },
                                            unit = if (hasElevation) "m" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        // 4. Auto-Detected Highlights (tappable to jump to peak point on map & chart)
                        if (!isLoading && highlights.isNotEmpty()) {
                            item {
                                HighlightsStrip(
                                    highlights = highlights,
                                    onHighlightClick = { highlight ->
                                        highlight.targetIndex?.let { idx ->
                                            isReplaying = false
                                            isReplayActive = false
                                            selectedPointIndex = idx
                                            val frac = if (enrichedPoints.size > 1) {
                                                idx.toFloat() / (enrichedPoints.size - 1).toFloat()
                                            } else {
                                                0f
                                            }
                                            replayProgress = frac
                                        }
                                    }
                                )
                            }
                        }

                        item {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }

                        // 5. Scrub / Replay Readout Banner
                        item {
                            AnimatedVisibility(visible = replaySample != null || activePoint != null) {
                                val spd = replaySample?.speedKmH ?: activePoint?.effectiveSpeedKmH ?: 0.0
                                val alt = replaySample?.altitudeMeters ?: activePoint?.point?.altitudeMeters ?: 0.0
                                val dist = (replaySample?.distanceMeters ?: activePoint?.cumulativeDistanceMeters ?: 0.0) / 1000.0
                                val sec = replaySample?.elapsedSeconds ?: activePoint?.elapsedSeconds ?: 0L
                                ScrubReadoutBanner(
                                    speedKmH = spd,
                                    altitudeMeters = alt,
                                    hasElevation = hasElevation,
                                    distanceKm = dist,
                                    elapsedSeconds = sec,
                                    onClear = { stopReplay() }
                                )
                            }
                        }

                        // 6. Flat Speed Distribution Bar (animated reveal)
                        if (!isLoading && enrichedPoints.size >= 2) {
                            item {
                                SpeedDistributionSection(
                                    distribution = speedDistribution,
                                    speedRange = speedRange,
                                    animFraction = anim
                                )
                            }
                            item {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            }
                        }

                        // 7. Combined Flat Dual-Axis Altitude (green, left) & Speed (blue, right) Graph
                        item {
                            CombinedSpeedAltitudeGraph(
                                points = enrichedPoints,
                                hasElevation = hasElevation,
                                peaks = tripPeaks,
                                selectedIndex = selectedPointIndex,
                                onScrubIndexChanged = { idx ->
                                    isReplaying = false
                                    isReplayActive = false
                                    selectedPointIndex = idx
                                    if (idx != null && enrichedPoints.size > 1) {
                                        replayProgress = idx.toFloat() / (enrichedPoints.size - 1).toFloat()
                                    }
                                }
                            )
                        }

                        item {
                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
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
                            selectedPointIndex = selectedPointIndex,
                            peaks = tripPeaks,
                            replaySample = replaySample,
                            followReplayCamera = followReplayCamera,
                            isAlignedToTravelDirection = isAlignedToTravelDirection,
                            onManualRotate = { isAlignedToTravelDirection = false },
                            onBearingChanged = { mapBearingDegrees = it },
                            fitTrigger = fitTrigger,
                            topPaddingPx = topPaddingPx,
                            bottomPaddingPx = bottomPaddingPx,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    MapOverlayHeader(
                        title = "${session.transportMode} Trip",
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
                        if (isReplayActive && enrichedPoints.size >= 2) {
                            // Timeline scrubber appears on the map only while replay is active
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
                                    isReplaying = isReplaying,
                                    isReplayActive = isReplayActive,
                                    progress = replayProgress,
                                    speedMultiplier = replaySpeed,
                                    followCamera = followReplayCamera,
                                    elapsedSeconds = replaySample?.elapsedSeconds ?: 0L,
                                    totalSeconds = enrichedPoints.last().elapsedSeconds,
                                    onTogglePlay = { toggleReplay() },
                                    onSeek = { seekReplay(it) },
                                    onCycleSpeed = {
                                        replaySpeedIndex = (replaySpeedIndex + 1) % replaySpeedMultipliers.size
                                    },
                                    onToggleFollow = { followReplayCamera = !followReplayCamera },
                                    onStopReplay = { stopReplay() }
                                )
                            }
                        }

                        // Bottom-left Replay button opposite fullscreen icon
                        if (!isReplayActive && enrichedPoints.size >= 2) {
                            MapSquareActionButton(
                                icon = Icons.Default.PlayArrow,
                                contentDescription = "Replay trip",
                                onClick = { toggleReplay() },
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
                                    bottom = if (isReplayActive) sheetPeekHeight + 92.dp else sheetPeekHeight + 16.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MapDirectionButton(
                                bearingDegrees = mapBearingDegrees,
                                isAlignedToTravelDirection = isAlignedToTravelDirection,
                                onClick = { isAlignedToTravelDirection = !isAlignedToTravelDirection },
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
                title = {
                    Text(text = "Delete Trip?", fontWeight = FontWeight.Bold, color = Color.White)
                },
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

private fun shareTripGpx(
    context: android.content.Context,
    session: RideSessionEntity,
    trackPoints: List<TrackPointEntity>
) {
    if (trackPoints.isEmpty()) {
        Toast.makeText(context, "No GPS points to export", Toast.LENGTH_SHORT).show()
    } else {
        GpxExporter.shareGpx(context, session, trackPoints).onFailure { err ->
            Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun HighlightsStrip(
    highlights: List<TripHighlight>,
    onHighlightClick: (TripHighlight) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        highlights.forEach { item ->
            val (icon, accent) = when (item.title) {
                "Top Speed" -> Icons.Default.Bolt to Color(0xFFFF5722)
                "Highest Point" -> Icons.Default.Terrain to Color(0xFF00C853)
                "Stopped" -> Icons.Default.Timer to Color(0xFFFFB74D)
                else -> Icons.Default.PlayArrow to Color(0xFF448AFF)
            }
            val clickable = item.targetIndex != null
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                    .then(
                        if (clickable) Modifier.clickable { onHighlightClick(item) } else Modifier
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = item.title,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${item.title}: ",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
                Text(
                    text = item.value,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ReplayControlRow(
    isReplaying: Boolean,
    isReplayActive: Boolean,
    progress: Float,
    speedMultiplier: Int,
    followCamera: Boolean,
    elapsedSeconds: Long,
    totalSeconds: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleFollow: () -> Unit,
    onStopReplay: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(TripAnalytics.COLOR_GREEN))
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isReplaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isReplaying) "Pause replay" else "Play replay",
                    tint = Color(0xFF071A10),
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    modifier = Modifier.height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color(TripAnalytics.COLOR_GREEN),
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDuration(elapsedSeconds),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                    Text(
                        text = "Replay",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.45f)
                    )
                    Text(
                        text = formatDuration(totalSeconds),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                }
            }

            // Speed multiplier toggle chip
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onCycleSpeed)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${speedMultiplier}×",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Follow camera toggle
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        if (followCamera) Color(TripAnalytics.COLOR_GREEN).copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.08f)
                    )
                    .clickable(onClick = onToggleFollow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = "Follow replay on map",
                    tint = if (followCamera) Color(TripAnalytics.COLOR_GREEN) else Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp)
                )
            }

            if (isReplayActive) {
                IconButton(onClick = onStopReplay, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit replay",
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MapOverlayHeader(
    title: String,
    subtitle: String,
    modeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onBack: () -> Unit,
    onShare: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    currentStyleLabel: String,
    onCycleStyle: () -> Unit,
    onFitRoute: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.58f),
                        Color.Black.copy(alpha = 0.20f),
                        Color.Transparent
                    )
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(TripAnalytics.COLOR_GREEN).copy(alpha = 0.22f))
                    .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = modeIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Default.IosShare,
                    contentDescription = "Export GPX",
                    tint = Color.White
                )
            }

            Box {
                IconButton(onClick = { onMenuExpandedChange(true) }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = Color.White
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    containerColor = Color(0xFF1E2130)
                ) {
                    DropdownMenuItem(
                        text = { Text("Map Style: $currentStyleLabel", color = Color.White) },
                        leadingIcon = {
                            Icon(Icons.Default.Layers, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            onMenuExpandedChange(false)
                            onCycleStyle()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Fit Route", color = Color.White) },
                        leadingIcon = {
                            Icon(Icons.Default.MyLocation, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            onMenuExpandedChange(false)
                            onFitRoute()
                        }
                    )
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                    DropdownMenuItem(
                        text = { Text("Delete Trip", color = Color(0xFFEF5350)) },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF5350))
                        },
                        onClick = {
                            onMenuExpandedChange(false)
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MapSquareActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF181B28).copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun ThinGradientSpeedBar(speedRange: SpeedRange) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(TripAnalytics.COLOR_GREEN),
                            Color(TripAnalytics.COLOR_YELLOW),
                            Color(TripAnalytics.COLOR_ORANGE),
                            Color(TripAnalytics.COLOR_RED)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Min Speed ${TripAnalytics.formatSpeedValue(speedRange.minKmH)} km/h",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color(TripAnalytics.COLOR_GREEN)
            )
            Text(
                text = "Max Speed ${TripAnalytics.formatSpeedValue(speedRange.maxKmH)} km/h",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color(TripAnalytics.COLOR_RED)
            )
        }

        if (speedRange.isDerivedFromPosition) {
            Text(
                text = "Derived from GPS distance/time",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
private fun TypoStatCell(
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
private fun ScrubReadoutBanner(
    speedKmH: Double,
    altitudeMeters: Double,
    hasElevation: Boolean,
    distanceKm: Double,
    elapsedSeconds: Long,
    onClear: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1E2130))
            .border(1.dp, Color(TripAnalytics.COLOR_YELLOW).copy(alpha = 0.45f), shape)
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MiniStat("Speed", "${TripAnalytics.formatSpeedValue(speedKmH)} km/h")
            MiniStat("Dist", String.format(Locale.US, "%.2f km", distanceKm))
            MiniStat("Time", formatDuration(elapsedSeconds))
            if (hasElevation) {
                MiniStat("Alt", String.format(Locale.US, "%.0f m", altitudeMeters))
            }
        }
        IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear selection",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(text = label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.55f))
    }
}

@Composable
private fun SpeedDistributionSection(
    distribution: SpeedDistribution,
    speedRange: SpeedRange,
    animFraction: Float
) {
    val t1 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) / 3.0
    val t2 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) * 2.0 / 3.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Speed Distribution",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF2C3044))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animFraction.coerceIn(0f, 1f))
            ) {
                if (distribution.slowPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.slowPercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_GREEN))
                    )
                }
                if (distribution.moderatePercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.moderatePercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_ORANGE))
                    )
                }
                if (distribution.fastPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(distribution.fastPercent.toFloat())
                            .background(Color(TripAnalytics.COLOR_RED))
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_GREEN),
                title = "Slow ${distribution.slowPercent}%",
                range = "≤ ${TripAnalytics.formatSpeedValue(t1)} km/h"
            )
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_ORANGE),
                title = "Steady ${distribution.moderatePercent}%",
                range = "${TripAnalytics.formatSpeedValue(t1)}–${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
            ZoneLegend(
                color = Color(TripAnalytics.COLOR_RED),
                title = "Fast ${distribution.fastPercent}%",
                range = "> ${TripAnalytics.formatSpeedValue(t2)} km/h"
            )
        }
    }
}

@Composable
private fun ZoneLegend(color: Color, title: String, range: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
        Text(
            text = range,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.55f)
        )
    }
}
