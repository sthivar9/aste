package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionQualityValidatorTest {

    private fun session(
        id: Long = 1L,
        mode: String = "Walk",
        startMillis: Long = 1_700_000_000_000L,
        durationSeconds: Long = 120L,
        distanceMeters: Double = 200.0,
        avgSpeedKmH: Double = 6.0,
        maxSpeedKmH: Double = 8.0,
        elevationGainMeters: Double = 10.0
    ) = RideSessionEntity(
        id = id,
        transportMode = mode,
        startTimeMillis = startMillis,
        endTimeMillis = startMillis + durationSeconds * 1000L,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        avgSpeedKmH = avgSpeedKmH,
        maxSpeedKmH = maxSpeedKmH,
        minElevationMeters = 5.0,
        maxElevationMeters = 5.0 + elevationGainMeters,
        elevationGainMeters = elevationGainMeters,
        routeGeoJson = ""
    )

    @Test
    fun `rejects non-finite negative and implausible speed sessions`() {
        assertFalse(SessionQualityValidator.isEligibleSession(session(distanceMeters = Double.NaN)))
        assertFalse(SessionQualityValidator.isEligibleSession(session(distanceMeters = Double.POSITIVE_INFINITY)))
        assertFalse(SessionQualityValidator.isEligibleSession(session(elevationGainMeters = -1.0)))
        assertFalse(SessionQualityValidator.isEligibleSession(session(avgSpeedKmH = Double.NaN)))
        assertFalse(SessionQualityValidator.isEligibleSession(session(mode = "Walk", maxSpeedKmH = 30.0)))
        assertTrue(SessionQualityValidator.isEligibleSession(session(mode = "Bike", maxSpeedKmH = 180.0)))
        assertFalse(SessionQualityValidator.isEligibleSession(session(mode = "Bike", maxSpeedKmH = 215.0)))
        assertTrue(SessionQualityValidator.isEligibleSession(session(mode = "Car", maxSpeedKmH = 110.0)))
    }

    @Test
    fun `rejects sessions below both distance and duration minimums`() {
        assertFalse(SessionQualityValidator.isEligibleSession(session(distanceMeters = 50.0, durationSeconds = 15L)))
        assertTrue(SessionQualityValidator.isEligibleSession(session(distanceMeters = 100.0, durationSeconds = 15L)))
        assertTrue(SessionQualityValidator.isEligibleSession(session(distanceMeters = 50.0, durationSeconds = 30L)))
    }

    @Test
    fun `sanitizeAndOrder deduplicates positive IDs and sorts deterministically`() {
        val s1 = session(id = 2, startMillis = 2000L)
        val s2 = session(id = 1, startMillis = 1000L)
        val dup = session(id = 2, startMillis = 2000L, distanceMeters = 999.0)
        val invalid = session(id = 3, startMillis = 500L, distanceMeters = 10.0, durationSeconds = 5L)

        val cleaned = SessionQualityValidator.sanitizeAndOrder(listOf(s1, dup, invalid, s2))
        assertEquals(listOf(1L, 2L), cleaned.map { it.id })
    }

    @Test
    fun `metadata sanitizers bound lengths and effort range`() {
        val longTitle = "a".repeat(120)
        val longNote = "b".repeat(700)
        assertEquals(SessionQualityValidator.MAX_TITLE_LENGTH, SessionQualityValidator.sanitizeTitle(longTitle)?.length)
        assertEquals(SessionQualityValidator.MAX_NOTE_LENGTH, SessionQualityValidator.sanitizeNote(longNote)?.length)
        assertNull(SessionQualityValidator.sanitizeTitle("   "))
        assertNull(SessionQualityValidator.sanitizeEffort(0))
        assertNull(SessionQualityValidator.sanitizeEffort(6))
        assertEquals(3, SessionQualityValidator.sanitizeEffort(3))
    }
}
