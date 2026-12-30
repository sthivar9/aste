package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAccelerationStatsTest {

    private fun pt(index: Int, timeSec: Long, speedKmH: Double) = EnrichedTrackPoint(
        index = index,
        point = TrackPointEntity(
            sessionId = 1,
            timestampMillis = 1_700_000_000_000L + timeSec * 1_000L,
            latitude = 12.9 + index * 0.0001,
            longitude = 77.5,
            altitudeMeters = 900.0,
            speedKmH = speedKmH
        ),
        effectiveSpeedKmH = speedKmH,
        cumulativeDistanceMeters = index * 10.0,
        elapsedSeconds = timeSec
    )

    @Test
    fun `computes peak avg and hard acceleration and braking counts accurately`() {
        // 0s -> 2s: 0 to 36 km/h (10 m/s in 2s = +5.0 m/s^2, hard accel)
        // 2s -> 4s: 36 to 43.2 km/h (+2 m/s in 2s = +1.0 m/s^2)
        // 4s -> 6s: 43.2 to 14.4 km/h (-8 m/s in 2s = -4.0 m/s^2, hard brake)
        // 6s -> 8s: 14.4 to 7.2 km/h (-2 m/s in 2s = -1.0 m/s^2)
        val points = listOf(
            pt(0, 0, 0.0),
            pt(1, 2, 36.0),
            pt(2, 4, 43.2),
            pt(3, 6, 14.4),
            pt(4, 8, 7.2)
        )
        val stats = TripAnalytics.computeAccelerationStats(points)
        assertTrue(stats.hasData)
        assertEquals(5.0, stats.peakAccelerationMs2, 0.01)
        assertEquals(4.0, stats.peakDecelerationMs2, 0.01)
        assertEquals(3.0, stats.avgAccelerationMs2, 0.01)
        assertEquals(2.5, stats.avgDecelerationMs2, 0.01)
        assertEquals(1, stats.hardAccelCount)
        assertEquals(1, stats.hardBrakeCount)
        assertEquals(1, stats.peakAccelIndex)
        assertEquals(3, stats.peakDecelIndex)
    }

    @Test
    fun `ignores GPS dropouts and implausible spikes`() {
        val points = listOf(
            pt(0, 0, 20.0),
            // 30s GPS gap -> ignored
            pt(1, 30, 80.0),
            // 1s jump from 80 to 200 km/h (33.3 m/s^2) -> spike ignored
            pt(2, 31, 200.0),
            // 1s steady valid +1.0 m/s^2
            pt(3, 32, 203.6)
        )
        val stats = TripAnalytics.computeAccelerationStats(points)
        assertEquals(1.0, stats.peakAccelerationMs2, 0.01)
        assertEquals(0, stats.hardAccelCount)
        assertEquals(0, stats.hardBrakeCount)
    }

    @Test
    fun `Bike mode accepts motorcycle speeds up to 200 kmh`() {
        assertEquals(200.0, TripStatsCalculator.maxPlausibleSpeedKmH("Bike"), 0.01)
        assertTrue(TripStatsCalculator.isPlausibleMovement(95.0, 2_000L, 170.0, "Bike"))
        assertTrue(!TripStatsCalculator.isPlausibleMovement(100.0, 2_000L, 210.0, "Bike"))
    }
}
