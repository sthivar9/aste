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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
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
import com.mapbox.maps.CameraOptions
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
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.compass.compass
import com.mapbox.maps.plugin.gestures.OnMoveListener
import com.mapbox.maps.plugin.gestures.OnRotateListener
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.scalebar.scalebar
import kotlin.math.abs
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.Locale

private const val TAG = "HomeScreen"
private const val LIVE_ROUTE_SOURCE_ID = "home-live-route-source"
private const val LIVE_ROUTE_CASING_LAYER_ID = "home-live-route-casing-layer"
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
    onSelectTransportMode: (Int) -> Unit = {},
    onOpenPowerSettings: () -> Unit = {},
    onMapLightModeChanged: (Boolean) -> Unit = {},
    onTripSaved: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val puckRefreshTrigger by viewModel.puckRefreshTrigger.collectAsStateWithLifecycle()

    var currentMapStyle by rememberSaveable { mutableStateOf(Style.DARK) }
    var isLayersSheetOpen by remember { mutableStateOf(false) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }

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

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(Point.fromLngLat(initialLng, initialLat))
            zoom(initialZoom)
        }
    }

    val mapInitOptions = remember(density) {
        ComposeMapInitOptions(
            pixelRatio = density,
            textureView = true
        )
    }

    var isFollowingUser by remember { mutableStateOf(true) }
    var isCourseUp by remember { mutableStateOf(false) }
    var lastValidBearing by remember { mutableDoubleStateOf(0.0) }
    var hasInitialBearing by remember { mutableStateOf(false) }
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

    val currentMapBearing = mapViewportState.cameraState?.bearing ?: 0.0

    fun shortestBearingFromCurrent(target: Double): Double {
        return currentMapBearing + TripAnalytics.shortestAngleDeltaDegrees(currentMapBearing, target)
    }

    // Only set zoom when explicitly requested (e.g., recenter tap) so pinch-zoom is preserved while following.
    fun animateCameraToLocation(
        latitude: Double,
        longitude: Double,
        zoom: Double? = null,
        bearing: Double? = null
    ) {
        val builder = CameraOptions.Builder()
            .center(Point.fromLngLat(longitude, latitude))
        if (zoom != null) builder.zoom(zoom)
        if (bearing != null) builder.bearing(shortestBearingFromCurrent(bearing))
        mapViewportState.easeTo(
            cameraOptions = builder.build(),
            animationOptions = MapAnimationOptions.mapAnimationOptions {
                duration(650)
            }
        )
    }

    fun onDirectionButtonClick() {
        val loc = uiState.currentLocation
        if (!isCourseUp && abs(currentMapBearing) > 1.0) {
            // Smoothly snap back to North-Up while keeping the tracking puck centered.
            val builder = CameraOptions.Builder().bearing(shortestBearingFromCurrent(0.0))
            if (loc != null && isFollowingUser) {
                builder.center(Point.fromLngLat(loc.longitude, loc.latitude))
            }
            mapViewportState.easeTo(
                cameraOptions = builder.build(),
                animationOptions = MapAnimationOptions.mapAnimationOptions { duration(600) }
            )
        } else {
            val enable = !isCourseUp
            isCourseUp = enable
            if (enable) {
                isFollowingUser = true
                val targetBearing = when {
                    loc != null && loc.hasBearing() && loc.speed > 0.5f -> loc.bearing.toDouble()
                    else -> lastValidBearing
                }
                lastValidBearing = targetBearing
                hasInitialBearing = true
                if (loc != null) {
                    animateCameraToLocation(loc.latitude, loc.longitude, bearing = targetBearing)
                } else {
                    mapViewportState.easeTo(
                        cameraOptions = CameraOptions.Builder()
                            .bearing(shortestBearingFromCurrent(targetBearing))
                            .build(),
                        animationOptions = MapAnimationOptions.mapAnimationOptions { duration(600) }
                    )
                }
            } else {
                val builder = CameraOptions.Builder().bearing(shortestBearingFromCurrent(0.0))
                if (loc != null) {
                    builder.center(Point.fromLngLat(loc.longitude, loc.latitude))
                }
                mapViewportState.easeTo(
                    cameraOptions = builder.build(),
                    animationOptions = MapAnimationOptions.mapAnimationOptions { duration(600) }
                )
            }
        }
    }

    LaunchedEffect(uiState.currentLocation, isFollowingUser, isCourseUp) {
        uiState.currentLocation?.let { location ->
            if (location.hasBearing() && location.speed > 0.5f) {
                val rawBearing = location.bearing.toDouble()
                lastValidBearing = if (!hasInitialBearing) {
                    hasInitialBearing = true
                    rawBearing
                } else {
                    TripAnalytics.smoothBearingDegrees(
                        current = lastValidBearing,
                        target = rawBearing,
                        alpha = 0.35
                    )
                }
            }
            if (isFollowingUser) {
                val targetBearing = if (isCourseUp) lastValidBearing else null
                animateCameraToLocation(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    zoom = null,
                    bearing = targetBearing
                )
            }
        }
    }

    val locationSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            isFollowingUser = true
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
                isFollowingUser = true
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
            isFollowingUser = true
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

        isFollowingUser = true
        viewModel.triggerPuckRefresh()
        viewModel.startForegroundLocationUpdates()
        viewModel.requestImmediateLocationFix(force = true)
        uiState.currentLocation?.let { location ->
            animateCameraToLocation(location.latitude, location.longitude, zoom = 15.5)
        }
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
    ) {
        // Mapbox map rendered on TextureView so tab switches never flash white or bleed over overlays
        MapboxMap(
            modifier = Modifier.fillMaxSize(),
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
                            isFollowingUser = false
                        }

                        override fun onMove(detector: MoveGestureDetector): Boolean = false
                        override fun onMoveEnd(detector: MoveGestureDetector) {}
                    })
                    mapView.gestures.addOnRotateListener(object : OnRotateListener {
                        override fun onRotateBegin(detector: RotateGestureDetector) {
                            isCourseUp = false
                        }

                        override fun onRotate(detector: RotateGestureDetector) {}
                        override fun onRotateEnd(detector: RotateGestureDetector) {}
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

            MapEffect(
                isLocationPermissionGranted,
                uiState.isPulsingPuckEnabled,
                uiState.isGpsAvailable,
                puckRefreshTrigger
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

        // Subtle top gradient scrim so status-bar icons stay legible over Light & Dark maps
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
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
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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

        // Anchored bottom stack: right column (Altitude, Direction, Locate) above centered Start Tracking CTA or Recording HUD
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Right-aligned map controls: Altitude (when available) stacked above Direction & Follow/Recenter
            Column(
                modifier = Modifier.align(Alignment.End),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (uiState.altitudeMeters != null && uiState.altitudeMeters != 0.0) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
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
                                text = "${uiState.altitudeMeters!!.toInt()}",
                                fontSize = 13.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.contentPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "m",
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.contentSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }

                MapDirectionButton(
                    bearingDegrees = currentMapBearing,
                    isAlignedToTravelDirection = isCourseUp,
                    onClick = { onDirectionButtonClick() },
                    size = 48.dp,
                    shape = CircleShape,
                    backgroundModifier = glassModifier,
                    borderColor = palette.border,
                    iconColor = palette.contentPrimary,
                    inactiveIconColor = palette.contentSecondary,
                    activeFillColor = palette.activePill,
                    shadowColor = palette.shadowColor,
                    monochrome = true
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .then(glassModifier)
                        .background(if (isFollowingUser) palette.activePill else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = palette.border,
                            shape = CircleShape
                        )
                        .clickable { onMyPositionClick() },
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.currentLocation == null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = palette.contentPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (isFollowingUser) Icons.Default.MyLocation else Icons.Default.LocationSearching,
                            contentDescription = "Recenter on my location",
                            tint = if (isFollowingUser) palette.contentPrimary else palette.contentSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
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
                            .height(48.dp)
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
                            .padding(horizontal = 24.dp),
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
                        onRequestStop = { showStopConfirmDialog = true }
                    )
                }
        }
        }

        // Map Layers Bottom Sheet
        if (isLayersSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = { isLayersSheetOpen = false },
                containerColor = BitChordMenuFrostDark.copy(alpha = 0.96f),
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
                                .background(if (isSelected) Color(0xFF2E3347) else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.25f) else Color.Transparent,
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
                                    tint = AccentGreen,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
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
