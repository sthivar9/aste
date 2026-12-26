package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class ComputedTripStats(
    val endTimeMillis: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKmH: Double,
    val maxSpeedKmH: Double,
    val minElevationMeters: Double,
    val maxElevationMeters: Double,
    val elevationGainMeters: Double
)

data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val speedKmH: Double
)

object TripStatsCalculator {
    const val MAX_ACCURACY_METERS = 25f
    const val MIN_DISTANCE_DELTA_METERS = 2.0
    const val MIN_ELEVATION_GAIN_METERS = AltitudeFilter.MIN_FILTERED_ELEVATION_GAIN_METERS
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    /**
     * Pure-JVM Haversine distance between two WGS84 coordinates in meters.
     */
    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(rLat1) * cos(rLat2) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Computes average speed in km/h from distance (meters) and duration (seconds).
     * Returns 0.0 for zero/negative durations instead of falling back to max speed.
     */
    fun computeAverageSpeedKmH(distanceMeters: Double, durationSeconds: Long): Double {
        if (durationSeconds <= 0L || distanceMeters <= 0.0) return 0.0
        val distKm = distanceMeters / 1000.0
        val durationHours = durationSeconds / 3600.0
        return distKm / durationHours
    }

    /** Maximum plausible speed (km/h) per transport mode to reject GPS teleport/jump outliers. */
    fun maxPlausibleSpeedKmH(mode: String): Double = when (mode) {
        "Walk" -> 25.0
        "Bike" -> 200.0
        "Car" -> 220.0
        else -> 220.0
    }

    /**
     * Timestamp-aware movement plausibility check that rejects implausible GPS jumps
     * even when reported horizontal accuracy is <= [MAX_ACCURACY_METERS].
     */
    fun isPlausibleMovement(
        deltaDistanceMeters: Double,
        deltaTimeMillis: Long,
        reportedSpeedKmH: Double,
        mode: String
    ): Boolean {
        val maxSpeed = maxPlausibleSpeedKmH(mode)
        if (!deltaDistanceMeters.isFinite() || deltaDistanceMeters < 0.0) return false
        if (reportedSpeedKmH > maxSpeed) return false
        if (deltaTimeMillis <= 0L) return deltaDistanceMeters <= 10.0
        val impliedSpeedKmH = (deltaDistanceMeters / 1000.0) / (deltaTimeMillis / 3_600_000.0)
        return impliedSpeedKmH <= maxSpeed
    }

    /**
     * Recomputes trip statistics from persisted track points (used for crash recovery).
     * Rejects implausible GPS jumps and subtracts persisted paused duration when provided.
     */
    fun computeStatsFromPoints(
        points: List<TrackPointEntity>,
        startTimeMillis: Long,
        pausedDurationMillis: Long = 0L,
        isPaused: Boolean = false,
        pauseStartMillis: Long = 0L,
        transportMode: String = "Car"
    ): ComputedTripStats {
        if (points.isEmpty()) {
            return ComputedTripStats(
                endTimeMillis = startTimeMillis,
                durationSeconds = 0L,
                distanceMeters = 0.0,
                avgSpeedKmH = 0.0,
                maxSpeedKmH = 0.0,
                minElevationMeters = 0.0,
                maxElevationMeters = 0.0,
                elevationGainMeters = 0.0
            )
        }

        val sorted = points.sortedBy { it.timestampMillis }
        val maxModeSpeed = maxPlausibleSpeedKmH(transportMode)
        var totalDistance = 0.0
        var maxSpeed = 0.0
        var minAlt = Double.MAX_VALUE
        var maxAlt = -Double.MAX_VALUE
        var elevGain = 0.0
        var lastValidAlt: Double? = null

        val first = sorted.first()
        if (first.speedKmH in 0.0..maxModeSpeed && first.speedKmH > maxSpeed) {
            maxSpeed = first.speedKmH
        }
        if (first.altitudeMeters != 0.0) {
            minAlt = first.altitudeMeters
            maxAlt = first.altitudeMeters
            lastValidAlt = first.altitudeMeters
        }

        var lastPosPoint = first
        for (i in 1 until sorted.size) {
            val curr = sorted[i]
            val deltaDist = haversineDistanceMeters(
                lastPosPoint.latitude, lastPosPoint.longitude,
                curr.latitude, curr.longitude
            )
            val deltaTimeMs = curr.timestampMillis - lastPosPoint.timestampMillis
            if (!isPlausibleMovement(deltaDist, deltaTimeMs, curr.speedKmH, transportMode)) {
                continue
            }

            if (deltaDist >= MIN_DISTANCE_DELTA_METERS) {
                totalDistance += deltaDist
                lastPosPoint = curr
            }

            if (curr.speedKmH > maxSpeed) maxSpeed = curr.speedKmH

            if (curr.altitudeMeters != 0.0) {
                if (curr.altitudeMeters < minAlt) minAlt = curr.altitudeMeters
                if (curr.altitudeMeters > maxAlt) maxAlt = curr.altitudeMeters

                val baseline = lastValidAlt
                if (baseline == null) {
                    lastValidAlt = curr.altitudeMeters
                } else if (curr.altitudeMeters < baseline) {
                    lastValidAlt = curr.altitudeMeters
                } else if (curr.altitudeMeters - baseline >= MIN_ELEVATION_GAIN_METERS) {
                    elevGain += curr.altitudeMeters - baseline
                    lastValidAlt = curr.altitudeMeters
                }
            }
        }

        val endTimeMillis = sorted.last().timestampMillis.coerceAtLeast(startTimeMillis)
        val extraPause = if (isPaused && pauseStartMillis > 0L) {
            (endTimeMillis - pauseStartMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        val activeMillis = (endTimeMillis - startTimeMillis - pausedDurationMillis.coerceAtLeast(0L) - extraPause)
            .coerceAtLeast(0L)
        val durationSeconds = activeMillis / 1000L
        val avgSpeed = computeAverageSpeedKmH(totalDistance, durationSeconds)

        return ComputedTripStats(
            endTimeMillis = endTimeMillis,
            durationSeconds = durationSeconds,
            distanceMeters = totalDistance,
            avgSpeedKmH = avgSpeed,
            maxSpeedKmH = maxSpeed,
            minElevationMeters = if (minAlt != Double.MAX_VALUE) minAlt else 0.0,
            maxElevationMeters = if (maxAlt != -Double.MAX_VALUE) maxAlt else 0.0,
            elevationGainMeters = elevGain
        )
    }

    /**
     * Projects GPS track points onto a 2D canvas preserving geographic aspect ratio
     * via uniform scaling with cos(avgLatitude) longitude correction, centered in bounds.
     */
    fun projectRouteToCanvas(
        points: List<TrackPointEntity>,
        width: Float,
        height: Float,
        padding: Float
    ): List<ProjectedPoint> {
        if (points.isEmpty()) return emptyList()

        val drawWidth = (width - padding * 2f).coerceAtLeast(1f)
        val drawHeight = (height - padding * 2f).coerceAtLeast(1f)

        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLng = points.minOf { it.longitude }
        val maxLng = points.maxOf { it.longitude }

        val avgLatRad = Math.toRadians((minLat + maxLat) / 2.0)
        val cosLat = cos(avgLatRad).coerceAtLeast(0.01)

        val geoWidth = (maxLng - minLng) * cosLat
        val geoHeight = maxLat - minLat

        if (geoWidth == 0.0 && geoHeight == 0.0) {
            val centerX = width / 2f
            val centerY = height / 2f
            return points.map { ProjectedPoint(centerX, centerY, it.speedKmH) }
        }

        val scale = min(
            if (geoWidth > 0.0) drawWidth / geoWidth else Double.POSITIVE_INFINITY,
            if (geoHeight > 0.0) drawHeight / geoHeight else Double.POSITIVE_INFINITY
        ).toFloat()

        val contentWidth = (geoWidth * scale).toFloat()
        val contentHeight = (geoHeight * scale).toFloat()
        val offsetX = padding + (drawWidth - contentWidth) / 2f
        val offsetY = padding + (drawHeight - contentHeight) / 2f

        return points.map { point ->
            val x = offsetX + (((point.longitude - minLng) * cosLat) * scale).toFloat()
            val y = offsetY + ((maxLat - point.latitude) * scale).toFloat()
            ProjectedPoint(x, y, point.speedKmH)
        }
    }
}
