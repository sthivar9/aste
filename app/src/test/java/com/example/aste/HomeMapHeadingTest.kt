package com.example.aste

import com.example.aste.ui.screens.home.HeadingResolverState
import com.example.aste.ui.screens.home.HeadingSample
import com.example.aste.ui.screens.home.HeadingSource
import com.example.aste.ui.screens.home.HeadingThresholds
import com.example.aste.ui.screens.home.computeCameraTopPaddingPx
import com.example.aste.ui.screens.home.resolveCameraHeading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMapHeadingTest {

    @Test
    fun travelGps_beatsReliableCompassWhenMoving() {
        val sample = HeadingSample(
            latitude = 18.5204,
            longitude = 73.8567,
            speedMps = 2.0f,
            gpsBearingDegrees = 120.0,
            gpsBearingAccuracyDegrees = 15f,
            horizontalAccuracyMeters = 8f,
            timestampMillis = 10_000L
        )
        val result = resolveCameraHeading(
            sample = sample,
            compassBearingDegrees = 250.0,
            isCompassReliable = true,
            state = HeadingResolverState()
        )
        assertEquals(HeadingSource.TRAVEL_GPS, result.source)
        assertEquals(120.0, result.degrees, 0.01)
        assertTrue(result.nextState.isLockedToTravel)
    }

    @Test
    fun inaccurateGpsBearing_fallsBackToDisplacementWhenMovedEnough() {
        val initial = HeadingResolverState(
            anchorLat = 18.5204,
            anchorLon = 73.8567,
            lastOutputBearingDegrees = 0.0,
            hasOutputBearing = false
        )
        // Move roughly ~111m North
        val sample = HeadingSample(
            latitude = 18.5214,
            longitude = 73.8567,
            speedMps = 1.5f,
            gpsBearingDegrees = 200.0,
            gpsBearingAccuracyDegrees = 60f, // too noisy (> 35°)
            horizontalAccuracyMeters = 8f,
            timestampMillis = 12_000L
        )
        val result = resolveCameraHeading(
            sample = sample,
            compassBearingDegrees = 90.0,
            isCompassReliable = true,
            state = initial
        )
        assertEquals(HeadingSource.TRAVEL_DISPLACEMENT, result.source)
        assertEquals(0.0, result.degrees, 2.0) // North
        assertTrue(result.nextState.isLockedToTravel)
    }

    @Test
    fun lowAccuracyDisplacementFix_isIgnoredAndFallsBackToCompass() {
        val initial = HeadingResolverState(
            anchorLat = 18.5204,
            anchorLon = 73.8567
        )
        val sample = HeadingSample(
            latitude = 18.5214,
            longitude = 73.8567,
            speedMps = 1.5f,
            gpsBearingDegrees = null,
            gpsBearingAccuracyDegrees = null,
            horizontalAccuracyMeters = 45f, // > 20m threshold
            timestampMillis = 12_000L
        )
        val result = resolveCameraHeading(
            sample = sample,
            compassBearingDegrees = 75.0,
            isCompassReliable = true,
            state = initial
        )
        assertEquals(HeadingSource.COMPASS, result.source)
        assertEquals(75.0, result.degrees, 0.01)
        assertFalse(result.nextState.isLockedToTravel)
    }

    @Test
    fun hysteresis_holdsTravelHeadingAcrossBriefStopThenYieldsToCompass() {
        val lockedState = HeadingResolverState(
            anchorLat = 18.5204,
            anchorLon = 73.8567,
            lastTravelBearingDegrees = 140.0,
            lastTravelTimestampMillis = 10_000L,
            lastOutputBearingDegrees = 140.0,
            isLockedToTravel = true,
            hasOutputBearing = true
        )
        // Stopped at t = 12s (< 4s hold window)
        val briefStop = HeadingSample(
            latitude = 18.5204,
            longitude = 73.8567,
            speedMps = 0.0f,
            gpsBearingDegrees = null,
            gpsBearingAccuracyDegrees = null,
            horizontalAccuracyMeters = 8f,
            timestampMillis = 12_000L
        )
        val held = resolveCameraHeading(
            sample = briefStop,
            compassBearingDegrees = 250.0,
            isCompassReliable = true,
            state = lockedState
        )
        assertEquals(HeadingSource.HOLD_LAST, held.source)
        assertEquals(140.0, held.degrees, 0.01)
        assertTrue(held.nextState.isLockedToTravel)

        // Still stopped past hold window -> smooth handoff to compass
        val longStop = briefStop.copy(
            timestampMillis = 10_000L + HeadingThresholds.TRAVEL_HOLD_TIMEOUT_MS + 100L
        )
        val handedOff = resolveCameraHeading(
            sample = longStop,
            compassBearingDegrees = 250.0,
            isCompassReliable = true,
            state = held.nextState
        )
        assertEquals(HeadingSource.COMPASS, handedOff.source)
        assertFalse(handedOff.nextState.isLockedToTravel)
        // Smoothed 20% toward 250° from 140° -> 162°
        assertEquals(162.0, handedOff.degrees, 0.5)
    }

    @Test
    fun compassWorksEvenWithoutGpsFix() {
        val result = resolveCameraHeading(
            sample = null,
            compassBearingDegrees = 215.0,
            isCompassReliable = true,
            state = HeadingResolverState(),
            nowMillis = 5_000L
        )
        assertEquals(HeadingSource.COMPASS, result.source)
        assertEquals(215.0, result.degrees, 0.01)
    }

    @Test
    fun unreliableOrMissingCompass_holdsLastValidHeading() {
        val state = HeadingResolverState(
            lastOutputBearingDegrees = 88.0,
            hasOutputBearing = true,
            isLockedToTravel = false
        )
        val result = resolveCameraHeading(
            sample = null,
            compassBearingDegrees = 12.0,
            isCompassReliable = false,
            state = state,
            nowMillis = 5_000L
        )
        assertEquals(HeadingSource.HOLD_LAST, result.source)
        assertEquals(88.0, result.degrees, 0.01)
    }

    @Test
    fun wraparoundSmoothing_andDeadbandSuppressionWorkCorrectly() {
        val start = HeadingResolverState(
            lastOutputBearingDegrees = 359.0,
            hasOutputBearing = true,
            isLockedToTravel = false
        )
        // Tiny 1.5° jitter (< 2.5° compass deadband) should be ignored
        val jitter = resolveCameraHeading(
            sample = null,
            compassBearingDegrees = 0.5,
            isCompassReliable = true,
            state = start,
            nowMillis = 1_000L
        )
        assertEquals(359.0, jitter.degrees, 0.01)

        // Larger 11° turn across 0° should go clockwise (359 -> ~1.2), not backwards through 180°
        val turn = resolveCameraHeading(
            sample = null,
            compassBearingDegrees = 10.0,
            isCompassReliable = true,
            state = start,
            nowMillis = 2_000L
        )
        assertEquals(HeadingSource.COMPASS, turn.source)
        assertEquals(1.2, turn.degrees, 0.1)
    }

    @Test
    fun computeCameraTopPaddingPx_anchorsPuckAtBottomCenterAcrossModes() {
        assertEquals(0.0, computeCameraTopPaddingPx(2000, is3dEnabled = true, isHeadingFollowEnabled = false, isCompactHeight = false), 0.01)
        assertEquals(560.0, computeCameraTopPaddingPx(2000, is3dEnabled = true, isHeadingFollowEnabled = true, isCompactHeight = false, isRecording = false), 0.01) // y = 64%
        assertEquals(280.0, computeCameraTopPaddingPx(2000, is3dEnabled = true, isHeadingFollowEnabled = true, isCompactHeight = false, isRecording = true), 0.01)  // y = 57%
        assertEquals(360.0, computeCameraTopPaddingPx(2000, is3dEnabled = true, isHeadingFollowEnabled = true, isCompactHeight = true), 0.01)                        // y = 59%
        assertEquals(320.0, computeCameraTopPaddingPx(2000, is3dEnabled = false, isHeadingFollowEnabled = true, isCompactHeight = false, isRecording = false), 0.01) // y = 58%
        assertEquals(160.0, computeCameraTopPaddingPx(2000, is3dEnabled = false, isHeadingFollowEnabled = true, isCompactHeight = true), 0.01)                       // y = 54%
    }
}
