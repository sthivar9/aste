package com.example.aste.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.aste.MainActivity
import com.example.aste.R
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.repository.LocationRepository
import com.example.aste.utils.LocationSettingsHelper
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

class LocationTrackingService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var notificationManager: NotificationManager
    private var trackingWakeLock: PowerManager.WakeLock? = null
    private var barometerHelper: BarometerElevationHelper? = null

    private val locationHandlerThread = HandlerThread("LocationCallbackThread")
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var notificationObserverJob: Job? = null
    private var isTrackingStarted = false
    private var currentIntervalMs = 2000L
    private var activeSamplingProfile: SamplingProfile? = null
    private var isProviderReceiverRegistered = false
    private var isLocationUpdatesPaused = false
    private var lastNotificationSignature: String = ""

    private val locationProviderReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != LocationManager.PROVIDERS_CHANGED_ACTION &&
                action != LocationManager.MODE_CHANGED_ACTION
            ) {
                return
            }
            val enabled = LocationSettingsHelper.isDeviceLocationEnabled(this@LocationTrackingService)
            LocationRepository.updateGpsAvailability(enabled)
            if (enabled && isTrackingStarted && hasLocationPermission() && !LocationRepository.uiState.value.isPaused) {
                Log.i(TAG, "Device location re-enabled during tracking — re-registering updates")
                registerFusedLocationUpdates(currentIntervalMs)
            }
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val locations = result.locations
            if (locations.isEmpty()) return
            // Process every fix in the batch chronologically so curved high-speed stretches aren't flattened.
            val ordered = if (locations.size > 1) {
                locations.sortedWith(
                    compareBy<android.location.Location> { it.elapsedRealtimeNanos }
                        .thenBy { it.time }
                )
            } else {
                locations
            }
            for ((idx, location) in ordered.withIndex()) {
                // Apply the accumulated barometer delta once on the latest fix in a batch.
                val baroDelta = if (idx == ordered.lastIndex) {
                    barometerHelper?.consumeRelativeDeltaMeters()
                } else {
                    null
                }
                LocationRepository.updateLocation(
                    location = location,
                    context = this@LocationTrackingService,
                    baroRelativeDeltaMeters = baroDelta
                )
            }
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            LocationRepository.updateGpsAvailability(availability.isLocationAvailable)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        trackingWakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "aste:tracking_wakelock"
        )?.apply { setReferenceCounted(false) }
        barometerHelper = BarometerElevationHelper(this)
        locationHandlerThread.start()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            Log.w(TAG, "Service restarted with null intent — stopping cleanly")
            LocationRepository.updateTrackingStatus(false)
            stopSelf()
            return START_NOT_STICKY
        }

        val intervalMs = intent.getLongExtra(EXTRA_INTERVAL_MS, 2000L)
        when (intent.action) {
            ACTION_START -> startTracking(intervalMs)
            ACTION_STOP -> stopTracking()
            ACTION_PAUSE -> {
                LocationRepository.pauseRecording()
                pauseFusedLocationUpdates()
            }
            ACTION_RESUME -> {
                LocationRepository.resumeRecording()
                if (isTrackingStarted && LocationSettingsHelper.isDeviceLocationEnabled(this)) {
                    registerFusedLocationUpdates(currentIntervalMs)
                }
            }
            ACTION_STOP_RECORDING -> {
                if (LocationRepository.uiState.value.isRecordingSession) {
                    LocationRepository.stopRecordingAndSave(this) {
                        stopTracking()
                    }
                } else {
                    stopTracking()
                }
            }
            else -> {
                Log.w(TAG, "Unknown service action: ${intent.action}")
                if (!isTrackingStarted) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    @SuppressLint("MissingPermission")
    private fun startTracking(intervalMs: Long) {
        if (!hasLocationPermission()) {
            Log.e(TAG, "Cannot start location FGS: location permission missing")
            LocationRepository.updateTrackingStatus(false)
            stopSelf()
            return
        }

        try {
            val initialNotification = buildNotification(LocationRepository.uiState.value)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }

            currentIntervalMs = intervalMs
            LocationRepository.updateGpsAvailability(LocationSettingsHelper.isDeviceLocationEnabled(this))
            registerProviderReceiver()
            val registered = registerFusedLocationUpdates(intervalMs)
            if (!registered) {
                Log.e(TAG, "Location updates failed to register — not reporting tracking active")
                failAndStop()
                return
            }

            isTrackingStarted = true
            LocationRepository.updateTrackingStatus(true)
            startObservingStateForNotification()
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting location foreground service", e)
            failAndStop()
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                Log.e(TAG, "ForegroundServiceStartNotAllowedException", e)
            } else {
                Log.e(TAG, "Failed to start location tracking", e)
            }
            failAndStop()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerFusedLocationUpdates(intervalMs: Long, state: TrackingUiState = LocationRepository.uiState.value): Boolean {
        if (!hasLocationPermission()) return false
        return try {
            fusedLocationClient.removeLocationUpdates(locationCallback)

            val profile = AdaptiveSamplingPolicy.resolve(
                configuredIntervalMs = intervalMs,
                isRecording = state.isRecordingSession,
                isPaused = state.isPaused,
                transportMode = state.recordingTransportMode,
                currentSpeedKmH = (state.speedKmH ?: 0).toDouble(),
                currentlyBoosted = activeSamplingProfile?.isHighSpeedBoost == true
            )

            val priority = if (profile.useHighAccuracy) {
                Priority.PRIORITY_HIGH_ACCURACY
            } else {
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            }
            val requestBuilder = LocationRequest.Builder(priority, profile.intervalMs)
                .setMinUpdateIntervalMillis(profile.minUpdateIntervalMs)
                .setMinUpdateDistanceMeters(profile.minUpdateDistanceMeters)
                .setMaxUpdateDelayMillis(profile.maxUpdateDelayMs)

            val locationRequest = requestBuilder
                .setWaitForAccurateLocation(false)
                .build()

            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                locationHandlerThread.looper
            )
            activeSamplingProfile = profile
            isLocationUpdatesPaused = false
            val shouldRunBarometer = state.isRecordingSession && !state.isPaused
            updateWakeLock(shouldHold = shouldRunBarometer)
            if (shouldRunBarometer) {
                barometerHelper?.start()
            } else {
                barometerHelper?.stop()
            }
            Log.i(
                TAG,
                "Registered GPS updates: interval=${profile.intervalMs}ms, min=${profile.minUpdateIntervalMs}ms, " +
                    "dist=${profile.minUpdateDistanceMeters}m, delay=${profile.maxUpdateDelayMs}ms, highSpeedBoost=${profile.isHighSpeedBoost}"
            )
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException registering location updates", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register fused location updates", e)
            false
        }
    }

    private fun pauseFusedLocationUpdates() {
        if (isLocationUpdatesPaused) return
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
            isLocationUpdatesPaused = true
            activeSamplingProfile = null
            updateWakeLock(shouldHold = false)
            barometerHelper?.stop()
            Log.i(TAG, "Paused GPS updates to save battery while session is paused")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pause fused location updates", e)
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun updateWakeLock(shouldHold: Boolean) {
        val wl = trackingWakeLock ?: return
        try {
            if (shouldHold && !wl.isHeld) {
                wl.acquire(MAX_WAKELOCK_TIMEOUT_MS)
            } else if (!shouldHold && wl.isHeld) {
                wl.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to toggle tracking wake lock", e)
        }
    }

    private fun registerProviderReceiver() {
        if (isProviderReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(
            this,
            locationProviderReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isProviderReceiverRegistered = true
    }

    private fun unregisterProviderReceiver() {
        if (!isProviderReceiverRegistered) return
        try {
            unregisterReceiver(locationProviderReceiver)
        } catch (_: IllegalArgumentException) {
        } finally {
            isProviderReceiverRegistered = false
        }
    }

    private fun startObservingStateForNotification() {
        notificationObserverJob?.cancel()
        lastNotificationSignature = ""
        notificationObserverJob = serviceScope.launch {
            LocationRepository.uiState.collectLatest { state ->
                if (!isTrackingStarted) return@collectLatest
                // Keep GPS polling and wake lock aligned with pause/resume regardless of source.
                if (state.isRecordingSession && state.isPaused && !isLocationUpdatesPaused) {
                    pauseFusedLocationUpdates()
                } else if (state.isRecordingSession && !state.isPaused && isLocationUpdatesPaused &&
                    LocationSettingsHelper.isDeviceLocationEnabled(this@LocationTrackingService)
                ) {
                    registerFusedLocationUpdates(currentIntervalMs, state)
                } else if (!state.isPaused && LocationSettingsHelper.isDeviceLocationEnabled(this@LocationTrackingService)) {
                    // Adapt sampling rate dynamically when entering/exiting high-speed Bike/Car segments.
                    val desired = AdaptiveSamplingPolicy.resolve(
                        configuredIntervalMs = currentIntervalMs,
                        isRecording = state.isRecordingSession,
                        isPaused = state.isPaused,
                        transportMode = state.recordingTransportMode,
                        currentSpeedKmH = (state.speedKmH ?: 0).toDouble(),
                        currentlyBoosted = activeSamplingProfile?.isHighSpeedBoost == true
                    )
                    if (desired != activeSamplingProfile) {
                        registerFusedLocationUpdates(currentIntervalMs, state)
                    } else {
                        val shouldHold = state.isRecordingSession && !state.isPaused
                        updateWakeLock(shouldHold = shouldHold)
                        if (shouldHold) {
                            barometerHelper?.start()
                        } else {
                            barometerHelper?.stop()
                        }
                    }
                }
                val sig = buildSignature(state)
                if (sig != lastNotificationSignature) {
                    lastNotificationSignature = sig
                    try {
                        notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update notification", e)
                    }
                }
            }
        }
    }

    private fun buildSignature(state: TrackingUiState): String {
        val altInt = state.altitudeMeters?.toInt() ?: Int.MIN_VALUE
        val distStep = (state.recordingDistanceMeters / 10.0).toInt()
        return "${state.isRecordingSession}|${state.isPaused}|${state.recordingTransportMode}|" +
            "${state.recordingDurationSeconds}|$distStep|${state.speedKmH}|$altInt|${state.isGpsAvailable}"
    }

    private fun failAndStop() {
        isTrackingStarted = false
        activeSamplingProfile = null
        barometerHelper?.stop()
        updateWakeLock(shouldHold = false)
        unregisterProviderReceiver()
        notificationObserverJob?.cancel()
        LocationRepository.updateTrackingStatus(false)
        stopSelf()
    }

    private fun stopTracking() {
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove location updates", e)
        } finally {
            isTrackingStarted = false
            activeSamplingProfile = null
            barometerHelper?.stop()
            updateWakeLock(shouldHold = false)
            unregisterProviderReceiver()
            notificationObserverJob?.cancel()
            LocationRepository.updateTrackingStatus(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        try {
            if (::fusedLocationClient.isInitialized) {
                fusedLocationClient.removeLocationUpdates(locationCallback)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error removing updates in onDestroy", e)
        }
        isTrackingStarted = false
        activeSamplingProfile = null
        barometerHelper?.stop()
        updateWakeLock(shouldHold = false)
        unregisterProviderReceiver()
        notificationObserverJob?.cancel()
        serviceScope.cancel()
        LocationRepository.updateTrackingStatus(false)
        locationHandlerThread.quitSafely()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Location Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live GPS speed, time, and distance while tracking"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, LocationTrackingService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildNotification(state: TrackingUiState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aste)
            .setColor(0xFF00E676.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(openAppIntent)

        val speedKmH = state.speedKmH ?: 0
        val altPart = if (state.altitudeMeters != null && state.altitudeMeters != 0.0) {
            "${state.altitudeMeters.toInt()} m"
        } else {
            null
        }

        if (state.isRecordingSession) {
            val mode = state.recordingTransportMode
            val durationText = formatDuration(state.recordingDurationSeconds, alwaysShowHours = true)
            val distText = String.format(Locale.US, "%.2f km", state.recordingDistanceMeters / 1000.0)
            val speedOrPace = if (mode == "Walk") {
                TripAnalytics.formatPaceMinPerKm(speedKmH.toDouble())
            } else {
                "$speedKmH km/h"
            }

            val title = if (state.isPaused) {
                "Paused • $mode • $durationText"
            } else {
                "Recording $mode • $durationText"
            }

            val compactLine = buildList {
                add(distText)
                add(speedOrPace)
                altPart?.let { add(it) }
            }.joinToString(" • ")

            val expandedText = buildString {
                append("Distance: $distText   •   Time: $durationText\n")
                if (mode == "Walk") {
                    append("Pace: $speedOrPace   •   Speed: $speedKmH km/h")
                } else {
                    append("Speed: $speedKmH km/h")
                }
                altPart?.let { append("   •   Alt: $it") }
            }

            builder
                .setContentTitle(title)
                .setContentText(compactLine)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))

            if (state.isPaused) {
                builder.addAction(
                    android.R.drawable.ic_media_play,
                    "Resume",
                    serviceActionPendingIntent(ACTION_RESUME, 101)
                )
            } else {
                builder.addAction(
                    android.R.drawable.ic_media_pause,
                    "Pause",
                    serviceActionPendingIntent(ACTION_PAUSE, 102)
                )
            }
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                serviceActionPendingIntent(ACTION_STOP_RECORDING, 103)
            )
        } else {
            val title = if (state.isGpsAvailable) "GPS Ready" else "Searching GPS…"
            val content = buildList {
                if (state.currentLocation != null) {
                    add("$speedKmH km/h")
                    altPart?.let { add(it) }
                } else {
                    add("Waiting for location fix")
                }
            }.joinToString(" • ")

            builder
                .setContentTitle(title)
                .setContentText(content)
        }

        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "ACTION_START_TRACKING"
        const val ACTION_STOP = "ACTION_STOP_TRACKING"
        const val ACTION_PAUSE = "ACTION_PAUSE_RECORDING"
        const val ACTION_RESUME = "ACTION_RESUME_RECORDING"
        const val ACTION_STOP_RECORDING = "ACTION_STOP_RECORDING"
        const val EXTRA_INTERVAL_MS = "EXTRA_INTERVAL_MS"
        private const val TAG = "LocationTrackingService"
        private const val CHANNEL_ID = "location_tracking_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_WAKELOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
    }
}
