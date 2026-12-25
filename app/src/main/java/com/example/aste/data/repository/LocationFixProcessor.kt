package com.example.aste.data.repository

import android.location.Location
import android.os.Build
import com.example.aste.utils.AltitudeFilter
import com.example.aste.utils.TripStatsCalculator

/**
 * Result of validating and smoothing an incoming GPS fix.
 */
internal sealed interface FixValidationResult {
    data object RejectedDuplicate : FixValidationResult

    data class Accepted(
        val location: Location,
        val rawAltitudeMeters: Double?,
        val filteredAltitudeMeters: Double?,
        val speedKmH: Double,
        val accuracyMeters: Float?,
        val isAccurateForRecording: Boolean
    ) : FixValidationResult
}

/**
 * Performs monotonic timestamp/elapsed-realtime deduplication, altitude smoothing,
 * and horizontal accuracy gating for incoming [Location] fixes.
 */
internal class LocationFixProcessor(
    private val altitudeFilter: AltitudeFilter = AltitudeFilter()
) {
    private val lock = Any()
    private var lastAcceptedElapsedNanos: Long? = null
    private var lastAcceptedTimeMillis: Long? = null
    private var lastAcceptedLocation: Location? = null

    fun process(location: Location): FixValidationResult {
        val newElapsedNanos = location.elapsedRealtimeNanos.takeIf { it > 0L }
        val newTimeMillis = location.time.takeIf { it > 0L }

        val rawAlt = if (location.hasAltitude() && location.altitude != 0.0 && location.altitude.isFinite()) {
            location.altitude
        } else {
            null
        }
        val verticalAccuracy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasVerticalAccuracy()) {
            location.verticalAccuracyMeters
        } else {
            null
        }

        val filteredAlt = synchronized(lock) {
            val distFromLastAccepted = lastAcceptedLocation?.let { prev ->
                TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    location.latitude, location.longitude
                )
            }
            val accept = AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = lastAcceptedElapsedNanos,
                lastTimeMillis = lastAcceptedTimeMillis,
                newElapsedNanos = newElapsedNanos,
                newTimeMillis = newTimeMillis,
                distanceDeltaMeters = distFromLastAccepted
            )
            if (!accept) {
                return FixValidationResult.RejectedDuplicate
            }
            lastAcceptedElapsedNanos = newElapsedNanos
            lastAcceptedTimeMillis = newTimeMillis
            lastAcceptedLocation = location
            altitudeFilter.process(rawAlt, verticalAccuracy)
        }

        val speedKmH = if (location.hasSpeed() && location.speed > 0f) location.speed * 3.6 else 0.0
        val accuracy = if (location.hasAccuracy()) location.accuracy else null
        val isAccurate = accuracy == null || accuracy <= TripStatsCalculator.MAX_ACCURACY_METERS

        return FixValidationResult.Accepted(
            location = location,
            rawAltitudeMeters = rawAlt,
            filteredAltitudeMeters = filteredAlt,
            speedKmH = speedKmH,
            accuracyMeters = accuracy,
            isAccurateForRecording = isAccurate
        )
    }

    fun resetAltitudeFilter() {
        synchronized(lock) {
            altitudeFilter.reset()
        }
    }

    fun lastAcceptedLocationAndAltitude(): Pair<Location?, Double?> = synchronized(lock) {
        lastAcceptedLocation to altitudeFilter.currentFilteredAltitude()
    }
}
