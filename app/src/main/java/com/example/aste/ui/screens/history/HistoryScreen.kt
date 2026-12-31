package com.example.aste.ui.screens.history

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.components.EmptyTripsLottie
import com.example.aste.ui.screens.history.components.TripHistoryTileCard
import com.example.aste.ui.screens.history.components.TripThumbnailCache
import com.example.aste.ui.screens.history.components.TripsAchievementStrip
import com.example.aste.ui.screens.history.components.flatModeColor
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.TripHistoryGrouping
import com.example.aste.utils.TripModeFilter
import com.example.aste.utils.TripPillAnalyzer
import com.example.aste.utils.TripTileBadge
import com.example.aste.utils.formatTotalDuration
import com.mapbox.maps.Style
import java.util.Locale

private val FilterAllActiveColor = Color(0xFF3B82F6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {},
    isLightTheme: Boolean = false,
    mapStyleUri: String = if (isLightTheme) Style.LIGHT else Style.DARK,
    showAchievementsStrip: Boolean = true,
    onViewAllAchievements: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()
    val palette = remember(isLightTheme) { astePaletteFor(isLight = isLightTheme, transportMode = "Walk") }

    var modeFilterName by rememberSaveable { mutableStateOf(TripModeFilter.ALL.name) }
    val modeFilter = remember(modeFilterName) {
        TripModeFilter.entries.firstOrNull { it.name == modeFilterName } ?: TripModeFilter.ALL
    }

    var deleteCandidate by remember { mutableStateOf<RideSessionEntity?>(null) }

    val filteredSessions = remember(sessions, modeFilter) {
        TripHistoryGrouping.filterByMode(sessions, modeFilter)
    }
    val dateGroups = remember(filteredSessions) {
        TripHistoryGrouping.groupByDate(filteredSessions)
    }
    val tripBadges = remember(sessions, achievements) {
        TripPillAnalyzer.analyzeAll(sessions = sessions, achievements = achievements)
    }
    val stripPills = remember(achievements) {
        TripPillAnalyzer.buildUnlockedStripPills(achievements = achievements)
    }

    val totalFilteredDistKm = filteredSessions.sumOf { it.distanceMeters } / 1000.0
    val totalFilteredDurSec = filteredSessions.sumOf { it.durationSeconds }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Sleek Bold/ExtraBold Trips header with tight letter spacing
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Trips",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 29.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp,
                    color = palette.textPrimary
                )
                if (sessions.isNotEmpty()) {
                    Surface(
                        color = palette.surfaceElevated.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(0.8.dp, palette.hairline)
                    ) {
                        Text(
                            text = if (modeFilter == TripModeFilter.ALL) {
                                "${sessions.size} total"
                            } else {
                                "${filteredSessions.size} of ${sessions.size}"
                            },
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EmptyTripsLottie(
                            modifier = Modifier.size(124.dp),
                            fallbackTint = palette.textSecondary.copy(alpha = 0.5f)
                        )
                        Text(
                            text = "No Recorded Trips Yet",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Start a trip on Home to record routes, speed, and elevation.",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 13.sp,
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = onStartTripClick,
                            colors = ButtonDefaults.buttonColors(containerColor = flatModeColor("Walk"))
                        ) {
                            Text(
                                text = "Start a Trip",
                                fontFamily = PlusJakartaSansFontFamily,
                                color = Color(0xFF071A10),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.insertTestTrip { result ->
                                    result.onSuccess {
                                        Toast.makeText(context, "Test trip created!", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) {
                            Text(
                                text = "Create Test Trip",
                                fontFamily = PlusJakartaSansFontFamily,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            } else {
                // Material 3 Expressive connected ToggleButton mode filter bar
                val modeFilters = TripModeFilter.entries
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    modeFilters.forEachIndexed { index, filter ->
                        val selected = filter == modeFilter
                        val activeBg = when (filter) {
                            TripModeFilter.ALL -> FilterAllActiveColor
                            TripModeFilter.WALK -> flatModeColor("Walk")
                            TripModeFilter.BIKE -> flatModeColor("Bike")
                            TripModeFilter.CAR -> flatModeColor("Car")
                        }
                        val shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modeFilters.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    modeFilterName = filter.name
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp),
                            shapes = shapes,
                            colors = ToggleButtonDefaults.colors(
                                containerColor = palette.surface,
                                contentColor = palette.textSecondary,
                                checkedContainerColor = activeBg,
                                checkedContentColor = Color.White
                            ),
                            border = if (selected) null else BorderStroke(0.8.dp, palette.hairline),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = filter.label,
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Tight summary stats line
                if (filteredSessions.isNotEmpty()) {
                    Text(
                        text = buildString {
                            append("${filteredSessions.size} trip${if (filteredSessions.size != 1) "s" else ""}")
                            append(" • ${String.format(Locale.US, "%.1f km", totalFilteredDistKm)}")
                            if (totalFilteredDurSec > 0L) {
                                append(" • ${formatTotalDuration(totalFilteredDurSec)}")
                            }
                        },
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 7.dp)
                    )
                }

                // Compact Achievements pill strip
                if (showAchievementsStrip && stripPills.isNotEmpty()) {
                    TripsAchievementStrip(
                        pills = stripPills,
                        palette = palette,
                        onViewAllClick = { onViewAllAchievements?.invoke() }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                if (filteredSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No ${modeFilter.label.lowercase(Locale.US)} trips yet",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 14.sp,
                            color = palette.textSecondary
                        )
                    }
                } else {
                    // Frameless full-width vertical list separated only by subtle 1dp horizontal dividers
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 0.dp, bottom = 96.dp)
                    ) {
                        dateGroups.forEach { group ->
                            item(key = "header-${group.title}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = group.title,
                                        fontFamily = PlusJakartaSansFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textSecondary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(1.dp)
                                            .background(palette.hairline)
                                    )
                                }
                            }

                            itemsIndexed(
                                items = group.sessions,
                                key = { _, session -> session.id }
                            ) { index, session ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SwipeToDeleteTripItem(
                                        session = session,
                                        tileBadge = tripBadges[session.id],
                                        mapStyleUri = mapStyleUri,
                                        isLightTheme = isLightTheme,
                                        loadTrackPoints = {
                                            viewModel.getSessionDetails(session.id).second
                                        },
                                        onClick = { onTripSelected(session) },
                                        onOriginCaptured = onTripOriginChanged,
                                        onRequestDelete = { deleteCandidate = session }
                                    )
                                    if (index < group.sessions.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp)
                                                .height(1.dp)
                                                .background(palette.hairline)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Delete confirmation dialog
        deleteCandidate?.let { session ->
            AlertDialog(
                onDismissRequest = { deleteCandidate = null },
                containerColor = palette.surface,
                title = {
                    Text(
                        text = "Delete Trip?",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "This ${session.transportMode} trip will be permanently deleted.",
                        fontFamily = PlusJakartaSansFontFamily,
                        color = palette.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        TripThumbnailCache.evictSession(context, session.id)
                        viewModel.deleteTrip(session.id)
                        deleteCandidate = null
                    }) {
                        Text(
                            text = "Delete",
                            fontFamily = PlusJakartaSansFontFamily,
                            color = Color(0xFFEF5350),
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteCandidate = null }) {
                        Text(
                            text = "Cancel",
                            fontFamily = PlusJakartaSansFontFamily,
                            color = palette.textSecondary
                        )
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteTripItem(
    session: RideSessionEntity,
    tileBadge: TripTileBadge?,
    mapStyleUri: String,
    isLightTheme: Boolean,
    loadTrackPoints: suspend () -> List<TrackPointEntity>,
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit,
    onRequestDelete: () -> Unit
) {
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onRequestDelete()
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier.onGloballyPositioned { itemCoords = it },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val bgColor by animateColorAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    Color(0xFFEF5350)
                } else {
                    Color(0xFFEF5350).copy(alpha = 0.28f)
                },
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "swipeDeleteBg"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete trip",
                    tint = Color.White
                )
            }
        }
    ) {
        TripHistoryCard(
            session = session,
            tileBadge = tileBadge,
            mapStyleUri = mapStyleUri,
            isLightTheme = isLightTheme,
            loadTrackPoints = loadTrackPoints,
            onClick = {
                itemCoords?.takeIf { it.isAttached }?.let { coords ->
                    onOriginCaptured(coords.boundsInRoot().center)
                }
                onClick()
            }
        )
    }
}

/**
 * Backwards-compatible wrapper rendering the redesigned frameless [TripHistoryTileCard].
 * All new parameters have safe defaults so existing callers remain source-compatible.
 */
@Composable
fun TripHistoryCard(
    session: RideSessionEntity,
    onClick: () -> Unit,
    tileBadge: TripTileBadge? = null,
    trackPoints: List<TrackPointEntity> = emptyList(),
    mapStyleUri: String = Style.DARK,
    isLightTheme: Boolean = false,
    showRouteThumbnail: Boolean = true,
    loadTrackPoints: (suspend () -> List<TrackPointEntity>)? = null,
    thumbnailLoader: (suspend (RideSessionEntity, List<TrackPointEntity>, String, Int, Int) -> Bitmap?)? = null
) {
    TripHistoryTileCard(
        session = session,
        onClick = onClick,
        tileBadge = tileBadge,
        trackPoints = trackPoints,
        mapStyleUri = mapStyleUri,
        isLightTheme = isLightTheme,
        showRouteThumbnail = showRouteThumbnail,
        loadTrackPoints = loadTrackPoints,
        thumbnailLoader = thumbnailLoader
    )
}
