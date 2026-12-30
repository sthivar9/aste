package com.example.aste.utils

import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TripPillAnalyzerTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun millis(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    private fun session(
        id: Long,
        mode: String = "Bike",
        day: Int = 22, // Tuesday
        hour: Int = 11,
        distanceMeters: Double = 800.0,
        durationSeconds: Long = 300L,
        avgSpeedKmH: Double = 9.6,
        maxSpeedKmH: Double = 14.0,
        elevationGainMeters: Double = 5.0,
        effortLevel: Int? = null,
        isPersonalRecord: Boolean = false
    ) = RideSessionEntity(
        id = id,
        transportMode = mode,
        startTimeMillis = millis(2026, 12, day, hour),
        endTimeMillis = millis(2026, 12, day, hour) + durationSeconds * 1000L,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        avgSpeedKmH = avgSpeedKmH,
        maxSpeedKmH = maxSpeedKmH,
        minElevationMeters = 10.0,
        maxElevationMeters = 10.0 + elevationGainMeters,
        elevationGainMeters = elevationGainMeters,
        routeGeoJson = "",
        effortLevel = effortLevel,
        isPersonalRecord = isPersonalRecord
    )

    @Test
    fun `ordinary daytime trip omits pill cleanly`() {
        val ordinary = session(id = 1, hour = 11, distanceMeters = 600.0, maxSpeedKmH = 12.0)
        val decision = TripPillAnalyzer.analyze(ordinary, listOf(ordinary), emptyList(), utc)
        assertNull(decision.badge)
        assertTrue(decision.score < TripPillAnalyzer.MIN_PILL_SCORE)
    }

    @Test
    fun `personal best wins over longest trip and linked achievements`() {
        val shorter = session(id = 1, distanceMeters = 500.0)
        val prAndLongest = session(id = 2, distanceMeters = 5_000.0, isPersonalRecord = true)
        val ach = listOf(AchievementEntity(AchievementDefinition.FIRST_BIKE.id, prAndLongest.endTimeMillis, 2L))

        val decision = TripPillAnalyzer.analyze(prAndLongest, listOf(shorter, prAndLongest), ach, utc)
        assertEquals("Personal Best", decision.badge?.label)
        assertEquals(100, decision.score)
    }

    @Test
    fun `longest trip beats night ride and climb badges when not PR`() {
        val s1 = session(id = 1, distanceMeters = 1_000.0)
        val s2 = session(id = 2, hour = 22, distanceMeters = 8_000.0, elevationGainMeters = 120.0)
        val decision = TripPillAnalyzer.analyze(s2, listOf(s1, s2), emptyList(), utc)
        assertEquals("Longest Trip", decision.badge?.label)
        assertEquals(95, decision.score)
    }

    @Test
    fun `assigns contextual night ride, early bird, and max effort pills when appropriate`() {
        val night = session(id = 1, mode = "Bike", hour = 22)
        assertEquals("Night Ride", TripPillAnalyzer.analyze(night, listOf(night), emptyList(), utc).badge?.label)

        val early = session(id = 2, mode = "Car", hour = 6)
        assertEquals("Early Bird", TripPillAnalyzer.analyze(early, listOf(early), emptyList(), utc).badge?.label)

        val hard = session(id = 3, mode = "Walk", hour = 12, effortLevel = 5)
        assertEquals("Max Effort", TripPillAnalyzer.analyze(hard, listOf(hard), emptyList(), utc).badge?.label)
    }

    @Test
    fun `short unremarkable trip with no PR or achievement suppresses pill`() {
        val tiny = session(id = 1, hour = 23, distanceMeters = 40.0, durationSeconds = 20L)
        assertNull(TripPillAnalyzer.analyze(tiny, listOf(tiny), emptyList(), utc).badge)
    }

    @Test
    fun `buildUnlockedStripPills deduplicates sorts by recency and respects maxCount`() {
        val list = listOf(
            AchievementEntity(AchievementDefinition.FIRST_TRIP.id, 1000L, 1L),
            AchievementEntity(AchievementDefinition.FIRST_BIKE.id, 3000L, 2L),
            AchievementEntity(AchievementDefinition.FIRST_BIKE.id, 2500L, 2L),
            AchievementEntity(AchievementDefinition.SPEED_STARTER.id, 2000L, 2L)
        )
        val pills = TripPillAnalyzer.buildUnlockedStripPills(list, maxCount = 2)
        assertEquals(2, pills.size)
        assertEquals(AchievementDefinition.FIRST_BIKE.id, pills[0].id)
        assertEquals(AchievementDefinition.SPEED_STARTER.id, pills[1].id)
        assertNotNull(pills[0].tone)
    }

    @Test
    fun `right-side distance and meta formatting match expected output`() {
        assertEquals("4.67 km", TripPillAnalyzer.formatRightDistance(4670.0))
        assertEquals("481 m", TripPillAnalyzer.formatRightDistance(481.2))
        assertEquals("26:04 • +48m", TripPillAnalyzer.formatRightMeta(1564L, 48.0))
        assertEquals("05:10", TripPillAnalyzer.formatRightMeta(310L, 0.2))
    }
}
