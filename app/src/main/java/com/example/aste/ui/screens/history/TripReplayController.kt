package com.example.aste.ui.screens.history

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal val REPLAY_SPEED_MULTIPLIERS = listOf(1, 2, 5, 10)
internal const val BASE_REPLAY_DURATION_SEC = 18f

/**
 * State holder managing trip replay playback, timeline scrubbing, speed multiplier,
 * and replay camera follow state. Pure step/control methods are JVM unit-testable.
 */
@Stable
internal class TripReplayController(
    private val speedMultipliers: List<Int> = REPLAY_SPEED_MULTIPLIERS,
    private val baseDurationSeconds: Float = BASE_REPLAY_DURATION_SEC
) {
    var isReplaying by mutableStateOf(false)
        private set

    var isReplayActive by mutableStateOf(false)
        private set

    var replayProgress by mutableFloatStateOf(0f)
        private set

    var replaySpeedIndex by mutableIntStateOf(0)
        private set

    var followReplayCamera by mutableStateOf(false)

    var selectedPointIndex by mutableStateOf<Int?>(null)
        private set

    var isAlignedToTravelDirection by mutableStateOf(false)
    var mapBearingDegrees by mutableDoubleStateOf(0.0)

    val speedMultiplier: Int
        get() = speedMultipliers[replaySpeedIndex]

    fun toggle(pointCount: Int) {
        if (pointCount < 2) return
        if (isReplaying) {
            isReplaying = false
        } else {
            if (!isReplayActive || replayProgress >= 1f) {
                replayProgress = 0f
            }
            isReplayActive = true
            isReplaying = true
        }
    }

    fun seek(newProgress: Float, pointCount: Int, nearestPointIndex: Int?) {
        if (pointCount < 2) return
        isReplaying = false
        isReplayActive = true
        replayProgress = newProgress.coerceIn(0f, 1f)
        selectedPointIndex = nearestPointIndex
    }

    fun jumpToIndex(index: Int?, pointCount: Int) {
        isReplaying = false
        isReplayActive = false
        selectedPointIndex = index
        if (index != null && pointCount > 1) {
            replayProgress = (index.toFloat() / (pointCount - 1).toFloat()).coerceIn(0f, 1f)
        }
    }

    fun cycleSpeed() {
        replaySpeedIndex = (replaySpeedIndex + 1) % speedMultipliers.size
    }

    fun toggleFollowCamera() {
        followReplayCamera = !followReplayCamera
    }

    fun toggleDirectionAlignment() {
        isAlignedToTravelDirection = !isAlignedToTravelDirection
    }

    fun stop() {
        isReplaying = false
        isReplayActive = false
        replayProgress = 0f
        selectedPointIndex = null
        followReplayCamera = false
    }

    /**
     * Advances playback by [dtSec] (clamped to 0.1s). Returns the new progress value,
     * stopping automatically once progress reaches `1f`.
     */
    fun stepFrame(dtSec: Float, nearestIndexProvider: (Float) -> Int?): Float {
        val clampedDt = dtSec.coerceIn(0f, 0.1f)
        val deltaProgress = clampedDt * (speedMultiplier / baseDurationSeconds)
        val next = (replayProgress + deltaProgress).coerceIn(0f, 1f)
        replayProgress = next
        selectedPointIndex = nearestIndexProvider(next)
        if (next >= 1f) {
            isReplaying = false
        }
        return next
    }
}
