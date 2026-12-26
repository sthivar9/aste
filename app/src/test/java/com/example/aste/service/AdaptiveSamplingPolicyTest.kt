package com.example.aste.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveSamplingPolicyTest {

    @Test
    fun `boosts Bike and Car recordings to 1Hz zero-delay high accuracy at high speed`() {
        val bikeBoosted = AdaptiveSamplingPolicy.resolve(
            configuredIntervalMs = 10_000L,
            isRecording = true,
            isPaused = false,
            transportMode = "Bike",
            currentSpeedKmH = 60.0,
            currentlyBoosted = false
        )
        assertTrue(bikeBoosted.isHighSpeedBoost)
        assertTrue(bikeBoosted.useHighAccuracy)
        assertEquals(1_000L, bikeBoosted.intervalMs)
        assertEquals(0L, bikeBoosted.maxUpdateDelayMs)
        assertEquals(0f, bikeBoosted.minUpdateDistanceMeters, 0.001f)
    }

    @Test
    fun `applies hysteresis between 25 and 18 kmh to prevent thrashing`() {
        val stayBoosted = AdaptiveSamplingPolicy.resolve(
            configuredIntervalMs = 10_000L,
            isRecording = true,
            isPaused = false,
            transportMode = "Car",
            currentSpeedKmH = 20.0,
            currentlyBoosted = true
        )
        assertTrue(stayBoosted.isHighSpeedBoost)

        val dropBoost = AdaptiveSamplingPolicy.resolve(
            configuredIntervalMs = 10_000L,
            isRecording = true,
            isPaused = false,
            transportMode = "Car",
            currentSpeedKmH = 15.0,
            currentlyBoosted = true
        )
        assertFalse(dropBoost.isHighSpeedBoost)
        assertEquals(10_000L, dropBoost.intervalMs)
    }

    @Test
    fun `does not boost Walk or paused sessions`() {
        val walk = AdaptiveSamplingPolicy.resolve(
            configuredIntervalMs = 10_000L,
            isRecording = true,
            isPaused = false,
            transportMode = "Walk",
            currentSpeedKmH = 30.0,
            currentlyBoosted = false
        )
        assertFalse(walk.isHighSpeedBoost)
        assertFalse(walk.useHighAccuracy)

        val paused = AdaptiveSamplingPolicy.resolve(
            configuredIntervalMs = 2_000L,
            isRecording = true,
            isPaused = true,
            transportMode = "Bike",
            currentSpeedKmH = 80.0,
            currentlyBoosted = true
        )
        assertFalse(paused.isHighSpeedBoost)
    }
}
