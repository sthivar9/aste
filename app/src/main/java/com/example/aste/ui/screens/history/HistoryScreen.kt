package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.R
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripHistoryGrouping
import com.example.aste.utils.TripModeFilter
import com.example.aste.utils.formatDuration
import com.example.aste.utils.formatTotalDuration
import java.util.Date
import java.util.Locale

private val ModeWalkColor = Color(0xFF00E676)
private val ModeBikeColor = Color(0xFFFF9100)
private val ModeCarColor = Color(0xFF4FC3F7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onTripSelected: (RideSessionEntity) -> Unit = {},
    onTripOriginChanged: (Offset) -> Unit = {},
    onStartTripClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()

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

    val totalFilteredDistKm = filteredSessions.sumOf { it.distanceMeters } / 1000.0
    val totalFilteredDurSec = filteredSessions.sumOf { it.durationSeconds }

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
            // Clean flat top header matching Profile & Trip Analytics
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Trips",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                if (sessions.isNotEmpty()) {
                    Text(
                        text = if (modeFilter == TripModeFilter.ALL) {
                            "${sessions.size} total"
                        } else {
                            "${filteredSessions.size} of ${sessions.size}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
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
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.White.copy(alpha = 0.35f)
                        )
                        Text(
                            text = "No Recorded Trips Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Start a trip on Home to record routes, speed, and elevation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.58f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = onStartTripClick,
                            colors = ButtonDefaults.buttonColors(containerColor = ModeWalkColor)
                        ) {
                            Text(
                                text = "Start a Trip",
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
                            Text("Create Test Trip", color = Color.White.copy(alpha = 0.65f))
                        }
                    }
                }
            } else {
                // Mode filter pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF191C29))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TripModeFilter.entries.forEach { filter ->
                        val selected = filter == modeFilter
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) Color(0xFF2E3347) else Color.Transparent)
                                .clickable { modeFilterName = filter.name }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = filter.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.52f)
                            )
                        }
                    }
                }

                // Compact filtered summary line
                if (filteredSessions.isNotEmpty()) {
                    Text(
                        text = buildString {
                            append("${filteredSessions.size} trip${if (filteredSessions.size != 1) "s" else ""}")
                            append(" • ${String.format(Locale.US, "%.1f km", totalFilteredDistKm)}")
                            if (totalFilteredDurSec > 0L) {
                                append(" • ${formatTotalDuration(totalFilteredDurSec)}")
                            }
                        },
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.52f),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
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
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }
                } else {
                    // Scrolls smoothly behind the translucent floating bottom nav bar
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 2.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        dateGroups.forEach { group ->
                            item(key = "header-${group.title}") {
                                Text(
                                    text = group.title,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.padding(
                                        start = 4.dp,
                                        top = 8.dp,
                                        bottom = 2.dp
                                    )
                                )
                            }

                            items(group.sessions, key = { it.id }) { session ->
                                SwipeToDeleteTripItem(
                                    session = session,
                                    onClick = { onTripSelected(session) },
                                    onOriginCaptured = onTripOriginChanged,
                                    onRequestDelete = { deleteCandidate = session }
                                )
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
                        deleteCandidate = null
                    }) {
                        Text("Delete", color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteCandidate = null }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.7f))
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
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit,
    onRequestDelete: () -> Unit
) {
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRequestDelete()
            }
            // Snap back smoothly; deletion only occurs after dialog confirmation.
            false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier.onGloballyPositioned { itemCoords = it },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val bgColor by animateColorAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    Color(0xFFEF5350).copy(alpha = 0.85f)
                } else {
                    Color(0xFFEF5350).copy(alpha = 0.25f)
                },
                label = "swipeDeleteBg"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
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
            onClick = {
                itemCoords?.takeIf { it.isAttached }?.let { coords ->
                    onOriginCaptured(coords.boundsInRoot().center)
                }
                onClick()
            }
        )
    }
}

@Composable
fun TripHistoryCard(
    session: RideSessionEntity,
    onClick: () -> Unit
) {
    val cardBaseColor = Color(0xFF171A26)
    val cardShape = RoundedCornerShape(18.dp)
    val (modeIcon, accentColor, bannerRes) = when (session.transportMode) {
        "Bike" -> Triple(
            Icons.AutoMirrored.Filled.DirectionsBike,
            ModeBikeColor,
            R.drawable.trip_card_bike
        )
        "Car" -> Triple(
            Icons.Default.DirectionsCar,
            ModeCarColor,
            R.drawable.trip_card_car
        )
        else -> Triple(
            Icons.AutoMirrored.Filled.DirectionsWalk,
            ModeWalkColor,
            R.drawable.trip_card_walk
        )
    }

    val bannerAlignment = when (session.transportMode) {
        "Car" -> BiasAlignment(0f, 0.68f)
        "Bike" -> BiasAlignment(0f, -0.1f)
        else -> BiasAlignment(0f, -0.35f)
    }

    val metaLine = buildString {
        append(DateFormat.format("MMM dd • hh:mm a", Date(session.startTimeMillis)).toString())
        if (session.avgSpeedKmH >= 0.5) {
            if (session.transportMode == "Walk") {
                append(" • ${TripAnalytics.formatPaceMinPerKm(session.avgSpeedKmH)}")
            } else {
                append(" • ${TripAnalytics.formatSpeedValue(session.avgSpeedKmH)} km/h")
            }
        }
    }

    val rightMetaLine = buildString {
        append(formatDuration(session.durationSeconds))
        if (session.elevationGainMeters >= 1.0) {
            append(String.format(Locale.US, " • +%.0fm", session.elevationGainMeters))
        }
    }

    val rightTextShadow = Shadow(
        color = Color.Black.copy(alpha = 0.6f),
        offset = Offset(0f, 1f),
        blurRadius = 6f
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp)
            .clip(cardShape)
            .background(cardBaseColor)
            .clickable { onClick() }
    ) {
        // Right-aligned activity banner photo (slightly brighter on the right third)
        Image(
            painter = painterResource(id = bannerRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = bannerAlignment,
            alpha = 0.68f,
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .fillMaxHeight()
                .align(Alignment.CenterEnd)
        )

        // Seamless multi-stop horizontal fade (eliminates vertical seam while keeping right photo vibrant)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to cardBaseColor,
                        0.26f to cardBaseColor,
                        0.42f to cardBaseColor.copy(alpha = 0.84f),
                        0.64f to cardBaseColor.copy(alpha = 0.42f),
                        0.85f to cardBaseColor.copy(alpha = 0.24f),
                        1.0f to cardBaseColor.copy(alpha = 0.30f)
                    )
                )
        )

        // Subtle vertical vignette for crisp white text legibility over bright skies/paths
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF0C0E16).copy(alpha = 0.30f)
                        )
                    )
                )
        )

        // Foreground trip info
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = session.transportMode,
                        tint = accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = session.title?.takeIf { it.isNotBlank() } ?: "${session.transportMode} Trip",
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = metaLine,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0),
                    style = TextStyle(
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        shadow = rightTextShadow
                    ),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = rightMetaLine,
                    style = TextStyle(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.84f),
                        shadow = rightTextShadow
                    ),
                    maxLines = 1
                )
            }
        }

        // Crisp hairline border drawn over the blended photo
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(width = 1.dp, color = Color.White.copy(alpha = 0.08f), shape = cardShape)
        )
    }
}
