package com.example.aste.ui.screens.history

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.TripAnalytics
import kotlin.math.abs

internal val REPLAY_SPEED_MULTIPLIERS = listOf(1, 2, 4, 8)
internal const val STATIONARY_SKIP_SPEED_KMH = 1.0
internal const val STATIONARY_SKIP_MIN_MS = 5_000L
internal const val BEARING_FREEZE_SPEED_KMH = 1.5

/**
 * State holder for true real-time, timestamp-driven Trip Replay playback.
 * Supports `1x / 2x / 4x / 8x` speeds, optional "Skip Stops" fast-forwarding over
 * stationary segments (`speed < 1.0 km/h` for `> 5s`), camera follow, and shortest-arc
 * smoothed heading alignment that freezes bearing when stationary.
 */
@Stable
internal class TripReplayController(
    private val speedMultipliers: List<Int> = REPLAY_SPEED_MULTIPLIERS
) {
    var isReplaying by mutableStateOf(false)
        private set

    var isReplayActive by mutableStateOf(false)
        private set

    /** Normalized timeline progress in `[0f, 1f]`. */
    var replayProgress by mutableFloatStateOf(0f)
        private set

    /** Elapsed trip time in milliseconds relative to `points.first().point.timestampMillis`. */
    var currentElapsedMs by mutableLongStateOf(0L)
        private set

    private var elapsedTripTimeMsPrecise: Double = 0.0

    var totalTripDurationMs by mutableLongStateOf(0L)
        private set

    var replaySpeedIndex by mutableIntStateOf(0)
        private set

    var skipStopsEnabled by mutableStateOf(true)

    var followReplayCamera by mutableStateOf(true)

    var selectedPointIndex by mutableStateOf<Int?>(null)
        private set

    var isAlignedToTravelDirection by mutableStateOf(false)
    var mapBearingDegrees by mutableDoubleStateOf(0.0)
    var smoothedHeadingDegrees by mutableDoubleStateOf(0.0)
        private set
    private var hasValidHeading = false

    val speedMultiplier: Int
        get() = speedMultipliers[replaySpeedIndex]

    fun bindTripDuration(points: List<EnrichedTrackPoint>) {
        totalTripDurationMs = if (points.size >= 2) {
            (points.last().point.timestampMillis - points.first().point.timestampMillis).coerceAtLeast(1_000L)
        } else {
            0L
        }
    }

    fun toggle(pointCount: Int) {
        if (pointCount < 2) return
        if (isReplaying) {
            isReplaying = false
        } else {
            if (!isReplayActive || replayProgress >= 1f) {
                replayProgress = 0f
                elapsedTripTimeMsPrecise = 0.0
                currentElapsedMs = 0L
                hasValidHeading = false
            }
            isReplayActive = true
            isReplaying = true
        }
    }

    fun setSpeedMultiplier(multiplier: Int) {
        val idx = speedMultipliers.indexOf(multiplier)
        if (idx >= 0) {
            replaySpeedIndex = idx
        }
    }

    fun cycleSpeed() {
        replaySpeedIndex = (replaySpeedIndex + 1) % speedMultipliers.size
    }

    fun toggleSkipStops() {
        skipStopsEnabled = !skipStopsEnabled
    }

    fun toggleFollowCamera() {
        followReplayCamera = !followReplayCamera
    }

    fun toggleDirectionAlignment() {
        isAlignedToTravelDirection = !isAlignedToTravelDirection
    }

    fun seek(
        newProgress: Float,
        pointCount: Int,
        nearestPointIndex: Int?,
        headingDegrees: Double? = null
    ) {
        if (pointCount < 2) return
        isReplaying = false
        isReplayActive = true
        val clamped = newProgress.coerceIn(0f, 1f)
        replayProgress = clamped
        elapsedTripTimeMsPrecise = clamped * totalTripDurationMs.toDouble()
        currentElapsedMs = elapsedTripTimeMsPrecise.toLong()
        selectedPointIndex = nearestPointIndex
        if (headingDegrees != null && headingDegrees.isFinite()) {
            smoothedHeadingDegrees = ((headingDegrees % 360.0) + 360.0) % 360.0
            hasValidHeading = true
        }
    }

    fun jumpToIndex(
        index: Int?,
        pointCount: Int,
        elapsedMsAtIndex: Long? = null
    ) {
        isReplaying = false
        isReplayActive = false
        selectedPointIndex = index
        if (index != null && pointCount > 1) {
            val targetMs = elapsedMsAtIndex
                ?: ((index.toDouble() / (pointCount - 1).toDouble()) * totalTripDurationMs).toLong()
            elapsedTripTimeMsPrecise = targetMs.coerceIn(0L, totalTripDurationMs).toDouble()
            currentElapsedMs = elapsedTripTimeMsPrecise.toLong()
            replayProgress = if (totalTripDurationMs > 0L) {
                (elapsedTripTimeMsPrecise / totalTripDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
        }
    }

    fun stop() {
        isReplaying = false
        isReplayActive = false
        replayProgress = 0f
        elapsedTripTimeMsPrecise = 0.0
        currentElapsedMs = 0L
        selectedPointIndex = null
        followReplayCamera = true
        isAlignedToTravelDirection = false
        hasValidHeading = false
    }

    /**
     * Advances playback strictly by actual GPS timestamps:
     * `currentTripTime = tripStartTime + (elapsedRealNanos * speedMultiplier)`.
     * Fast-forwards past stationary segments (`speed < 1.0 km/h` for `> 5s`) when
     * [skipStopsEnabled] is enabled.
     */
    fun stepRealtime(
        dtNanos: Long,
        points: List<EnrichedTrackPoint>,
        stationaryRanges: List<LongRange> = emptyList()
    ): Float {
        if (points.size < 2 || !isReplaying) return replayProgress
        if (totalTripDurationMs <= 0L) bindTripDuration(points)
        val durationMs = totalTripDurationMs.toDouble().coerceAtLeast(1.0)

        val clampedDtMs = (dtNanos / 1_000_000.0).coerceIn(0.0, 100.0)
        var nextMs = (elapsedTripTimeMsPrecise + clampedDtMs * speedMultiplier).coerceIn(0.0, durationMs)

        // Automatically skip over stationary segments (> 5s below 1.0 km/h)
        if (skipStopsEnabled && stationaryRanges.isNotEmpty()) {
            val nextLong = nextMs.toLong()
            val insideStop = stationaryRanges.firstOrNull { range -> nextLong in range }
            if (insideStop != null) {
                nextMs = (insideStop.last + 1L).toDouble().coerceAtMost(durationMs)
            }
        }

        elapsedTripTimeMsPrecise = nextMs
        currentElapsedMs = nextMs.toLong()
        val nextProgress = (nextMs / durationMs).toFloat().coerceIn(0f, 1f)
        replayProgress = nextProgress

        val sample = TripAnalytics.sampleAtElapsedMs(
            points = points,
            elapsedMs = currentElapsedMs,
            lastValidBearing = if (hasValidHeading) smoothedHeadingDegrees else null
        )
        if (sample != null) {
            selectedPointIndex = sample.nearestIndex
            val rawBearing = sample.bearingDegrees
            if (rawBearing != null && rawBearing.isFinite()) {
                smoothedHeadingDegrees = if (!hasValidHeading || abs(sample.speedKmH) < BEARING_FREEZE_SPEED_KMH) {
                    if (!hasValidHeading) {
                        hasValidHeading = true
                        ((rawBearing % 360.0) + 360.0) % 360.0
                    } else {
                        smoothedHeadingDegrees
                    }
                } else {
                    // Frame-rate independent shortest-arc exponential smoothing
                    val alpha = (1.0 - Math.exp(-clampedDtMs / 160.0)).coerceIn(0.05, 0.45)
                    TripAnalytics.smoothBearingDegrees(
                        current = smoothedHeadingDegrees,
                        target = rawBearing,
                        alpha = alpha
                    )
                }
            }
        }

        if (nextMs >= durationMs) {
            isReplaying = false
        }
        return nextProgress
    }

    companion object {
        /**
         * Identifies stationary segments (`speed < 1.0 km/h` lasting `> 5s`) as
         * relative millisecond ranges from `points.first().point.timestampMillis`.
         */
        fun detectStationaryRanges(
            points: List<EnrichedTrackPoint>,
            speedThresholdKmH: Double = STATIONARY_SKIP_SPEED_KMH,
            minDurationMs: Long = STATIONARY_SKIP_MIN_MS
        ): List<LongRange> {
            if (points.size < 2) return emptyList()
            val startMs = points.first().point.timestampMillis
            val ranges = mutableListOf<LongRange>()
            var stopStartMs: Long? = null
            var lastStopMs = 0L

            for (i in points.indices) {
                val pt = points[i]
                val relMs = (pt.point.timestampMillis - startMs).coerceAtLeast(0L)
                val isStationary = pt.effectiveSpeedKmH < speedThresholdKmH
                if (isStationary) {
                    if (stopStartMs == null) stopStartMs = relMs
                    lastStopMs = relMs
                } else {
                    val s = stopStartMs
                    if (s != null && lastStopMs - s > minDurationMs) {
                        ranges.add(s..lastStopMs)
                    }
                    stopStartMs = null
                }
            }
            val trailingStart = stopStartMs
            if (trailingStart != null && lastStopMs - trailingStart > minDurationMs) {
                // Leave the very last point reachable so playback terminates cleanly
                ranges.add(trailingStart..(lastStopMs - 1L).coerceAtLeast(trailingStart))
            }
            return ranges
        }
    }
}
