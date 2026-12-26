package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AchievementEvaluatorTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    private fun sessionAt(
        id: Long,
        year: Int = 2026,
        month: Int = 12,
        day: Int = 21, // Monday
        hour: Int = 10,
        mode: String = "Walk",
        distanceMeters: Double = 1200.0,
        durationSeconds: Long = 600L,
        elevationGainMeters: Double = 60.0,
        tz: TimeZone = utc
    ): RideSessionEntity {
        val start = Calendar.getInstance(tz).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis
        return RideSessionEntity(
            id = id,
            transportMode = mode,
            startTimeMillis = start,
            endTimeMillis = start + durationSeconds * 1000L,
            durationSeconds = durationSeconds,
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
            timeZone = utc
        )
        val ids = unlocked.map { it.id }.toSet()
        assertTrue(AchievementDefinition.FIRST_TRIP.id in ids)
        assertTrue(AchievementDefinition.FIRST_WALK.id in ids)
        assertTrue(AchievementDefinition.SINGLE_1KM.id in ids)
        assertTrue(AchievementDefinition.CLIMB_50M.id in ids)
        assertTrue(AchievementDefinition.EARLY_BIRD.id in ids)
    }

    @Test
    fun `duplicate session IDs do not double count toward cumulative milestones`() {
        val s1 = sessionAt(id = 1, distanceMeters = 6_000.0)
        val unlocked = AchievementEvaluator.evaluateNewAchievements(
            session = s1,
            allSessionsIncludingCurrent = listOf(s1, s1, s1),
            alreadyUnlockedIds = emptySet(),
            timeZone = utc
        )
        val ids = unlocked.map { it.id }.toSet()
        assertTrue(AchievementDefinition.SINGLE_5KM.id in ids)
        assertTrue(AchievementDefinition.TOTAL_10KM.id !in ids)
    }

    @Test
    fun `invalid short session does not unlock achievements`() {
        val bad = sessionAt(id = 1, distanceMeters = 20.0, durationSeconds = 5L)
        val unlocked = AchievementEvaluator.evaluateNewAchievements(
            session = bad,
            allSessionsIncludingCurrent = listOf(bad),
            alreadyUnlockedIds = emptySet(),
            timeZone = utc
        )
        assertTrue(unlocked.isEmpty())
    }

    @Test
    fun `backfill reconciles partially populated tables idempotently`() {
        val s1 = sessionAt(id = 1, day = 21, mode = "Walk", distanceMeters = 1500.0)
        val s2 = sessionAt(id = 2, day = 22, mode = "Bike", distanceMeters = 5500.0)
        val partialExisting = setOf(AchievementDefinition.FIRST_TRIP.id, AchievementDefinition.FIRST_WALK.id)

        val missing = AchievementEvaluator.evaluateBackfill(
            allSessions = listOf(s2, s1),
            alreadyUnlockedIds = partialExisting,
            timeZone = utc
        )
        assertTrue(missing.none { it.id in partialExisting })
        assertEquals(2L, missing.first { it.id == AchievementDefinition.FIRST_BIKE.id }.sessionId)
        assertEquals(2L, missing.first { it.id == AchievementDefinition.SINGLE_5KM.id }.sessionId)

        // Second run with all IDs present produces zero new rows.
        val allUnlocked = partialExisting + missing.map { it.id }
        val secondRun = AchievementEvaluator.evaluateBackfill(
            allSessions = listOf(s2, s1),
            alreadyUnlockedIds = allUnlocked,
            timeZone = utc
        )
        assertTrue(secondRun.isEmpty())
    }

    @Test
    fun `special time badges respect explicit timezone`() {
        // 01:00 UTC is 06:30 IST (Early Bird in IST, Early Bird in UTC too);
        // 16:00 UTC is 21:30 IST (Night Owl in IST, NOT in UTC).
        val s = sessionAt(id = 1, hour = 16, tz = utc)
        val utcIds = AchievementEvaluator.evaluateNewAchievements(s, listOf(s), emptySet(), utc).map { it.id }.toSet()
        val istIds = AchievementEvaluator.evaluateNewAchievements(s, listOf(s), emptySet(), ist).map { it.id }.toSet()
        assertTrue(AchievementDefinition.NIGHT_OWL.id !in utcIds)
        assertTrue(AchievementDefinition.NIGHT_OWL.id in istIds)
    }
}
