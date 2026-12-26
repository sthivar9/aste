package com.example.aste

import com.example.aste.ui.screens.home.CameraTransitionRequest
import com.example.aste.ui.screens.home.CameraTransitionSource
import com.example.aste.ui.screens.home.CameraTransitionState
import com.example.aste.ui.screens.home.HeadingResolverState
import com.example.aste.ui.screens.home.HeadingSample
import com.example.aste.ui.screens.home.HeadingSource
import com.example.aste.ui.screens.home.HeadingThresholds
import com.example.aste.ui.screens.home.isNearNorth
import com.example.aste.ui.screens.home.planCameraTransition
import com.example.aste.ui.screens.home.resetStationaryCompassBearing
import com.example.aste.ui.screens.home.resolveCameraHeading
import com.example.aste.ui.screens.home.resolveHeadingSampleTimestampMillis
import com.example.aste.ui.screens.home.shouldClearAwaitingInitialCompass
import com.example.aste.utils.TripAnalytics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHeadingEdgeCaseTest {

    @Test
    fun staleGpsFixTimestamp_doesNotRefreshTravelHoldTimeout() {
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
                if (resolved.source == HeadingSource.COMPASS) compassTicks++
                if (prevSource != null && prevSource != resolved.source) flips++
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
        assertEquals(31.50, lastDeg, 0.01)
    }

    @Test
    fun resetStationaryCompassBearing_andInitialCompassSource_preventStaleCreepAndRestarts() {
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

        val travelState = stationaryState.copy(isLockedToTravel = true)
        assertTrue(resetStationaryCompassBearing(travelState).hasOutputBearing)

        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.COMPASS, isInitialCompassFromHoldLast = true))
        assertFalse(shouldClearAwaitingInitialCompass(HeadingSource.COMPASS, isInitialCompassFromHoldLast = false))
        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.TRAVEL_GPS, isInitialCompassFromHoldLast = false))
        assertTrue(shouldClearAwaitingInitialCompass(HeadingSource.TRAVEL_DISPLACEMENT, isInitialCompassFromHoldLast = false))
        assertFalse(shouldClearAwaitingInitialCompass(HeadingSource.HOLD_LAST, isInitialCompassFromHoldLast = false))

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
}
