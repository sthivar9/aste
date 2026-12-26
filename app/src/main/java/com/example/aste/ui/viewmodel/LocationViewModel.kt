package com.example.aste.ui.viewmodel

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.repository.LocationRepository
import com.example.aste.service.LocationTrackingService
import com.example.aste.utils.AchievementEvaluator
import com.example.aste.utils.LocationSettingsHelper
import com.example.aste.utils.NetworkObserver
import com.example.aste.utils.PersonalRecordEvaluation
import com.example.aste.utils.TripPersonalRecordEvaluator
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocationViewModel(application: Application) : AndroidViewModel(application) {

    /** Live tracking state (location, speed, altitude, GPS/network flags, recording). */
    val uiState: StateFlow<TrackingUiState> = LocationRepository.uiState

    /** Completed saved trips — excludes the empty in-progress stub row while recording. */
    val sessions: StateFlow<List<RideSessionEntity>> = combine(
        LocationRepository.sessions,
        LocationRepository.uiState
    ) { allSessions, state ->
        val activeId = state.activeSessionId
        if (activeId != null) {
            allSessions.filterNot { it.id == activeId }
        } else {
            allSessions
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = LocationRepository.sessions.value
    )

    private val profilePrefs = application.getSharedPreferences(PROFILE_PREFS_NAME, Context.MODE_PRIVATE)
    private val _profileName = MutableStateFlow(profilePrefs.getString(KEY_PROFILE_NAME, DEFAULT_PROFILE_NAME) ?: DEFAULT_PROFILE_NAME)
    val profileName: StateFlow<String> = _profileName.asStateFlow()

    private val _weeklyGoalKm = MutableStateFlow(
        profilePrefs.getFloat(KEY_WEEKLY_GOAL_KM, DEFAULT_WEEKLY_GOAL_KM.toFloat()).toDouble()
    )
    val weeklyGoalKm: StateFlow<Double> = _weeklyGoalKm.asStateFlow()

    private val networkObserver = NetworkObserver(application)
    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(application)

    private val _puckRefreshTrigger = MutableStateFlow(0)
    val puckRefreshTrigger: StateFlow<Int> = _puckRefreshTrigger.asStateFlow()

    private val db = AppDatabase.getInstance(application)
    private val achievementDao = db.achievementDao()
    private val rideSessionDao = db.rideSessionDao()

    val achievements: StateFlow<List<AchievementEntity>> = achievementDao.getAllAchievements()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    init {
        viewModelScope.launch {
            val existingCount = achievementDao.getAchievementCount()
            if (existingCount == 0) {
                val allSessions = rideSessionDao.getAllSessionsList()
                if (allSessions.isNotEmpty()) {
                    val backfilled = AchievementEvaluator.evaluateBackfill(
                        allSessions = allSessions,
                        alreadyUnlockedIds = emptySet()
                    )
                    if (backfilled.isNotEmpty()) {
                        achievementDao.insertAchievements(backfilled)
                    }
                }
            }
        }
    }

    private var isAppInForeground = false
    private var isForegroundCallbackRegistered = false
    private var lastLocationEnabledState: Boolean? = null

    private val foregroundLocationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                LocationRepository.updateLocation(location, getApplication())
            }
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            LocationRepository.updateGpsAvailability(
                availability.isLocationAvailable &&
                    LocationSettingsHelper.isDeviceLocationEnabled(getApplication())
            )
        }
    }

    init {
        viewModelScope.launch {
            networkObserver.observe().collect { isOnline ->
                LocationRepository.updateNetworkAvailability(isOnline)
            }
        }
        // Single-owner handoff: foreground service owns GPS while tracking/recording;
        // ViewModel owns lightweight idle updates only when the service is stopped.
        viewModelScope.launch {
            uiState
                .map { it.isTracking || it.isRecordingSession }
                .distinctUntilChanged()
                .collect { serviceOwnsGps ->
                    if (serviceOwnsGps) {
                        unregisterForegroundLocationCallback()
                    } else if (isAppInForeground &&
                        hasLocationPermission() &&
                        LocationSettingsHelper.isDeviceLocationEnabled(application)
                    ) {
                        registerForegroundLocationCallback()
                    }
                }
        }
        viewModelScope.launch {
            LocationSettingsHelper.observeLocationEnabled(application).collect { enabled ->
                val wasDisabled = lastLocationEnabledState == false
                lastLocationEnabledState = enabled
                LocationRepository.updateGpsAvailability(enabled)

                if (!enabled) {
                    unregisterForegroundLocationCallback()
                } else if (isAppInForeground && hasLocationPermission() && !isServiceOwningLocation()) {
                    registerForegroundLocationCallback()
                    if (wasDisabled) {
                        requestImmediateLocationFix(force = true)
                        triggerPuckRefresh()
                    }
                } else if (enabled && wasDisabled && isAppInForeground) {
                    triggerPuckRefresh()
                }
            }
        }
    }

    private fun isServiceOwningLocation(): Boolean {
        val state = uiState.value
        return state.isTracking || state.isRecordingSession
    }

    private fun hasLocationPermission(): Boolean {
        val ctx = getApplication<Application>()
        val fineGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    fun startForegroundLocationUpdates() {
        isAppInForeground = true
        if (!hasLocationPermission()) return
        val enabled = LocationSettingsHelper.isDeviceLocationEnabled(getApplication())
        LocationRepository.updateGpsAvailability(enabled)
        if (!enabled) {
            unregisterForegroundLocationCallback()
            return
        }
        if (isServiceOwningLocation()) {
            unregisterForegroundLocationCallback()
            return
        }
        registerForegroundLocationCallback()
    }

    fun stopForegroundLocationUpdates() {
        isAppInForeground = false
        unregisterForegroundLocationCallback()
    }

    fun triggerPuckRefresh() {
        _puckRefreshTrigger.value += 1
    }

    @SuppressLint("MissingPermission")
    private fun registerForegroundLocationCallback() {
        if (!hasLocationPermission() || isServiceOwningLocation()) return
        try {
            fusedLocationClient.removeLocationUpdates(foregroundLocationCallback)
            // Lightweight idle profile while browsing the map (not recording)
            val request = LocationRequest.Builder(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                IDLE_INTERVAL_MS
            )
                .setMinUpdateIntervalMillis(IDLE_MIN_INTERVAL_MS)
                .setMinUpdateDistanceMeters(IDLE_MIN_DISTANCE_METERS)
                .setWaitForAccurateLocation(false)
                .build()
            fusedLocationClient.requestLocationUpdates(
                request,
                foregroundLocationCallback,
                Looper.getMainLooper()
            )
            isForegroundCallbackRegistered = true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting foreground location updates", e)
            isForegroundCallbackRegistered = false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground location updates", e)
            isForegroundCallbackRegistered = false
        }
    }

    private fun unregisterForegroundLocationCallback() {
        if (!isForegroundCallbackRegistered) return
        try {
            fusedLocationClient.removeLocationUpdates(foregroundLocationCallback)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove foreground location updates", e)
        } finally {
            isForegroundCallbackRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    fun requestImmediateLocationFix(force: Boolean = false) {
        if (!hasLocationPermission()) return
        if (isServiceOwningLocation()) return
        val ctx = getApplication<Application>()
        if (!LocationSettingsHelper.isDeviceLocationEnabled(ctx)) {
            LocationRepository.updateGpsAvailability(false)
            return
        }

        val current = LocationRepository.uiState.value.currentLocation
        if (!force && current != null && isLocationFresh(current)) {
            return
        }

        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { last ->
                    if (last != null && LocationRepository.uiState.value.currentLocation == null) {
                        LocationRepository.updateLocation(last, ctx)
                    }
                }

            val tokenSource = CancellationTokenSource()
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                tokenSource.token
            ).addOnSuccessListener { fresh ->
                if (fresh != null) {
                    LocationRepository.updateLocation(fresh, ctx)
                }
            }.addOnFailureListener { e ->
                Log.w(TAG, "getCurrentLocation failed", e)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException requesting immediate location fix", e)
        }
    }

    private fun isLocationFresh(location: android.location.Location): Boolean {
        val elapsedNanos = location.elapsedRealtimeNanos
        if (elapsedNanos > 0L) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedNanos) / 1_000_000L
            return ageMs in 0..IMMEDIATE_FIX_FRESH_THRESHOLD_MS
        }
        val ageMs = System.currentTimeMillis() - location.time
        return ageMs in 0..IMMEDIATE_FIX_FRESH_THRESHOLD_MS
    }

    override fun onCleared() {
        unregisterForegroundLocationCallback()
        super.onCleared()
    }

    fun updateProfileName(name: String) {
        val cleaned = name.trim().ifEmpty { DEFAULT_PROFILE_NAME }.take(32)
        _profileName.value = cleaned
        profilePrefs.edit().putString(KEY_PROFILE_NAME, cleaned).apply()
    }

    fun updateWeeklyGoalKm(goalKm: Double) {
        val safe = goalKm.coerceIn(1.0, 500.0)
        _weeklyGoalKm.value = safe
        profilePrefs.edit().putFloat(KEY_WEEKLY_GOAL_KM, safe.toFloat()).apply()
    }

    fun setGpsPowerMode(powerMode: GpsPowerMode) {
        LocationRepository.updatePowerMode(powerMode)
        if (uiState.value.isRecordingSession || uiState.value.isTracking) {
            startTrackingService()
        }
    }

    fun togglePulsingPuck(enabled: Boolean) {
        LocationRepository.setPulsingPuckEnabled(enabled)
    }

    fun startRecording(mode: String) {
        // Hand ownership to the foreground service before starting recording updates.
        unregisterForegroundLocationCallback()
        LocationRepository.startRecording(mode)
        startTrackingService()
    }

    fun pauseRecording() {
        LocationRepository.pauseRecording()
    }

    fun resumeRecording() {
        LocationRepository.resumeRecording()
    }

    fun stopRecordingAndSave(onSaved: (Long) -> Unit = {}) {
        LocationRepository.stopRecordingAndSave(getApplication()) { savedId ->
            stopTrackingService()
            onSaved(savedId)
        }
    }

    suspend fun getSessionDetails(sessionId: Long): Pair<RideSessionEntity?, List<TrackPointEntity>> {
        return LocationRepository.getSessionDetails(getApplication(), sessionId)
    }

    fun deleteTrip(sessionId: Long) {
        LocationRepository.deleteTrip(getApplication(), sessionId)
    }

    fun insertTestTrip(onResult: (Result<Unit>) -> Unit) {
        LocationRepository.insertTestTrip(getApplication(), onResult)
    }

    fun startTrackingService() {
        try {
            val intervalMs = uiState.value.powerMode.intervalMs
            val intent = Intent(getApplication(), LocationTrackingService::class.java).apply {
                action = LocationTrackingService.ACTION_START
                putExtra(LocationTrackingService.EXTRA_INTERVAL_MS, intervalMs)
            }
            ContextCompat.startForegroundService(getApplication(), intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start tracking service", e)
            LocationRepository.updateTrackingStatus(false)
        }
    }

    fun stopTrackingService() {
        try {
            val intent = Intent(getApplication(), LocationTrackingService::class.java).apply {
                action = LocationTrackingService.ACTION_STOP
            }
            getApplication<Application>().startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop tracking service", e)
        }
    }

    data class TripSavedUiData(
        val session: RideSessionEntity,
        val personalRecords: PersonalRecordEvaluation,
        val unlockedAchievements: List<AchievementEntity>,
        val activeStreakDays: Int
    )

    suspend fun prepareTripSavedSummary(sessionId: Long): TripSavedUiData? {
        val session = rideSessionDao.getSessionById(sessionId) ?: return null
        val allSessions = rideSessionDao.getAllSessionsList()
        val prEval = TripPersonalRecordEvaluator.evaluate(session, allSessions)
        if (prEval.hasAnyRecord || prEval.isFirstInMode) {
            rideSessionDao.updateSession(session.copy(isPersonalRecord = true))
        }
        val alreadyUnlocked = achievementDao.getAllAchievementsList().map { it.id }.toSet()
        val newlyUnlocked = AchievementEvaluator.evaluateNewAchievements(
            session = session,
            allSessionsIncludingCurrent = allSessions,
            alreadyUnlockedIds = alreadyUnlocked
        )
        if (newlyUnlocked.isNotEmpty()) {
            achievementDao.insertAchievements(newlyUnlocked)
        }
        val streak = AchievementEvaluator.computeMaxStreakDays(allSessions)
        return TripSavedUiData(
            session = session,
            personalRecords = prEval,
            unlockedAchievements = newlyUnlocked,
            activeStreakDays = streak
        )
    }

    fun updateTripMetadata(sessionId: Long, title: String?, note: String?, effortLevel: Int?) {
        viewModelScope.launch {
            rideSessionDao.updateSessionMetadata(sessionId, title, note, effortLevel)
        }
    }

    companion object {
        private const val TAG = "LocationViewModel"
        private const val IDLE_INTERVAL_MS = 10_000L
        private const val IDLE_MIN_INTERVAL_MS = 5_000L
        private const val IDLE_MIN_DISTANCE_METERS = 5f
        private const val IMMEDIATE_FIX_FRESH_THRESHOLD_MS = 15_000L
        private const val PROFILE_PREFS_NAME = "profile_prefs"
        private const val KEY_PROFILE_NAME = "display_name"
        private const val KEY_WEEKLY_GOAL_KM = "weekly_goal_km"
        private const val DEFAULT_PROFILE_NAME = "Athlete"
        private const val DEFAULT_WEEKLY_GOAL_KM = 25.0
    }
}
