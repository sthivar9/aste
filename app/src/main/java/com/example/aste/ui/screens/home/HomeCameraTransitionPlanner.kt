package com.example.aste.ui.screens.home

import kotlin.math.abs

/**
 * Computes top EdgeInsets padding (in pixels) so the user's puck anchors cleanly
 * at the bottom-center of the screen with generous road/terrain ahead:
 *   padded center Y = (mapHeightPx + topPadding) / 2
 * - 3D Follow Heading (portrait idle):    top = 0.28 * h -> puck at y = 64%
 * - 3D Follow Heading (portrait recording): top = 0.14 * h -> puck at y = 57% (clears taller HUD)
 * - 3D Follow Heading (compact landscape):  top = 0.18 * h -> puck at y = 59%
 * - 2D Follow Heading (portrait idle):      top = 0.16 * h -> puck at y = 58%
 * - 2D Follow Heading (landscape/rec):      top = 0.08 * h -> puck at y = 54%
 * - North-Up / free pan:                    top = 0.0      -> puck at y = 50%
 */
fun computeCameraTopPaddingPx(
    mapHeightPx: Int,
    is3dEnabled: Boolean,
    isHeadingFollowEnabled: Boolean,
    isCompactHeight: Boolean,
    isRecording: Boolean = false
): Double {
    if (mapHeightPx <= 0 || !isHeadingFollowEnabled) return 0.0
    val fraction = when {
        is3dEnabled && isCompactHeight -> 0.18
        is3dEnabled && isRecording -> 0.14
        is3dEnabled -> 0.28
        isCompactHeight || isRecording -> 0.08
        else -> 0.16
    }
    return mapHeightPx * fraction
}

enum class CameraTransitionSource {
    USER_PITCH_TOGGLE,
    USER_ORIENTATION_TOGGLE,
    USER_RECENTER,
    LAYOUT_PADDING_SYNC,
    POST_ROTATE_PADDING_RESET,
    GPS_FOLLOW,
    COMPASS_TICK
}

data class CameraPadding(
    val top: Double = 0.0,
    val left: Double = 0.0,
    val bottom: Double = 0.0,
    val right: Double = 0.0
)

data class CameraCenter(
    val latitude: Double,
    val longitude: Double
)

data class CameraTransitionState(
    val targetPitchDegrees: Double? = null,
    val pitchEndMs: Long = 0L,
    val targetBearingDegrees: Double? = null,
    val bearingEndMs: Long = 0L,
    val bearingSource: CameraTransitionSource? = null,
    val activeTransitionId: Long = 0L,
    val lastRequestedPadding: CameraPadding? = null
) {
    fun isPitchActive(nowMs: Long): Boolean =
        targetPitchDegrees != null && nowMs < pitchEndMs

    fun isBearingActive(nowMs: Long): Boolean =
        targetBearingDegrees != null && nowMs < bearingEndMs

    fun isUserBearingActive(nowMs: Long): Boolean =
        isBearingActive(nowMs) && (
            bearingSource == CameraTransitionSource.USER_ORIENTATION_TOGGLE ||
                bearingSource == CameraTransitionSource.USER_RECENTER
            )

    fun clearPitchTarget(): CameraTransitionState =
        copy(targetPitchDegrees = null, pitchEndMs = 0L)

    fun clearBearingTarget(): CameraTransitionState =
        copy(targetBearingDegrees = null, bearingEndMs = 0L, bearingSource = null)
}

data class CameraTransitionRequest(
    val center: CameraCenter? = null,
    val zoom: Double? = null,
    val pitch: Double? = null,
    val bearing: Double? = null,
    val padding: CameraPadding? = null,
    val durationMs: Long = 550L,
    val animate: Boolean = true,
    val source: CameraTransitionSource,
    val isInitialCompassFromHoldLast: Boolean = false
)

data class CameraTransitionPlan(
    val shouldExecute: Boolean,
    val center: CameraCenter? = null,
    val zoom: Double? = null,
    val pitch: Double? = null,
    val bearing: Double? = null,
    val padding: CameraPadding? = null,
    val durationMs: Long = 0L,
    val animate: Boolean = true,
    val transitionId: Long,
    val nextState: CameraTransitionState
)

internal fun paddingAlmostEquals(a: CameraPadding, b: CameraPadding, eps: Double = 0.5): Boolean =
    abs(a.top - b.top) <= eps &&
        abs(a.left - b.left) <= eps &&
        abs(a.bottom - b.bottom) <= eps &&
        abs(a.right - b.right) <= eps

/**
 * Pure camera transition planner ensuring Mapbox's globally exclusive `easeTo`
 * never cancels an in-flight pitch or bearing transition:
 * - Defers periodic GPS/compass ticks during explicit user-initiated pitch or bearing transitions
 *   (except an initial HOLD_LAST -> COMPASS reading, which still composes active target pitch).
 * - Skips redundant layout padding syncs and post-rotate resets (including initial 0.0 -> 0.0).
 * - Composes active unfinished pitch/bearing targets atomically into a single request with
 *   duration = maxOf(requestedDurationMs, remainingActiveMs).
 */
fun planCameraTransition(
    state: CameraTransitionState,
    request: CameraTransitionRequest,
    nowMs: Long,
    currentCameraPadding: CameraPadding? = null
): CameraTransitionPlan {
    val pitchActive = state.isPitchActive(nowMs)
    val bearingActive = state.isBearingActive(nowMs)
    val userBearingActive = state.isUserBearingActive(nowMs)

    val isPeriodicTick = request.source == CameraTransitionSource.GPS_FOLLOW ||
        request.source == CameraTransitionSource.COMPASS_TICK
    val allowInitialCompass = request.source == CameraTransitionSource.COMPASS_TICK &&
        request.isInitialCompassFromHoldLast

    if (isPeriodicTick && !allowInitialCompass && (pitchActive || userBearingActive)) {
        return CameraTransitionPlan(
            shouldExecute = false,
            transitionId = state.activeTransitionId,
            nextState = state
        )
    }

    if (request.source == CameraTransitionSource.LAYOUT_PADDING_SYNC ||
        request.source == CameraTransitionSource.POST_ROTATE_PADDING_RESET
    ) {
        val requestedPadding = request.padding
        val baselinePadding = state.lastRequestedPadding ?: currentCameraPadding ?: CameraPadding()
        if (requestedPadding == null || paddingAlmostEquals(baselinePadding, requestedPadding)) {
            return CameraTransitionPlan(
                shouldExecute = false,
                transitionId = state.activeTransitionId,
                nextState = state
            )
        }
    }

    val composedPitch = request.pitch ?: if (pitchActive) state.targetPitchDegrees else null
    val composedBearing = request.bearing ?: if (bearingActive) state.targetBearingDegrees else null

    val finalDurationMs = if (!request.animate) {
        0L
    } else {
        val remainingPitchMs = if (pitchActive && request.pitch == null) {
            (state.pitchEndMs - nowMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val remainingBearingMs = if (bearingActive && request.bearing == null) {
            (state.bearingEndMs - nowMs).coerceAtLeast(0L)
        } else {
            0L
        }
        maxOf(request.durationMs.coerceAtLeast(0L), maxOf(remainingPitchMs, remainingBearingMs))
    }

    val nextTransitionId = state.activeTransitionId + 1L
    val isImmediate = !request.animate || finalDurationMs == 0L
    val effectiveBearingSource = if (request.isInitialCompassFromHoldLast) {
        CameraTransitionSource.USER_ORIENTATION_TOGGLE
    } else {
        request.source
    }

    val (nextTargetPitch, nextPitchEndMs) = when {
        isImmediate -> null to 0L
        request.pitch != null -> request.pitch to (nowMs + finalDurationMs)
        pitchActive -> state.targetPitchDegrees to (nowMs + finalDurationMs)
        else -> null to 0L
    }

    val (nextTargetBearing, nextBearingEndMs, nextBearingSource) = when {
        isImmediate -> Triple(null, 0L, null)
        request.bearing != null -> Triple(request.bearing, nowMs + finalDurationMs, effectiveBearingSource)
        bearingActive -> Triple(state.targetBearingDegrees, nowMs + finalDurationMs, state.bearingSource)
        else -> Triple(null, 0L, null)
    }

    val nextState = state.copy(
        targetPitchDegrees = nextTargetPitch,
        pitchEndMs = nextPitchEndMs,
        targetBearingDegrees = nextTargetBearing,
        bearingEndMs = nextBearingEndMs,
        bearingSource = nextBearingSource,
        activeTransitionId = nextTransitionId,
        lastRequestedPadding = request.padding ?: state.lastRequestedPadding
    )

    return CameraTransitionPlan(
        shouldExecute = true,
        center = request.center,
        zoom = request.zoom,
        pitch = composedPitch,
        bearing = composedBearing,
        padding = request.padding,
        durationMs = finalDurationMs,
        animate = request.animate,
        transitionId = nextTransitionId,
        nextState = nextState
    )
}

/**
 * Pure completion guard ensuring canceled CompletionListener callbacks from
 * superseded transitions never clear a newer active transition's targets.
 */
fun completeCameraTransition(
    state: CameraTransitionState,
    transitionId: Long,
    isFinished: Boolean
): CameraTransitionState {
    if (transitionId != state.activeTransitionId || !isFinished) return state
    return state.clearPitchTarget().clearBearingTarget()
}

/**
 * Tracks concurrent touch gestures (move, rotate, shove) so ending one gesture
 * during a multi-gesture does not prematurely clear [isActive].
 */
internal class ActiveGestureTracker {
    private val active: MutableSet<String> = mutableSetOf()

    val isActive: Boolean
        get() = active.isNotEmpty()

    fun begin(gesture: String) {
        active.add(gesture)
    }

    fun end(gesture: String) {
        active.remove(gesture)
    }

    fun contains(gesture: String): Boolean = active.contains(gesture)

    companion object {
        const val MOVE = "move"
        const val ROTATE = "rotate"
        const val SHOVE = "shove"
    }
}
