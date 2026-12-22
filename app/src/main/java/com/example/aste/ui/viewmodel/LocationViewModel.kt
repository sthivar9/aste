package com.example.aste.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.repository.LocationRepository
import com.example.aste.service.LocationTrackingService
import com.example.aste.utils.NetworkObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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

    init {
        viewModelScope.launch {
            networkObserver.observe().collect { isOnline ->
                LocationRepository.updateNetworkAvailability(isOnline)
            }
        }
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
        if (uiState.value.isTracking) startTrackingService()
    }

    fun togglePulsingPuck(enabled: Boolean) {
        LocationRepository.setPulsingPuckEnabled(enabled)
    }

    fun startRecording(mode: String) {
        LocationRepository.startRecording(mode)
    }

    fun pauseRecording() {
        LocationRepository.pauseRecording()
    }

    fun resumeRecording() {
        LocationRepository.resumeRecording()
    }

    fun stopRecordingAndSave(onSaved: (Long) -> Unit = {}) {
        LocationRepository.stopRecordingAndSave(getApplication(), onSaved)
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

    companion object {
        private const val TAG = "LocationViewModel"
        private const val PROFILE_PREFS_NAME = "profile_prefs"
        private const val KEY_PROFILE_NAME = "display_name"
        private const val KEY_WEEKLY_GOAL_KM = "weekly_goal_km"
        private const val DEFAULT_PROFILE_NAME = "Athlete"
        private const val DEFAULT_WEEKLY_GOAL_KM = 25.0
    }
}
