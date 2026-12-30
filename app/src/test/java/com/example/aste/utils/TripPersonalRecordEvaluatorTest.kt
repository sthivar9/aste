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
    fun `first qualifying trip in mode sets isFirstInMode distinct from numeric records`() {
        val current = session(id = 1, mode = "Walk", distanceMeters = 500.0)
        val result = TripPersonalRecordEvaluator.evaluate(current, listOf(current))
        assertTrue(result.isFirstInMode)
        assertFalse(result.hasAnyRecord)
    }

    @Test
    fun `ignores noisy short and non-finite test trips`() {
        val prior = session(id = 1, mode = "Walk", distanceMeters = 50.0, durationSeconds = 10L)
        val currentShort = session(id = 2, mode = "Walk", distanceMeters = 80.0, durationSeconds = 20L, maxSpeedKmH = 15.0)
        val currentNaN = session(id = 3, mode = "Walk", distanceMeters = Double.NaN, durationSeconds = 300L)
        val currentSpike = session(id = 4, mode = "Walk", distanceMeters = 500.0, maxSpeedKmH = 40.0)

        assertFalse(TripPersonalRecordEvaluator.evaluate(currentShort, listOf(prior, currentShort)).hasAnyRecord)
        assertFalse(TripPersonalRecordEvaluator.evaluate(currentNaN, listOf(prior, currentNaN)).isFirstInMode)
        assertFalse(TripPersonalRecordEvaluator.evaluate(currentSpike, listOf(prior, currentSpike)).hasAnyRecord)
    }

    @Test
    fun `tie does not create a new personal record`() {
        val prior = session(id = 1, mode = "Bike", distanceMeters = 5000.0, durationSeconds = 900L, avgSpeedKmH = 20.0, maxSpeedKmH = 30.0, elevationGainMeters = 50.0)
        val tie = session(id = 2, mode = "Bike", distanceMeters = 5000.0, durationSeconds = 900L, avgSpeedKmH = 20.0, maxSpeedKmH = 30.0, elevationGainMeters = 50.0)
        val result = TripPersonalRecordEvaluator.evaluate(tie, listOf(prior, tie))
        assertFalse(result.isFirstInMode)
        assertFalse(result.hasAnyRecord)
    }

    @Test
    fun `evaluates records per transport mode independently including lower-is-better Walk pace`() {
        val priorCar = session(id = 1, mode = "Car", distanceMeters = 50_000.0, maxSpeedKmH = 110.0)
        val priorWalk = session(id = 2, mode = "Walk", distanceMeters = 1_000.0, durationSeconds = 600L, avgSpeedKmH = 5.0, maxSpeedKmH = 7.0, elevationGainMeters = 15.0)
        val currentWalk = session(id = 3, mode = "Walk", distanceMeters = 2_000.0, durationSeconds = 900L, avgSpeedKmH = 6.0, maxSpeedKmH = 9.0, elevationGainMeters = 40.0)

        val result = TripPersonalRecordEvaluator.evaluate(currentWalk, listOf(priorCar, priorWalk, currentWalk))
        assertFalse(result.isFirstInMode)
        assertEquals(5, result.records.size)
        val pacePr = result.records.first { it.type == PersonalRecordType.BEST_WALK_PACE }
        assertEquals("12:00 /km", pacePr.previousBestFormatted)
        assertEquals("10:00 /km", pacePr.newBestFormatted)
    }

    @Test
    fun `walk pace PR is never awarded for bike or car`() {
        val priorBike = session(id = 1, mode = "Bike", avgSpeedKmH = 15.0)
        val fasterBike = session(id = 2, mode = "Bike", avgSpeedKmH = 25.0)
        val result = TripPersonalRecordEvaluator.evaluate(fasterBike, listOf(priorBike, fasterBike))
        assertFalse(result.records.any { it.type == PersonalRecordType.BEST_WALK_PACE })
    }
}
