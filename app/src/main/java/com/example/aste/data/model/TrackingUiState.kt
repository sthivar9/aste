package com.example.aste.data.model

import android.location.Location

enum class GpsPowerMode(val title: String, val intervalMs: Long, val description: String) {
    HIGH_ACCURACY("High ⚡", 2000L, "2s updates • High accuracy"),
    BALANCED("Balanced ⚖️", 10000L, "10s updates • Balanced battery"),
    BATTERY_SAVER("Saver 🔋", 30000L, "30s updates • Low battery usage")
}

data class TrackingUiState(
    val isTracking: Boolean = false,
    val isRecordingSession: Boolean = false,
    val recordingDurationSeconds: Long = 0L,
    val recordingDistanceMeters: Double = 0.0,
    val currentLocation: Location? = null,
    val altitudeMeters: Double? = null,
    val speedKmH: Int? = null,
    val isGpsAvailable: Boolean = true,
    val isNetworkAvailable: Boolean = true,
    val powerMode: GpsPowerMode = GpsPowerMode.HIGH_ACCURACY,
    val isPulsingPuckEnabled: Boolean = true
)
