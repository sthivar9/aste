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
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.extension.compose.animation.viewport.MapViewportState
import com.mapbox.maps.plugin.PuckBearing
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.viewport.CompletionListener
import kotlin.math.abs

internal val SMOOTH_CAMERA_INTERPOLATOR by lazy {
    PathInterpolatorCompat.create(0.4f, 0.0f, 0.2f, 1.0f)
}

private fun EdgeInsets.toCameraPadding(): CameraPadding =
    CameraPadding(top = top, left = left, bottom = bottom, right = right)

private fun CameraPadding.toEdgeInsets(): EdgeInsets =
    EdgeInsets(top, left, bottom, right)

private fun Location.toCameraCenter(): CameraCenter =
    CameraCenter(latitude = latitude, longitude = longitude)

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
 * Mapbox/Compose adapter coordinating [HeadingResolver], [planCameraTransition],
 * and [ActiveGestureTracker] for the Home map screen.
 */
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

    internal val headingResolver = HeadingResolver()
    internal var resolverState: HeadingResolverState
        get() = headingResolver.state
        set(value) { headingResolver.state = value }
    internal var maxTravelSampleAgeMs: Long
        get() = headingResolver.maxTravelSampleAgeMs
        set(value) { headingResolver.maxTravelSampleAgeMs = value }

    internal var latestCompass: CompassReading? = null
    internal val gestureTracker = ActiveGestureTracker()
    internal var lastCompassEaseAtMs: Long = 0L
    internal var lastAppliedSource: HeadingSource = HeadingSource.HOLD_LAST
    internal var lastAppliedBearingDegrees: Double = Double.NaN
    internal var awaitingInitialCompassReading: Boolean = false
    internal var pendingPostRotatePaddingReset: Boolean = false
    internal var pendingPostShovePaddingSync: Boolean = false
    internal var pendingPostShoveIs3d: Boolean? = null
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
            val resolved = headingResolver.resolve(
                sample = currentLocation?.toHeadingSample(now),
                compassBearingDegrees = latestCompass?.azimuthTrueDegrees,
                isCompassReliable = latestCompass?.isReliable == true,
                nowMillis = now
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
            headingResolver.resetStationaryCompass()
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
        headingResolver.resetStationaryCompass()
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
                        padding = desiredPadding().toCameraPadding(),
                        durationMs = duration,
                        source = source,
                        isInitialCompassFromHoldLast = isInitialCompassFromHoldLast
                    ),
                    nowMs = now
                )
                if (executed) {
                    commitHeadingTransition(
                        location = location,
                        resolved = resolved,
                        isCompassDrive = isCompassDrive,
                        isInitialCompassFromHoldLast = isInitialCompassFromHoldLast,
                        recordBearing = isHeadingFollowEnabled,
                        nowMs = now
                    )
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
                commitHeadingTransition(
                    location = location,
                    resolved = resolved,
                    isCompassDrive = isCompassDrive,
                    isInitialCompassFromHoldLast = isInitialCompassFromHoldLast,
                    recordBearing = true,
                    nowMs = now
                )
            }
        } else if (!isCompassDrive) {
            resolverState = resolved.nextState
            markLocationHandled(location, isFollowing = isFollowingUser)
        }
    }

    private fun commitHeadingTransition(
        location: Location?,
        resolved: ResolvedHeading,
        isCompassDrive: Boolean,
        isInitialCompassFromHoldLast: Boolean,
        recordBearing: Boolean,
        nowMs: Long
    ) {
        resolverState = resolved.nextState
        activeHeadingSource = resolved.source
        if (isCompassDrive) lastCompassEaseAtMs = nowMs
        if (shouldClearAwaitingInitialCompass(resolved.source, isInitialCompassFromHoldLast)) {
            awaitingInitialCompassReading = false
        }
        lastAppliedSource = resolved.source
        if (recordBearing) {
            lastAppliedBearingDegrees = resolved.degrees
        }
        if (!isCompassDrive) {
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
        DeviceCompassObserver(context)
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
        val resolved = controller.headingResolver.resolve(
            sample = loc.toHeadingSample(now),
            compassBearingDegrees = controller.latestCompass?.azimuthTrueDegrees,
            isCompassReliable = controller.latestCompass?.isReliable == true,
            nowMillis = now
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
            val resolved = controller.headingResolver.resolve(
                sample = loc?.toHeadingSample(now),
                compassBearingDegrees = reading.azimuthTrueDegrees,
                isCompassReliable = reading.isReliable,
                nowMillis = now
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
