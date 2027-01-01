package com.example.aste.utils

import kotlin.math.abs

/**
 * Stateful hysteresis tracker for elevation gain (climb) calculation.
 *
 * Only accumulates climb when the altitude rises at least [thresholdMeters] above the current
 * anchor, and resets the anchor downward when descending by at least [thresholdMeters].
 * Prevents flat trips from accumulating fake climb from tiny GPS or barometric fluctuations.
 */
class ElevationGainTracker(
    private val thresholdMeters: Double = AltitudeFilter.MIN_FILTERED_ELEVATION_GAIN_METERS
) {
    private var lastElevationAnchor: Double? = null
    var totalGainMeters: Double = 0.0
        private set

    fun add(altitudeMeters: Double) {
        if (!altitudeMeters.isFinite() || altitudeMeters == 0.0) return
        val anchor = lastElevationAnchor
        if (anchor == null) {
            lastElevationAnchor = altitudeMeters
            return
        }
        val delta = altitudeMeters - anchor
        when {
            delta >= thresholdMeters -> {
                totalGainMeters += delta
                lastElevationAnchor = altitudeMeters
            }
            -delta >= thresholdMeters -> {
                lastElevationAnchor = altitudeMeters
            }
        }
    }

    /** Clears the current anchor while keeping accumulated climb (e.g., on pause/resume). */
    fun clearAnchor() {
        lastElevationAnchor = null
    }

    fun reset() {
        lastElevationAnchor = null
        totalGainMeters = 0.0
    }
}

/**
 * Shared pure-JVM helper calculating cumulative elevation gain (climb) with hysteresis.
 * Used identically by both live trip recording and post-trip DEM recalculation.
 */
fun calculateElevationGain(
    altitudes: List<Double>,
    thresholdMeters: Double = AltitudeFilter.MIN_FILTERED_ELEVATION_GAIN_METERS
): Double {
    val tracker = ElevationGainTracker(thresholdMeters = thresholdMeters)
    for (alt in altitudes) {
        tracker.add(alt)
    }
    return tracker.totalGainMeters
}

/**
 * Pure-JVM stateful altitude quality filter and spike smoother.
 *
 * Pipeline stages:
 * 1. Validity & accuracy gate (rejects null/non-finite/0.0 sentinel and vertical accuracy > 20m).
 * 2. Vertical cliff rejection (only rejects jumps > 6m that also exceed speed-scaled vertical rate).
 * 3. Sliding median filter (window of 5) to suppress sudden spikes/drops.
 * 4. Optional barometer delta fusion when `Sensor.TYPE_PRESSURE` data is supplied.
 * 5. Accuracy-weighted Exponential Moving Average (EMA) smoothing.
 */
class AltitudeFilter(
    private val windowSize: Int = DEFAULT_WINDOW_SIZE,
    private val maxVerticalAccuracyMeters: Float = MAX_VERTICAL_ACCURACY_METERS,
    private val emaAlpha: Double? = DEFAULT_EMA_ALPHA
) {
    private val window = ArrayDeque<Double>(windowSize)
    private var smoothedValue: Double? = null
    private var lastAcceptedRawAltitude: Double? = null
    private var lastAcceptedTimestampMillis: Long? = null
    private var consecutiveVerticalOutliers = 0

    /**
     * Backwards-compatible overload without timestamps or barometer fusion.
     */
    fun process(rawAltitudeMeters: Double?, verticalAccuracyMeters: Float?): Double? =
        process(
            rawAltitudeMeters = rawAltitudeMeters,
            verticalAccuracyMeters = verticalAccuracyMeters,
            timestampMillis = null,
            transportMode = "Walk",
            baroRelativeDeltaMeters = null,
            horizontalSpeedMps = null
        )

    /**
     * Feeds a raw (preferring MSL on API 34+) altitude sample and returns the filtered altitude,
     * holding the last valid smoothed altitude whenever a noisy/outlier reading is rejected.
     */
    fun process(
        rawAltitudeMeters: Double?,
        verticalAccuracyMeters: Float?,
        timestampMillis: Long? = null,
        transportMode: String = "Walk",
        baroRelativeDeltaMeters: Double? = null,
        horizontalSpeedMps: Double? = null
    ): Double? {
        if (!isReliableAltitude(rawAltitudeMeters, verticalAccuracyMeters, maxVerticalAccuracyMeters)) {
            return smoothedValue
        }

        val alt = rawAltitudeMeters!!

        // Vertical cliff rejection: allow normal 1 Hz GPS jitter (<= 6m) to flow into the median
        // filter instead of holding flat lines; only reject genuine satellite-switch cliffs.
        val prevAlt = lastAcceptedRawAltitude
        val prevTime = lastAcceptedTimestampMillis
        if (prevAlt != null && prevTime != null && timestampMillis != null && timestampMillis > prevTime) {
            val deltaAlt = abs(alt - prevAlt)
            val deltaSeconds = ((timestampMillis - prevTime) / 1000.0).coerceAtLeast(1.0)
            val verticalSpeedMps = deltaAlt / deltaSeconds
            val maxSpeedMps = maxVerticalSpeedMps(transportMode, horizontalSpeedMps)

            if (deltaAlt > MIN_CLIFF_JUMP_METERS && verticalSpeedMps > maxSpeedMps) {
                consecutiveVerticalOutliers++
                if (consecutiveVerticalOutliers < REANCHOR_OUTLIER_COUNT) {
                    return smoothedValue
                }
                // Persistent shift across multiple consecutive fixes — re-anchor smoothly.
                window.clear()
                consecutiveVerticalOutliers = 0
            } else {
                consecutiveVerticalOutliers = 0
            }
        }

        lastAcceptedRawAltitude = alt
        if (timestampMillis != null && timestampMillis > 0L) {
            lastAcceptedTimestampMillis = timestampMillis
        }

        if (window.size >= windowSize) {
            window.removeFirst()
        }
        window.addLast(alt)

        val median = computeMedian(window)
        val previousSmoothed = smoothedValue
        val fusedTarget = if (baroRelativeDeltaMeters != null && baroRelativeDeltaMeters.isFinite() && previousSmoothed != null) {
            // Complementary fusion: crisp short-term barometer delta + drift-correcting GPS median.
            BARO_WEIGHT * (previousSmoothed + baroRelativeDeltaMeters) + (1.0 - BARO_WEIGHT) * median
        } else {
            median
        }

        val effectiveAlpha = computeEffectiveAlpha(emaAlpha, verticalAccuracyMeters, maxVerticalAccuracyMeters)
        val filtered = when {
            effectiveAlpha == null || previousSmoothed == null -> fusedTarget
            else -> effectiveAlpha * fusedTarget + (1.0 - effectiveAlpha) * previousSmoothed
        }
        smoothedValue = filtered
        return filtered
    }

    /** Clears sliding window, outlier counters, and smoothed state (e.g., on trip start or resume). */
    fun reset() {
        window.clear()
        smoothedValue = null
        lastAcceptedRawAltitude = null
        lastAcceptedTimestampMillis = null
        consecutiveVerticalOutliers = 0
    }

    fun currentFilteredAltitude(): Double? = smoothedValue

    companion object {
        const val DEFAULT_WINDOW_SIZE = 5
        const val MAX_VERTICAL_ACCURACY_METERS = 20f
        const val DEFAULT_EMA_ALPHA = 0.25
        const val MIN_FILTERED_ELEVATION_GAIN_METERS = 3.0
        const val MAX_VERTICAL_SPEED_WALK_BIKE_MPS = 3.5
        const val MAX_VERTICAL_SPEED_CAR_MPS = 8.0
        private const val MIN_CLIFF_JUMP_METERS = 6.0
        private const val MIN_ACCURACY_WEIGHTED_ALPHA = 0.08
        private const val BARO_WEIGHT = 0.70
        private const val REANCHOR_OUTLIER_COUNT = 3

        fun maxVerticalSpeedMps(
            transportMode: String,
            horizontalSpeedMps: Double? = null
        ): Double {
            val base = when (transportMode) {
                "Car" -> MAX_VERTICAL_SPEED_CAR_MPS
                else -> MAX_VERTICAL_SPEED_WALK_BIKE_MPS
            }
            val dynamicFromSpeed = if (horizontalSpeedMps != null && horizontalSpeedMps.isFinite() && horizontalSpeedMps > 0.0) {
                horizontalSpeedMps * 0.25 // Supports up to a 25% grade at any riding/driving speed
            } else {
                0.0
            }
            return maxOf(base, dynamicFromSpeed)
        }

        /**
         * Scales EMA alpha down for poor vertical accuracy (e.g. 18m -> ~0.09) so noisy fixes
         * don't jerk the curve, while keeping crisp fixes (<= 5m) at full base alpha.
         */
        private fun computeEffectiveAlpha(
            baseAlpha: Double?,
            verticalAccuracyMeters: Float?,
            maxAccuracy: Float
        ): Double? {
            if (baseAlpha == null) return null
            if (verticalAccuracyMeters == null || !verticalAccuracyMeters.isFinite() || verticalAccuracyMeters <= 5f) {
                return baseAlpha
            }
            val qualityRatio = ((maxAccuracy - verticalAccuracyMeters) / (maxAccuracy - 5f)).coerceIn(0f, 1f)
            return MIN_ACCURACY_WEIGHTED_ALPHA + (baseAlpha - MIN_ACCURACY_WEIGHTED_ALPHA) * qualityRatio
        }

        /**
         * Returns true when [altitudeMeters] is finite, non-zero, and meets vertical accuracy
         * requirements (when [verticalAccuracyMeters] is supplied by API 26+).
         */
        fun isReliableAltitude(
            altitudeMeters: Double?,
            verticalAccuracyMeters: Float?,
            maxVerticalAccuracyMeters: Float = MAX_VERTICAL_ACCURACY_METERS
        ): Boolean {
            if (altitudeMeters == null || !altitudeMeters.isFinite() || altitudeMeters == 0.0) {
                return false
            }
            if (verticalAccuracyMeters != null) {
                if (!verticalAccuracyMeters.isFinite() || verticalAccuracyMeters <= 0f) {
                    return false
                }
                if (verticalAccuracyMeters > maxVerticalAccuracyMeters) {
                    return false
                }
            }
            return true
        }

        /**
         * Computes the median of a non-empty collection without mutating it.
         */
        fun computeMedian(values: Collection<Double>): Double {
            require(values.isNotEmpty()) { "Cannot compute median of empty collection" }
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                (sorted[mid - 1] + sorted[mid]) / 2.0
            }
        }

        /**
         * Offline helper applying the same 5-sample median (+ optional EMA) across a raw series.
         */
        fun filterSeries(
            rawAltitudes: List<Double>,
            windowSize: Int = DEFAULT_WINDOW_SIZE,
            emaAlpha: Double? = DEFAULT_EMA_ALPHA
        ): List<Double> {
            val filter = AltitudeFilter(windowSize = windowSize, emaAlpha = emaAlpha)
            return rawAltitudes.map { raw ->
                filter.process(rawAltitudeMeters = raw, verticalAccuracyMeters = null) ?: 0.0
            }
        }

        /**
         * Pure duplicate-fix check used by LocationRepository.
         * Rejects fixes whose monotonic timestamp is older than or equal to the last accepted fix,
         * or fixes arriving within [minTimestampDeltaMs] that moved less than [minDistanceMeters].
         */
        fun shouldAcceptLocationFix(
            lastElapsedNanos: Long?,
            lastTimeMillis: Long?,
            newElapsedNanos: Long?,
            newTimeMillis: Long?,
            distanceDeltaMeters: Double?,
            minTimestampDeltaMs: Long = 500L,
            minDistanceMeters: Double = 1.0
        ): Boolean {
            if (lastElapsedNanos != null && newElapsedNanos != null && lastElapsedNanos > 0L && newElapsedNanos > 0L) {
                if (newElapsedNanos <= lastElapsedNanos) return false
                val deltaMs = (newElapsedNanos - lastElapsedNanos) / 1_000_000L
                if (deltaMs < minTimestampDeltaMs &&
                    distanceDeltaMeters != null &&
                    abs(distanceDeltaMeters) < minDistanceMeters
                ) {
                    return false
                }
                return true
            }

            if (lastTimeMillis != null && newTimeMillis != null && lastTimeMillis > 0L && newTimeMillis > 0L) {
                if (newTimeMillis <= lastTimeMillis) return false
                val deltaMs = newTimeMillis - lastTimeMillis
                if (deltaMs < minTimestampDeltaMs &&
                    distanceDeltaMeters != null &&
                    abs(distanceDeltaMeters) < minDistanceMeters
                ) {
                    return false
                }
            }
            return true
        }
    }
}