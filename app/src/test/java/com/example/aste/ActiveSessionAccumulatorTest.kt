package com.example.aste

import com.example.aste.data.repository.ActiveSessionAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveSessionAccumulatorTest {

    @Test
    fun pauseAndResume_excludePausedTimeAndResetJumpBaseline() {
        val acc = ActiveSessionAccumulator()
        acc.begin(sessionId = 42L, mode = "Bike", startTimeMillis = 1_000L)
        assertTrue(acc.isRecording())

        val first = acc.recordSample(
            latitude = 18.5204,
            longitude = 73.8567,
            speedKmH = 18.0,
            rawAltitudeMeters = 550.0,
            filteredAltitudeMeters = 550.0,
            nowMillis = 2_000L
        )
        assertNotNull(first)
        assertEquals(0.0, first!!.totalDistanceMeters, 0.01)

        // Pause at t = 11_000L (10s active)
        val pauseRecord = acc.pause(11_000L)
        assertNotNull(pauseRecord)
        assertTrue(pauseRecord!!.isPaused)
        assertNull(acc.activeElapsedSecondsIfRunning(1_000L, 12_000L))

        // Resume at t = 31_000L (20s paused)
        val resumed = acc.resume(31_000L)
        assertNotNull(resumed)
        assertEquals(20_000L, resumed!!.first.pausedDurationMillis)
        assertEquals(10L, acc.activeElapsedSecondsIfRunning(1_000L, 31_000L))

        // Large jump immediately after resume must NOT add distance because baseline was reset
        val afterJump = acc.recordSample(
            latitude = 18.5504,
            longitude = 73.8567,
            speedKmH = 20.0,
            rawAltitudeMeters = 560.0,
            filteredAltitudeMeters = 560.0,
            nowMillis = 32_000L
        )
        assertNotNull(afterJump)
        assertEquals(0.0, afterJump!!.totalDistanceMeters, 0.01)

        val snapshot = acc.finish(41_000L)
        assertNotNull(snapshot)
        assertFalse(acc.isRecording())
        assertEquals(20L, snapshot!!.activeDurationSeconds)
        assertEquals(42L, snapshot.sessionId)
    }

    @Test
    fun elevationGain_appliesHysteresisAndDecimatesLiveRouteKeepingFinalPoint() {
        val acc = ActiveSessionAccumulator(maxLiveRoutePoints = 10)
        acc.begin(sessionId = 7L, mode = "Car", startTimeMillis = 0L)

        var lastResult = acc.recordSample(18.5000, 73.8000, 36.0, 100.0, 100.0, 1_000L)
        // Small noise < 3m must not add elevation gain
        acc.recordSample(18.5002, 73.8000, 36.0, 102.0, 102.0, 3_000L)
        // Real climb >= 3m from baseline (100 -> 108) adds 8m
        acc.recordSample(18.5004, 73.8000, 36.0, 108.0, 108.0, 5_000L)

        var expectedLastLat = 18.5004
        for (i in 1..15) {
            expectedLastLat = 18.5004 + i * 0.0002
            lastResult = acc.recordSample(expectedLastLat, 73.8000, 36.0, 108.0, 108.0, 5_000L + i * 2_000L)
        }

        assertNotNull(lastResult)
        assertTrue("Expected decimated trail <= 10 points", lastResult!!.liveRoutePoints.size <= 10)
        assertEquals(expectedLastLat, lastResult.liveRoutePoints.last().first, 1e-6)

        val snapshot = acc.finish(40_000L)!!
        assertEquals(8.0, snapshot.elevationGainMeters, 0.01)
    }
}
