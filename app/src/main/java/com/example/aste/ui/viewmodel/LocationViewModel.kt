package com.example.aste.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.repository.LocationRepository
import com.example.aste.service.LocationTrackingService
import com.example.aste.utils.NetworkObserver
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LocationViewModel(application: Application) : AndroidViewModel(application) {

    /** Live tracking state (location, speed, altitude, GPS/network flags, recording). */
    val uiState: StateFlow<TrackingUiState> = LocationRepository.uiState

    /** All saved trips — always in sync with Room via the Repository's live StateFlow. */
    val sessions: StateFlow<List<RideSessionEntity>> = LocationRepository.sessions

    private val networkObserver = NetworkObserver(application)

    init {
        // DB was already initialised in AsteApplication.onCreate — just start network observation.
        viewModelScope.launch {
            networkObserver.observe().collect { isOnline ->
                LocationRepository.updateNetworkAvailability(isOnline)
            }
        }
    }

    fun setGpsPowerMode(powerMode: GpsPowerMode) {
        LocationRepository.updatePowerMode(powerMode)
        if (uiState.value.isTracking) startTrackingService()
    }

    fun togglePulsingPuck(enabled: Boolean) {
        LocationRepository.setPulsingPuckEnabled(enabled)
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
            e.printStackTrace()
        }
    }

    fun stopTrackingService() {
        try {
            val intent = Intent(getApplication(), LocationTrackingService::class.java).apply {
                action = LocationTrackingService.ACTION_STOP
            }
            getApplication<Application>().startService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
