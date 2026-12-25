package com.example.aste.ui.screens.home

import android.location.Location
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.animation.PathInterpolatorCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.aste.utils.CompassReading
import com.example.aste.utils.DeviceCompassObserver
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripStatsCalculator
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.extension.compose.animation.viewport.MapViewportState
import com.mapbox.maps.plugin.PuckBearing
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.viewport.CompletionListener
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

private fun Location.toHeadingSample(nowMillis: Long): HeadingSample {
    val bearingAccuracy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasBearingAccuracy()) {
        bearingAccuracyDegrees
    } else {
        null
    }
    return HeadingSample(
        latitude = latitude,
        longitude = longitude,
        speedMps = if (hasSpeed()) speed else null,
        gpsBearingDegrees = if (hasBearing()) bearing.toDouble() else null,
        gpsBearingAccuracyDegrees = bearingAccuracy,
        horizontalAccuracyMeters = if (hasAccuracy()) accuracy else null,
        timestampMillis = resolveHeadingSampleTimestampMillis(elapsedRealtimeNanos, nowMillis)
    )
}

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

internal val SMOOTH_CAMERA_INTERPOLATOR by lazy {
    PathInterpolatorCompat.create(0.4f, 0.0f, 0.2f, 1.0f)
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

private fun EdgeInsets.toCameraPadding(): CameraPadding =
    CameraPadding(top = top, left = left, bottom = bottom, right = right)

private fun CameraPadding.toEdgeInsets(): EdgeInsets =
    EdgeInsets(top, left, bottom, right)

private fun Location.toCameraCenter(): CameraCenter =
    CameraCenter(latitude = latitude, longitude = longitude)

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

@Stable
class HomeMapCameraController internal constructor(
    private val mapViewportState: MapViewportState
) {
    var isFollowingUser by mutableStateOf(true)
        internal set

    var isHeadingFollowEnabled by mutableStateOf(false)
        internal set

    var activeHeadingSource by mutableStateOf(HeadingSource.HOLD_LAST)
        internal set

    internal var resolverState: HeadingResolverState = HeadingResolverState()
    internal var latestCompass: CompassReading? = null
    internal val gestureTracker = ActiveGestureTracker()
    internal var lastCompassEaseAtMs: Long = 0L
    internal var lastAppliedSource: HeadingSource = HeadingSource.HOLD_LAST
    internal var lastAppliedBearingDegrees: Double = Double.NaN
    internal var awaitingInitialCompassReading: Boolean = false
    internal var pendingPostRotatePaddingReset: Boolean = false
    internal var pendingPostShovePaddingSync: Boolean = false
    internal var pendingPostShoveIs3d: Boolean? = null
    internal var maxTravelSampleAgeMs: Long = HeadingThresholds.DEFAULT_MAX_TRAVEL_SAMPLE_AGE_MS
    internal var transitionState: CameraTransitionState = CameraTransitionState()
    private var lastHandledLocation: Location? = null
    private var lastHandledIsFollowing: Boolean = isFollowingUser
    internal var latestLocationProvider: () -> Location? = { null }

    internal val isUserGestureActive: Boolean
        get() = gestureTracker.isActive

    internal var is3dEnabled: Boolean by mutableStateOf(false)
    internal var isCompactHeight: Boolean by mutableStateOf(false)
    internal var isRecording: Boolean by mutableStateOf(false)
    internal var mapWidthPx: Int by mutableStateOf(0)
    internal var mapHeightPx: Int by mutableStateOf(0)

    val currentMapBearing: Double
        get() = mapViewportState.cameraState?.bearing ?: 0.0

    val recommendedPuckBearing: PuckBearing
        get() = when (activeHeadingSource) {
            HeadingSource.TRAVEL_GPS,
            HeadingSource.TRAVEL_DISPLACEMENT -> PuckBearing.COURSE
            HeadingSource.COMPASS,
            HeadingSource.HOLD_LAST -> if (resolverState.isLockedToTravel) PuckBearing.COURSE else PuckBearing.HEADING
        }

    fun desiredPadding(
        for3d: Boolean = is3dEnabled,
        forHeadingFollow: Boolean = isHeadingFollowEnabled
    ): EdgeInsets {
        val topPx = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = for3d,
            isHeadingFollowEnabled = forHeadingFollow,
            isCompactHeight = isCompactHeight,
            isRecording = isRecording
        )
        return EdgeInsets(topPx, 0.0, 0.0, 0.0)
    }

    /**
     * Exact screen coordinate of the puck while following so even manual
     * two-finger zoom/tilt gestures pivot directly around the puck.
     */
    val desiredPuckScreenAnchor: ScreenCoordinate?
        get() {
            if (!isFollowingUser || mapWidthPx <= 0 || mapHeightPx <= 0) return null
            val pad = desiredPadding()
            return ScreenCoordinate(
                mapWidthPx / 2.0,
                (mapHeightPx + pad.top - pad.bottom) / 2.0
            )
        }

    fun shortestBearingFromCurrent(target: Double): Double {
        val current = currentMapBearing
        return current + TripAnalytics.shortestAngleDeltaDegrees(current, target)
    }

    internal fun executeCameraTransition(
        request: CameraTransitionRequest,
        nowMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        val currentCameraPadding = mapViewportState.cameraState?.padding?.toCameraPadding()
        val plan = planCameraTransition(
            state = transitionState,
            request = request,
            nowMs = nowMs,
            currentCameraPadding = currentCameraPadding
        )
        if (!plan.shouldExecute) return false

        transitionState = plan.nextState

        val builder = CameraOptions.Builder()
        plan.center?.let { builder.center(Point.fromLngLat(it.longitude, it.latitude)) }
        plan.zoom?.let { builder.zoom(it) }
        plan.pitch?.let { builder.pitch(it) }
        plan.bearing?.let { builder.bearing(shortestBearingFromCurrent(it)) }
        plan.padding?.let { builder.padding(it.toEdgeInsets()) }
        val options = builder.build()

        if (plan.animate && plan.durationMs > 0L) {
            val transitionId = plan.transitionId
            mapViewportState.easeTo(
                cameraOptions = options,
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(plan.durationMs)
                    interpolator(SMOOTH_CAMERA_INTERPOLATOR)
                },
                completionListener = CompletionListener { isFinished ->
                    transitionState = completeCameraTransition(
                        state = transitionState,
                        transitionId = transitionId,
                        isFinished = isFinished
                    )
                }
            )
        } else {
            mapViewportState.setCameraOptions(options)
        }
        return true
    }

    internal fun onPitchTransitionRequested(
        targetPitchDegrees: Double,
        animate: Boolean,
        anchorCenter: Point?,
        targetPadding: EdgeInsets?
    ) {
        val center = anchorCenter?.let { CameraCenter(it.latitude(), it.longitude()) }
        executeCameraTransition(
            CameraTransitionRequest(
                center = center,
                pitch = targetPitchDegrees,
                padding = targetPadding?.toCameraPadding(),
                durationMs = PITCH_ANIMATION_MS,
                animate = animate,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            )
        )
    }

    internal fun onLayoutPaddingChanged(
        targetPadding: EdgeInsets,
        location: Location?
    ) {
        executeCameraTransition(
            CameraTransitionRequest(
                center = if (isFollowingUser && location != null) location.toCameraCenter() else null,
                padding = targetPadding.toCameraPadding(),
                durationMs = PADDING_SYNC_DURATION_MS,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            )
        )
    }

    internal fun shouldHandleLocationUpdate(location: Location, isFollowing: Boolean): Boolean =
        !(lastHandledLocation === location && lastHandledIsFollowing == isFollowing)

    private fun markLocationHandled(location: Location?, isFollowing: Boolean) {
        if (location != null) {
            lastHandledLocation = location
        }
        lastHandledIsFollowing = isFollowing
    }

    fun animateCameraToLocation(
        latitude: Double,
        longitude: Double,
        zoom: Double? = null,
        bearing: Double? = null,
        padding: EdgeInsets = desiredPadding(),
        durationMs: Long = 650L
    ) {
        executeCameraTransition(
            CameraTransitionRequest(
                center = CameraCenter(latitude = latitude, longitude = longitude),
                zoom = zoom,
                bearing = bearing,
                padding = padding.toCameraPadding(),
                durationMs = durationMs,
                source = CameraTransitionSource.GPS_FOLLOW
            )
        )
    }

    fun onDirectionButtonClick(currentLocation: Location?) {
        pendingPostRotatePaddingReset = false
        pendingPostShovePaddingSync = false
        pendingPostShoveIs3d = null
        if (!isHeadingFollowEnabled && !isNearNorth(currentMapBearing)) {
            // Smoothly snap back to North-Up while keeping the tracking puck centered.
            executeCameraTransition(
                CameraTransitionRequest(
                    center = if (currentLocation != null && isFollowingUser) currentLocation.toCameraCenter() else null,
                    bearing = 0.0,
                    padding = desiredPadding(forHeadingFollow = false).toCameraPadding(),
                    durationMs = USER_TRANSITION_DURATION_MS,
                    source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
                )
            )
            return
        }

        val enable = !isHeadingFollowEnabled
        isHeadingFollowEnabled = enable
        val targetPadding = desiredPadding(forHeadingFollow = enable).toCameraPadding()
        if (enable) {
            isFollowingUser = true
            markLocationHandled(currentLocation, isFollowing = true)
            val now = SystemClock.elapsedRealtime()
            val resolved = resolveCameraHeading(
                sample = currentLocation?.toHeadingSample(now),
                compassBearingDegrees = latestCompass?.azimuthTrueDegrees,
                isCompassReliable = latestCompass?.isReliable == true,
                state = resolverState,
                nowMillis = now,
                maxTravelSampleAgeMs = maxTravelSampleAgeMs
            )
            resolverState = resolved.nextState
            activeHeadingSource = resolved.source
            lastAppliedSource = resolved.source
            lastAppliedBearingDegrees = resolved.degrees
            awaitingInitialCompassReading =
                resolved.source == HeadingSource.HOLD_LAST && !resolved.nextState.isLockedToTravel

            executeCameraTransition(
                CameraTransitionRequest(
                    center = currentLocation?.toCameraCenter(),
                    bearing = resolved.degrees,
                    padding = targetPadding,
                    durationMs = USER_TRANSITION_DURATION_MS,
                    source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
                ),
                nowMs = now
            )
        } else {
            awaitingInitialCompassReading = false
            latestCompass = null
            resolverState = resetStationaryCompassBearing(resolverState)
            activeHeadingSource = HeadingSource.HOLD_LAST
            lastAppliedSource = HeadingSource.HOLD_LAST
            lastAppliedBearingDegrees = Double.NaN
            markLocationHandled(currentLocation, isFollowing = isFollowingUser)
            executeCameraTransition(
                CameraTransitionRequest(
                    center = if (currentLocation != null && isFollowingUser) currentLocation.toCameraCenter() else null,
                    bearing = 0.0,
                    padding = targetPadding,
                    durationMs = USER_TRANSITION_DURATION_MS,
                    source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
                )
            )
        }
    }

    fun onRecenterGranted(currentLocation: Location?) {
        isFollowingUser = true
        awaitingInitialCompassReading = false
        markLocationHandled(currentLocation, isFollowing = true)
        if (currentLocation != null) {
            val bearing = if (isHeadingFollowEnabled) resolverState.lastOutputBearingDegrees else null
            executeCameraTransition(
                CameraTransitionRequest(
                    center = currentLocation.toCameraCenter(),
                    zoom = 15.5,
                    bearing = bearing,
                    padding = desiredPadding().toCameraPadding(),
                    durationMs = RECENTER_DURATION_MS,
                    source = CameraTransitionSource.USER_RECENTER
                )
            )
        }
    }

    fun onMapMoveBegin() {
        gestureTracker.begin(ActiveGestureTracker.MOVE)
        isFollowingUser = false
    }

    fun onMapMoveEnd() {
        gestureTracker.end(ActiveGestureTracker.MOVE)
        maybeSyncPaddingAfterGestures()
    }

    fun onMapRotateBegin() {
        gestureTracker.begin(ActiveGestureTracker.ROTATE)
        isHeadingFollowEnabled = false
        latestCompass = null
        resolverState = resetStationaryCompassBearing(resolverState)
        activeHeadingSource = HeadingSource.HOLD_LAST
        lastAppliedBearingDegrees = Double.NaN
        awaitingInitialCompassReading = false
        pendingPostRotatePaddingReset = true
        transitionState = transitionState.clearBearingTarget()
    }

    fun onMapRotateEnd() {
        gestureTracker.end(ActiveGestureTracker.ROTATE)
        maybeSyncPaddingAfterGestures()
    }

    fun onMapShoveBegin() {
        gestureTracker.begin(ActiveGestureTracker.SHOVE)
        transitionState = transitionState.clearPitchTarget()
    }

    internal fun onShove3dThresholdCrossed(newIs3dEnabled: Boolean) {
        pendingPostShovePaddingSync = true
        pendingPostShoveIs3d = newIs3dEnabled
    }

    fun onMapShoveEnd() {
        gestureTracker.end(ActiveGestureTracker.SHOVE)
        transitionState = transitionState.clearPitchTarget()
        maybeSyncPaddingAfterGestures()
    }

    private fun maybeSyncPaddingAfterGestures() {
        if (isUserGestureActive) return
        if (pendingPostRotatePaddingReset) {
            pendingPostRotatePaddingReset = false
            pendingPostShovePaddingSync = false
            pendingPostShoveIs3d = null
            if (isHeadingFollowEnabled) return
            val resetPadding = desiredPadding(forHeadingFollow = false).toCameraPadding()
            val loc = latestLocationProvider()
            executeCameraTransition(
                CameraTransitionRequest(
                    center = if (isFollowingUser && loc != null) loc.toCameraCenter() else null,
                    padding = resetPadding,
                    durationMs = PADDING_SYNC_DURATION_MS,
                    source = CameraTransitionSource.POST_ROTATE_PADDING_RESET
                )
            )
        } else if (pendingPostShovePaddingSync) {
            val targetIs3d = pendingPostShoveIs3d ?: is3dEnabled
            pendingPostShovePaddingSync = false
            pendingPostShoveIs3d = null
            if (!isHeadingFollowEnabled) return
            val syncPadding = desiredPadding(for3d = targetIs3d).toCameraPadding()
            val loc = latestLocationProvider()
            executeCameraTransition(
                CameraTransitionRequest(
                    center = if (isFollowingUser && loc != null) loc.toCameraCenter() else null,
                    padding = syncPadding,
                    durationMs = PADDING_SYNC_DURATION_MS,
                    source = CameraTransitionSource.LAYOUT_PADDING_SYNC
                )
            )
        }
    }

    internal fun applyResolvedHeading(
        location: Location?,
        resolved: ResolvedHeading,
        isCompassDrive: Boolean
    ) {
        val now = SystemClock.elapsedRealtime()
        val sourceChanged = resolved.source != lastAppliedSource
        val isInitialCompassFromHoldLast = isCompassDrive &&
            awaitingInitialCompassReading &&
            resolved.source == HeadingSource.COMPASS

        if (isUserGestureActive) {
            resolverState = resolved.nextState
            return
        }

        val bearingChanged = lastAppliedBearingDegrees.isNaN() ||
            abs(TripAnalytics.shortestAngleDeltaDegrees(lastAppliedBearingDegrees, resolved.degrees)) >= 0.4
        val shouldApplyBearing = isHeadingFollowEnabled && (sourceChanged || bearingChanged)

        if (isCompassDrive && !shouldApplyBearing) {
            if (isHeadingFollowEnabled) {
                resolverState = resolved.nextState
            }
            return
        }

        if (isCompassDrive && !sourceChanged && !isInitialCompassFromHoldLast) {
            if (now - lastCompassEaseAtMs < COMPASS_EASE_THROTTLE_MS) return
        }

        val currentPadding = desiredPadding().toCameraPadding()
        val source = if (isCompassDrive) CameraTransitionSource.COMPASS_TICK else CameraTransitionSource.GPS_FOLLOW

        // Always keep center + padding + bearing atomic while following so rotation pivots
        // strictly around the puck pinned at bottom-center (never orbiting around an offset axis).
        if (isFollowingUser && location != null) {
            val duration = when {
                isInitialCompassFromHoldLast -> USER_TRANSITION_DURATION_MS
                sourceChanged -> SOURCE_SWITCH_DURATION_MS
                isCompassDrive -> COMPASS_EASE_DURATION_MS
                else -> GPS_EASE_DURATION_MS
            }
            if (!isCompassDrive || shouldApplyBearing) {
                val executed = executeCameraTransition(
                    CameraTransitionRequest(
                        center = location.toCameraCenter(),
                        bearing = if (isHeadingFollowEnabled) resolved.degrees else null,
                        padding = currentPadding,
                        durationMs = duration,
                        source = source,
                        isInitialCompassFromHoldLast = isInitialCompassFromHoldLast
                    ),
                    nowMs = now
                )
                if (executed) {
                    resolverState = resolved.nextState
                    activeHeadingSource = resolved.source
                    if (isCompassDrive) lastCompassEaseAtMs = now
                    if (shouldClearAwaitingInitialCompass(resolved.source, isInitialCompassFromHoldLast)) {
                        awaitingInitialCompassReading = false
                    }
                    lastAppliedSource = resolved.source
                    if (isHeadingFollowEnabled) {
                        lastAppliedBearingDegrees = resolved.degrees
                    }
                    if (!isCompassDrive) {
                        markLocationHandled(location, isFollowing = true)
                    }
                }
            }
        } else if (shouldApplyBearing) {
            val duration = when {
                isInitialCompassFromHoldLast -> USER_TRANSITION_DURATION_MS
                sourceChanged -> SOURCE_SWITCH_DURATION_MS
                else -> COMPASS_EASE_DURATION_MS
            }
            val executed = executeCameraTransition(
                CameraTransitionRequest(
                    bearing = resolved.degrees,
                    durationMs = duration,
                    source = source,
                    isInitialCompassFromHoldLast = isInitialCompassFromHoldLast
                ),
                nowMs = now
            )
            if (executed) {
                resolverState = resolved.nextState
                activeHeadingSource = resolved.source
                if (isCompassDrive) lastCompassEaseAtMs = now
                if (shouldClearAwaitingInitialCompass(resolved.source, isInitialCompassFromHoldLast)) {
                    awaitingInitialCompassReading = false
                }
                lastAppliedSource = resolved.source
                lastAppliedBearingDegrees = resolved.degrees
                if (!isCompassDrive) {
                    markLocationHandled(location, isFollowing = isFollowingUser)
                }
            }
        } else if (!isCompassDrive) {
            resolverState = resolved.nextState
            markLocationHandled(location, isFollowing = isFollowingUser)
        }
    }

    companion object {
        private const val COMPASS_EASE_THROTTLE_MS = 100L
        private const val COMPASS_EASE_DURATION_MS = 100L
        private const val GPS_EASE_DURATION_MS = 550L
        private const val SOURCE_SWITCH_DURATION_MS = 500L
        private const val USER_TRANSITION_DURATION_MS = 550L
        private const val RECENTER_DURATION_MS = 650L
        private const val PADDING_SYNC_DURATION_MS = 450L
    }
}

internal fun isNearNorth(bearingDegrees: Double, thresholdDegrees: Double = 1.0): Boolean =
    abs(TripAnalytics.shortestAngleDeltaDegrees(bearingDegrees, 0.0)) <= thresholdDegrees

internal fun shouldClearAwaitingInitialCompass(
    source: HeadingSource,
    isInitialCompassFromHoldLast: Boolean
): Boolean = isInitialCompassFromHoldLast ||
    source == HeadingSource.TRAVEL_GPS ||
    source == HeadingSource.TRAVEL_DISPLACEMENT

@Composable
fun rememberHomeMapCameraController(
    mapViewportState: MapViewportState,
    currentLocation: Location?,
    is3dEnabled: Boolean,
    isCompactHeight: Boolean,
    isRecording: Boolean,
    mapWidthPx: Int,
    mapHeightPx: Int,
    isActive: Boolean,
    expectedGpsIntervalMs: Long = HeadingThresholds.DEFAULT_GPS_INTERVAL_MS
): HomeMapCameraController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestLocation by rememberUpdatedState(currentLocation)

    val controller = remember(mapViewportState) {
        HomeMapCameraController(mapViewportState)
    }
    controller.is3dEnabled = is3dEnabled
    controller.isCompactHeight = isCompactHeight
    controller.isRecording = isRecording
    controller.mapWidthPx = mapWidthPx
    controller.mapHeightPx = mapHeightPx
    controller.maxTravelSampleAgeMs = HeadingThresholds.maxTravelSampleAgeMsForInterval(expectedGpsIntervalMs)
    controller.latestLocationProvider = { latestLocation }

    val compassObserver = remember(context) {
        DeviceCompassObserver(context.applicationContext)
    }

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Drive orientation + follow smoothly from incoming GPS fixes (travel direction gets priority).
    // Intentionally NOT keyed on isHeadingFollowEnabled so orientation button clicks aren't double-smoothed or cancelled.
    LaunchedEffect(currentLocation, controller.isFollowingUser) {
        val loc = currentLocation ?: return@LaunchedEffect
        if (!controller.shouldHandleLocationUpdate(loc, controller.isFollowingUser)) return@LaunchedEffect
        val now = SystemClock.elapsedRealtime()
        val resolved = resolveCameraHeading(
            sample = loc.toHeadingSample(now),
            compassBearingDegrees = controller.latestCompass?.azimuthTrueDegrees,
            isCompassReliable = controller.latestCompass?.isReliable == true,
            state = controller.resolverState,
            nowMillis = now,
            maxTravelSampleAgeMs = controller.maxTravelSampleAgeMs
        )
        controller.applyResolvedHeading(location = loc, resolved = resolved, isCompassDrive = false)
    }

    // Register true-north device compass only when Follow Heading is active, Home is visible, and resumed.
    val shouldObserveCompass = controller.isHeadingFollowEnabled && isActive && isResumed
    LaunchedEffect(shouldObserveCompass) {
        if (!shouldObserveCompass) return@LaunchedEffect
        compassObserver.observe(
            enabled = true,
            referenceLocationProvider = { latestLocation }
        ).collect { reading ->
            controller.latestCompass = reading
            val loc = latestLocation
            val now = SystemClock.elapsedRealtime()
            val resolved = resolveCameraHeading(
                sample = loc?.toHeadingSample(now),
                compassBearingDegrees = reading.azimuthTrueDegrees,
                isCompassReliable = reading.isReliable,
                state = controller.resolverState,
                nowMillis = now,
                maxTravelSampleAgeMs = controller.maxTravelSampleAgeMs
            )
            controller.applyResolvedHeading(location = loc, resolved = resolved, isCompassDrive = true)
        }
    }

    // Keep bottom-center look-ahead padding synced with layout/HUD changes only.
    // 2D/3D and orientation toggles animate padding atomically with pitch/bearing via the coordinator.
    LaunchedEffect(isCompactHeight, isRecording, mapHeightPx) {
        if (mapHeightPx <= 0 || controller.isUserGestureActive) return@LaunchedEffect
        val targetPadding = controller.desiredPadding()
        controller.onLayoutPaddingChanged(
            targetPadding = targetPadding,
            location = latestLocation
        )
    }

    return controller
}
