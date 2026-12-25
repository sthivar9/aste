package com.example.aste.ui.screens.home

import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripStatsCalculator
import kotlin.math.abs

enum class HeadingSource {
    TRAVEL_GPS,
    TRAVEL_DISPLACEMENT,
    COMPASS,
    HOLD_LAST
}

data class HeadingSample(
    val latitude: Double,
    val longitude: Double,
    val speedMps: Float?,
    val gpsBearingDegrees: Double?,
    val gpsBearingAccuracyDegrees: Float?,
    val horizontalAccuracyMeters: Float?,
    val timestampMillis: Long
)

data class HeadingResolverState(
    val anchorLat: Double? = null,
    val anchorLon: Double? = null,
    val lastTravelBearingDegrees: Double? = null,
    val lastTravelTimestampMillis: Long = 0L,
    val lastOutputBearingDegrees: Double = 0.0,
    val isLockedToTravel: Boolean = false,
    val hasOutputBearing: Boolean = false
)

data class ResolvedHeading(
    val degrees: Double,
    val source: HeadingSource,
    val nextState: HeadingResolverState
)

object HeadingThresholds {
    const val TRAVEL_ENTER_SPEED_MPS = 1.2f          // ~4.3 km/h
    const val TRAVEL_EXIT_SPEED_MPS = 0.6f           // ~2.2 km/h
    const val TRAVEL_HOLD_TIMEOUT_MS = 4_000L
    const val DEFAULT_GPS_INTERVAL_MS = 10_000L
    const val TRAVEL_SAMPLE_FRESHNESS_GRACE_MS = 5_000L
    const val DEFAULT_MAX_TRAVEL_SAMPLE_AGE_MS = DEFAULT_GPS_INTERVAL_MS + TRAVEL_SAMPLE_FRESHNESS_GRACE_MS
    const val MAX_TRAVEL_SAMPLE_AGE_CAP_MS = 45_000L
    const val MAX_GPS_BEARING_ACCURACY_DEG = 35f
    const val MIN_DISPLACEMENT_METERS = 5.0
    const val MAX_DISPLACEMENT_HORIZ_ACCURACY_M = 20f
    const val TRAVEL_SMOOTH_ALPHA = 0.35
    const val COMPASS_SMOOTH_ALPHA = 0.20
    const val TRAVEL_DEADBAND_DEG = 1.0
    const val COMPASS_DEADBAND_DEG = 2.5

    fun maxTravelSampleAgeMsForInterval(expectedIntervalMs: Long): Long =
        (expectedIntervalMs.coerceAtLeast(0L) + TRAVEL_SAMPLE_FRESHNESS_GRACE_MS)
            .coerceIn(TRAVEL_HOLD_TIMEOUT_MS, MAX_TRAVEL_SAMPLE_AGE_CAP_MS)
}

/**
 * Stateful wrapper around [resolveCameraHeading] for composition inside [HomeMapCameraController].
 */
internal class HeadingResolver(
    var state: HeadingResolverState = HeadingResolverState(),
    var maxTravelSampleAgeMs: Long = HeadingThresholds.DEFAULT_MAX_TRAVEL_SAMPLE_AGE_MS
) {
    fun resolve(
        sample: HeadingSample?,
        compassBearingDegrees: Double?,
        isCompassReliable: Boolean,
        nowMillis: Long = sample?.timestampMillis ?: 0L
    ): ResolvedHeading = resolveCameraHeading(
        sample = sample,
        compassBearingDegrees = compassBearingDegrees,
        isCompassReliable = isCompassReliable,
        state = state,
        nowMillis = nowMillis,
        maxTravelSampleAgeMs = maxTravelSampleAgeMs
    )

    fun resetStationaryCompass() {
        state = resetStationaryCompassBearing(state)
    }
}

/**
 * Clears `hasOutputBearing` when not locked to travel so re-entering Follow-Heading
 * after North-Up or manual rotation snaps smoothly to the first fresh compass reading
 * instead of creeping at compass EMA alpha from a stale heading.
 */
internal fun resetStationaryCompassBearing(state: HeadingResolverState): HeadingResolverState =
    if (!state.isLockedToTravel) state.copy(hasOutputBearing = false) else state

/**
 * Pure priority engine choosing camera orientation:
 * 1. GPS travel course when moving reliably (with hysteresis hold across brief stops)
 * 2. Displacement bearing from recent GPS anchor when course is absent/inaccurate
 * 3. True-north device compass when stationary and sensor is reliable
 * 4. Hold last valid heading (never snaps back to 0°)
 */
fun resolveCameraHeading(
    sample: HeadingSample?,
    compassBearingDegrees: Double?,
    isCompassReliable: Boolean,
    state: HeadingResolverState,
    nowMillis: Long = sample?.timestampMillis ?: 0L,
    maxTravelSampleAgeMs: Long = HeadingThresholds.DEFAULT_MAX_TRAVEL_SAMPLE_AGE_MS
): ResolvedHeading {
    val hasValidCoords = sample != null && sample.latitude.isFinite() && sample.longitude.isFinite()
    val anchorLat = state.anchorLat ?: if (hasValidCoords) sample!!.latitude else null
    val anchorLon = state.anchorLon ?: if (hasValidCoords) sample!!.longitude else null

    if (sample != null && hasValidCoords) {
        val sampleAgeMs = nowMillis - sample.timestampMillis
        val sampleIsFresh = sampleAgeMs < maxTravelSampleAgeMs
        val speed = sample.speedMps
        val speedAllowsTravel = speed != null && (
            speed >= HeadingThresholds.TRAVEL_ENTER_SPEED_MPS ||
                (state.isLockedToTravel && speed >= HeadingThresholds.TRAVEL_EXIT_SPEED_MPS)
            )
        val hasUsableGpsBearing = sample.gpsBearingDegrees != null &&
            sample.gpsBearingDegrees.isFinite() &&
            (sample.gpsBearingAccuracyDegrees == null ||
                (sample.gpsBearingAccuracyDegrees >= 0f &&
                    sample.gpsBearingAccuracyDegrees <= HeadingThresholds.MAX_GPS_BEARING_ACCURACY_DEG))

        if (sampleIsFresh && speedAllowsTravel && hasUsableGpsBearing) {
            // Do not re-apply EMA smoothing when periodic compass ticks re-evaluate the same GPS fix.
            if (state.isLockedToTravel &&
                state.hasOutputBearing &&
                sample.timestampMillis == state.lastTravelTimestampMillis
            ) {
                return ResolvedHeading(
                    degrees = state.lastOutputBearingDegrees,
                    source = HeadingSource.TRAVEL_GPS,
                    nextState = state
                )
            }
            val raw = normalizeHeadingDegrees(sample.gpsBearingDegrees!!)
            val nextDeg = smoothWithDeadband(
                current = state.lastOutputBearingDegrees,
                target = raw,
                hasCurrent = state.hasOutputBearing,
                alpha = HeadingThresholds.TRAVEL_SMOOTH_ALPHA,
                deadbandDeg = HeadingThresholds.TRAVEL_DEADBAND_DEG
            )
            return ResolvedHeading(
                degrees = nextDeg,
                source = HeadingSource.TRAVEL_GPS,
                nextState = state.copy(
                    anchorLat = sample.latitude,
                    anchorLon = sample.longitude,
                    lastTravelBearingDegrees = nextDeg,
                    lastTravelTimestampMillis = sample.timestampMillis,
                    lastOutputBearingDegrees = nextDeg,
                    isLockedToTravel = true,
                    hasOutputBearing = true
                )
            )
        }

        val horizOk = sample.horizontalAccuracyMeters == null ||
            sample.horizontalAccuracyMeters <= HeadingThresholds.MAX_DISPLACEMENT_HORIZ_ACCURACY_M
        val speedAllowsDisplacement = speed == null ||
            speed >= HeadingThresholds.TRAVEL_ENTER_SPEED_MPS ||
            (state.isLockedToTravel && speed >= HeadingThresholds.TRAVEL_EXIT_SPEED_MPS)

        if (sampleIsFresh && horizOk && speedAllowsDisplacement && state.anchorLat != null && state.anchorLon != null) {
            val dist = TripStatsCalculator.haversineDistanceMeters(
                state.anchorLat, state.anchorLon,
                sample.latitude, sample.longitude
            )
            if (dist >= HeadingThresholds.MIN_DISPLACEMENT_METERS) {
                val raw = TripAnalytics.computeBearingDegrees(
                    state.anchorLat, state.anchorLon,
                    sample.latitude, sample.longitude
                )
                val nextDeg = smoothWithDeadband(
                    current = state.lastOutputBearingDegrees,
                    target = raw,
                    hasCurrent = state.hasOutputBearing,
                    alpha = HeadingThresholds.TRAVEL_SMOOTH_ALPHA,
                    deadbandDeg = HeadingThresholds.TRAVEL_DEADBAND_DEG
                )
                return ResolvedHeading(
                    degrees = nextDeg,
                    source = HeadingSource.TRAVEL_DISPLACEMENT,
                    nextState = state.copy(
                        anchorLat = sample.latitude,
                        anchorLon = sample.longitude,
                        lastTravelBearingDegrees = nextDeg,
                        lastTravelTimestampMillis = sample.timestampMillis,
                        lastOutputBearingDegrees = nextDeg,
                        isLockedToTravel = true,
                        hasOutputBearing = true
                    )
                )
            }
            // Same fresh moving fix re-evaluated by a compass tick after anchor already advanced to it.
            if (state.isLockedToTravel &&
                state.hasOutputBearing &&
                speedAllowsTravel &&
                sample.timestampMillis == state.lastTravelTimestampMillis
            ) {
                return ResolvedHeading(
                    degrees = state.lastOutputBearingDegrees,
                    source = HeadingSource.TRAVEL_DISPLACEMENT,
                    nextState = state
                )
            }
        }
    }

    // Brief hysteresis hold across traffic stops so the camera doesn't spin immediately on pause.
    if (state.isLockedToTravel &&
        (nowMillis - state.lastTravelTimestampMillis) < HeadingThresholds.TRAVEL_HOLD_TIMEOUT_MS
    ) {
        val held = state.lastTravelBearingDegrees ?: state.lastOutputBearingDegrees
        return ResolvedHeading(
            degrees = held,
            source = HeadingSource.HOLD_LAST,
            nextState = state.copy(
                anchorLat = anchorLat,
                anchorLon = anchorLon,
                lastOutputBearingDegrees = held,
                hasOutputBearing = true
            )
        )
    }

    if (compassBearingDegrees != null && compassBearingDegrees.isFinite() && isCompassReliable) {
        val raw = normalizeHeadingDegrees(compassBearingDegrees)
        val nextDeg = smoothWithDeadband(
            current = state.lastOutputBearingDegrees,
            target = raw,
            hasCurrent = state.hasOutputBearing,
            alpha = HeadingThresholds.COMPASS_SMOOTH_ALPHA,
            deadbandDeg = HeadingThresholds.COMPASS_DEADBAND_DEG
        )
        return ResolvedHeading(
            degrees = nextDeg,
            source = HeadingSource.COMPASS,
            nextState = state.copy(
                anchorLat = anchorLat,
                anchorLon = anchorLon,
                lastOutputBearingDegrees = nextDeg,
                isLockedToTravel = false,
                hasOutputBearing = true
            )
        )
    }

    return ResolvedHeading(
        degrees = state.lastOutputBearingDegrees,
        source = HeadingSource.HOLD_LAST,
        nextState = state.copy(
            anchorLat = anchorLat,
            anchorLon = anchorLon,
            isLockedToTravel = false
        )
    )
}

private fun smoothWithDeadband(
    current: Double,
    target: Double,
    hasCurrent: Boolean,
    alpha: Double,
    deadbandDeg: Double
): Double {
    if (!hasCurrent) return normalizeHeadingDegrees(target)
    val delta = abs(TripAnalytics.shortestAngleDeltaDegrees(current, target))
    if (delta < deadbandDeg) return current
    return TripAnalytics.smoothBearingDegrees(current = current, target = target, alpha = alpha)
}

private fun normalizeHeadingDegrees(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

/**
 * Resolves the timestamp of a GPS fix in elapsedRealtime millis so stale fixes
 * re-submitted during compass ticks cannot refresh the travel hold timeout.
 */
internal fun resolveHeadingSampleTimestampMillis(
    fixElapsedRealtimeNanos: Long,
    fallbackNowMillis: Long
): Long {
    val fixMs = fixElapsedRealtimeNanos / 1_000_000L
    return if (fixMs > 0L) fixMs else fallbackNowMillis
}

internal fun isNearNorth(bearingDegrees: Double, thresholdDegrees: Double = 1.0): Boolean =
    abs(TripAnalytics.shortestAngleDeltaDegrees(bearingDegrees, 0.0)) <= thresholdDegrees

internal fun shouldClearAwaitingInitialCompass(
    source: HeadingSource,
    isInitialCompassFromHoldLast: Boolean
): Boolean = isInitialCompassFromHoldLast ||
    source == HeadingSource.TRAVEL_GPS ||
    source == HeadingSource.TRAVEL_DISPLACEMENT
