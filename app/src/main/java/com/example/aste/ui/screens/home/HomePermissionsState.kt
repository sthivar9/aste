package com.example.aste.ui.screens.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.aste.ui.viewmodel.LocationViewModel
import com.example.aste.utils.LocationSettingsHelper
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

internal fun hasForegroundLocationPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
}

internal fun hasBackgroundLocationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

/**
 * Compose state holder encapsulating foreground/background/notification permissions,
 * system location-enable resolution, and lifecycle-scoped GPS update wiring for [HomeScreen].
 */
@Stable
internal class HomePermissionsState(
    initialLocationGranted: Boolean,
    private val launchLocationPermissions: () -> Unit,
    private val launchBackgroundLocation: () -> Unit,
    private val maybeRequestNotifications: () -> Unit,
    private val promptEnableLocation: () -> Unit,
    private val startForegroundUpdates: () -> Unit,
    private val requestImmediateFix: (Boolean) -> Unit,
    private val triggerPuckRefresh: () -> Unit,
    private val onRecenterGranted: (Location?) -> Unit,
    private val startRecording: (String) -> Unit,
    private val isDeviceLocationEnabled: () -> Boolean,
    private val hasBackgroundPermission: () -> Boolean
) {
    var isLocationPermissionGranted by mutableStateOf(initialLocationGranted)
        internal set

    var showBackgroundLocationRationale by mutableStateOf(false)
        internal set

    var pendingRecordingMode by mutableStateOf<String?>(null)
        internal set

    fun onMyPositionClick(currentLocation: Location?) {
        if (!isLocationPermissionGranted) {
            launchLocationPermissions()
            return
        }
        if (!isDeviceLocationEnabled()) {
            promptEnableLocation()
            return
        }
        triggerPuckRefresh()
        startForegroundUpdates()
        requestImmediateFix(true)
        onRecenterGranted(currentLocation)
    }

    fun onStartTrackingClick(selectedModeName: String, currentLocation: Location?) {
        when {
            !isLocationPermissionGranted -> onMyPositionClick(currentLocation)
            !isDeviceLocationEnabled() -> promptEnableLocation()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundPermission() -> {
                pendingRecordingMode = selectedModeName
                showBackgroundLocationRationale = true
            }
            else -> {
                maybeRequestNotifications()
                startRecording(selectedModeName)
            }
        }
    }

    fun onAllowBackgroundLocation() {
        showBackgroundLocationRationale = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            launchBackgroundLocation()
        }
    }

    fun onDismissBackgroundLocation() {
        showBackgroundLocationRationale = false
        startPendingRecordingIfAny()
    }

    internal fun startPendingRecordingIfAny() {
        pendingRecordingMode?.let { mode ->
            maybeRequestNotifications()
            startRecording(mode)
            pendingRecordingMode = null
        }
    }
}

@Composable
internal fun rememberHomePermissionsState(
    viewModel: LocationViewModel,
    cameraController: HomeMapCameraController,
    isRecordingSession: Boolean,
    isTracking: Boolean
): HomePermissionsState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsRecording by rememberUpdatedState(isRecordingSession)
    val latestIsTracking by rememberUpdatedState(isTracking)

    var hasAskedNotificationPermission by remember { mutableStateOf(false) }
    var savedPendingMode by rememberSaveable { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val maybeRequestNotificationPermission: () -> Unit = {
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

    lateinit var state: HomePermissionsState

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        state.pendingRecordingMode = savedPendingMode
        state.startPendingRecordingIfAny()
        savedPendingMode = null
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

    val promptEnableDeviceLocation: () -> Unit = {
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
            state.isLocationPermissionGranted = true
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

    state = remember(context, viewModel, cameraController) {
        HomePermissionsState(
            initialLocationGranted = hasForegroundLocationPermission(context),
            launchLocationPermissions = {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            launchBackgroundLocation = {
                savedPendingMode = state.pendingRecordingMode
                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            },
            maybeRequestNotifications = maybeRequestNotificationPermission,
            promptEnableLocation = promptEnableDeviceLocation,
            startForegroundUpdates = { viewModel.startForegroundLocationUpdates() },
            requestImmediateFix = { force -> viewModel.requestImmediateLocationFix(force = force) },
            triggerPuckRefresh = { viewModel.triggerPuckRefresh() },
            onRecenterGranted = { loc -> cameraController.onRecenterGranted(loc) },
            startRecording = { mode -> viewModel.startRecording(mode) },
            isDeviceLocationEnabled = { LocationSettingsHelper.isDeviceLocationEnabled(context) },
            hasBackgroundPermission = { hasBackgroundLocationPermission(context) }
        )
    }

    // Lifecycle-scoped foreground GPS updates (re-checks permission on ON_RESUME; skips redundant fix while recording)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val granted = hasForegroundLocationPermission(context)
                    state.isLocationPermissionGranted = granted
                    if (granted) {
                        viewModel.startForegroundLocationUpdates()
                        if (!latestIsRecording &&
                            !latestIsTracking &&
                            LocationSettingsHelper.isDeviceLocationEnabled(context)
                        ) {
                            viewModel.requestImmediateLocationFix()
                            viewModel.triggerPuckRefresh()
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.stopForegroundLocationUpdates()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            state.isLocationPermissionGranted
        ) {
            viewModel.startForegroundLocationUpdates()
            if (!latestIsRecording &&
                !latestIsTracking &&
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

    return state
}
