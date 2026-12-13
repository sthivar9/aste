package com.example.aste.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.ui.viewmodel.LocationViewModel
import java.util.Locale

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel()
) {
    val sessions by viewModel.sessions.collectAsState()

    // Lifetime aggregate stats
    val totalTrips    = sessions.size
    val totalDistKm   = sessions.sumOf { it.distanceMeters } / 1000.0
    val totalDurSec   = sessions.sumOf { it.durationSeconds }
    val overallAvgSpd = sessions.map { it.avgSpeedKmH }.let {
        if (it.isEmpty()) 0.0 else it.average()
    }
    val bestMaxSpd    = sessions.maxOfOrNull { it.maxSpeedKmH } ?: 0.0
    val totalElevGain = sessions.sumOf { it.elevationGainMeters }

    // Per-mode counts
    val walkCount = sessions.count { it.transportMode == "Walk" }
    val bikeCount = sessions.count { it.transportMode == "Bike" }
    val carCount  = sessions.count { it.transportMode == "Car"  }

    val durationHours = totalDurSec / 3600
    val durationMins  = (totalDurSec % 3600) / 60

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 70.dp, bottom = 100.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // --- Avatar + name ---
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2C3044))
                            .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Athlete",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "$totalTrips trip${if (totalTrips != 1) "s" else ""} recorded",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            }

            // --- Lifetime stats grid ---
            SectionHeader("Lifetime Stats")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    icon = Icons.Default.Route,
                    label = "Total Distance",
                    value = String.format(Locale.US, "%.1f km", totalDistKm),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Default.Timer,
                    label = "Total Time",
                    value = if (durationHours > 0)
                        "${durationHours}h ${durationMins}m"
                    else
                        "${durationMins}m",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    icon = Icons.Default.Speed,
                    label = "Avg Speed",
                    value = String.format(Locale.US, "%.1f km/h", overallAvgSpd),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Default.Speed,
                    label = "Best Speed",
                    value = String.format(Locale.US, "%.1f km/h", bestMaxSpd),
                    modifier = Modifier.weight(1f)
                )
            }

            StatCardWide(
                label = "Total Elevation Gain",
                value = String.format(Locale.US, "%.0f m", totalElevGain)
            )

            // --- Per-mode breakdown ---
            SectionHeader("Activity Breakdown")

            ModeRow(
                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                mode = "Walking",
                count = walkCount,
                distKm = sessions.filter { it.transportMode == "Walk" }.sumOf { it.distanceMeters } / 1000.0,
                color = Color(0xFF4CAF50)
            )
            ModeRow(
                icon = Icons.AutoMirrored.Filled.DirectionsBike,
                mode = "Biking",
                count = bikeCount,
                distKm = sessions.filter { it.transportMode == "Bike" }.sumOf { it.distanceMeters } / 1000.0,
                color = Color(0xFFFFB74D)
            )
            ModeRow(
                icon = Icons.Default.DirectionsCar,
                mode = "Driving",
                count = carCount,
                distKm = sessions.filter { it.transportMode == "Car" }.sumOf { it.distanceMeters } / 1000.0,
                color = Color(0xFF4FC3F7)
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White.copy(alpha = 0.85f)
    )
}

@Composable
private fun StatCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1A1C28))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .padding(16.dp)
    ) {
        Column {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun StatCardWide(label: String, value: String) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1A1C28))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
            Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun ModeRow(
    icon: ImageVector,
    mode: String,
    count: Int,
    distKm: Double,
    color: Color
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1A1C28))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = mode, tint = color, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = mode, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                Text(
                    text = "$count trip${if (count != 1) "s" else ""}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f km", distKm),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White
            )
        }
    }
}
