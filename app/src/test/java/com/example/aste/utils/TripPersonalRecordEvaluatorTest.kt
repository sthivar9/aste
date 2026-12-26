package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripPersonalRecordEvaluatorTest {

    private fun session(
        id: Long,
        mode: String = "Walk",
        distanceMeters: Double = 1000.0,
        durationSeconds: Long = 600L,
        avgSpeedKmH: Double = 6.0,
        maxSpeedKmH: Double = 8.0,
        elevationGainMeters: Double = 20.0
    ) = RideSessionEntity(
        id = id,
        transportMode = mode,
        startTimeMillis = 1_700_000_000_000L + id * 100_000L,
        endTimeMillis = 1_700_000_000_000L + id * 100_000L + durationSeconds * 1000L,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        avgSpeedKmH = avgSpeedKmH,
        maxSpeedKmH = maxSpeedKmH,
        minElevationMeters = 10.0,
        maxElevationMeters = 10.0 + elevationGainMeters,
        elevationGainMeters = elevationGainMeters,
        routeGeoJson = ""
    )

    @Test
    fun `first qualifying trip in mode sets isFirstInMode`() {
        val current = session(id = 1, mode = "Walk", distanceMeters = 500.0)
        val result = TripPersonalRecordEvaluator.evaluate(current, listOf(current))
        assertTrue(result.isFirstInMode)
        assertFalse(result.hasAnyRecord)
    }

    @Test
    fun `ignores noisy short test trips below minimum thresholds`() {
        val prior = session(id = 1, mode = "Walk", distanceMeters = 50.0, durationSeconds = 10L)
        val current = session(
            id = 2,
            mode = "Walk",
            distanceMeters = 80.0,
            durationSeconds = 20L,
            maxSpeedKmH = 15.0,
            elevationGainMeters = 5.0
        )
        val result = TripPersonalRecordEvaluator.evaluate(current, listOf(prior, current))
        assertFalse(result.hasAnyRecord)
    }

    @Test
    fun `evaluates records per transport mode independently`() {
        val priorCar = session(id = 1, mode = "Car", distanceMeters = 50_000.0, maxSpeedKmH = 110.0)
        val priorWalk = session(id = 2, mode = "Walk", distanceMeters = 1_000.0, durationSeconds = 600L, avgSpeedKmH = 5.0, maxSpeedKmH = 7.0, elevationGainMeters = 15.0)
        val currentWalk = session(id = 3, mode = "Walk", distanceMeters = 2_000.0, durationSeconds = 900L, avgSpeedKmH = 6.5, maxSpeedKmH = 9.0, elevationGainMeters = 40.0)

        val result = TripPersonalRecordEvaluator.evaluate(currentWalk, listOf(priorCar, priorWalk, currentWalk))
        assertFalse(result.isFirstInMode)
        assertEquals(5, result.records.size)
        assertTrue(result.records.any { it.type == PersonalRecordType.LONGEST_DISTANCE })
        assertTrue(result.records.any { it.type == PersonalRecordType.BEST_WALK_PACE })
        assertTrue(result.records.any { it.type == PersonalRecordType.TOP_SPEED })
        assertTrue(result.records.any { it.type == PersonalRecordType.LONGEST_DURATION })
        assertTrue(result.records.any { it.type == PersonalRecordType.BIGGEST_CLIMB })
    }
}
