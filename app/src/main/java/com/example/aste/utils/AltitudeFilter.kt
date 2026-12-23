package com.example.aste.utils

import kotlin.math.abs

/**
 * Pure-JVM altitude quality filter and spike smoother.
 *
 * - Rejects unreliable altitude readings (zero sentinel, non-finite, or vertical accuracy worse
 *   than [MAX_VERTICAL_ACCURACY_METERS] on API 26+).
 * - Applies a 5-sample sliding median filter to eliminate sudden GPS altitude spikes.
 * - Optional exponential moving average (EMA) smoothing on top of the median output when
 *   [emaAlpha] is provided in `(0.0, 1.0)`.
 */
class AltitudeFilter(
    private val windowSize: Int = DEFAULT_WINDOW_SIZE,
    private val maxVerticalAccuracyMeters: Float = MAX_VERTICAL_ACCURACY_METERS,
    private val emaAlpha: Double? = DEFAULT_EMA_ALPHA
) {
    private val window = ArrayDeque<Double>(windowSize)
    private var smoothedValue: Double? = null

    /**
     * Feeds a raw altitude measurement (meters) and optional vertical accuracy (meters, API 26+).
     *
     * Returns the filtered altitude if this reading is usable (or the last filtered value if
     * available when a noisy reading is rejected), or `null` if no reliable altitude exists yet.
     */
    fun process(rawAltitudeMeters: Double?, verticalAccuracyMeters: Float?): Double? {
        if (!isReliableAltitude(rawAltitudeMeters, verticalAccuracyMeters, maxVerticalAccuracyMeters)) {
            return smoothedValue
        }

        val alt = rawAltitudeMeters!!
        if (window.size >= windowSize) {
            window.removeFirst()
        }
        window.addLast(alt)

        val median = computeMedian(window)
        val filtered = when {
            emaAlpha == null || smoothedValue == null -> median
            else -> emaAlpha * median + (1.0 - emaAlpha) * smoothedValue!!
        }
        smoothedValue = filtered
        return filtered
    }

    /** Clears sliding window and smoothed state (e.g., on recording start or resume). */
    fun reset() {
        window.clear()
        smoothedValue = null
    }

    fun currentFilteredAltitude(): Double? = smoothedValue

    companion object {
        const val DEFAULT_WINDOW_SIZE = 5
        const val MAX_VERTICAL_ACCURACY_METERS = 15f
        const val DEFAULT_EMA_ALPHA = 0.55
        const val MIN_FILTERED_ELEVATION_GAIN_METERS = 3.0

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
