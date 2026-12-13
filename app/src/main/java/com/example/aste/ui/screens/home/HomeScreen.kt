package com.example.aste.ui.screens.home

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.repository.LocationRepository
import com.example.aste.ui.components.BitChordGlassBorder
import com.example.aste.ui.components.BitChordMenuFrostDark
import com.example.aste.ui.viewmodel.LocationViewModel
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.scalebar.scalebar
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

private data class MapLayerOption(
    val title: String,
    val styleUri: String,
    val description: String
)

private val availableMapLayers = listOf(
    MapLayerOption("Dark Mode", Style.DARK, "Sleek BitChord dark vector map"),
    MapLayerOption("Satellite View", Style.SATELLITE_STREETS, "Photorealistic satellite imagery & labels"),
    MapLayerOption("Light Mode", Style.LIGHT, "Bright high-contrast street map"),
    MapLayerOption("Traffic Night", Style.TRAFFIC_NIGHT, "Dark mode with live traffic highlights"),
    MapLayerOption("Standard 3D", Style.STANDARD, "Mapbox 3D vector map with buildings")
)

@OptIn(ExperimentalHazeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    viewModel: LocationViewModel = viewModel(),
    transportModeIndex: Int = 0,
    triggerOpenMapLayers: Boolean = false,
    onMapLayersTriggerHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    var currentMapStyle by remember { mutableStateOf(Style.DARK) }
    var isLayersSheetOpen by remember { mutableStateOf(false) }

    // External trigger to open Map Layers sheet from top bar menu
    LaunchedEffect(triggerOpenMapLayers) {
        if (triggerOpenMapLayers) {
            isLayersSheetOpen = true
            onMapLayersTriggerHandled()
        }
    }

    // State to track if location permission is granted for puck display
    var isLocationPermissionGranted by remember {
        mutableStateOf(
            value = (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            )
        )
    }

    // Initial camera position (uses cached location if available)
    val initialLat = uiState.currentLocation?.latitude ?: 37.7749
    val initialLng = uiState.currentLocation?.longitude ?: -122.4194
    val initialZoom = if (uiState.currentLocation != null) 15.5 else 12.0

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(Point.fromLngLat(initialLng, initialLat))
            zoom(initialZoom)
        }
    }

    // Smoothly fly camera to specified location
    fun animateCameraToLocation(latitude: Double, longitude: Double) {
        mapViewportState.flyTo(
            cameraOptions = CameraOptions.Builder()
                .center(Point.fromLngLat(longitude, latitude))
                .zoom(15.5)
                .build(),
            animationOptions = MapAnimationOptions.mapAnimationOptions {
                duration(1500)
            }
        )
    }

    // React to live location updates from state flow
    LaunchedEffect(uiState.currentLocation) {
        uiState.currentLocation?.let { location ->
            animateCameraToLocation(location.latitude, location.longitude)
        }
    }

    // Permission launcher for Location permissions
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineGranted || coarseGranted) {
            isLocationPermissionGranted = true
            viewModel.startTrackingService()
        } else {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    // Auto-start tracking service if permission is already granted
    LaunchedEffect(Unit) {
        if (isLocationPermissionGranted) {
            viewModel.startTrackingService()
        }
    }

    fun onMyPositionClick() {
        if (isLocationPermissionGranted) {
            viewModel.startTrackingService()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // BitChord Dark Frosted Glass Blur Modifier (HazeMaterials)
    val glassModifier = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeDefaults.style(
                backgroundColor = BitChordMenuFrostDark.copy(alpha = 0.80f),
                blurRadius = 24.dp
            )
        ) {
            inputScale = HazeInputScale.Fixed(0.33f)
        }
    } else Modifier

    Box(modifier = modifier.fillMaxSize()) {
        // Mapbox Map Component in Dark Mode (Style.DARK)
        MapboxMap(
            modifier = Modifier.fillMaxSize(),
            mapViewportState = mapViewportState,
            style = { MapStyle(currentMapStyle) },
            scaleBar = {}
        ) {
            // Disable default Mapbox ScaleBar plugin on MapView immediately on map instantiation
            MapEffect(Unit) { mapView ->
                try {
                    mapView.scalebar.enabled = false
                    mapView.scalebar.updateSettings {
                        enabled = false
                    }
                } catch (_: Throwable) {
                    // Safe guard
                }
            }

            // Enable Mapbox Location Puck when location permission is granted
            MapEffect(isLocationPermissionGranted, uiState.isPulsingPuckEnabled) { mapView ->
                try {
                    if (isLocationPermissionGranted) {
                        mapView.location.updateSettings {
                            enabled = true
                            pulsingEnabled = uiState.isPulsingPuckEnabled
                        }
                    }
                } catch (_: Throwable) {
                    // Safe guard
                }
            }
        }

        // Liquid Glass Top Disconnection Status Badges (GPS signal loss & Network Offline)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 80.dp, start = 20.dp, end = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!uiState.isGpsAvailable) {
                LiquidGlassStatusBadge(
                    message = "GPS Signal Lost • Searching position...",
                    iconColor = MaterialTheme.colorScheme.error,
                    glassModifier = glassModifier
                )
            }
            if (!uiState.isNetworkAvailable) {
                LiquidGlassStatusBadge(
                    message = "Offline Mode • Maps tiles cached locally",
                    iconColor = Color(0xFFFF9800),
                    glassModifier = glassModifier
                )
            }
        }

        // Centered Liquid Glass Start/Stop Trip Recording Button (positioned safely at bottom = 110.dp above bottom bar)
        val modeNames = listOf("Walk", "Bike", "Car")
        val currentModeName = modeNames.getOrElse(transportModeIndex) { "Walk" }

        val formatSec = uiState.recordingDurationSeconds
        val timerText = String.format("%02d:%02d:%02d", formatSec / 3600, (formatSec % 3600) / 60, formatSec % 60)
        val distKm = String.format("%.2f km", uiState.recordingDistanceMeters / 1000.0)

        val recShape = RoundedCornerShape(28.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 110.dp)
                .shadow(elevation = 14.dp, shape = recShape, spotColor = Color.Black)
                .clip(recShape)
                .border(
                    width = 1.2.dp,
                    color = if (uiState.isRecordingSession) Color(0xFFEF5350) else Color.White.copy(alpha = 0.25f),
                    shape = recShape
                )
                .then(glassModifier)
                .clickable {
                    if (uiState.isRecordingSession) {
                        LocationRepository.stopRecordingAndSave(context) {
                            Toast.makeText(context, "Trip saved to Trips!", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        if (!isLocationPermissionGranted) {
                            onMyPositionClick()
                        } else {
                            LocationRepository.startRecording(currentModeName)
                            Toast.makeText(context, "Recording $currentModeName trip...", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (uiState.isRecordingSession) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = "Record Trip",
                    tint = if (uiState.isRecordingSession) Color(0xFFEF5350) else Color.White,
                    modifier = Modifier.size(24.dp)
                )

                Text(
                    text = if (uiState.isRecordingSession) "$timerText • $distKm" else "Start $currentModeName Trip",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // FAB Column aligned to BottomEnd positioned above Start Track button (bottom = 175.dp)
        val altitudeText = if (uiState.altitudeMeters != null && uiState.altitudeMeters != 0.0) {
            "${uiState.altitudeMeters!!.toInt()}m"
        } else {
            "Alt --"
        }

        val isSpeedVisible = transportModeIndex == 1 || transportModeIndex == 2 // 1: Bike 🚴, 2: Car 🚗
        val speedText = "${uiState.speedKmH ?: 0} km/h"
        val glassBorder = Color.White.copy(alpha = 0.22f)

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 175.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Speed BitChord Dark Glass FAB (only visible when mode is Bike or Car)
            AnimatedVisibility(visible = isSpeedVisible) {
                val speedShape = RoundedCornerShape(24.dp)
                Box(
                    modifier = Modifier
                        .shadow(
                            elevation = 14.dp,
                            shape = speedShape,
                            spotColor = Color.Black,
                            ambientColor = Color.Black
                        )
                        .clip(speedShape)
                        .border(
                            width = 1.2.dp,
                            color = glassBorder,
                            shape = speedShape
                        )
                        .then(glassModifier)
                        .clickable {
                            val modeLabel = if (transportModeIndex == 1) "Bike" else "Car"
                            Toast.makeText(context, "$modeLabel Speed: $speedText", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = speedText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // 2. Altitude BitChord Dark Glass FAB
            val altShape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .shadow(
                        elevation = 14.dp,
                        shape = altShape,
                        spotColor = Color.Black,
                        ambientColor = Color.Black
                    )
                    .clip(altShape)
                    .border(
                        width = 1.2.dp,
                        color = glassBorder,
                        shape = altShape
                    )
                    .then(glassModifier)
                    .clickable {
                        if (uiState.altitudeMeters != null && uiState.altitudeMeters != 0.0) {
                            Toast.makeText(context, "Altitude: ${uiState.altitudeMeters!!.toInt()}m", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Waiting for 3D GPS Satellite altitude lock...", Toast.LENGTH_SHORT).show()
                            onMyPositionClick()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = altitudeText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // 3. Location BitChord Dark Glass FAB
            val locShape = CircleShape
            Box(
                modifier = Modifier
                    .shadow(
                        elevation = 14.dp,
                        shape = locShape,
                        spotColor = Color.Black,
                        ambientColor = Color.Black
                    )
                    .clip(locShape)
                    .border(
                        width = 1.2.dp,
                        color = glassBorder,
                        shape = locShape
                    )
                    .then(glassModifier)
                    .clickable { onMyPositionClick() }
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.currentLocation == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "My Location",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        // BitChord Liquid Glass Map Layers Bottom Sheet Drawer
        if (isLayersSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = { isLayersSheetOpen = false },
                containerColor = BitChordMenuFrostDark.copy(alpha = 0.94f),
                scrimColor = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = "Map Layers",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Select map style layer",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.6f)
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    availableMapLayers.forEach { layer ->
                        val isSelected = currentMapStyle == layer.styleUri

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (isSelected) Color(0xFF636366) else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.3f) else Color.Transparent,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable {
                                    currentMapStyle = layer.styleUri
                                    isLayersSheetOpen = false
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = layer.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = layer.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
fun LiquidGlassStatusBadge(
    message: String,
    iconColor: Color,
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .shadow(
                elevation = 10.dp,
                shape = shape,
                spotColor = Color.Black,
                ambientColor = Color.Black
            )
            .clip(shape)
            .border(
                width = 1.2.dp,
                color = Color.White.copy(alpha = 0.22f),
                shape = shape
            )
            .then(glassModifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}
