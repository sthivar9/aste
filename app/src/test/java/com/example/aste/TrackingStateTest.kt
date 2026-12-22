package com.example.aste

import com.example.aste.data.model.GpsSignalQuality
import com.example.aste.data.model.classifyGpsQuality
import com.example.aste.data.repository.LocationRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingStateTest {

    @Test
    fun classifyGpsQuality_mapsAccuracyCorrectly() {
        assertEquals(GpsSignalQuality.LOST, classifyGpsQuality(false, 5f))
        assertEquals(GpsSignalQuality.WEAK, classifyGpsQuality(true, null))
        assertEquals(GpsSignalQuality.STRONG, classifyGpsQuality(true, 6f))
        assertEquals(GpsSignalQuality.STRONG, classifyGpsQuality(true, 12f))
        assertEquals(GpsSignalQuality.WEAK, classifyGpsQuality(true, 18f))
        assertEquals(GpsSignalQuality.WEAK, classifyGpsQuality(true, 25f))
        assertEquals(GpsSignalQuality.LOST, classifyGpsQuality(true, 40f))
    }

    @Test
    fun computeActiveElapsedSeconds_subtractsPausedDuration() {
        val start = 1_000_000L
        // Total wall time = 120s, paused previously for 30s -> active = 90s
        assertEquals(
            90L,
            LocationRepository.computeActiveElapsedSeconds(
                nowMillis = start + 120_000L,
                startTimeMillis = start,
                pausedDurationMillis = 30_000L,
                isPaused = false,
                pauseStartMillis = 0L
            )
        )
    }

    @Test
    fun computeActiveElapsedSeconds_freezesWhileCurrentlyPaused() {
        val start = 1_000_000L
        // Started 100s ago, paused 20s previously, currently paused since t=80s -> active = 60s
        assertEquals(
            60L,
            LocationRepository.computeActiveElapsedSeconds(
                nowMillis = start + 100_000L,
                startTimeMillis = start,
                pausedDurationMillis = 20_000L,
                isPaused = true,
                pauseStartMillis = start + 80_000L
            )
        )
    }

    @Test
    fun computeActiveElapsedSeconds_neverReturnsNegative() {
        assertEquals(
            0L,
            LocationRepository.computeActiveElapsedSeconds(
                nowMillis = 1000L,
                startTimeMillis = 5000L,
                pausedDurationMillis = 0L,
                isPaused = false,
                pauseStartMillis = 0L
            )
        )
    }
}
