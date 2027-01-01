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
 * Performs monotonic timestamp/elapsed-realtime deduplication, MSL altitude extraction (API 34+),
 * vertical-speed & accuracy-gated altitude smoothing, and horizontal accuracy gating.
 */
internal class LocationFixProcessor(
    private val altitudeFilter: AltitudeFilter = AltitudeFilter()
) {
    private val lock = Any()
    private var lastAcceptedElapsedNanos: Long? = null
    private var lastAcceptedTimeMillis: Long? = null
    private var lastAcceptedLocation: Location? = null

    fun process(
        location: Location,
        transportMode: String = "Walk",
        baroRelativeDeltaMeters: Double? = null
    ): FixValidationResult {
        val newElapsedNanos = location.elapsedRealtimeNanos.takeIf { it > 0L }
        val newTimeMillis = location.time.takeIf { it > 0L }
        val speedMps = extractReliableSpeedMps(location)
        val (rawAlt, verticalAccuracy) = extractPreferredAltitude(location)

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
            altitudeFilter.process(
                rawAltitudeMeters = rawAlt,
                verticalAccuracyMeters = verticalAccuracy,
                // Prefer monotonic elapsed clock so network time syncs never break deltaSeconds
                timestampMillis = (newElapsedNanos?.div(1_000_000L)) ?: newTimeMillis,
                transportMode = transportMode,
                baroRelativeDeltaMeters = baroRelativeDeltaMeters,
                horizontalSpeedMps = speedMps
            )
        }

        val speedKmH = if (speedMps != null && speedMps > 0.0) speedMps * 3.6 else 0.0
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

    /**
     * Extracts hardware Doppler speed (m/s), guarding against non-finite values and
     * severely degraded speed accuracy on API 26+.
     */
    private fun extractReliableSpeedMps(location: Location): Double? {
        if (!location.hasSpeed()) return null
        val speed = location.speed.toDouble()
        if (!speed.isFinite() || speed < 0.0) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasSpeedAccuracy()) {
            val speedAcc = location.speedAccuracyMetersPerSecond
            if (speedAcc.isFinite() && speedAcc > MAX_SPEED_ACCURACY_MPS) {
                return null
            }
        }
        return speed
    }

    /**
     * Prefers Mean Sea Level (MSL) altitude on API 34+ when available, falling back to WGS84
     * ellipsoid altitude on older Android versions.
     */
    private fun extractPreferredAltitude(location: Location): Pair<Double?, Float?> {
        val mslAlt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            location.hasMslAltitude()
        ) {
            location.mslAltitudeMeters.takeIf { it.isFinite() && it != 0.0 }
        } else {
            null
        }
        val mslAcc = if (mslAlt != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            location.hasMslAltitudeAccuracy()
        ) {
            location.mslAltitudeAccuracyMeters
        } else {
            null
        }
        if (mslAlt != null) {
            return mslAlt to mslAcc
        }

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
        return rawAlt to verticalAccuracy
    }

    fun resetAltitudeFilter() {
        synchronized(lock) {
            altitudeFilter.reset()
        }
    }

    fun lastAcceptedLocationAndAltitude(): Pair<Location?, Double?> = synchronized(lock) {
        lastAcceptedLocation to altitudeFilter.currentFilteredAltitude()
    }

    companion object {
        private const val MAX_SPEED_ACCURACY_MPS = 5.0f
    }
}