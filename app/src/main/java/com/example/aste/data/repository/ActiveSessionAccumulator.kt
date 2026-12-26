package com.example.aste.data.repository

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.AltitudeFilter
import com.example.aste.utils.TripStatsCalculator

/**
 * Immutable summary returned when a recording session finishes.
 */
internal data class SessionSnapshot(
    val sessionId: Long,
    val transportMode: String,
    val startTimeMillis: Long,
    val activeDurationSeconds: Long,
    val totalDistanceMeters: Double,
    val maxSpeedKmH: Double,
    val minElevationMeters: Double,
    val maxElevationMeters: Double,
    val elevationGainMeters: Double
)

/**
 * Result of attempting to record an accurate GPS sample into [ActiveSessionAccumulator].
 */
internal data class RecordedSampleResult(
    val trackPoint: TrackPointEntity,
    val totalDistanceMeters: Double,
    val activeDurationSeconds: Long,
    val liveRoutePoints: List<Pair<Double, Double>>
)

/**
 * Pure-JVM stateful accumulator for an active trip recording session.
 * All mutable fields are guarded by an internal lock for safe concurrent reads/writes.
 */
internal class ActiveSessionAccumulator(
    private val maxLiveRoutePoints: Int = DEFAULT_MAX_LIVE_ROUTE_POINTS
) {
    private val lock = Any()

    private var isRecording = false
    private var isPaused = false
    private var pauseStartMillis = 0L
    private var pausedDurationMillis = 0L
    private var currentSessionId = 0L
    private var transportMode = "Walk"
    private var sessionStartTimeMillis = 0L

    private var lastLat = 0.0
    private var lastLng = 0.0
    private var hasLastRecordedPoint = false
    private var lastRecordedTimeMillis: Long? = null
    private var lastValidAltitudeMeters: Double? = null

    private var totalDistanceMeters = 0.0
    private var maxSpeedKmH = 0.0
    private var minElevationMeters = Double.MAX_VALUE
    private var maxElevationMeters = -Double.MAX_VALUE
    private var elevationGainMeters = 0.0

    private val liveRouteBuffer = mutableListOf<Pair<Double, Double>>()

    fun isRecording(): Boolean = synchronized(lock) { isRecording }

    fun begin(sessionId: Long, mode: String, startTimeMillis: Long) {
        synchronized(lock) {
            isRecording = true
            isPaused = false
            pauseStartMillis = 0L
            pausedDurationMillis = 0L
            currentSessionId = sessionId
            transportMode = mode
            sessionStartTimeMillis = startTimeMillis
            hasLastRecordedPoint = false
            lastRecordedTimeMillis = null
            lastValidAltitudeMeters = null
            totalDistanceMeters = 0.0
            maxSpeedKmH = 0.0
            minElevationMeters = Double.MAX_VALUE
            maxElevationMeters = -Double.MAX_VALUE
            elevationGainMeters = 0.0
            liveRouteBuffer.clear()
        }
    }

    /**
     * Pauses the active session. Returns [PendingSessionRecord] if state changed, or `null` otherwise.
     */
    fun pause(nowMillis: Long): PendingSessionRecord? = synchronized(lock) {
        if (!isRecording || isPaused) return null
        isPaused = true
        pauseStartMillis = nowMillis
        PendingSessionRecord(
            sessionId = currentSessionId,
            pausedDurationMillis = pausedDurationMillis,
            isPaused = true,
            pauseStartMillis = nowMillis
        )
    }

    /**
     * Resumes a paused session and resets distance/elevation baselines so movement during pause is ignored.
     * Returns `(PendingSessionRecord, sessionStartTimeMillis)` if state changed, or `null` otherwise.
     */
    fun resume(nowMillis: Long): Pair<PendingSessionRecord, Long>? = synchronized(lock) {
        if (!isRecording || !isPaused) return null
        if (pauseStartMillis > 0L) {
            pausedDurationMillis += (nowMillis - pauseStartMillis).coerceAtLeast(0L)
        }
        pauseStartMillis = 0L
        isPaused = false
        hasLastRecordedPoint = false
        lastRecordedTimeMillis = null
        lastValidAltitudeMeters = null
        PendingSessionRecord(
            sessionId = currentSessionId,
            pausedDurationMillis = pausedDurationMillis,
            isPaused = false,
            pauseStartMillis = 0L
        ) to sessionStartTimeMillis
    }

    /**
     * Returns active elapsed seconds if the session matching [expectedStartTimeMillis] is still running,
     * or `null` if it stopped/paused/was replaced.
     */
    fun activeElapsedSecondsIfRunning(expectedStartTimeMillis: Long, nowMillis: Long): Long? =
        synchronized(lock) {
            if (!isRecording || isPaused || sessionStartTimeMillis != expectedStartTimeMillis) {
                return null
            }
            computeActiveElapsedSeconds(
                nowMillis = nowMillis,
                startTimeMillis = sessionStartTimeMillis,
                pausedDurationMillis = pausedDurationMillis,
                isPaused = false,
                pauseStartMillis = 0L
            )
        }

    /**
     * Validates movement plausibility and accumulates distance, speed, elevation, live trail, and track point.
     * Returns `null` if not actively recording or if the sample is rejected as an outlier.
     */
    fun recordSample(
        latitude: Double,
        longitude: Double,
        speedKmH: Double,
        rawAltitudeMeters: Double?,
        filteredAltitudeMeters: Double?,
        nowMillis: Long,
        onOutlierRejected: ((String) -> Unit)? = null
    ): RecordedSampleResult? = synchronized(lock) {
        if (!isRecording || isPaused) return null

        if (!hasLastRecordedPoint) {
            if (speedKmH > TripStatsCalculator.maxPlausibleSpeedKmH(transportMode)) {
                onOutlierRejected?.invoke(
                    "Rejected implausible initial speed spike: %.1f km/h ($transportMode)".format(speedKmH)
                )
                return null
            }
            lastLat = latitude
            lastLng = longitude
            hasLastRecordedPoint = true
            lastRecordedTimeMillis = nowMillis
            appendLivePoint(latitude, longitude)
        } else {
            val deltaDist = TripStatsCalculator.haversineDistanceMeters(
                lastLat, lastLng,
                latitude, longitude
            )
            val deltaTimeMs = nowMillis - (lastRecordedTimeMillis ?: nowMillis)
            if (!TripStatsCalculator.isPlausibleMovement(deltaDist, deltaTimeMs, speedKmH, transportMode)) {
                onOutlierRejected?.invoke(
                    "Rejected GPS outlier jump ($transportMode): %.1fm in ${deltaTimeMs}ms (reported %.1f km/h)"
                        .format(deltaDist, speedKmH)
                )
                return null
            }
            if (deltaDist >= TripStatsCalculator.MIN_DISTANCE_DELTA_METERS) {
                totalDistanceMeters += deltaDist
                lastLat = latitude
                lastLng = longitude
                lastRecordedTimeMillis = nowMillis
                appendLivePoint(latitude, longitude)
            }
        }

        if (speedKmH > maxSpeedKmH) maxSpeedKmH = speedKmH

        if (filteredAltitudeMeters != null) {
            if (filteredAltitudeMeters < minElevationMeters) minElevationMeters = filteredAltitudeMeters
            if (filteredAltitudeMeters > maxElevationMeters) maxElevationMeters = filteredAltitudeMeters

            val baseline = lastValidAltitudeMeters
            if (baseline == null || filteredAltitudeMeters < baseline) {
                lastValidAltitudeMeters = filteredAltitudeMeters
            } else if (filteredAltitudeMeters - baseline >= AltitudeFilter.MIN_FILTERED_ELEVATION_GAIN_METERS) {
                elevationGainMeters += filteredAltitudeMeters - baseline
                lastValidAltitudeMeters = filteredAltitudeMeters
            }
        }

        val trackPoint = TrackPointEntity(
            sessionId = currentSessionId,
            timestampMillis = nowMillis,
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = filteredAltitudeMeters ?: 0.0,
            speedKmH = speedKmH,
            rawAltitudeMeters = rawAltitudeMeters
        )

        val activeElapsed = computeActiveElapsedSeconds(
            nowMillis = nowMillis,
            startTimeMillis = sessionStartTimeMillis,
            pausedDurationMillis = pausedDurationMillis,
            isPaused = false,
            pauseStartMillis = 0L
        )

        RecordedSampleResult(
            trackPoint = trackPoint,
            totalDistanceMeters = totalDistanceMeters,
            activeDurationSeconds = activeElapsed,
            liveRoutePoints = liveRouteBuffer.toList()
        )
    }

    /**
     * Ends the active recording session and returns its final [SessionSnapshot], or `null` if idle.
     */
    fun finish(endMillis: Long): SessionSnapshot? = synchronized(lock) {
        if (!isRecording) return null
        val activeDuration = computeActiveElapsedSeconds(
            nowMillis = endMillis,
            startTimeMillis = sessionStartTimeMillis,
            pausedDurationMillis = pausedDurationMillis,
            isPaused = isPaused,
            pauseStartMillis = pauseStartMillis
        )
        isRecording = false
        isPaused = false
        pauseStartMillis = 0L
        pausedDurationMillis = 0L
        liveRouteBuffer.clear()
        SessionSnapshot(
            sessionId = currentSessionId,
            transportMode = transportMode,
            startTimeMillis = sessionStartTimeMillis,
            activeDurationSeconds = activeDuration,
            totalDistanceMeters = totalDistanceMeters,
            maxSpeedKmH = maxSpeedKmH,
            minElevationMeters = minElevationMeters,
            maxElevationMeters = maxElevationMeters,
            elevationGainMeters = elevationGainMeters
        )
    }

    /**
     * Appends a point to the live trail and decimates every other point when exceeding [maxLiveRoutePoints],
     * always retaining the final point so the active trip tip stays anchored.
     */
    private fun appendLivePoint(lat: Double, lng: Double) {
        liveRouteBuffer.add(lat to lng)
        if (liveRouteBuffer.size > maxLiveRoutePoints) {
            val size = liveRouteBuffer.size
            val last = liveRouteBuffer[size - 1]
            val thinned = ArrayList<Pair<Double, Double>>((size + 1) / 2 + 1)
            var index = 0
            while (index < size) {
                thinned.add(liveRouteBuffer[index])
                index += 2
            }
            if (thinned.lastOrNull() != last) thinned.add(last)
            liveRouteBuffer.clear()
            liveRouteBuffer.addAll(thinned)
        }
    }

    companion object {
        const val DEFAULT_MAX_LIVE_ROUTE_POINTS = 500

        /**
         * Pure helper computing active (non-paused) elapsed seconds for a recording session.
         */
        fun computeActiveElapsedSeconds(
            nowMillis: Long,
            startTimeMillis: Long,
            pausedDurationMillis: Long,
            isPaused: Boolean,
            pauseStartMillis: Long
        ): Long {
            val currentPause = if (isPaused && pauseStartMillis > 0L) {
                (nowMillis - pauseStartMillis).coerceAtLeast(0L)
            } else {
                0L
            }
            val activeMillis = (nowMillis - startTimeMillis - pausedDurationMillis - currentPause)
                .coerceAtLeast(0L)
            return activeMillis / 1000L
        }
    }
}
