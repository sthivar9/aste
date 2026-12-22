package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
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
import com.example.aste.ui.components.AnalyticsGraph
import com.example.aste.ui.components.GraphType
import com.example.aste.ui.components.SpeedGradientRouteMap
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.GpxExporter
import com.example.aste.utils.KmSplit
import com.example.aste.utils.SpeedDistribution
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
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
    var isSplitsExpanded by remember { mutableStateOf(true) }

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
    val kmSplits = remember(enrichedPoints) {
        TripAnalytics.computeKmSplits(enrichedPoints)
    }
    val hasElevation = remember(trackPoints) {
        TripAnalytics.hasValidElevationData(trackPoints)
    }
    val speedChartValues = remember(enrichedPoints) {
        enrichedPoints.map { it.effectiveSpeedKmH.toFloat() }
    }
    val elevationChartValues = remember(enrichedPoints) {
        enrichedPoints.map { it.point.altitudeMeters.toFloat() }
    }
    val activePoint = selectedPointIndex?.let { enrichedPoints.getOrNull(it) }
    val currentStylePair = analyticsMapStyles[mapStyleIndex]

    val modeIcon = when (session.transportMode) {
        "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
        "Car" -> Icons.Default.DirectionsCar
        else -> Icons.AutoMirrored.Filled.DirectionsWalk
    }

    val topPaddingPx = with(density) { 120.dp.toPx().toDouble() }
    val bottomPaddingPx = with(density) {
        if (isMapExpanded) 120.dp.toPx().toDouble() else (sheetPeekHeight + 48.dp).toPx().toDouble()
    }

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
            // 100% Fullscreen Interactive Map
            Box(modifier = Modifier.fillMaxSize()) {
                SpeedGradientRouteMap(
                    points = enrichedPoints,
                    speedRange = speedRange,
                    styleUri = currentStylePair.first,
                    selectedPointIndex = selectedPointIndex,
                    fitTrigger = fitTrigger,
                    topPaddingPx = topPaddingPx,
                    bottomPaddingPx = bottomPaddingPx,
                    modifier = Modifier.fillMaxSize()
                )

                // Top transparent scrim + minimal header
                MapOverlayHeader(
                    title = "${session.transportMode} Trip",
                    subtitle = "aste • ${currentStylePair.second} Map",
                    modeIcon = modeIcon,
                    onBack = { isMapExpanded = false },
                    onShare = {
                        shareTripGpx(context, session, trackPoints)
                    },
                    menuExpanded = showOverflowMenu,
                    onMenuExpandedChange = { showOverflowMenu = it },
                    currentStyleLabel = currentStylePair.second,
                    onCycleStyle = { mapStyleIndex = (mapStyleIndex + 1) % analyticsMapStyles.size },
                    onFitRoute = { fitTrigger++ },
                    onDeleteClick = { showDeleteDialog = true }
                )

                // Bottom-right exit fullscreen square button
                MapSquareActionButton(
                    icon = Icons.Default.FullscreenExit,
                    contentDescription = "Exit fullscreen",
                    onClick = { isMapExpanded = false },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 92.dp)
                )

                // Compact gradient bar at bottom
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF12141E).copy(alpha = 0.88f))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    ThinGradientSpeedBar(speedRange = speedRange)
                }
            }
        } else {
            // Strava / iGPSPORT-style full-bleed map + draggable detail bottom sheet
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
                            bottom = 36.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // 1. Title + Date on left, HERO Distance on right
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
                                        text = String.format(Locale.US, "%.2f", session.distanceMeters / 1000.0),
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

                        // 3. Clean 3-column typographic stat grid (matches reference screen)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TypoStatCell(
                                        label = "Duration",
                                        value = formatDuration(session.durationSeconds, alwaysShowHours = true),
                                        unit = "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Avg Speed",
                                        value = TripAnalytics.formatSpeedValue(session.avgSpeedKmH),
                                        unit = "km/h",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Max Speed",
                                        value = TripAnalytics.formatSpeedValue(session.maxSpeedKmH),
                                        unit = "km/h",
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(modifier = Modifier.fillMaxWidth()) {
                                    if (session.transportMode == "Walk") {
                                        TypoStatCell(
                                            label = "Avg Pace",
                                            value = TripAnalytics.formatPaceMinPerKm(session.avgSpeedKmH)
                                                .replace(" /km", ""),
                                            unit = if (session.avgSpeedKmH >= 0.5) "/km" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        TypoStatCell(
                                            label = "Max Alt.",
                                            value = if (hasElevation) {
                                                String.format(Locale.US, "%.0f", session.maxElevationMeters)
                                            } else {
                                                "--"
                                            },
                                            unit = if (hasElevation) "m" else "",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    TypoStatCell(
                                        label = "Elev. Gain",
                                        value = if (hasElevation) {
                                            String.format(Locale.US, "%.0f", session.elevationGainMeters)
                                        } else {
                                            "--"
                                        },
                                        unit = if (hasElevation) "m" else "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TypoStatCell(
                                        label = "Min Alt.",
                                        value = if (hasElevation) {
                                            String.format(Locale.US, "%.0f", session.minElevationMeters)
                                        } else {
                                            "--"
                                        },
                                        unit = if (hasElevation) "m" else "",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Subtle divider before expanded analytics
                        item {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }

                        // 4. Scrub Readout Banner (when scrubbing charts)
                        item {
                            AnimatedVisibility(visible = activePoint != null) {
                                activePoint?.let { pt ->
                                    ScrubReadoutBanner(
                                        speedKmH = pt.effectiveSpeedKmH,
                                        altitudeMeters = pt.point.altitudeMeters,
                                        hasElevation = hasElevation,
                                        distanceKm = pt.cumulativeDistanceMeters / 1000.0,
                                        elapsedSeconds = pt.elapsedSeconds,
                                        onClear = { selectedPointIndex = null }
                                    )
                                }
                            }
                        }

                        // 5. Speed Distribution Bar
                        if (!isLoading && enrichedPoints.size >= 2) {
                            item {
                                SpeedDistributionCard(
                                    distribution = speedDistribution,
                                    speedRange = speedRange
                                )
                            }
                        }

                        // 6. Interactive Speed Profile Chart
                        item {
                            AnalyticsGraph(
                                title = "Speed Profile",
                                unitLabel = "km/h",
                                points = trackPoints,
                                graphType = GraphType.SPEED,
                                valuesOverride = speedChartValues,
                                selectedIndex = selectedPointIndex,
                                onScrubIndexChanged = { selectedPointIndex = it },
                                lineColor = Color(TripAnalytics.COLOR_ORANGE),
                                fillGradient = listOf(
                                    Color(TripAnalytics.COLOR_ORANGE).copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            )
                        }

                        // 7. Interactive Elevation Profile Chart
                        item {
                            AnalyticsGraph(
                                title = "Elevation Profile",
                                unitLabel = "Meters",
                                points = trackPoints,
                                graphType = GraphType.ELEVATION,
                                valuesOverride = if (hasElevation) elevationChartValues else null,
                                selectedIndex = if (hasElevation) selectedPointIndex else null,
                                onScrubIndexChanged = if (hasElevation) {
                                    { selectedPointIndex = it }
                                } else {
                                    null
                                },
                                emptyMessage = if (!isLoading && !hasElevation) {
                                    "No elevation data recorded"
                                } else {
                                    null
                                },
                                lineColor = Color(TripAnalytics.COLOR_GREEN),
                                fillGradient = listOf(
                                    Color(TripAnalytics.COLOR_GREEN).copy(alpha = 0.30f),
                                    Color.Transparent
                                )
                            )
                        }

                        // 8. Collapsible Per-Km Splits Table
                        if (!isLoading && kmSplits.isNotEmpty()) {
                            item {
                                KmSplitsCard(
                                    splits = kmSplits,
                                    isWalkMode = session.transportMode == "Walk",
                                    hasElevation = hasElevation,
                                    expanded = isSplitsExpanded,
                                    onToggle = { isSplitsExpanded = !isSplitsExpanded }
                                )
                            }
                        }
                    }
                }
            ) {
                // Full-bleed edge-to-edge map behind the top overlay header & bottom sheet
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
                            fitTrigger = fitTrigger,
                            topPaddingPx = topPaddingPx,
                            bottomPaddingPx = bottomPaddingPx,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Transparent overlay header (matching screenshot: back, avatar badge, title, share, overflow)
                    MapOverlayHeader(
                        title = "${session.transportMode} Trip",
                        subtitle = "aste • GPS Recorded",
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

                    // Square expand fullscreen button at bottom-right of visible map area
                    if (!isLoading) {
                        MapSquareActionButton(
                            icon = Icons.Default.Fullscreen,
                            contentDescription = "Expand map",
                            onClick = { isMapExpanded = true },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = sheetPeekHeight + 16.dp)
                        )
                    }
                }
            }
        }

        // Delete confirmation dialog
        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                containerColor = Color(0xFF1A1C28),
                title = {
                    Text(
                        text = "Delete Trip?",
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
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
    // Subtle dark gradient scrim at top so white icons stay readable over Light/Satellite maps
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
    modifier: Modifier = Modifier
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
            tint = Color.White,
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
private fun SpeedDistributionCard(
    distribution: SpeedDistribution,
    speedRange: SpeedRange
) {
    val shape = RoundedCornerShape(20.dp)
    val t1 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) / 3.0
    val t2 = speedRange.minKmH + (speedRange.maxKmH - speedRange.minKmH) * 2.0 / 3.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1A1D2B))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Speed Distribution",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF2C3044))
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
                range = "${TripAnalytics.formatSpeedValue(t1)}–${TripAnalytics.formatSpeedValue(t2)}"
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

@Composable
private fun KmSplitsCard(
    splits: List<KmSplit>,
    isWalkMode: Boolean,
    hasElevation: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1A1D2B))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Splits (${splits.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse splits" else "Expand splits",
                tint = Color.White.copy(alpha = 0.7f)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("#", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.weight(0.5f))
                    Text("Dist", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.weight(1f))
                    Text("Time", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.weight(1f))
                    Text(
                        if (isWalkMode) "Pace" else "Speed",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.weight(1.2f)
                    )
                    if (hasElevation) {
                        Text("Elev Δ", fontSize = 11.sp, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.weight(0.8f))
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                splits.forEach { split ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${split.splitNumber}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.weight(0.5f)
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f km", split.distanceMeters / 1000.0),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatDuration(split.durationSeconds),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (isWalkMode) {
                                TripAnalytics.formatPaceMinPerKm(split.avgSpeedKmH)
                            } else {
                                "${TripAnalytics.formatSpeedValue(split.avgSpeedKmH)} km/h"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(TripAnalytics.COLOR_YELLOW),
                            modifier = Modifier.weight(1.2f)
                        )
                        if (hasElevation) {
                            val sign = if (split.elevationDeltaMeters > 0) "+" else ""
                            Text(
                                text = String.format(Locale.US, "%s%.0fm", sign, split.elevationDeltaMeters),
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }
                }
            }
        }
    }
}
