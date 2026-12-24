package com.example.aste

import com.example.aste.ui.screens.home.ActiveGestureTracker
import com.example.aste.ui.screens.home.CameraCenter
import com.example.aste.ui.screens.home.CameraPadding
import com.example.aste.ui.screens.home.CameraTransitionRequest
import com.example.aste.ui.screens.home.CameraTransitionSource
import com.example.aste.ui.screens.home.CameraTransitionState
import com.example.aste.ui.screens.home.DEFAULT_3D_PITCH_DEGREES
import com.example.aste.ui.screens.home.HeadingResolverState
import com.example.aste.ui.screens.home.HeadingSample
import com.example.aste.ui.screens.home.HeadingSource
import com.example.aste.ui.screens.home.HeadingThresholds
import com.example.aste.ui.screens.home.STYLE_STANDARD_URI
import com.example.aste.ui.screens.home.Style3dDecision
import com.example.aste.ui.screens.home.completeCameraTransition
import com.example.aste.ui.screens.home.compute3dStyleDecision
import com.example.aste.ui.screens.home.computeCameraTopPaddingPx
import com.example.aste.ui.screens.home.isNearNorth
import com.example.aste.ui.screens.home.planCameraTransition
import com.example.aste.ui.screens.home.resetStationaryCompassBearing
import com.example.aste.ui.screens.home.resolve3dStateFromPitch
import com.example.aste.ui.screens.home.resolveCameraHeading
import com.example.aste.ui.screens.home.resolveHeadingSampleTimestampMillis
import com.example.aste.ui.screens.home.shouldClearAwaitingInitialCompass
import com.example.aste.utils.TripAnalytics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMapTransitionTest {

    private val userCenter = CameraCenter(latitude = 18.5204, longitude = 73.8567)

    @Test
    fun pitchToggle_2dTo3dAnd3dTo2d_emitAtomicCenterPaddingPitch() {
        val follow2dPad = CameraPadding(top = 320.0)
        val follow3dPad = CameraPadding(top = 560.0)

        val to3d = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = follow2dPad),
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_000L
        )
        assertTrue(to3d.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, to3d.pitch!!, 0.001)
        assertEquals(userCenter, to3d.center)
        assertEquals(follow3dPad, to3d.padding)
        assertEquals(550L, to3d.durationMs)
        assertTrue(to3d.nextState.isPitchActive(1_200L))
        assertFalse(to3d.nextState.isPitchActive(1_550L))

        val to2d = planCameraTransition(
            state = to3d.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = 0.0,
                padding = follow2dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 2_000L
        )
        assertTrue(to2d.shouldExecute)
        assertEquals(0.0, to2d.pitch!!, 0.001)
        assertEquals(userCenter, to2d.center)
        assertEquals(follow2dPad, to2d.padding)
        assertEquals(550L, to2d.durationMs)
    }

    @Test
    fun orientationToggle_northUpToFollowAndBack_preservesActivePitch() {
        val northPad = CameraPadding(top = 0.0)
        val follow3dPad = CameraPadding(top = 560.0)

        // Start 3D tilt transition at t = 1000ms (ends at 1550ms)
        val pitchPlan = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = northPad),
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = northPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_000L
        )

        // User taps Orientation ON at t = 1200ms while 3D tilt is still active
        val toFollow = planCameraTransition(
            state = pitchPlan.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 125.0,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_200L
        )
        assertTrue(toFollow.shouldExecute)
        assertEquals(userCenter, toFollow.center)
        assertEquals(follow3dPad, toFollow.padding)
        assertEquals(125.0, toFollow.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, toFollow.pitch!!, 0.001)
        assertEquals(550L, toFollow.durationMs)

        // User taps Orientation OFF (North-Up) at t = 1400ms -> still keeps active 3D pitch target
        val toNorth = planCameraTransition(
            state = toFollow.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 0.0,
                padding = northPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_400L
        )
        assertTrue(toNorth.shouldExecute)
        assertEquals(0.0, toNorth.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, toNorth.pitch!!, 0.001)
        assertEquals(northPad, toNorth.padding)
        assertEquals(userCenter, toNorth.center)
    }

    @Test
    fun pitchToggle_midOrientationRotation_preservesActiveBearingAndUsesMaxDuration() {
        val northPad = CameraPadding(top = 0.0)
        val follow2dPad = CameraPadding(top = 320.0)
        val follow3dPad = CameraPadding(top = 560.0)

        // Start a 900ms orientation rotation at t = 1000ms (ends at 1900ms)
        val orientPlan = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = northPad),
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 210.0,
                padding = follow2dPad,
                durationMs = 900L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_000L
        )

        // At t = 1150ms (750ms bearing remaining), user taps 3D ON (550ms requested)
        val pitchPlan = planCameraTransition(
            state = orientPlan.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_150L
        )
        assertTrue(pitchPlan.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, pitchPlan.pitch!!, 0.001)
        assertEquals(210.0, pitchPlan.bearing!!, 0.001)
        assertEquals(follow3dPad, pitchPlan.padding)
        assertEquals(750L, pitchPlan.durationMs)
    }

    @Test
    fun layoutPaddingSync_skipsNoOpAndInitialZero_andPreservesActiveTargetsWhenChanged() {
        // Initial 0.0 -> 0.0 in North-Up must be skipped
        val initialNoOp = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                center = userCenter,
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L
        )
        assertFalse(initialNoOp.shouldExecute)

        // Unchanged non-zero padding must be skipped
        val samePad = CameraPadding(top = 560.0)
        val unchanged = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = samePad),
            request = CameraTransitionRequest(
                center = userCenter,
                padding = samePad,
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L
        )
        assertFalse(unchanged.shouldExecute)

        // Genuine HUD change mid-transition preserves active pitch & bearing and honors remaining duration
        val activeState = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 1_550L,
            targetBearingDegrees = 90.0,
            bearingEndMs = 1_500L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )
        val hudChange = planCameraTransition(
            state = activeState,
            request = CameraTransitionRequest(
                center = userCenter,
                padding = CameraPadding(top = 280.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_050L
        )
        assertTrue(hudChange.shouldExecute)
        assertEquals(280.0, hudChange.padding!!.top, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, hudChange.pitch!!, 0.001)
        assertEquals(90.0, hudChange.bearing!!, 0.001)
        assertEquals(500L, hudChange.durationMs) // remaining pitch time 500ms > 450ms
    }

    @Test
    fun sensorTicks_deferredDuringUserTransition_exceptInitialCompassFromHoldLast() {
        val activePitch = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 1_550L,
            targetBearingDegrees = 0.0,
            bearingEndMs = 1_550L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )

        // Regular compass tick deferred
        val regularCompass = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 80.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_100L
        )
        assertFalse(regularCompass.shouldExecute)

        // GPS follow tick deferred
        val gpsTick = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 85.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 550L,
                source = CameraTransitionSource.GPS_FOLLOW
            ),
            nowMs = 1_100L
        )
        assertFalse(gpsTick.shouldExecute)

        // Initial HOLD_LAST -> COMPASS reading IS allowed and preserves active pitch + remaining pitch duration
        val initialCompass = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 140.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 400L,
                source = CameraTransitionSource.COMPASS_TICK,
                isInitialCompassFromHoldLast = true
            ),
            nowMs = 1_050L
        )
        assertTrue(initialCompass.shouldExecute)
        assertEquals(140.0, initialCompass.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, initialCompass.pitch!!, 0.001)
        assertEquals(500L, initialCompass.durationMs) // remaining pitch duration 500ms > 400ms

        // After transition ends, periodic ticks execute normally
        val afterDone = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 95.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_600L
        )
        assertTrue(afterDone.shouldExecute)
        assertEquals(95.0, afterDone.bearing!!, 0.001)
        assertNull(afterDone.pitch)
    }

    @Test
    fun clearingPitchOrBearingOnManualGesture_onlyClearsCorrespondingAxis() {
        val bothActive = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 2_000L,
            targetBearingDegrees = 45.0,
            bearingEndMs = 2_000L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            activeTransitionId = 7L
        )

        val afterShove = bothActive.clearPitchTarget()
        assertFalse(afterShove.isPitchActive(1_500L))
        assertTrue(afterShove.isBearingActive(1_500L))
        assertEquals(45.0, afterShove.targetBearingDegrees!!, 0.001)

        val afterRotate = bothActive.clearBearingTarget()
        assertTrue(afterRotate.isPitchActive(1_500L))
        assertEquals(DEFAULT_3D_PITCH_DEGREES, afterRotate.targetPitchDegrees!!, 0.001)
        assertFalse(afterRotate.isBearingActive(1_500L))
    }

    @Test
    fun completeCameraTransition_ignoresStaleOrCanceledCallbacks() {
        val state = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 2_000L,
            targetBearingDegrees = 180.0,
            bearingEndMs = 2_000L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            activeTransitionId = 5L,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )

        // Older transition ID canceled -> no change
        val afterStale = completeCameraTransition(state, transitionId = 4L, isFinished = true)
        assertEquals(state, afterStale)

        // Current transition canceled -> no change
        val afterCanceled = completeCameraTransition(state, transitionId = 5L, isFinished = false)
        assertEquals(state, afterCanceled)

        // Current transition finished -> clears pitch & bearing, keeps lastRequestedPadding
        val afterFinished = completeCameraTransition(state, transitionId = 5L, isFinished = true)
        assertNull(afterFinished.targetPitchDegrees)
        assertNull(afterFinished.targetBearingDegrees)
        assertEquals(560.0, afterFinished.lastRequestedPadding!!.top, 0.001)
    }

    @Test
    fun activeGestureTracker_handlesConcurrentMoveAndShove() {
        val tracker = ActiveGestureTracker()
        assertFalse(tracker.isActive)

        tracker.begin(ActiveGestureTracker.MOVE)
        tracker.begin(ActiveGestureTracker.SHOVE)
        assertTrue(tracker.isActive)

        tracker.end(ActiveGestureTracker.SHOVE)
        assertTrue(tracker.isActive) // MOVE is still active

        tracker.end(ActiveGestureTracker.MOVE)
        assertFalse(tracker.isActive)
    }

    @Test
    fun map3dHysteresis_matchesThresholds() {
        // From 2D
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 4.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 12.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 19.9))
        assertTrue(resolve3dStateFromPitch(currentIs3d = false, pitch = 20.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = false, pitch = 25.0))

        // From 3D
        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 25.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 12.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 5.1))
        assertFalse(resolve3dStateFromPitch(currentIs3d = true, pitch = 5.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = true, pitch = 4.0))
    }

    @Test
    fun compute3dStyleDecision_handlesStandardAndMismatchGuard() {
        assertEquals(
            Style3dDecision.STANDARD_3D,
            compute3dStyleDecision(STYLE_STANDARD_URI, STYLE_STANDARD_URI, is3dEnabled = true)
        )
        assertEquals(
            Style3dDecision.STANDARD_2D,
            compute3dStyleDecision(STYLE_STANDARD_URI, STYLE_STANDARD_URI, is3dEnabled = false)
        )
        assertEquals(
            Style3dDecision.CLASSIC_3D,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", "mapbox://styles/mapbox/dark-v11", is3dEnabled = true)
        )
        assertEquals(
            Style3dDecision.CLASSIC_2D,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", "mapbox://styles/mapbox/dark-v11", is3dEnabled = false)
        )
        assertEquals(
            Style3dDecision.SKIP_STYLE_MISMATCH,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", STYLE_STANDARD_URI, is3dEnabled = true)
        )
    }

    @Test
    fun staleGpsFixTimestamp_doesNotRefreshTravelHoldTimeout() {
        // Fix timestamp resolver prefers elapsedRealtimeNanos when positive
        assertEquals(12_345L, resolveHeadingSampleTimestampMillis(12_345_678_900L, fallbackNowMillis = 99_999L))
        assertEquals(99_999L, resolveHeadingSampleTimestampMillis(0L, fallbackNowMillis = 99_999L))

        val initialMovingSample = HeadingSample(
            latitude = 18.5204,
            longitude = 73.8567,
            speedMps = 4.0f,
            gpsBearingDegrees = 90.0,
            gpsBearingAccuracyDegrees = 10f,
            horizontalAccuracyMeters = 8f,
            timestampMillis = 10_000L
        )
        val first = resolveCameraHeading(
            sample = initialMovingSample,
            compassBearingDegrees = 220.0,
            isCompassReliable = true,
            state = HeadingResolverState(),
            nowMillis = 10_000L
        )
        assertEquals(HeadingSource.TRAVEL_GPS, first.source)
        assertEquals(10_000L, first.nextState.lastTravelTimestampMillis)

        // Same stale moving fix re-submitted past maxTravelSampleAgeMs (e.g., tunnel / dead GPS) -> yields to compass
        val afterTimeout = resolveCameraHeading(
            sample = initialMovingSample,
            compassBearingDegrees = 220.0,
            isCompassReliable = true,
            state = first.nextState,
            nowMillis = 10_000L + HeadingThresholds.DEFAULT_MAX_TRAVEL_SAMPLE_AGE_MS + 500L
        )
        assertEquals(HeadingSource.COMPASS, afterTimeout.source)
        assertFalse(afterTimeout.nextState.isLockedToTravel)
    }

    @Test
    fun drivingWithCompassTicks_at5s10s30sIntervals_hasZeroTravelFlips() {
        val intervals = listOf(5_000L, 10_000L, 30_000L)
        for (intervalMs in intervals) {
            val maxAgeMs = HeadingThresholds.maxTravelSampleAgeMsForInterval(intervalMs)
            var state = HeadingResolverState()
            var lastSample: HeadingSample? = null
            var flips = 0
            var prevSource: HeadingSource? = null
            var compassTicks = 0

            for (t in 0L..60_000L step 100L) {
                if (t % intervalMs == 0L) {
                    lastSample = HeadingSample(
                        latitude = 18.5204 + (t / 1000.0) * 0.0001,
                        longitude = 73.8567,
                        speedMps = 15.0f,
                        gpsBearingDegrees = 90.0,
                        gpsBearingAccuracyDegrees = 10f,
                        horizontalAccuracyMeters = 8f,
                        timestampMillis = t
                    )
                }
                val resolved = resolveCameraHeading(
                    sample = lastSample,
                    compassBearingDegrees = 210.0,
                    isCompassReliable = true,
                    state = state,
                    nowMillis = t,
                    maxTravelSampleAgeMs = maxAgeMs
                )
                state = resolved.nextState
                if (resolved.source == HeadingSource.COMPASS) {
                    compassTicks++
                }
                if (prevSource != null && prevSource != resolved.source) {
                    flips++
                }
                prevSource = resolved.source
            }

            assertEquals("interval=${intervalMs}ms must not flip sources", 0, flips)
            assertEquals("interval=${intervalMs}ms must not yield to compass while driving", 0, compassTicks)
        }
    }

    @Test
    fun drivingDisplacementWithCompassTicks_at10sInterval_hasZeroFlips() {
        val maxAgeMs = HeadingThresholds.maxTravelSampleAgeMsForInterval(10_000L)
        var state = HeadingResolverState(anchorLat = 18.5204, anchorLon = 73.8567)
        var lastSample: HeadingSample? = null
        var flips = 0
        var compassTicks = 0
        var prevSource: HeadingSource? = null

        for (t in 0L..40_000L step 100L) {
            if (t % 10_000L == 0L) {
                // Move ~111m North every 10s without usable GPS bearing
                lastSample = HeadingSample(
                    latitude = 18.5204 + ((t / 10_000L) + 1) * 0.001,
                    longitude = 73.8567,
                    speedMps = 11.0f,
                    gpsBearingDegrees = null,
                    gpsBearingAccuracyDegrees = null,
                    horizontalAccuracyMeters = 8f,
                    timestampMillis = t
                )
            }
            val resolved = resolveCameraHeading(
                sample = lastSample,
                compassBearingDegrees = 210.0,
                isCompassReliable = true,
                state = state,
                nowMillis = t,
                maxTravelSampleAgeMs = maxAgeMs
            )
            state = resolved.nextState
            if (resolved.source == HeadingSource.COMPASS) compassTicks++
            if (prevSource != null && prevSource != resolved.source) flips++
            prevSource = resolved.source
        }

        assertEquals(0, flips)
        assertEquals(0, compassTicks)
    }

    @Test
    fun sameTravelGpsFixReEvaluatedOnCompassTicks_doesNotAccelerateEma() {
        val initial = HeadingResolverState(
            anchorLat = 18.5204,
            anchorLon = 73.8567,
            lastTravelBearingDegrees = 0.0,
            lastTravelTimestampMillis = -1_000L,
            lastOutputBearingDegrees = 0.0,
            isLockedToTravel = true,
            hasOutputBearing = true
        )
        val sample = HeadingSample(
            latitude = 18.5205,
            longitude = 73.8567,
            speedMps = 15.0f,
            gpsBearingDegrees = 90.0,
            gpsBearingAccuracyDegrees = 10f,
            horizontalAccuracyMeters = 8f,
            timestampMillis = 0L
        )
        val first = resolveCameraHeading(
            sample = sample,
            compassBearingDegrees = 200.0,
            isCompassReliable = true,
            state = initial,
            nowMillis = 0L
        )
        assertEquals(HeadingSource.TRAVEL_GPS, first.source)
        assertEquals(31.50, first.degrees, 0.01)

        var state = first.nextState
        var lastDeg = first.degrees
        for (t in 100L..1_000L step 100L) {
            val tick = resolveCameraHeading(
                sample = sample,
                compassBearingDegrees = 200.0,
                isCompassReliable = true,
                state = state,
                nowMillis = t
            )
            assertEquals(HeadingSource.TRAVEL_GPS, tick.source)
            lastDeg = tick.degrees
            state = tick.nextState
        }
        // Must remain 31.50°, not accelerate toward 90° (89.21°)
        assertEquals(31.50, lastDeg, 0.01)
    }

    @Test
    fun immediateTransition_animateFalse_clearsBothPitchAndBearingTargets() {
        // Active orientation toggle interrupted by animate=false pitch snap
        val bearingActive = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                bearing = 120.0,
                durationMs = 550L,
                animate = true,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_000L
        )
        val pitchSnap = planCameraTransition(
            state = bearingActive.nextState,
            request = CameraTransitionRequest(
                pitch = DEFAULT_3D_PITCH_DEGREES,
                durationMs = 0L,
                animate = false,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_100L
        )
        assertTrue(pitchSnap.shouldExecute)
        assertEquals(120.0, pitchSnap.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, pitchSnap.pitch!!, 0.001)
        assertNull(pitchSnap.nextState.targetBearingDegrees)
        assertEquals(0L, pitchSnap.nextState.bearingEndMs)
        assertNull(pitchSnap.nextState.bearingSource)
        assertNull(pitchSnap.nextState.targetPitchDegrees)
        assertEquals(0L, pitchSnap.nextState.pitchEndMs)
        assertFalse(pitchSnap.nextState.isUserBearingActive(1_100L))

        // Active pitch toggle interrupted by animate=false bearing snap
        val pitchActive = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                pitch = DEFAULT_3D_PITCH_DEGREES,
                durationMs = 550L,
                animate = true,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 2_000L
        )
        val bearingSnap = planCameraTransition(
            state = pitchActive.nextState,
            request = CameraTransitionRequest(
                bearing = 45.0,
                durationMs = 0L,
                animate = false,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 2_100L
        )
        assertTrue(bearingSnap.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, bearingSnap.pitch!!, 0.001)
        assertEquals(45.0, bearingSnap.bearing!!, 0.001)
        assertNull(bearingSnap.nextState.targetPitchDegrees)
        assertEquals(0L, bearingSnap.nextState.pitchEndMs)
        assertNull(bearingSnap.nextState.targetBearingDegrees)
        assertEquals(0L, bearingSnap.nextState.bearingEndMs)
        assertFalse(bearingSnap.nextState.isPitchActive(2_100L))
    }

    @Test
    fun restoredCameraPadding_triggersPaddingSyncAndPostRotateResetWhenLastRequestedIsNull() {
        val restoredPadding = CameraPadding(top = 672.0)

        val layoutReset = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = null),
            request = CameraTransitionRequest(
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L,
            currentCameraPadding = restoredPadding
        )
        assertTrue(layoutReset.shouldExecute)
        assertEquals(0.0, layoutReset.padding!!.top, 0.001)
        assertEquals(0.0, layoutReset.nextState.lastRequestedPadding!!.top, 0.001)

        val postRotateReset = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = null),
            request = CameraTransitionRequest(
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.POST_ROTATE_PADDING_RESET
            ),
            nowMs = 1_000L,
            currentCameraPadding = restoredPadding
        )
        assertTrue(postRotateReset.shouldExecute)
        assertEquals(0.0, postRotateReset.padding!!.top, 0.001)
    }

    @Test
    fun resetStationaryCompassBearing_andInitialCompassSource_preventStaleCreepAndRestarts() {
        // Stationary exit resets hasOutputBearing so fresh compass target isn't smoothed from 20° -> 40°
        val stationaryState = HeadingResolverState(
            lastOutputBearingDegrees = 20.0,
            hasOutputBearing = true,
            isLockedToTravel = false
        )
        val afterExit = resetStationaryCompassBearing(stationaryState)
        assertFalse(afterExit.hasOutputBearing)
        val freshCompass = resolveCameraHeading(
            sample = null,
            compassBearingDegrees = 120.0,
            isCompassReliable = true,
            state = afterExit,
            nowMillis = 2_000L
        )
        assertEquals(HeadingSource.COMPASS, freshCompass.source)
        assertEquals(120.0, freshCompass.degrees, 0.01)

        // Travel-locked state keeps hasOutputBearing for hysteresis
        val travelState = stationaryState.copy(isLockedToTravel = true)
        assertTrue(resetStationaryCompassBearing(travelState).hasOutputBearing)

        // awaitingInitialCompassReading cleared on initial compass or travel sources
        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.COMPASS, isInitialCompassFromHoldLast = true))
        assertFalse(shouldClearAwaitingInitialCompass(HeadingSource.COMPASS, isInitialCompassFromHoldLast = false))
        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.TRAVEL_GPS, isInitialCompassFromHoldLast = false))
        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.TRAVEL_DISPLACEMENT, isInitialCompassFromHoldLast = false))
        assertFalse(shouldClearAwaitingInitialCompass(HeadingSource.HOLD_LAST, isInitialCompassFromHoldLast = false))

        // Initial HOLD_LAST -> COMPASS records USER_ORIENTATION_TOGGLE so 100ms ticks wait for 550ms ease
        val initPlan = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                bearing = 120.0,
                durationMs = 550L,
                source = CameraTransitionSource.COMPASS_TICK,
                isInitialCompassFromHoldLast = true
            ),
            nowMs = 1_000L
        )
        assertEquals(CameraTransitionSource.USER_ORIENTATION_TOGGLE, initPlan.nextState.bearingSource)
        assertTrue(initPlan.nextState.isUserBearingActive(1_100L))
        val followUpTick = planCameraTransition(
            state = initPlan.nextState,
            request = CameraTransitionRequest(
                bearing = 125.0,
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_100L
        )
        assertFalse(followUpTick.shouldExecute)
    }

    @Test
    fun userRecenter_preservesIsUserBearingActive() {
        val recenterPlan = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                center = userCenter,
                zoom = 15.5,
                bearing = 95.0,
                durationMs = 650L,
                source = CameraTransitionSource.USER_RECENTER
            ),
            nowMs = 1_000L
        )
        assertTrue(recenterPlan.shouldExecute)
        assertTrue(recenterPlan.nextState.isUserBearingActive(1_100L))
        assertFalse(recenterPlan.nextState.isUserBearingActive(1_650L))

        val compassTickDuringRecenter = planCameraTransition(
            state = recenterPlan.nextState,
            request = CameraTransitionRequest(
                bearing = 110.0,
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_200L
        )
        assertFalse(compassTickDuringRecenter.shouldExecute)
    }

    @Test
    fun isNearNorth_handles360Wraparound() {
        assertTrue(isNearNorth(0.0))
        assertTrue(isNearNorth(0.5))
        assertTrue(isNearNorth(1.0))
        assertTrue(isNearNorth(359.5))
        assertTrue(isNearNorth(360.0))
        assertTrue(isNearNorth(-0.8))
        assertFalse(isNearNorth(1.1))
        assertFalse(isNearNorth(358.9))
    }

    @Test
    fun resolveCameraHeading_rejectsNegativeBearingAccuracyAndNonFiniteCoords() {
        val negativeAccSample = HeadingSample(
            latitude = 18.5204,
            longitude = 73.8567,
            speedMps = 10.0f,
            gpsBearingDegrees = 90.0,
            gpsBearingAccuracyDegrees = -5.0f,
            horizontalAccuracyMeters = 8f,
            timestampMillis = 10_000L
        )
        val negAccResult = resolveCameraHeading(
            sample = negativeAccSample,
            compassBearingDegrees = 200.0,
            isCompassReliable = true,
            state = HeadingResolverState(),
            nowMillis = 10_000L
        )
        assertEquals(HeadingSource.COMPASS, negAccResult.source)

        val nanCoordSample = negativeAccSample.copy(
            latitude = Double.NaN,
            longitude = Double.NaN,
            gpsBearingAccuracyDegrees = 5.0f
        )
        val nanResult = resolveCameraHeading(
            sample = nanCoordSample,
            compassBearingDegrees = 200.0,
            isCompassReliable = true,
            state = HeadingResolverState(),
            nowMillis = 10_000L
        )
        assertEquals(HeadingSource.COMPASS, nanResult.source)
        assertNull(nanResult.nextState.anchorLat)
        assertNull(nanResult.nextState.anchorLon)
    }

    @Test
    fun shortestAngleDeltaDegrees_wrapsOutOfRangeNegativeDividendsCorrectly() {
        assertEquals(30.0, TripAnalytics.shortestAngleDeltaDegrees(current = 700.0, target = 10.0), 0.001)
        assertEquals(20.0, TripAnalytics.shortestAngleDeltaDegrees(current = 350.0, target = 10.0), 0.001)
        assertEquals(-20.0, TripAnalytics.shortestAngleDeltaDegrees(current = 10.0, target = 350.0), 0.001)
        assertEquals(-10.0, TripAnalytics.shortestAngleDeltaDegrees(current = -350.0, target = 0.0), 0.001)
    }

    @Test
    fun puckScreenAnchor_matchesComputedTopPadding() {
        val mapHeightPx = 2000
        val padTop3d = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = true,
            isHeadingFollowEnabled = true,
            isCompactHeight = false,
            isRecording = false
        )
        val anchorY3d = (mapHeightPx + padTop3d - 0.0) / 2.0
        assertEquals(0.64 * mapHeightPx, anchorY3d, 0.01)

        val padTop2d = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = false,
            isHeadingFollowEnabled = true,
            isCompactHeight = false,
            isRecording = false
        )
        val anchorY2d = (mapHeightPx + padTop2d - 0.0) / 2.0
        assertEquals(0.58 * mapHeightPx, anchorY2d, 0.01)

        val padTopNorth = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = true,
            isHeadingFollowEnabled = false,
            isCompactHeight = false,
            isRecording = false
        )
        val anchorYNorth = (mapHeightPx + padTopNorth - 0.0) / 2.0
        assertEquals(0.50 * mapHeightPx, anchorYNorth, 0.01)
    }
}
