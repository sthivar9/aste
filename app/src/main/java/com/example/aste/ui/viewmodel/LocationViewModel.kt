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
import com.example.aste.data.db.entity.VehicleEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.repository.CompleteTripUseCase
import com.example.aste.data.repository.LocationRepository
import com.example.aste.data.repository.RoomTripCompletionStore
import com.example.aste.data.repository.TripCompletionResult
import com.example.aste.data.repository.TripExportUseCase
import com.example.aste.service.LocationTrackingService
import com.example.aste.utils.LocationSettingsHelper
import com.example.aste.utils.NetworkObserver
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

data class VehicleWithStats(
    val vehicle: VehicleEntity,
    val tripCount: Int = 0,
    val trackedDistanceKm: Double = 0.0,
    val liveOdometerKm: Double = vehicle.initialOdometerKm,
    val topSpeedKmH: Double = 0.0,
    val lastTripTimeMillis: Long? = null
)

class LocationViewModel(application: Application) : AndroidViewModel(application) {

    /** Live tracking state (location, speed, altitude, GPS/network flags, recording). */
    val uiState: StateFlow<TrackingUiState> = LocationRepository.uiState

    /** Low-frequency settings slice so MainScreen never recomposes on 1s timer or GPS ticks. */
    data class TrackingSettingsState(
        val isTracking: Boolean = false,
        val isPulsingPuckEnabled: Boolean = true,
        val powerMode: GpsPowerMode = GpsPowerMode.HIGH_ACCURACY
    )

    val trackingSettingsState: StateFlow<TrackingSettingsState> = LocationRepository.uiState
        .map { TrackingSettingsState(it.isTracking, it.isPulsingPuckEnabled, it.powerMode) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.let {
                TrackingSettingsState(it.isTracking, it.isPulsingPuckEnabled, it.powerMode)
            }
        )

    /** Recording status slice (changes only on start/stop/pause/resume/mode switch). */
    data class RecordingStatusState(
        val isRecordingSession: Boolean = false,
        val isPaused: Boolean = false,
        val recordingTransportMode: String = "Walk"
    )

    val recordingStatusState: StateFlow<RecordingStatusState> = LocationRepository.uiState
        .map { RecordingStatusState(it.isRecordingSession, it.isPaused, it.recordingTransportMode) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.let {
                RecordingStatusState(it.isRecordingSession, it.isPaused, it.recordingTransportMode)
            }
        )

    /** GPS pill slice (changes only when availability or rounded accuracy meters changes). */
    data class GpsBadgeState(
        val isGpsAvailable: Boolean = true,
        val gpsAccuracyMeters: Float? = null
    )

    val gpsBadgeState: StateFlow<GpsBadgeState> = LocationRepository.uiState
        .map { GpsBadgeState(it.isGpsAvailable, it.gpsAccuracyMeters?.toInt()?.toFloat()) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.let {
                GpsBadgeState(it.isGpsAvailable, it.gpsAccuracyMeters?.toInt()?.toFloat())
            }
        )

    /** Isolated high-frequency primitive flows for standalone metric composables (zero map recomposition). */
    val recordingDurationSeconds: StateFlow<Long> = LocationRepository.uiState
        .map { it.recordingDurationSeconds }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.recordingDurationSeconds
        )

    val recordingDistanceMeters: StateFlow<Double> = LocationRepository.uiState
        .map { it.recordingDistanceMeters }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.recordingDistanceMeters
        )

    val liveSpeedKmH: StateFlow<Int?> = LocationRepository.uiState
        .map { it.speedKmH }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.speedKmH
        )

    val liveAltitudeIntMeters: StateFlow<Int?> = LocationRepository.uiState
        .map { alt -> alt.altitudeMeters?.takeIf { it != 0.0 }?.toInt() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.altitudeMeters?.takeIf { it != 0.0 }?.toInt()
        )

    /** Isolated map-only slice so timer, speed, distance, and altitude never recompose MapboxMap. */
    data class HomeMapState(
        val currentLocation: android.location.Location? = null,
        val liveRoutePoints: List<Pair<Double, Double>> = emptyList(),
        val isRecordingSession: Boolean = false,
        val isTracking: Boolean = false,
        val isPulsingPuckEnabled: Boolean = true,
        val isGpsAvailable: Boolean = true,
        val powerMode: GpsPowerMode = GpsPowerMode.HIGH_ACCURACY,
        val isNetworkAvailable: Boolean = true
    )

    val homeMapState: StateFlow<HomeMapState> = LocationRepository.uiState
        .map {
            HomeMapState(
                currentLocation = it.currentLocation,
                liveRoutePoints = it.liveRoutePoints,
                isRecordingSession = it.isRecordingSession,
                isTracking = it.isTracking,
                isPulsingPuckEnabled = it.isPulsingPuckEnabled,
                isGpsAvailable = it.isGpsAvailable,
                powerMode = it.powerMode,
                isNetworkAvailable = it.isNetworkAvailable
            )
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocationRepository.uiState.value.let {
                HomeMapState(
                    currentLocation = it.currentLocation,
                    liveRoutePoints = it.liveRoutePoints,
                    isRecordingSession = it.isRecordingSession,
                    isTracking = it.isTracking,
                    isPulsingPuckEnabled = it.isPulsingPuckEnabled,
                    isGpsAvailable = it.isGpsAvailable,
                    powerMode = it.powerMode,
                    isNetworkAvailable = it.isNetworkAvailable
                )
            }
        )

    /** Completed saved trips — excludes the empty in-progress stub row while recording. */
    val sessions: StateFlow<List<RideSessionEntity>> = combine(
        LocationRepository.sessions,
        LocationRepository.uiState.map { it.activeSessionId }.distinctUntilChanged()
    ) { allSessions, activeId ->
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
    private val rideSessionDao = db.rideSessionDao()
    private val achievementDao = db.achievementDao()
    private val vehicleDao = db.vehicleDao()
    private val completeTripUseCase = CompleteTripUseCase(
        store = RoomTripCompletionStore(application, db)
    )
    private val tripExportUseCase = TripExportUseCase(application, db)

    private val _tripSavedState = MutableStateFlow<TripSavedUiState>(TripSavedUiState.Hidden)
    val tripSavedState: StateFlow<TripSavedUiState> = _tripSavedState.asStateFlow()

    val achievements: StateFlow<List<AchievementEntity>> = achievementDao.getAllAchievements()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    // --- Phase 2B: Garage State & Live Odometers ---

    val vehicles: StateFlow<List<VehicleEntity>> = vehicleDao.observeAllVehicles()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val vehiclesWithStats: StateFlow<List<VehicleWithStats>> = combine(
        vehicles,
        sessions
    ) { vehicleList, sessionList ->
        val sessionsByVehicle = sessionList
            .filter { it.vehicleId != null }
            .groupBy { it.vehicleId!! }

        vehicleList.map { vehicle ->
            val linked = sessionsByVehicle[vehicle.id].orEmpty()
            val trackedKm = linked.sumOf { it.distanceMeters } / 1000.0
            VehicleWithStats(
                vehicle = vehicle,
                tripCount = linked.size,
                trackedDistanceKm = trackedKm,
                liveOdometerKm = vehicle.initialOdometerKm + trackedKm,
                topSpeedKmH = linked.maxOfOrNull { it.maxSpeedKmH } ?: 0.0,
                lastTripTimeMillis = linked.maxOfOrNull { it.startTimeMillis }
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _selectedVehicleIds = MutableStateFlow(loadSelectedVehicleIds())
    // ✅ Correct
    val selectedVehicleIds: StateFlow<Map<String, Long>> = _selectedVehicleIds.asStateFlow()

    private fun loadSelectedVehicleIds(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        val bikeId = profilePrefs.getLong(KEY_SELECTED_BIKE_ID, UNSET_VEHICLE_ID)
        val carId = profilePrefs.getLong(KEY_SELECTED_CAR_ID, UNSET_VEHICLE_ID)
        if (bikeId != UNSET_VEHICLE_ID) map["Bike"] = bikeId
        if (carId != UNSET_VEHICLE_ID) map["Car"] = carId
        return map
    }

    fun selectVehicleForMode(mode: String, vehicleId: Long) {
        if (mode != "Bike" && mode != "Car") return
        val updated = _selectedVehicleIds.value.toMutableMap().apply { put(mode, vehicleId) }
        _selectedVehicleIds.value = updated
        val prefKey = if (mode == "Bike") KEY_SELECTED_BIKE_ID else KEY_SELECTED_CAR_ID
        profilePrefs.edit().putLong(prefKey, vehicleId).apply()
    }

    fun resolveVehicleForMode(mode: String): VehicleEntity? {
        if (mode != "Bike" && mode != "Car") return null
        val modeVehicles = vehicles.value.filter { it.type == mode }
        if (modeVehicles.isEmpty()) return null
        val selectedId = _selectedVehicleIds.value[mode]
        return modeVehicles.firstOrNull { it.id == selectedId }
            ?: modeVehicles.firstOrNull { it.isDefault }
            ?: modeVehicles.first()
    }

    fun addVehicle(
        name: String,
        type: String,
        initialOdometerKm: Double,
        makeDefault: Boolean = false
    ) {
        val cleanName = name.trim().take(36)
        if (cleanName.isEmpty()) return
        val safeType = if (type == "Car") "Car" else "Bike"
        val safeOdo = initialOdometerKm.coerceIn(0.0, 9_999_999.0)

        viewModelScope.launch {
            val existingForType = vehicleDao.getAllVehicles().filter { it.type == safeType }
            val shouldBeDefault = makeDefault || existingForType.isEmpty()
            val insertedId = vehicleDao.insertVehicle(
                VehicleEntity(
                    name = cleanName,
                    type = safeType,
                    initialOdometerKm = safeOdo,
                    isDefault = shouldBeDefault
                )
            )
            if (shouldBeDefault) {
                vehicleDao.setDefaultVehicle(insertedId, safeType)
                selectVehicleForMode(safeType, insertedId)
            }
        }
    }

    fun updateVehicle(
        vehicle: VehicleEntity,
        newName: String,
        newType: String,
        newInitialOdometerKm: Double,
        makeDefault: Boolean = vehicle.isDefault
    ) {
        val cleanName = newName.trim().take(36)
        if (cleanName.isEmpty()) return
        val safeType = if (newType == "Car") "Car" else "Bike"
        val safeOdo = newInitialOdometerKm.coerceIn(0.0, 9_999_999.0)

        viewModelScope.launch {
            vehicleDao.updateVehicle(
                vehicle.copy(
                    name = cleanName,
                    type = safeType,
                    initialOdometerKm = safeOdo,
                    isDefault = makeDefault
                )
            )
            if (makeDefault) {
                vehicleDao.setDefaultVehicle(vehicle.id, safeType)
                selectVehicleForMode(safeType, vehicle.id)
            }
        }
    }

    fun setDefaultVehicle(vehicleId: Long, type: String) {
        val safeType = if (type == "Car") "Car" else "Bike"
        viewModelScope.launch {
            vehicleDao.setDefaultVehicle(vehicleId, safeType)
            selectVehicleForMode(safeType, vehicleId)
        }
    }

    fun deleteVehicle(vehicleId: Long) {
        viewModelScope.launch {
            vehicleDao.deleteVehicleAndDetachTrips(vehicleId)
            val current = _selectedVehicleIds.value.toMutableMap()
            var changed = false
            if (current["Bike"] == vehicleId) {
                current.remove("Bike")
                profilePrefs.edit().remove(KEY_SELECTED_BIKE_ID).apply()
                changed = true
            }
            if (current["Car"] == vehicleId) {
                current.remove("Car")
                profilePrefs.edit().remove(KEY_SELECTED_CAR_ID).apply()
                changed = true
            }
            if (changed) _selectedVehicleIds.value = current
        }
    }

    fun assignVehicleToTrip(sessionId: Long, vehicleId: Long?) {
        viewModelScope.launch {
            runCatching { rideSessionDao.updateSessionVehicle(sessionId, vehicleId) }
                .onFailure { Log.e(TAG, "Failed to assign vehicle $vehicleId to trip $sessionId", it) }
        }
    }

    private fun saveActiveRecordingVehicleId(vehicleId: Long?) {
        if (vehicleId != null) {
            profilePrefs.edit().putLong(KEY_ACTIVE_RECORDING_VEHICLE_ID, vehicleId).apply()
        } else {
            profilePrefs.edit().remove(KEY_ACTIVE_RECORDING_VEHICLE_ID).apply()
        }
    }

    private fun getActiveRecordingVehicleId(): Long? {
        val id = profilePrefs.getLong(KEY_ACTIVE_RECORDING_VEHICLE_ID, UNSET_VEHICLE_ID)
        return id.takeIf { it != UNSET_VEHICLE_ID }
    }

    /** Emits session IDs whose altitudes/climb have been refined by post-trip Open-Meteo DEM enrichment. */
    val elevationUpdatedSessionId = LocationRepository.elevationUpdatedSessionId

    init {
        viewModelScope.launch {
            completeTripUseCase.reconcileAchievements()
                .onFailure { Log.e(TAG, "Achievement reconciliation failed", it) }
        }
        viewModelScope.launch {
            elevationUpdatedSessionId.collect { updatedId ->
                val current = _tripSavedState.value as? TripSavedUiState.Ready
                if (current != null && current.result.session.id == updatedId) {
                    completeTripUseCase.loadSummary(updatedId)
                        .onSuccess { refreshed ->
                            _tripSavedState.value = current.copy(result = refreshed)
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

    fun startRecording(mode: String, vehicleId: Long? = null) {
        // Resolve active vehicle for Bike/Car so it is automatically linked when the trip ends.
        val resolvedVehicleId = if (mode == "Bike" || mode == "Car") {
            vehicleId ?: resolveVehicleForMode(mode)?.id
        } else {
            null
        }
        saveActiveRecordingVehicleId(resolvedVehicleId)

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

    fun beginSavingTrip() {
        if (_tripSavedState.value is TripSavedUiState.Hidden) {
            _tripSavedState.value = TripSavedUiState.Loading(sessionId = -1L)
        }
    }

    fun stopRecordingAndSave(onSaved: (Long) -> Unit = {}) {
        val vehicleIdToAttach = getActiveRecordingVehicleId()
        LocationRepository.stopRecordingAndSave(
            context = getApplication(),
            onSaved = { savedId ->
                stopTrackingService()
                saveActiveRecordingVehicleId(null)
                if (vehicleIdToAttach != null) {
                    viewModelScope.launch {
                        runCatching {
                            rideSessionDao.updateSessionVehicle(savedId, vehicleIdToAttach)
                        }.onFailure {
                            Log.e(TAG, "Failed to attach vehicle $vehicleIdToAttach to session $savedId", it)
                        }
                        onSaved(savedId)
                    }
                } else {
                    onSaved(savedId)
                }
            },
            onFailed = {
                stopTrackingService()
                saveActiveRecordingVehicleId(null)
                if ((_tripSavedState.value as? TripSavedUiState.Loading)?.sessionId == -1L) {
                    _tripSavedState.value = TripSavedUiState.Hidden
                }
            }
        )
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

    sealed interface MetadataSaveState {
        data object Idle : MetadataSaveState
        data object Saving : MetadataSaveState
        data object Saved : MetadataSaveState
        data class Error(val message: String) : MetadataSaveState
    }

    sealed interface ExportState {
        data object Idle : ExportState
        data object Exporting : ExportState
        data class Error(val message: String) : ExportState
    }

    sealed interface TripSavedUiState {
        data object Hidden : TripSavedUiState
        data class Loading(val sessionId: Long) : TripSavedUiState
        data class Ready(
            val result: TripCompletionResult,
            val metadataSaveState: MetadataSaveState = MetadataSaveState.Idle,
            val exportState: ExportState = ExportState.Idle
        ) : TripSavedUiState
        data class Error(val sessionId: Long, val message: String) : TripSavedUiState
    }

    fun openTripSavedSummary(sessionId: Long) {
        val current = _tripSavedState.value
        if (current is TripSavedUiState.Loading && current.sessionId == sessionId) return
        if (current is TripSavedUiState.Ready && current.result.session.id == sessionId) return

        _tripSavedState.value = TripSavedUiState.Loading(sessionId)
        viewModelScope.launch {
            completeTripUseCase.complete(sessionId)
                .onSuccess { result ->
                    _tripSavedState.value = TripSavedUiState.Ready(result = result)
                }
                .onFailure { error ->
                    Log.e(TAG, "Failed to complete trip $sessionId", error)
                    _tripSavedState.value = TripSavedUiState.Error(
                        sessionId = sessionId,
                        message = error.message ?: "Unable to load saved trip summary."
                    )
                }
        }
    }

    fun restoreTripSavedSummary(sessionId: Long) {
        if (_tripSavedState.value !is TripSavedUiState.Hidden) return
        _tripSavedState.value = TripSavedUiState.Loading(sessionId)
        viewModelScope.launch {
            completeTripUseCase.loadSummary(sessionId)
                .onSuccess { result ->
                    _tripSavedState.value = TripSavedUiState.Ready(result = result)
                }
                .onFailure { error ->
                    Log.e(TAG, "Failed to restore trip summary $sessionId", error)
                    _tripSavedState.value = TripSavedUiState.Error(
                        sessionId = sessionId,
                        message = error.message ?: "Unable to restore trip summary."
                    )
                }
        }
    }

    suspend fun saveTripMetadata(
        sessionId: Long,
        title: String?,
        note: String?,
        effortLevel: Int?
    ): Result<RideSessionEntity> {
        val currentReady = _tripSavedState.value as? TripSavedUiState.Ready
        if (currentReady != null && currentReady.result.session.id == sessionId) {
            _tripSavedState.value = currentReady.copy(metadataSaveState = MetadataSaveState.Saving)
        }
        val result = completeTripUseCase.saveMetadata(sessionId, title, note, effortLevel)
        result
            .onSuccess { updatedSession ->
                val latest = _tripSavedState.value as? TripSavedUiState.Ready
                if (latest != null && latest.result.session.id == sessionId) {
                    _tripSavedState.value = latest.copy(
                        result = latest.result.copy(session = updatedSession),
                        metadataSaveState = MetadataSaveState.Saved
                    )
                }
            }
            .onFailure { error ->
                Log.e(TAG, "Failed to save metadata for session $sessionId", error)
                val latest = _tripSavedState.value as? TripSavedUiState.Ready
                if (latest != null && latest.result.session.id == sessionId) {
                    _tripSavedState.value = latest.copy(
                        metadataSaveState = MetadataSaveState.Error(
                            error.message ?: "Could not save trip details."
                        )
                    )
                }
            }
        return result
    }

    suspend fun exportSummaryCardPng(
        title: String,
        isLight: Boolean,
        mapStyleUri: String = if (isLight) com.mapbox.maps.Style.LIGHT else com.mapbox.maps.Style.DARK
    ): Result<Intent> {
        val current = _tripSavedState.value as? TripSavedUiState.Ready
            ?: return Result.failure(IllegalStateException("Trip summary is not ready"))
        if (current.exportState is ExportState.Exporting) {
            return Result.failure(IllegalStateException("Export already in progress"))
        }
        _tripSavedState.value = current.copy(exportState = ExportState.Exporting)
        val result = tripExportUseCase.exportSummaryCardPng(
            session = current.result.session,
            title = title,
            isLight = isLight,
            prCount = current.result.personalRecords.records.size,
            achievementCount = current.result.newlyUnlockedAchievements.size,
            trackPoints = current.result.trackPoints,
            currentStreakDays = current.result.currentStreakDays,
            longestStreakDays = current.result.longestStreakDays,
            isFirstInMode = current.result.personalRecords.isFirstInMode,
            unlockedAchievements = current.result.newlyUnlockedAchievements,
            mapStyleUri = mapStyleUri
        )
        updateExportState(current.result.session.id, result)
        return result
    }

    suspend fun exportTripGpx(): Result<Intent> {
        val current = _tripSavedState.value as? TripSavedUiState.Ready
            ?: return Result.failure(IllegalStateException("Trip summary is not ready"))
        if (current.exportState is ExportState.Exporting) {
            return Result.failure(IllegalStateException("Export already in progress"))
        }
        _tripSavedState.value = current.copy(exportState = ExportState.Exporting)
        val result = tripExportUseCase.exportGpx(
            session = current.result.session,
            trackPoints = current.result.trackPoints
        )
        updateExportState(current.result.session.id, result)
        return result
    }

    suspend fun exportSummaryCardForSession(
        session: RideSessionEntity,
        trackPoints: List<TrackPointEntity>,
        isLight: Boolean,
        mapStyleUri: String = if (isLight) com.mapbox.maps.Style.LIGHT else com.mapbox.maps.Style.DARK
    ): Result<Intent> {
        val title = session.title?.takeIf { it.isNotBlank() }
            ?: com.example.aste.utils.TripSummaryTitleGenerator.generateDefaultTitle(
                transportMode = session.transportMode,
                startTimeMillis = session.startTimeMillis
            )
        return tripExportUseCase.exportSummaryCardPng(
            session = session,
            title = title,
            isLight = isLight,
            prCount = if (session.isPersonalRecord) 1 else 0,
            achievementCount = 0,
            trackPoints = trackPoints,
            currentStreakDays = 0,
            longestStreakDays = 0,
            isFirstInMode = false,
            unlockedAchievements = emptyList(),
            mapStyleUri = mapStyleUri
        )
    }

    private fun updateExportState(sessionId: Long, result: Result<Intent>) {
        val latest = _tripSavedState.value as? TripSavedUiState.Ready ?: return
        if (latest.result.session.id != sessionId) return
        _tripSavedState.value = latest.copy(
            exportState = result.exceptionOrNull()?.let {
                ExportState.Error(it.message ?: "Export failed. Please try again.")
            } ?: ExportState.Idle
        )
    }

    fun dismissTripSaved() {
        _tripSavedState.value = TripSavedUiState.Hidden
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
        private const val KEY_SELECTED_BIKE_ID = "selected_bike_vehicle_id"
        private const val KEY_SELECTED_CAR_ID = "selected_car_vehicle_id"
        private const val KEY_ACTIVE_RECORDING_VEHICLE_ID = "active_recording_vehicle_id"
        private const val UNSET_VEHICLE_ID = -1L
        private const val DEFAULT_PROFILE_NAME = "Athlete"
        private const val DEFAULT_WEEKLY_GOAL_KM = 25.0
    }
}