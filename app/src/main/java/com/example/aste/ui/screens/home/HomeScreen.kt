package com.example.aste.ui.screens.home

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.model.GpsSignalQuality
import com.example.aste.data.model.classifyGpsQuality
import com.example.aste.ui.components.BitChordMenuFrostDark
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.FloatingGlassMenu
import com.example.aste.ui.components.MapDirectionButton
import com.example.aste.ui.components.floatingGlass
import com.example.aste.ui.components.rememberFloatingChromePalette
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.LocationSettingsHelper
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import com.mapbox.android.gestures.MoveGestureDetector
import com.mapbox.android.gestures.RotateGestureDetector
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.ComposeMapInitOptions
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs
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
import java.util.Locale

private const val TAG = "HomeScreen"
private const val LIVE_ROUTE_SOURCE_ID = "home-live-route-source"
internal const val LIVE_ROUTE_CASING_LAYER_ID = "home-live-route-casing-layer"
private const val LIVE_ROUTE_LINE_LAYER_ID = "home-live-route-line-layer"

private val AccentGreen = Color(0xFF00E676)
private val AccentAmber = Color(0xFFFFB74D)
private val AccentRed = Color(0xFFEF5350)

private data class MapLayerOption(
    val title: String,
    val styleUri: String,
    val description: String
)

private val availableMapLayers = listOf(
    MapLayerOption("Dark Mode", Style.DARK, "Sleek dark vector map"),
    MapLayerOption("Satellite View", Style.SATELLITE_STREETS, "Satellite imagery & labels"),
    MapLayerOption("Light Mode", Style.LIGHT, "Bright high-contrast street map"),
    MapLayerOption("Traffic Night", Style.TRAFFIC_NIGHT, "Dark mode with live traffic"),
    MapLayerOption("Standard 3D", Style.STANDARD, "Mapbox 3D vector map with buildings")
)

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
    onTripSaved: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val isLandscapeCompact = LocalConfiguration.current.screenHeightDp < 480
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val puckRefreshTrigger by viewModel.puckRefreshTrigger.collectAsStateWithLifecycle()

    var currentMapStyle by rememberSaveable { mutableStateOf(Style.DARK) }
    var isLayersSheetOpen by remember { mutableStateOf(false) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }
    var mapWidthPx by remember { mutableIntStateOf(0) }
    var mapHeightPx by remember { mutableIntStateOf(0) }

    fun checkLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    var isLocationPermissionGranted by remember { mutableStateOf(checkLocationPermission()) }

    val initialLat = uiState.currentLocation?.latitude ?: 37.7749
    val initialLng = uiState.currentLocation?.longitude ?: -122.4194
    val initialZoom = if (uiState.currentLocation != null) 15.5 else 12.0

    val initialIs3dEnabled = remember(context) { readPersisted3dEnabled(context) }

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(Point.fromLngLat(initialLng, initialLat))
            zoom(initialZoom)
            if (initialIs3dEnabled) {
                pitch(DEFAULT_3D_PITCH_DEGREES)
            }
        }
    }

    val map3dController = rememberMap3dController(
        mapViewportState = mapViewportState,
        initialEnabled = initialIs3dEnabled
    )
    val expectedGpsIntervalMs = if (uiState.isRecordingSession) {
        uiState.powerMode.intervalMs
    } else {
        HeadingThresholds.DEFAULT_GPS_INTERVAL_MS
    }
    val cameraController = rememberHomeMapCameraController(
        mapViewportState = mapViewportState,
        currentLocation = uiState.currentLocation,
        is3dEnabled = map3dController.is3dEnabled,
        isCompactHeight = isLandscapeCompact,
        isRecording = uiState.isRecordingSession,
        mapWidthPx = mapWidthPx,
        mapHeightPx = mapHeightPx,
        isActive = isActive,
        expectedGpsIntervalMs = expectedGpsIntervalMs
    )
    DisposableEffect(map3dController, cameraController) {
        map3dController.onPitchTransitionRequested = cameraController::onPitchTransitionRequested
        onDispose {
            map3dController.onPitchTransitionRequested = null
        }
    }

    val mapInitOptions = remember(density) {
        ComposeMapInitOptions(
            pixelRatio = density,
            textureView = true
        )
    }

    var hasAskedNotificationPermission by remember { mutableStateOf(false) }
    var showBackgroundLocationRationale by remember { mutableStateOf(false) }
    var pendingRecordingMode by rememberSaveable { mutableStateOf<String?>(null) }

    // Keep latest live route points accessible inside styleLoaded callbacks
    val latestLiveRoutePoints by rememberUpdatedState(uiState.liveRoutePoints)

    // Auto-dismiss Stop confirmation dialog if recording ends externally (e.g., from notification)
    LaunchedEffect(uiState.isRecordingSession) {
        if (!uiState.isRecordingSession) {
            showStopConfirmDialog = false
        }
    }

    val hasBackgroundLocationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasAskedNotificationPermission) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                hasAskedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        pendingRecordingMode?.let { mode ->
            maybeRequestNotificationPermission()
            viewModel.startRecording(mode)
            pendingRecordingMode = null
        }
    }

    val locationSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            cameraController.onRecenterGranted(null)
            viewModel.startForegroundLocationUpdates()
            viewModel.requestImmediateLocationFix()
            viewModel.triggerPuckRefresh()
        }
    }

    fun promptEnableDeviceLocation() {
        val request = LocationSettingsRequest.Builder()
            .addLocationRequest(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L).build()
            )
            .setAlwaysShow(true)
            .build()

        LocationServices.getSettingsClient(context)
            .checkLocationSettings(request)
            .addOnSuccessListener {
                cameraController.onRecenterGranted(null)
                viewModel.startForegroundLocationUpdates()
                viewModel.requestImmediateLocationFix()
                viewModel.triggerPuckRefresh()
            }
            .addOnFailureListener { exception ->
                if (exception is ResolvableApiException) {
                    try {
                        locationSettingsLauncher.launch(
                            IntentSenderRequest.Builder(exception.resolution).build()
                        )
                    } catch (_: Throwable) {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                } else {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineGranted || coarseGranted) {
            isLocationPermissionGranted = true
            cameraController.onRecenterGranted(null)
            if (LocationSettingsHelper.isDeviceLocationEnabled(context)) {
                viewModel.startForegroundLocationUpdates()
                viewModel.requestImmediateLocationFix()
                viewModel.triggerPuckRefresh()
            } else {
                promptEnableDeviceLocation()
            }
        } else {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    // Lifecycle-scoped foreground GPS updates (re-checks permission on ON_RESUME; skips redundant fix while recording)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val granted = checkLocationPermission()
                    isLocationPermissionGranted = granted
                    if (granted) {
                        viewModel.startForegroundLocationUpdates()
                        if (!uiState.isRecordingSession &&
                            !uiState.isTracking &&
                            LocationSettingsHelper.isDeviceLocationEnabled(context)
                        ) {
                            viewModel.requestImmediateLocationFix()
                            viewModel.triggerPuckRefresh()
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.stopForegroundLocationUpdates()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            isLocationPermissionGranted
        ) {
            viewModel.startForegroundLocationUpdates()
            if (!uiState.isRecordingSession &&
                !uiState.isTracking &&
                LocationSettingsHelper.isDeviceLocationEnabled(context)
            ) {
                viewModel.requestImmediateLocationFix()
            }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopForegroundLocationUpdates()
        }
    }

    fun onMyPositionClick() {
        if (!isLocationPermissionGranted) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }

        if (!LocationSettingsHelper.isDeviceLocationEnabled(context)) {
            promptEnableDeviceLocation()
            return
        }

        viewModel.triggerPuckRefresh()
        viewModel.startForegroundLocationUpdates()
        viewModel.requestImmediateLocationFix(force = true)
        cameraController.onRecenterGranted(uiState.currentLocation)
    }

    val isLightMap = currentMapStyle == Style.LIGHT || currentMapStyle == Style.STANDARD
    LaunchedEffect(isLightMap) {
        onMapLightModeChanged(isLightMap)
    }
    val palette = rememberFloatingChromePalette(isLightChrome = isLightMap)
    val glassModifier = Modifier.floatingGlass(hazeState = hazeState, palette = palette)

    val modeNames = listOf("Walk", "Bike", "Car")
    val selectedModeName = modeNames.getOrElse(transportModeIndex) { "Walk" }
    val activeModeName = if (uiState.isRecordingSession) uiState.recordingTransportMode else selectedModeName
    val gpsQuality = classifyGpsQuality(uiState.isGpsAvailable, uiState.gpsAccuracyMeters)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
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
                        override fun onMoveBegin(detector: MoveGestureDetector) {
                            cameraController.onMapMoveBegin()
                        }

                        override fun onMove(detector: MoveGestureDetector): Boolean = false
                        override fun onMoveEnd(detector: MoveGestureDetector) {
                            cameraController.onMapMoveEnd()
                        }
                    })
                    mapView.gestures.addOnRotateListener(object : OnRotateListener {
                        override fun onRotateBegin(detector: RotateGestureDetector) {
                            cameraController.onMapRotateBegin()
                        }

                        override fun onRotate(detector: RotateGestureDetector) {}
                        override fun onRotateEnd(detector: RotateGestureDetector) {
                            cameraController.onMapRotateEnd()
                        }
                    })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Map gesture/ornament setup failed", e)
                }

                // Re-attach live route layers whenever any new style finishes loading (avoids style-switch race)
                val styleLoadedSub = mapView.mapboxMap.subscribeStyleLoaded {
                    mapView.mapboxMap.getStyle { style ->
                        attachLiveRouteLayers(style, latestLiveRoutePoints)
                    }
                }
                mapView.mapboxMap.getStyle { style ->
                    attachLiveRouteLayers(style, latestLiveRoutePoints)
                }

                try {
                    awaitCancellation()
                } finally {
                    styleLoadedSub.cancel()
                }
            }

            // Lock pinch/tilt gesture pivot onto the puck while following so manual gestures never fling it off-axis.
            MapEffect(cameraController.desiredPuckScreenAnchor) { mapView ->
                try {
                    mapView.gestures.updateSettings {
                        focalPoint = cameraController.desiredPuckScreenAnchor
                    }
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
                isLocationPermissionGranted,
                uiState.isPulsingPuckEnabled,
                uiState.isGpsAvailable,
                puckRefreshTrigger,
                cameraController.recommendedPuckBearing
            ) { mapView ->
                try {
                    if (isLocationPermissionGranted) {
                        val deviceLocationOn = LocationSettingsHelper.isDeviceLocationEnabled(context)
                        if (!deviceLocationOn) {
                            mapView.location.updateSettings {
                                enabled = false
                            }
                        } else {
                            if (puckRefreshTrigger > 0) {
                                // Reset Mapbox's internal location engine so the blue puck recovers after GPS OFF -> ON.
                                mapView.location.updateSettings {
                                    enabled = false
                                }
                                delay(60L)
                            }
                            mapView.location.updateSettings {
                                enabled = true
                                pulsingEnabled = uiState.isPulsingPuckEnabled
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
            MapEffect(uiState.liveRoutePoints) { mapView ->
                mapView.mapboxMap.getStyle { style ->
                    try {
                        val source = style.getSourceAs<GeoJsonSource>(LIVE_ROUTE_SOURCE_ID)
                        if (source != null) {
                            source.featureCollection(buildLiveRouteFeatures(uiState.liveRoutePoints))
                        } else {
                            attachLiveRouteLayers(style, uiState.liveRoutePoints)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to update live route GeoJSON", e)
                    }
                }
            }
        }

        // Floating overlays adapt to compact heights (landscape / split-screen) and respect display cutouts.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactHeight = maxHeight < 480.dp
            val hasAltitude = uiState.altitudeMeters != null && uiState.altitudeMeters != 0.0
            val mapButtonSize = if (isCompactHeight) 40.dp else 48.dp

            // Subtle top gradient scrim so status-bar icons stay legible over Light & Dark maps
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCompactHeight) 64.dp else 110.dp)
                    .align(Alignment.TopCenter)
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

            // Minimal floating top controls (replaces old "Home" bar & burger menu)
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
                    // GPS quality dot pill
                    GpsStatusPill(
                        quality = gpsQuality,
                        accuracyMeters = uiState.gpsAccuracyMeters,
                        palette = palette,
                        glassModifier = glassModifier
                    )

                    // Direct one-tap mode selector (locked while recording)
                    ModeChipSelector(
                        selectedIndex = transportModeIndex,
                        enabled = !uiState.isRecordingSession,
                        onSelect = onSelectTransportMode,
                        palette = palette,
                        glassModifier = glassModifier
                    )

                    // Quick Map Layers + GPS Settings icon buttons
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

                AnimatedVisibility(visible = !uiState.isNetworkAvailable) {
                    LiquidGlassStatusBadge(
                        message = "Offline Mode • Cached map tiles",
                        iconColor = Color(0xFFFF9800),
                        palette = palette,
                        glassModifier = glassModifier
                    )
                }
            }

            // Anchored bottom stack: map action buttons above centered Start Tracking CTA or Recording HUD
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
                if (isCompactHeight) {
                    // Horizontal row keeps landscape vertical budget small so the HUD never clips Pause/Stop
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!uiState.isRecordingSession && hasAltitude) {
                            AltitudeCircleBadge(
                                altitudeMeters = uiState.altitudeMeters!!,
                                size = mapButtonSize,
                                palette = palette,
                                glassModifier = glassModifier
                            )
                        }

                        Map3dToggleButton(
                            is3dEnabled = map3dController.is3dEnabled,
                            size = mapButtonSize,
                            palette = palette,
                            glassModifier = glassModifier,
                            onClick = {
                                val loc = if (cameraController.isFollowingUser) uiState.currentLocation else null
                                map3dController.toggle3d(
                                    anchorCenter = loc?.let { Point.fromLngLat(it.longitude, it.latitude) },
                                    targetPaddingProvider = { targetIs3d -> cameraController.desiredPadding(for3d = targetIs3d) }
                                )
                            }
                        )

                        MapDirectionButton(
                            bearingDegrees = cameraController.currentMapBearing,
                            isAlignedToTravelDirection = cameraController.isHeadingFollowEnabled,
                            isCompassHeading = cameraController.activeHeadingSource == HeadingSource.COMPASS,
                            onClick = { cameraController.onDirectionButtonClick(uiState.currentLocation) },
                            size = mapButtonSize,
                            shape = CircleShape,
                            backgroundModifier = glassModifier,
                            borderColor = palette.border,
                            iconColor = palette.contentPrimary,
                            inactiveIconColor = palette.contentSecondary,
                            activeFillColor = palette.activePill,
                            shadowColor = palette.shadowColor,
                            monochrome = true
                        )

                        RecenterCircleButton(
                            isFollowingUser = cameraController.isFollowingUser,
                            hasLocation = uiState.currentLocation != null,
                            size = mapButtonSize,
                            palette = palette,
                            glassModifier = glassModifier,
                            onClick = { onMyPositionClick() }
                        )
                    }
                } else {
                    // Portrait right-aligned column: Altitude (when available), 3D toggle, Direction & Follow/Recenter
                    Column(
                        modifier = Modifier.align(Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (hasAltitude) {
                            AltitudeCircleBadge(
                                altitudeMeters = uiState.altitudeMeters!!,
                                size = mapButtonSize,
                                palette = palette,
                                glassModifier = glassModifier
                            )
                        }

                        Map3dToggleButton(
                            is3dEnabled = map3dController.is3dEnabled,
                            size = mapButtonSize,
                            palette = palette,
                            glassModifier = glassModifier,
                            onClick = {
                                val loc = if (cameraController.isFollowingUser) uiState.currentLocation else null
                                map3dController.toggle3d(
                                    anchorCenter = loc?.let { Point.fromLngLat(it.longitude, it.latitude) },
                                    targetPaddingProvider = { targetIs3d -> cameraController.desiredPadding(for3d = targetIs3d) }
                                )
                            }
                        )

                        MapDirectionButton(
                            bearingDegrees = cameraController.currentMapBearing,
                            isAlignedToTravelDirection = cameraController.isHeadingFollowEnabled,
                            isCompassHeading = cameraController.activeHeadingSource == HeadingSource.COMPASS,
                            onClick = { cameraController.onDirectionButtonClick(uiState.currentLocation) },
                            size = mapButtonSize,
                            shape = CircleShape,
                            backgroundModifier = glassModifier,
                            borderColor = palette.border,
                            iconColor = palette.contentPrimary,
                            inactiveIconColor = palette.contentSecondary,
                            activeFillColor = palette.activePill,
                            shadowColor = palette.shadowColor,
                            monochrome = true
                        )

                        RecenterCircleButton(
                            isFollowingUser = cameraController.isFollowingUser,
                            hasLocation = uiState.currentLocation != null,
                            size = mapButtonSize,
                            palette = palette,
                            glassModifier = glassModifier,
                            onClick = { onMyPositionClick() }
                        )
                    }
                }

                // Bottom Recording HUD (centered Start Tracking pill when idle)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (!uiState.isRecordingSession) {
                        val startPillShape = RoundedCornerShape(percent = 50)
                        Row(
                            modifier = Modifier
                                .height(if (isCompactHeight) 42.dp else 48.dp)
                                .clip(startPillShape)
                                .then(glassModifier)
                                .border(1.dp, palette.border, startPillShape)
                                .clickable {
                                    if (!isLocationPermissionGranted) {
                                        onMyPositionClick()
                                    } else if (!LocationSettingsHelper.isDeviceLocationEnabled(context)) {
                                        promptEnableDeviceLocation()
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundLocationPermission()) {
                                        pendingRecordingMode = selectedModeName
                                        showBackgroundLocationRationale = true
                                    } else {
                                        maybeRequestNotificationPermission()
                                        viewModel.startRecording(selectedModeName)
                                    }
                                }
                                .padding(horizontal = if (isCompactHeight) 20.dp else 24.dp),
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
                                text = "Start Tracking",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.contentPrimary
                            )
                        }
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

        // Floating frosted-glass Map Layers menu anchored below top-right Layers button
        FloatingGlassMenu(
            visible = isLayersSheetOpen,
            onDismiss = { isLayersSheetOpen = false },
            hazeState = hazeState,
            palette = palette,
            topOffset = if (isLandscapeCompact) 54.dp else 58.dp,
            endOffset = 60.dp,
            width = 232.dp
        ) {
            Text(
                text = "MAP LAYERS",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
                color = palette.contentSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            availableMapLayers.forEach { layer ->
                MapLayerMenuRow(
                    layer = layer,
                    isSelected = currentMapStyle == layer.styleUri,
                    palette = palette,
                    onClick = {
                        currentMapStyle = layer.styleUri
                        if (layer.styleUri == Style.STANDARD && !map3dController.is3dEnabled) {
                            val loc = if (cameraController.isFollowingUser) uiState.currentLocation else null
                            map3dController.set3dEnabled(
                                enabled = true,
                                anchorCenter = loc?.let { Point.fromLngLat(it.longitude, it.latitude) },
                                targetPadding = cameraController.desiredPadding(for3d = true)
                            )
                        }
                        isLayersSheetOpen = false
                    }
                )
            }
        }

        // Stop Trip confirmation dialog (prevents accidental tap stops)
        if (showStopConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showStopConfirmDialog = false },
                containerColor = Color(0xFF1A1C28),
                title = {
                    Text(
                        text = "Finish Trip?",
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                },
                text = {
                    Text(
                        text = "Stop recording this $activeModeName trip and save it to Trips?",
                        color = Color.White.copy(alpha = 0.75f)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showStopConfirmDialog = false
                        viewModel.stopRecordingAndSave { savedId ->
                            onTripSaved(savedId)
                        }
                    }) {
                        Text("Save Trip", color = AccentGreen, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStopConfirmDialog = false }) {
                        Text("Keep Going", color = Color.White.copy(alpha = 0.7f))
                    }
                }
            )
        }

        if (showBackgroundLocationRationale) {
            AlertDialog(
                onDismissRequest = {
                    showBackgroundLocationRationale = false
                    pendingRecordingMode?.let { mode ->
                        maybeRequestNotificationPermission()
                        viewModel.startRecording(mode)
                        pendingRecordingMode = null
                    }
                },
                containerColor = BitChordMenuFrostDark,
                title = {
                    Text(
                        text = "Background Location",
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                },
                text = {
                    Text(
                        text = "Allow location access all the time so your trip keeps recording accurately when the screen is off or you switch apps.",
                        color = Color.White.copy(alpha = 0.78f)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showBackgroundLocationRationale = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    }) {
                        Text("Allow", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showBackgroundLocationRationale = false
                        pendingRecordingMode?.let { mode ->
                            maybeRequestNotificationPermission()
                            viewModel.startRecording(mode)
                            pendingRecordingMode = null
                        }
                    }) {
                        Text("Not Now", color = Color.White.copy(alpha = 0.7f))
                    }
                }
            )
        }
    }
}

private fun attachLiveRouteLayers(style: Style, points: List<Pair<Double, Double>>) {
    try {
        listOf(LIVE_ROUTE_LINE_LAYER_ID, LIVE_ROUTE_CASING_LAYER_ID)
            .forEach { if (style.styleLayerExists(it)) style.removeStyleLayer(it) }
        if (style.styleSourceExists(LIVE_ROUTE_SOURCE_ID)) {
            style.removeStyleSource(LIVE_ROUTE_SOURCE_ID)
        }
        style.addSource(
            geoJsonSource(LIVE_ROUTE_SOURCE_ID) {
                featureCollection(buildLiveRouteFeatures(points))
            }
        )
        style.addLayer(
            lineLayer(LIVE_ROUTE_CASING_LAYER_ID, LIVE_ROUTE_SOURCE_ID) {
                lineColor(0xAA000000.toInt())
                lineWidth(8.0)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
        style.addLayer(
            lineLayer(LIVE_ROUTE_LINE_LAYER_ID, LIVE_ROUTE_SOURCE_ID) {
                lineColor(TripAnalytics.COLOR_GREEN)
                lineWidth(4.8)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
    } catch (e: Exception) {
        Log.w(TAG, "Failed to attach live route layers", e)
    }
}

private fun buildLiveRouteFeatures(points: List<Pair<Double, Double>>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val geoPoints = points.map { (lat, lng) -> Point.fromLngLat(lng, lat) }
    return FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(geoPoints)))
}

@Composable
private fun GpsStatusPill(
    quality: GpsSignalQuality,
    accuracyMeters: Float?,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val dotColor = when (quality) {
        GpsSignalQuality.STRONG -> AccentGreen
        GpsSignalQuality.WEAK -> AccentAmber
        GpsSignalQuality.LOST -> AccentRed
    }
    val label = when {
        quality == GpsSignalQuality.LOST -> "No GPS"
        accuracyMeters != null -> "${accuracyMeters.toInt()}m"
        else -> "GPS"
    }

    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .then(glassModifier)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.contentPrimary
        )
    }
}

@Composable
private fun ModeChipSelector(
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    val items = listOf(
        Icons.AutoMirrored.Filled.DirectionsWalk to "Walk",
        Icons.AutoMirrored.Filled.DirectionsBike to "Bike",
        Icons.Default.DirectionsCar to "Car"
    )
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .then(glassModifier)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .alpha(if (enabled) 1f else 0.7f)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEachIndexed { index, (icon, label) ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (selected) palette.activePill else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(index) }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) palette.contentPrimary else palette.contentSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ActiveRecordingHudCard(
    viewModel: LocationViewModel,
    activeModeName: String,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    compact: Boolean = false,
    onRequestStop: () -> Unit
) {
    // Scoped collection keeps the 1-second timer tick from recomposing unrelated map controls.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val speedKmH = state.speedKmH?.toDouble() ?: 0.0
    val isWalkMode = activeModeName == "Walk"
    val thirdMetricLabel = if (isWalkMode) "Pace" else "Speed"
    val thirdMetricValue = if (isWalkMode) {
        TripAnalytics.formatPaceMinPerKm(speedKmH)
    } else {
        "${state.speedKmH ?: 0} km/h"
    }
    val altText = if (state.altitudeMeters != null && state.altitudeMeters != 0.0) {
        "${state.altitudeMeters!!.toInt()} m"
    } else {
        "--"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    if (compact) {
        val compactShape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .shadow(elevation = 10.dp, shape = compactShape, spotColor = palette.shadowColor)
                .clip(compactShape)
                .then(glassModifier)
                .border(
                    width = 1.dp,
                    color = palette.border,
                    shape = compactShape
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(if (state.isPaused) 1f else pulseAlpha)
                            .clip(CircleShape)
                            .background(if (state.isPaused) AccentAmber else AccentRed)
                    )
                    Text(
                        text = if (state.isPaused) "Paused" else activeModeName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.contentPrimary,
                        maxLines = 1
                    )
                }
                Text(
                    text = "Alt $altText",
                    fontSize = 10.sp,
                    color = palette.contentSecondary,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudMetric(
                    label = "Duration",
                    value = formatDuration(state.recordingDurationSeconds, alwaysShowHours = true),
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
                HudMetric(
                    label = "Distance",
                    value = String.format(Locale.US, "%.2f km", state.recordingDistanceMeters / 1000.0),
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
                HudMetric(
                    label = thirdMetricLabel,
                    value = thirdMetricValue,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(palette.activePill)
                        .clickable {
                            if (state.isPaused) viewModel.resumeRecording() else viewModel.pauseRecording()
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = if (state.isPaused) "Resume" else "Pause",
                        tint = palette.contentPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.isPaused) "Resume" else "Pause",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.contentPrimary,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(AccentRed.copy(alpha = 0.90f))
                        .clickable(onClick = onRequestStop)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop trip",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Stop",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
        return
    }

    val hudShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 10.dp, shape = hudShape, spotColor = palette.shadowColor)
            .clip(hudShape)
            .then(glassModifier)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = hudShape
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(if (state.isPaused) 1f else pulseAlpha)
                        .clip(CircleShape)
                        .background(if (state.isPaused) AccentAmber else AccentRed)
                )
                Text(
                    text = if (state.isPaused) "Paused • $activeModeName" else "Recording • $activeModeName",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.contentPrimary
                )
            }
            Text(
                text = "Alt $altText",
                fontSize = 11.sp,
                color = palette.contentSecondary
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            HudMetric(
                label = "Duration",
                value = formatDuration(state.recordingDurationSeconds, alwaysShowHours = true),
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            HudMetric(
                label = "Distance",
                value = String.format(Locale.US, "%.2f km", state.recordingDistanceMeters / 1000.0),
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            HudMetric(
                label = thirdMetricLabel,
                value = thirdMetricValue,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(palette.activePill)
                    .clickable {
                        if (state.isPaused) viewModel.resumeRecording() else viewModel.pauseRecording()
                    }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = if (state.isPaused) "Resume" else "Pause",
                    tint = palette.contentPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (state.isPaused) "Resume" else "Pause",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.contentPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(AccentRed.copy(alpha = 0.90f))
                    .clickable(onClick = onRequestStop)
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = "Stop trip",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Stop",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun AltitudeCircleBadge(
    altitudeMeters: Double,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(glassModifier)
            .border(1.dp, palette.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${altitudeMeters.toInt()}",
                fontSize = if (size <= 40.dp) 11.sp else 13.sp,
                lineHeight = if (size <= 40.dp) 12.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.contentPrimary,
                maxLines = 1
            )
            Text(
                text = "m",
                fontSize = if (size <= 40.dp) 8.sp else 9.sp,
                lineHeight = if (size <= 40.dp) 9.sp else 10.sp,
                fontWeight = FontWeight.Medium,
                color = palette.contentSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RecenterCircleButton(
    isFollowingUser: Boolean,
    hasLocation: Boolean,
    size: Dp,
    palette: FloatingChromePalette,
    glassModifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(glassModifier)
            .background(if (isFollowingUser) palette.activePill else Color.Transparent)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (!hasLocation) {
            CircularProgressIndicator(
                modifier = Modifier.size(if (size <= 40.dp) 18.dp else 20.dp),
                color = palette.contentPrimary,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                imageVector = if (isFollowingUser) Icons.Default.MyLocation else Icons.Default.LocationSearching,
                contentDescription = "Recenter on my location",
                tint = if (isFollowingUser) palette.contentPrimary else palette.contentSecondary,
                modifier = Modifier.size(if (size <= 40.dp) 18.dp else 22.dp)
            )
        }
    }
}

@Composable
private fun FloatingCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    palette: FloatingChromePalette,
    glassModifier: Modifier
) {
    // Single flattened glass circle matching GpsStatusPill and ModeChipSelector
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .then(glassModifier)
            .border(1.dp, palette.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.contentPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun HudMetric(
    label: String,
    value: String,
    palette: FloatingChromePalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.contentPrimary,
            maxLines = 1
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = palette.contentSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun LiquidGlassStatusBadge(
    message: String,
    iconColor: Color,
    modifier: Modifier = Modifier,
    palette: FloatingChromePalette = rememberFloatingChromePalette(isLightChrome = false),
    glassModifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = shape,
                spotColor = palette.shadowColor,
                ambientColor = palette.shadowColor
            )
            .clip(shape)
            .then(glassModifier)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = shape
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.contentPrimary
            )
        }
    }
}

@Composable
private fun MapLayerMenuRow(
    layer: MapLayerOption,
    isSelected: Boolean,
    palette: FloatingChromePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isSelected) {
                    if (palette.isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    width = if (isSelected) 1.5.dp else 0.75.dp,
                    color = if (isSelected) AccentGreen else palette.border,
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            MapLayerThumbnail(
                styleUri = layer.styleUri,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = layer.title,
                fontSize = 13.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.contentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = layer.description,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = palette.contentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = AccentGreen,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun MapLayerThumbnail(
    styleUri: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (styleUri) {
            Style.DARK -> {
                drawRect(Color(0xFF141821))
                drawRoundRect(
                    color = Color(0xFF1D283A),
                    topLeft = Offset(w * 0.62f, h * 0.56f),
                    size = Size(w * 0.45f, h * 0.52f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
                drawLine(Color(0xFF2B3445), Offset(0f, h * 0.72f), Offset(w, h * 0.25f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF232B3A), Offset(w * 0.22f, 0f), Offset(w * 0.62f, h), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(Color(0xFF1E2532), Offset(0f, h * 0.30f), Offset(w, h * 0.42f), strokeWidth = 2.5f)
            }
            Style.SATELLITE_STREETS -> {
                drawRect(Color(0xFF1D3124))
                drawRoundRect(
                    color = Color(0xFF2B4330),
                    topLeft = Offset(w * 0.06f, h * 0.08f),
                    size = Size(w * 0.42f, h * 0.46f),
                    cornerRadius = CornerRadius(12f, 12f)
                )
                drawRoundRect(
                    color = Color(0xFF3A4935),
                    topLeft = Offset(w * 0.52f, h * 0.12f),
                    size = Size(w * 0.42f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = Color(0xFF163547),
                    topLeft = Offset(w * 0.55f, h * 0.58f),
                    size = Size(w * 0.52f, h * 0.50f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                drawLine(Color.White.copy(alpha = 0.55f), Offset(0f, h * 0.75f), Offset(w, h * 0.28f), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.32f), Offset(w * 0.28f, 0f), Offset(w * 0.58f, h), strokeWidth = 2f)
            }
            Style.LIGHT -> {
                drawRect(Color(0xFFF0F2F5))
                drawRoundRect(
                    color = Color(0xFFDCEFD8),
                    topLeft = Offset(w * 0.08f, h * 0.14f),
                    size = Size(w * 0.30f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = Color(0xFFBDDDF6),
                    topLeft = Offset(w * 0.64f, h * 0.54f),
                    size = Size(w * 0.42f, h * 0.54f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
                drawLine(Color.White, Offset(0f, h * 0.74f), Offset(w, h * 0.26f), strokeWidth = 6f, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(w * 0.24f, 0f), Offset(w * 0.64f, h), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFD8DEE8), Offset(0f, h * 0.30f), Offset(w, h * 0.42f), strokeWidth = 2f)
            }
            Style.TRAFFIC_NIGHT -> {
                drawRect(Color(0xFF10131A))
                drawLine(Color(0xFF00E676), Offset(0f, h * 0.78f), Offset(w * 0.50f, h * 0.48f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFFFB74D), Offset(w * 0.50f, h * 0.48f), Offset(w * 0.78f, h * 0.32f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFFEF5350), Offset(w * 0.78f, h * 0.32f), Offset(w, h * 0.18f), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF00E676).copy(alpha = 0.85f), Offset(w * 0.20f, 0f), Offset(w * 0.60f, h), strokeWidth = 3.5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF232A38), Offset(0f, h * 0.30f), Offset(w, h * 0.44f), strokeWidth = 2f)
            }
            else -> {
                // Standard 3D buildings preview
                drawRect(Color(0xFFE7EBF0))
                drawRoundRect(
                    color = Color(0xFFCADEC5),
                    topLeft = Offset(w * 0.66f, h * 0.10f),
                    size = Size(w * 0.28f, h * 0.34f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawLine(Color.White, Offset(0f, h * 0.76f), Offset(w, h * 0.30f), strokeWidth = 5.5f, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(w * 0.34f, 0f), Offset(w * 0.62f, h), strokeWidth = 4.5f, cap = StrokeCap.Round)
                // Extruded 3D building blocks
                val buildings = listOf(
                    Triple(0.10f, 0.18f, Size(w * 0.18f, h * 0.30f)),
                    Triple(0.34f, 0.34f, Size(w * 0.15f, h * 0.24f)),
                    Triple(0.62f, 0.56f, Size(w * 0.22f, h * 0.28f))
                )
                buildings.forEach { (fx, fy, bSize) ->
                    drawRoundRect(
                        color = Color(0xFFB8C1CC),
                        topLeft = Offset(w * fx + 4f, h * fy + 5f),
                        size = bSize,
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                    drawRoundRect(
                        color = Color(0xFFFFFFFF),
                        topLeft = Offset(w * fx, h * fy),
                        size = bSize,
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                }
            }
        }
    }
}

