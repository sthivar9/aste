package com.example.aste.ui.screens.home

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.floatingGlass
import com.example.aste.ui.components.rememberFloatingChromePalette
import com.example.aste.ui.screens.home.components.ActiveRecordingHudCard
import com.example.aste.ui.screens.home.components.BackgroundLocationRationaleDialog
import com.example.aste.ui.screens.home.components.FloatingCircleIconButton
import com.example.aste.ui.screens.home.components.HomeMapActionStack
import com.example.aste.ui.screens.home.components.LiquidGlassStatusBadge
import com.example.aste.ui.screens.home.components.LiveGpsStatusPill
import com.example.aste.ui.screens.home.components.MapLayersFloatingMenu
import com.example.aste.ui.screens.home.components.ModeChipSelector
import com.example.aste.ui.screens.home.components.StopTripConfirmDialog
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource
import com.example.aste.ui.theme.rememberPressMorphShape
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.LocationSettingsHelper
import com.mapbox.android.gestures.MoveGestureDetector
import com.mapbox.android.gestures.RotateGestureDetector
import com.mapbox.geojson.Point
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.ComposeMapInitOptions
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.plugin.compass.compass
import com.mapbox.maps.plugin.gestures.OnMoveListener
import com.mapbox.maps.plugin.gestures.OnRotateListener
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.scalebar.scalebar
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.Locale

private const val TAG = "HomeScreen"

@OptIn(ExperimentalHazeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    viewModel: LocationViewModel = viewModel(),
    transportModeIndex: Int = 0,
    isActive: Boolean = true,
    onSelectTransportMode: (Int) -> Unit = {},
    onOpenPowerSettings: () -> Unit = {},
    onMapLightModeChanged: (Boolean) -> Unit = {},
    onMapStyleChanged: (String) -> Unit = {},
    onSavingTripStart: () -> Unit = {},
    onTripSaved: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isLandscapeCompact = LocalConfiguration.current.screenHeightDp < 480
    // Collect ONLY map-relevant & low-frequency slices here so 1s timer, speed, distance,
    // altitude, and accuracy jitter NEVER recompose HomeScreen or MapboxMap.
    val mapState by viewModel.homeMapState.collectAsStateWithLifecycle()
    val recordingStatus by viewModel.recordingStatusState.collectAsStateWithLifecycle()
    val puckRefreshTrigger by viewModel.puckRefreshTrigger.collectAsStateWithLifecycle()
    val vehiclesWithStats by viewModel.vehiclesWithStats.collectAsStateWithLifecycle()
    val selectedVehicleIds by viewModel.selectedVehicleIds.collectAsStateWithLifecycle()

    var currentMapStyle by rememberSaveable { mutableStateOf(Style.DARK) }
    var isLayersSheetOpen by remember { mutableStateOf(false) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }
    var showVehicleMenu by remember { mutableStateOf(false) }
    var vehicleMenuMode by remember { mutableStateOf<String?>(null) }
    var mapWidthPx by remember { mutableIntStateOf(0) }
    var mapHeightPx by remember { mutableIntStateOf(0) }

    val initialLat = mapState.currentLocation?.latitude ?: 37.7749
    val initialLng = mapState.currentLocation?.longitude ?: -122.4194
    val initialZoom = if (mapState.currentLocation != null) 15.5 else 12.0
    val initialIs3dEnabled = remember(context) { readPersisted3dEnabled(context) }

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(Point.fromLngLat(initialLng, initialLat))
            zoom(initialZoom)
            if (initialIs3dEnabled) pitch(DEFAULT_3D_PITCH_DEGREES)
        }
    }

    val map3dController = rememberMap3dController(
        mapViewportState = mapViewportState,
        initialEnabled = initialIs3dEnabled
    )
    val expectedGpsIntervalMs = if (mapState.isRecordingSession) {
        mapState.powerMode.intervalMs
    } else {
        HeadingThresholds.DEFAULT_GPS_INTERVAL_MS
    }
    val cameraController = rememberHomeMapCameraController(
        mapViewportState = mapViewportState,
        currentLocation = mapState.currentLocation,
        is3dEnabled = map3dController.is3dEnabled,
        isCompactHeight = isLandscapeCompact,
        isRecording = mapState.isRecordingSession,
        mapWidthPx = mapWidthPx,
        mapHeightPx = mapHeightPx,
        isActive = isActive,
        expectedGpsIntervalMs = expectedGpsIntervalMs
    )
    DisposableEffect(map3dController, cameraController) {
        map3dController.onPitchTransitionRequested = cameraController::onPitchTransitionRequested
        onDispose { map3dController.onPitchTransitionRequested = null }
    }

    val permissionsState = rememberHomePermissionsState(
        viewModel = viewModel,
        cameraController = cameraController,
        isRecordingSession = mapState.isRecordingSession,
        isTracking = mapState.isTracking
    )

    val mapInitOptions = remember(density) {
        ComposeMapInitOptions(pixelRatio = density, textureView = true)
    }

    // Keep latest live route points accessible inside styleLoaded callbacks
    val latestLiveRoutePoints by rememberUpdatedState(mapState.liveRoutePoints)

    // Auto-dismiss transient menus/dialogs if recording starts/ends externally
    LaunchedEffect(mapState.isRecordingSession) {
        if (!mapState.isRecordingSession) showStopConfirmDialog = false
        if (mapState.isRecordingSession) showVehicleMenu = false
    }

    val isLightMap = currentMapStyle == Style.LIGHT || currentMapStyle == Style.STANDARD
    LaunchedEffect(isLightMap) { onMapLightModeChanged(isLightMap) }
    LaunchedEffect(currentMapStyle) { onMapStyleChanged(currentMapStyle) }
    val palette = rememberFloatingChromePalette(isLightChrome = isLightMap)
    val glassModifier = Modifier.floatingGlass(hazeState = hazeState, palette = palette)

    val selectedModeName = HOME_TRANSPORT_MODES.getOrElse(transportModeIndex) { "Walk" }
    val activeModeName = if (recordingStatus.isRecordingSession) recordingStatus.recordingTransportMode else selectedModeName

    val activeVehicle = remember(vehiclesWithStats, selectedVehicleIds, selectedModeName) {
        if (selectedModeName != "Bike" && selectedModeName != "Car") {
            null
        } else {
            val modeList = vehiclesWithStats.filter { it.vehicle.type == selectedModeName }
            val chosenId = selectedVehicleIds[selectedModeName]
            modeList.firstOrNull { it.vehicle.id == chosenId }
                ?: modeList.firstOrNull { it.vehicle.isDefault }
                ?: modeList.firstOrNull()
        }
    }
    val vehicleMenuItems = remember(vehiclesWithStats, vehicleMenuMode) {
        vehicleMenuMode?.let { mode ->
            vehiclesWithStats.filter { it.vehicle.type == mode }
        }.orEmpty()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onSizeChanged {
                mapWidthPx = it.width
                mapHeightPx = it.height
            }
    ) {
        // Mapbox map rendered on TextureView so tab switches never flash white or bleed over overlays.
        // Attach hazeSource only to the map so floating glass overlays stay siblings outside the source.
        MapboxMap(
            modifier = Modifier
                .fillMaxSize()
                .let { base -> if (hazeState != null) base.hazeSource(state = hazeState) else base },
            composeMapInitOptions = mapInitOptions,
            mapViewportState = mapViewportState,
            style = { MapStyle(currentMapStyle) },
            scaleBar = {},
            compass = {}
        ) {
            MapEffect(Unit) { mapView ->
                try {
                    mapView.scalebar.enabled = false
                    mapView.scalebar.updateSettings { enabled = false }
                    mapView.compass.enabled = false
                    mapView.gestures.addOnMoveListener(object : OnMoveListener {
                        override fun onMoveBegin(detector: MoveGestureDetector) = cameraController.onMapMoveBegin()
                        override fun onMove(detector: MoveGestureDetector): Boolean = false
                        override fun onMoveEnd(detector: MoveGestureDetector) = cameraController.onMapMoveEnd()
                    })
                    mapView.gestures.addOnRotateListener(object : OnRotateListener {
                        override fun onRotateBegin(detector: RotateGestureDetector) = cameraController.onMapRotateBegin()
                        override fun onRotate(detector: RotateGestureDetector) {}
                        override fun onRotateEnd(detector: RotateGestureDetector) = cameraController.onMapRotateEnd()
                    })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Map gesture/ornament setup failed", e)
                }

                // Re-attach live route layers whenever any new style finishes loading (avoids style-switch race)
                val styleLoadedSub = mapView.mapboxMap.subscribeStyleLoaded {
                    mapView.mapboxMap.getStyle { style -> attachLiveRouteLayers(style, latestLiveRoutePoints) }
                }
                mapView.mapboxMap.getStyle { style -> attachLiveRouteLayers(style, latestLiveRoutePoints) }

                try {
                    awaitCancellation()
                } finally {
                    styleLoadedSub.cancel()
                }
            }

            // Lock pinch/tilt gesture pivot onto the puck while following so manual gestures never fling it off-axis.
            MapEffect(cameraController.desiredPuckScreenAnchor) { mapView ->
                try {
                    mapView.gestures.updateSettings { focalPoint = cameraController.desiredPuckScreenAnchor }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to update gesture focalPoint", e)
                }
            }

            Map3dEffect(
                is3dEnabled = map3dController.is3dEnabled,
                currentMapStyle = currentMapStyle,
                onGesturePitchChanged = { pitch ->
                    val prevIs3d = map3dController.is3dEnabled
                    map3dController.syncFromCameraPitch(pitch)
                    if (map3dController.is3dEnabled != prevIs3d) {
                        cameraController.onShove3dThresholdCrossed(map3dController.is3dEnabled)
                    }
                },
                onShoveBegin = cameraController::onMapShoveBegin,
                onShoveEnd = cameraController::onMapShoveEnd
            )

            MapEffect(
                permissionsState.isLocationPermissionGranted,
                mapState.isPulsingPuckEnabled,
                mapState.isGpsAvailable,
                puckRefreshTrigger,
                cameraController.recommendedPuckBearing
            ) { mapView ->
                try {
                    if (permissionsState.isLocationPermissionGranted) {
                        val deviceLocationOn = LocationSettingsHelper.isDeviceLocationEnabled(context)
                        if (!deviceLocationOn) {
                            mapView.location.updateSettings { enabled = false }
                        } else {
                            if (puckRefreshTrigger > 0) {
                                // Reset Mapbox's internal location engine so the blue puck recovers after GPS OFF -> ON.
                                mapView.location.updateSettings { enabled = false }
                                delay(60L)
                            }
                            mapView.location.updateSettings {
                                enabled = true
                                pulsingEnabled = mapState.isPulsingPuckEnabled
                                puckBearingEnabled = true
                                puckBearing = cameraController.recommendedPuckBearing
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to update Mapbox location puck", e)
                }
            }

            // Lightweight live trail updates as new points arrive
            MapEffect(mapState.liveRoutePoints) { mapView ->
                mapView.mapboxMap.getStyle { style -> updateLiveRouteSource(style, mapState.liveRoutePoints) }
            }
        }

        // Floating overlays adapt to compact heights (landscape / split-screen) and respect display cutouts.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactHeight = maxHeight < 480.dp
            val mapButtonSize = if (isCompactHeight) 40.dp else 48.dp

            HomeTopScrim(
                isLightMap = isLightMap,
                isCompactHeight = isCompactHeight,
                modifier = Modifier.align(Alignment.TopCenter)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (isCompactHeight) 6.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 6.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LiveGpsStatusPill(
                        gpsBadgeFlow = viewModel.gpsBadgeState,
                        palette = palette,
                        glassModifier = glassModifier
                    )

                    // Existing mode pill upgraded with an on-demand Garage vehicle picker menu
                    Box {
                        ModeChipSelector(
                            selectedIndex = transportModeIndex,
                            enabled = !recordingStatus.isRecordingSession,
                            showVehiclePickerIndicator = !recordingStatus.isRecordingSession && activeVehicle != null,
                            onSelect = { idx ->
                                val tappedMode = HOME_TRANSPORT_MODES.getOrElse(idx) { "Walk" }
                                if (idx == transportModeIndex &&
                                    (tappedMode == "Bike" || tappedMode == "Car")
                                ) {
                                    val modeVehicles = vehiclesWithStats.filter { it.vehicle.type == tappedMode }
                                    if (modeVehicles.isNotEmpty()) {
                                        vehicleMenuMode = tappedMode
                                        showVehicleMenu = true
                                    }
                                } else {
                                    showVehicleMenu = false
                                    onSelectTransportMode(idx)
                                }
                            },
                            palette = palette,
                            glassModifier = glassModifier
                        )

                        DropdownMenu(
                            expanded = showVehicleMenu && vehicleMenuItems.isNotEmpty(),
                            onDismissRequest = { showVehicleMenu = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = if (isLightMap) {
                                Color.White.copy(alpha = 0.96f)
                            } else {
                                Color(0xFF141820).copy(alpha = 0.96f)
                            },
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            vehicleMenuItems.forEach { item ->
                                val isCar = item.vehicle.type == "Car"
                                val accent = if (isCar) Color(0xFF22C55E) else Color(0xFF22D3EE)
                                val isSelected = activeVehicle?.vehicle?.id == item.vehicle.id
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = item.vehicle.name,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = palette.contentPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val defaultTag = if (item.vehicle.isDefault) " · Default" else ""
                                            Text(
                                                text = String.format(Locale.US, "%,.0f km%s", item.liveOdometerKm, defaultTag),
                                                fontSize = 11.sp,
                                                color = palette.contentPrimary.copy(alpha = 0.65f),
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isCar) {
                                                Icons.Default.DirectionsCar
                                            } else {
                                                Icons.AutoMirrored.Filled.DirectionsBike
                                            },
                                            contentDescription = item.vehicle.type,
                                            tint = accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectVehicleForMode(item.vehicle.type, item.vehicle.id)
                                        showVehicleMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FloatingCircleIconButton(
                            icon = Icons.Default.Layers,
                            contentDescription = "Map Layers",
                            onClick = { isLayersSheetOpen = true },
                            palette = palette,
                            glassModifier = glassModifier
                        )
                        FloatingCircleIconButton(
                            icon = Icons.Default.Tune,
                            contentDescription = "Tracking & Power Settings",
                            onClick = onOpenPowerSettings,
                            palette = palette,
                            glassModifier = glassModifier
                        )
                    }
                }

                AnimatedVisibility(visible = !mapState.isNetworkAvailable) {
                    LiquidGlassStatusBadge(
                        message = "Offline Mode • Cached map tiles",
                        iconColor = Color(0xFFFF9800),
                        palette = palette,
                        glassModifier = glassModifier
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = if (isCompactHeight) 68.dp else 100.dp),
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 14.dp)
            ) {
                HomeMapActionStack(
                    isCompactHeight = isCompactHeight,
                    showAltitudeBadge = if (isCompactHeight) !recordingStatus.isRecordingSession else true,
                    altitudeMeters = null,
                    is3dEnabled = map3dController.is3dEnabled,
                    currentMapBearing = cameraController.currentMapBearing,
                    isHeadingFollowEnabled = cameraController.isHeadingFollowEnabled,
                    isCompassHeading = cameraController.activeHeadingSource == HeadingSource.COMPASS,
                    isFollowingUser = cameraController.isFollowingUser,
                    hasLocation = mapState.currentLocation != null,
                    buttonSize = mapButtonSize,
                    palette = palette,
                    glassModifier = glassModifier,
                    onToggle3d = {
                        val loc = if (cameraController.isFollowingUser) mapState.currentLocation else null
                        map3dController.toggle3d(
                            anchorCenter = loc?.let { Point.fromLngLat(it.longitude, it.latitude) },
                            targetPaddingProvider = { targetIs3d -> cameraController.desiredPadding(for3d = targetIs3d) }
                        )
                    },
                    onDirectionClick = { cameraController.onDirectionButtonClick(mapState.currentLocation) },
                    onRecenterClick = { permissionsState.onMyPositionClick(mapState.currentLocation) },
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(bottom = if (recordingStatus.isRecordingSession && !isCompactHeight) 12.dp else 0.dp),
                    altitudeIntFlow = viewModel.liveAltitudeIntMeters
                )

                // AnimatedContent + SizeTransform(clip = false) smoothly morphs height so the
                // right-side floating action stack glides upward/downward without jumping.
                val hudSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val hudScaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
                val hudSizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
                val hudEffectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    targetState = recordingStatus.isRecordingSession,
                    transitionSpec = {
                        val enter = fadeIn(hudEffectsSpec) +
                                slideInVertically(hudSpatialSpec) { it / 3 } +
                                scaleIn(initialScale = 0.96f, animationSpec = hudScaleSpec)
                        val exit = fadeOut(hudEffectsSpec) +
                                slideOutVertically(hudSpatialSpec) { it / 4 }
                        (enter togetherWith exit) using SizeTransform(clip = false) { _, _ ->
                            hudSizeSpec
                        }
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                    label = "homeBottomActionMorph"
                ) { isRecording ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isRecording) {
                            StartTrackingPill(
                                compact = isCompactHeight,
                                vehicleName = activeVehicle?.vehicle?.name,
                                palette = palette,
                                glassModifier = glassModifier,
                                onClick = {
                                    permissionsState.onStartTrackingClick(
                                        selectedModeName = selectedModeName,
                                        currentLocation = mapState.currentLocation
                                    )
                                }
                            )
                        } else {
                            ActiveRecordingHudCard(
                                viewModel = viewModel,
                                activeModeName = activeModeName,
                                palette = palette,
                                glassModifier = glassModifier,
                                compact = isCompactHeight,
                                onRequestStop = { showStopConfirmDialog = true }
                            )
                        }
                    }
                }
            }
        }

        MapLayersFloatingMenu(
            visible = isLayersSheetOpen,
            currentMapStyle = currentMapStyle,
            isLandscapeCompact = isLandscapeCompact,
            hazeState = hazeState,
            palette = palette,
            onSelectLayer = { layer ->
                currentMapStyle = layer.styleUri
                if (layer.styleUri == Style.STANDARD && !map3dController.is3dEnabled) {
                    val loc = if (cameraController.isFollowingUser) mapState.currentLocation else null
                    map3dController.set3dEnabled(
                        enabled = true,
                        anchorCenter = loc?.let { Point.fromLngLat(it.longitude, it.latitude) },
                        targetPadding = cameraController.desiredPadding(for3d = true)
                    )
                }
                isLayersSheetOpen = false
            },
            onDismiss = { isLayersSheetOpen = false }
        )

        StopTripConfirmDialog(
            visible = showStopConfirmDialog,
            activeModeName = activeModeName,
            onConfirm = {
                // Open opaque Trip Complete overlay atomically BEFORE clearing recording HUD underneath
                onSavingTripStart()
                showStopConfirmDialog = false
                viewModel.stopRecordingAndSave { savedId -> onTripSaved(savedId) }
            },
            onDismiss = { showStopConfirmDialog = false }
        )

        if (permissionsState.showBackgroundLocationRationale) {
            BackgroundLocationRationaleDialog(
                onAllow = permissionsState::onAllowBackgroundLocation,
                onDismiss = permissionsState::onDismissBackgroundLocation
            )
        }
    }
}

@Composable
private fun HomeTopScrim(
    isLightMap: Boolean,
    isCompactHeight: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isCompactHeight) 64.dp else 110.dp)
            .background(
                Brush.verticalGradient(
                    colors = if (isLightMap) {
                        listOf(
                            Color.White.copy(alpha = 0.52f),
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    } else {
                        listOf(
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    }
                )
            )
    )
}

@Composable
private fun StartTrackingPill(
    compact: Boolean,
    vehicleName: String?,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = rememberPressInteractionSource()
    val startPillShape = rememberPressMorphShape(
        interactionSource = interactionSource,
        restCornerRadius = if (compact) 21.dp else 24.dp,
        pressedCornerRadius = 12.dp
    )
    val labelText = if (compact || vehicleName.isNullOrBlank()) {
        "Start Tracking"
    } else {
        "Start · $vehicleName"
    }
    Row(
        modifier = Modifier
            .height(if (compact) 42.dp else 48.dp)
            .widthIn(max = 280.dp)
            .pressScale(interactionSource)
            .clip(startPillShape)
            .then(glassModifier)
            .border(1.dp, palette.border, startPillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
            )
            .padding(horizontal = if (compact) 20.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = "Start Tracking",
            tint = palette.contentPrimary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = labelText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.contentPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}