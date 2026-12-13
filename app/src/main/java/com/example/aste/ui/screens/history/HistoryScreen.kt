package com.example.aste.ui.screens.history

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.repository.LocationRepository
import com.example.aste.ui.components.AnalyticsGraph
import com.example.aste.ui.components.GraphType
import com.example.aste.ui.components.SpeedGradientRouteCanvas
import com.example.aste.ui.viewmodel.LocationViewModel
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel()
) {
    val context = LocalContext.current

    // Read from the ViewModel's StateFlow — always live, never null, no DB race condition.
    val sessions by viewModel.sessions.collectAsState()

    var selectedSession by remember { mutableStateOf<RideSessionEntity?>(null) }
    var selectedTrackPoints by remember { mutableStateOf<List<TrackPointEntity>>(emptyList()) }
    var isDetailOpen by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<RideSessionEntity?>(null) }

    LaunchedEffect(selectedSession) {
        selectedSession?.let { session ->
            val details = LocationRepository.getSessionDetails(context, session.id)
            selectedTrackPoints = details.second
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 70.dp, bottom = 100.dp)
        ) {
            Text(
                text = "Trips",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = Color.White.copy(alpha = 0.4f)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Recorded Trips Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Start a trip on Home screen to record routes, speed, & elevation",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { LocationRepository.insertTestTrip(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C3044))
                        ) {
                            Text("Create Test Trip", color = Color.White)
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(sessions, key = { it.id }) { session ->
                        TripHistoryCard(
                            session = session,
                            onClick = {
                                selectedSession = session
                                isDetailOpen = true
                            },
                            onDeleteClick = { deleteCandidate = session }
                        )
                    }
                }
            }
        }

        // --- Delete confirmation dialog ---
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
                        LocationRepository.deleteTrip(context, session.id)
                        deleteCandidate = null
                        // Close detail sheet if the deleted session was open
                        if (selectedSession?.id == session.id) {
                            isDetailOpen = false
                            selectedSession = null
                        }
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

        // --- Trip detail analytics sheet ---
        if (isDetailOpen && selectedSession != null) {
            ModalBottomSheet(
                onDismissRequest = { isDetailOpen = false },
                containerColor = Color(0xFF161824),
                scrimColor = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                val session = selectedSession!!

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${session.transportMode} Trip Analytics",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = DateFormat.format(
                                        "MMM dd, yyyy • hh:mm a",
                                        Date(session.startTimeMillis)
                                    ).toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                            }
                            IconButton(onClick = { deleteCandidate = session }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete Trip",
                                    tint = Color(0xFFEF5350)
                                )
                            }
                        }
                    }

                    // Speed-gradient route canvas
                    item { SpeedGradientRouteCanvas(points = selectedTrackPoints) }

                    // Metrics summary
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricBox(
                                label = "Distance",
                                value = String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            MetricBox(
                                label = "Duration",
                                value = String.format(Locale.US, "%02d:%02d", session.durationSeconds / 60, session.durationSeconds % 60),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            MetricBox(
                                label = "Avg Speed",
                                value = String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Extra stats row
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricBox(
                                label = "Max Speed",
                                value = String.format(Locale.US, "%.1f km/h", session.maxSpeedKmH),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            MetricBox(
                                label = "Elev. Gain",
                                value = String.format(Locale.US, "%.0f m", session.elevationGainMeters),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            MetricBox(
                                label = "Max Alt.",
                                value = String.format(Locale.US, "%.0f m", session.maxElevationMeters),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Speed profile graph
                    item {
                        AnalyticsGraph(
                            title = "Speed Profile",
                            unitLabel = "km/h",
                            points = selectedTrackPoints,
                            graphType = GraphType.SPEED,
                            lineColor = Color(0xFFFFB74D),
                            fillGradient = listOf(Color(0xFFFFB74D).copy(alpha = 0.4f), Color.Transparent)
                        )
                    }

                    // Elevation profile graph
                    item {
                        AnalyticsGraph(
                            title = "Elevation Profile",
                            unitLabel = "Meters",
                            points = selectedTrackPoints,
                            graphType = GraphType.ELEVATION,
                            lineColor = Color(0xFF4FC3F7),
                            fillGradient = listOf(Color(0xFF4FC3F7).copy(alpha = 0.4f), Color.Transparent)
                        )
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
fun TripHistoryCard(
    session: RideSessionEntity,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    val modeIcon = when (session.transportMode) {
        "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
        "Car"  -> Icons.Default.DirectionsCar
        else   -> Icons.AutoMirrored.Filled.DirectionsWalk
    }

    var isPressed by remember { mutableStateOf(false) }
    val cardBg by animateColorAsState(
        targetValue = if (isPressed) Color(0xFF232638) else Color(0xFF1A1C28),
        animationSpec = tween(100),
        label = "cardBg"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 6.dp, shape = cardShape, spotColor = Color.Black)
            .clip(cardShape)
            .background(cardBg)
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.12f), shape = cardShape)
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2C3044)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = modeIcon,
                    contentDescription = session.transportMode,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${session.transportMode} Trip",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = DateFormat.format("MMM dd • hh:mm a", Date(session.startTimeMillis)).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = String.format(Locale.US, "%02d:%02d", session.durationSeconds / 60, session.durationSeconds % 60),
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF222536))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = label,
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.6f)
            )
        }
    }
}
