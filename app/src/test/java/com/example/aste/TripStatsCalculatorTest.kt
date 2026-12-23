package com.example.aste

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.TripStatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripStatsCalculatorTest {

    @Test
    fun computeAverageSpeedKmH_handlesZeroDuration() {
        assertEquals(0.0, TripStatsCalculator.computeAverageSpeedKmH(500.0, 0L), 0.0001)
        assertEquals(0.0, TripStatsCalculator.computeAverageSpeedKmH(500.0, -5L), 0.0001)
    }

    @Test
    fun computeAverageSpeedKmH_calculatesWeightedSpeed() {
        // 10 km in 30 min = 20 km/h
        assertEquals(20.0, TripStatsCalculator.computeAverageSpeedKmH(10_000.0, 1800L), 0.0001)
    }

    @Test
    fun computeStatsFromPoints_usesLastPointTimestampForDuration() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 100.0, speedKmH = 10.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 600_000L, latitude = 37.7839, longitude = -122.4194, altitudeMeters = 100.8, speedKmH = 15.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 1_200_000L, latitude = 37.7929, longitude = -122.4194, altitudeMeters = 104.0, speedKmH = 20.0)
        )

        val stats = TripStatsCalculator.computeStatsFromPoints(points, start)

        assertEquals(1200L, stats.durationSeconds)
        assertEquals(start + 1_200_000L, stats.endTimeMillis)
        assertEquals(20.0, stats.maxSpeedKmH, 0.0001)
        // ~2 km north -> ~2000m (+/- 20m)
        assertTrue("Expected distance near 2000m, got ${stats.distanceMeters}", stats.distanceMeters in 1950.0..2050.0)
        // Elevation gain: 100.0 -> 100.8 (ignored, <1.5m) -> 104.0 (+4.0m)
        assertEquals(4.0, stats.elevationGainMeters, 0.001)
        assertEquals(100.0, stats.minElevationMeters, 0.001)
        assertEquals(104.0, stats.maxElevationMeters, 0.001)
        assertEquals(TripStatsCalculator.computeAverageSpeedKmH(stats.distanceMeters, 1200L), stats.avgSpeedKmH, 0.0001)
    }

    @Test
    fun computeStatsFromPoints_ignoresZeroAltitudeSpikes() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 120.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 10_000L, latitude = 37.7750, longitude = -122.4194, altitudeMeters = 0.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 20_000L, latitude = 37.7751, longitude = -122.4194, altitudeMeters = 120.5, speedKmH = 5.0)
        )

        val stats = TripStatsCalculator.computeStatsFromPoints(points, start)
        assertEquals(0.0, stats.elevationGainMeters, 0.001)
        assertEquals(120.0, stats.minElevationMeters, 0.001)
        assertEquals(120.5, stats.maxElevationMeters, 0.001)
    }

    @Test
    fun computeStatsFromPoints_ignoresTinyGpsJitter() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.774900, longitude = -122.419400, altitudeMeters = 10.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 5_000L, latitude = 37.774905, longitude = -122.419405, altitudeMeters = 10.4, speedKmH = 0.0)
        )

        val stats = TripStatsCalculator.computeStatsFromPoints(points, start)
        assertEquals(0.0, stats.distanceMeters, 0.001)
        assertEquals(0.0, stats.elevationGainMeters, 0.001)
    }

    @Test
    fun projectRouteToCanvas_preservesAspectRatioAndCenters() {
        // Pure north-south line (0 width, non-zero height) should be centered horizontally
        val vertical = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 1, latitude = 37.0, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 10.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 2, latitude = 37.1, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 10.0)
        )
        val projected = TripStatsCalculator.projectRouteToCanvas(vertical, width = 300f, height = 200f, padding = 20f)
        assertEquals(2, projected.size)
        assertEquals(150f, projected[0].x, 0.01f)
        assertEquals(150f, projected[1].x, 0.01f)
        assertEquals(180f, projected[0].y, 0.01f)
        assertEquals(20f, projected[1].y, 0.01f)
    }

    @Test
    fun projectRouteToCanvas_singlePointDoesNotCrash() {
        val single = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 1, latitude = 37.0, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 0.0)
        )
        val projected = TripStatsCalculator.projectRouteToCanvas(single, width = 200f, height = 200f, padding = 10f)
        assertEquals(1, projected.size)
        assertEquals(100f, projected[0].x, 0.01f)
        assertEquals(100f, projected[0].y, 0.01f)
    }

    @Test
    fun isPlausibleMovement_rejectsImplausibleJumpsPerMode() {
        // Walk: 500m in 2s (~900 km/h) -> rejected
        assertFalse(TripStatsCalculator.isPlausibleMovement(500.0, 2_000L, 5.0, "Walk"))
        // Walk: reported 40 km/h -> rejected (>25 km/h max)
        assertFalse(TripStatsCalculator.isPlausibleMovement(5.0, 2_000L, 40.0, "Walk"))
        // Walk: 3m in 2s (~5.4 km/h) -> accepted
        assertTrue(TripStatsCalculator.isPlausibleMovement(3.0, 2_000L, 5.4, "Walk"))
        // Bike: 25m in 2s (~45 km/h) -> accepted
        assertTrue(TripStatsCalculator.isPlausibleMovement(25.0, 2_000L, 45.0, "Bike"))
        // Car: 100m in 2s (~180 km/h) -> accepted, 300m in 2s (~540 km/h) -> rejected
        assertTrue(TripStatsCalculator.isPlausibleMovement(100.0, 2_000L, 180.0, "Car"))
        assertFalse(TripStatsCalculator.isPlausibleMovement(300.0, 2_000L, 180.0, "Car"))
    }

    @Test
    fun computeStatsFromPoints_rejectsWalkOutlierJump() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 50.0, speedKmH = 5.0),
            // Implausible jump ~1.1 km north in 2 seconds
            TrackPointEntity(sessionId = 1, timestampMillis = start + 2_000L, latitude = 37.7849, longitude = -122.4194, altitudeMeters = 190.0, speedKmH = 396.0),
            // Realistic continuation ~3m north after 4s
            TrackPointEntity(sessionId = 1, timestampMillis = start + 4_000L, latitude = 37.77493, longitude = -122.4194, altitudeMeters = 50.5, speedKmH = 5.2)
        )

        val stats = TripStatsCalculator.computeStatsFromPoints(
            points = points,
            startTimeMillis = start,
            transportMode = "Walk"
        )
        assertTrue("Expected outlier jump to be rejected (<20m), got ${stats.distanceMeters}", stats.distanceMeters < 20.0)
        assertTrue("Expected max speed without outlier (<10 km/h), got ${stats.maxSpeedKmH}", stats.maxSpeedKmH < 10.0)
        assertEquals(50.5, stats.maxElevationMeters, 0.01)
    }

    @Test
    fun computeStatsFromPoints_subtractsPausedDurationOnCrashRecovery() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 50.0, speedKmH = 10.0),
            // Last recorded point 20 min after start, with 5 min previously paused
            TrackPointEntity(sessionId = 1, timestampMillis = start + 1_200_000L, latitude = 37.7849, longitude = -122.4194, altitudeMeters = 50.0, speedKmH = 10.0)
        )
        val stats = TripStatsCalculator.computeStatsFromPoints(
            points = points,
            startTimeMillis = start,
            pausedDurationMillis = 300_000L,
            isPaused = false,
            pauseStartMillis = 0L,
            transportMode = "Bike"
        )
        // 20 min - 5 min = 15 min = 900s
        assertEquals(900L, stats.durationSeconds)
    }
}
