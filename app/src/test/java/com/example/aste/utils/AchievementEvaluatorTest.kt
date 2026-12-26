package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AchievementEvaluatorTest {

    private val zone = ZoneId.of("UTC")

    private fun sessionAt(
        id: Long,
        year: Int = 2026,
        month: Int = 12,
        day: Int = 21, // Monday
        hour: Int = 10,
        mode: String = "Walk",
        distanceMeters: Double = 1200.0,
        elevationGainMeters: Double = 60.0
    ): RideSessionEntity {
        val start = LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
        return RideSessionEntity(
            id = id,
            transportMode = mode,
            startTimeMillis = start,
            endTimeMillis = start + 600_000L,
            durationSeconds = 600L,
            distanceMeters = distanceMeters,
            avgSpeedKmH = 6.0,
            maxSpeedKmH = 8.0,
            minElevationMeters = 10.0,
            maxElevationMeters = 10.0 + elevationGainMeters,
            elevationGainMeters = elevationGainMeters,
            routeGeoJson = ""
        )
    }

    @Test
    fun `unlocks first trip, mode, distance, climb, and early bird badges`() {
        val s1 = sessionAt(id = 1, hour = 6, mode = "Walk", distanceMeters = 1500.0, elevationGainMeters = 55.0)
        val unlocked = AchievementEvaluator.evaluateNewAchievements(
            session = s1,
            allSessionsIncludingCurrent = listOf(s1),
            alreadyUnlockedIds = emptySet(),
            zoneId = zone
        )
        val ids = unlocked.map { it.id }.toSet()
        assertTrue(AchievementDefinition.FIRST_TRIP.id in ids)
        assertTrue(AchievementDefinition.FIRST_WALK.id in ids)
        assertTrue(AchievementDefinition.SINGLE_1KM.id in ids)
        assertTrue(AchievementDefinition.CLIMB_50M.id in ids)
        assertTrue(AchievementDefinition.EARLY_BIRD.id in ids)
    }

    @Test
    fun `unlocks 3-day streak and weekend warrior`() {
        val s1 = sessionAt(id = 1, day = 24) // Thu
        val s2 = sessionAt(id = 2, day = 25) // Fri
        val s3 = sessionAt(id = 3, day = 26) // Sat
        val unlocked = AchievementEvaluator.evaluateNewAchievements(
            session = s3,
            allSessionsIncludingCurrent = listOf(s1, s2, s3),
            alreadyUnlockedIds = setOf(AchievementDefinition.FIRST_TRIP.id, AchievementDefinition.FIRST_WALK.id),
            zoneId = zone
        )
        val ids = unlocked.map { it.id }.toSet()
        assertTrue(AchievementDefinition.STREAK_3.id in ids)
        assertTrue(AchievementDefinition.WEEKEND_WARRIOR.id in ids)
    }

    @Test
    fun `backfill evaluates chronologically and skips already unlocked`() {
        val s1 = sessionAt(id = 1, day = 21, mode = "Walk")
        val s2 = sessionAt(id = 2, day = 22, mode = "Bike")
        val backfilled = AchievementEvaluator.evaluateBackfill(
            allSessions = listOf(s2, s1),
            alreadyUnlockedIds = setOf(AchievementDefinition.FIRST_TRIP.id),
            zoneId = zone
        )
        assertTrue(backfilled.none { it.id == AchievementDefinition.FIRST_TRIP.id })
        assertEquals(1L, backfilled.first { it.id == AchievementDefinition.FIRST_WALK.id }.sessionId)
        assertEquals(2L, backfilled.first { it.id == AchievementDefinition.FIRST_BIKE.id }.sessionId)
    }
}
