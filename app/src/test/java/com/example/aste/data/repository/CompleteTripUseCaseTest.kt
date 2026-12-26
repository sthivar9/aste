package com.example.aste.data.repository

import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.AchievementDefinition
import com.example.aste.utils.AchievementEvaluator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CompleteTripUseCaseTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 9): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    private class FakeStore(
        sessions: List<RideSessionEntity>,
        private val pointsBySession: Map<Long, List<TrackPointEntity>> = emptyMap(),
        achievements: List<AchievementEntity> = emptyList()
    ) : TripCompletionStore {
        private val sessionMap = sessions.associateBy { it.id }.toMutableMap()
        private val achievementMap = achievements.associateBy { it.id }.toMutableMap()
        private val completedIds = mutableSetOf<Long>()
        private var rulesetVersion = 0
        var failNextInsert = false

        override suspend fun <T> runInTransaction(block: suspend () -> T): T {
            val snapshotSessions = sessionMap.toMap()
            val snapshotAchievements = achievementMap.toMap()
            return try {
                block()
            } catch (e: Exception) {
                sessionMap.clear()
                sessionMap.putAll(snapshotSessions)
                achievementMap.clear()
                achievementMap.putAll(snapshotAchievements)
                throw e
            }
        }

        override suspend fun getSessionById(sessionId: Long): RideSessionEntity? = sessionMap[sessionId]
        override suspend fun getAllSessions(): List<RideSessionEntity> = sessionMap.values.toList()
        override suspend fun getTrackPointsForSession(sessionId: Long): List<TrackPointEntity> =
            pointsBySession[sessionId].orEmpty()

        override suspend fun updateSession(session: RideSessionEntity) {
            sessionMap[session.id] = session
        }

        override suspend fun updateSessionMetadata(
            sessionId: Long,
            title: String?,
            note: String?,
            effortLevel: Int?
        ) {
            val existing = sessionMap[sessionId] ?: return
            sessionMap[sessionId] = existing.copy(title = title, note = note, effortLevel = effortLevel)
        }

        override suspend fun getAllAchievements(): List<AchievementEntity> = achievementMap.values.toList()

        override suspend fun insertAchievements(achievements: List<AchievementEntity>) {
            if (failNextInsert) {
                failNextInsert = false
                throw RuntimeException("simulated db write error")
            }
            achievements.forEach { achievementMap.putIfAbsent(it.id, it) }
        }

        override fun isSessionCompleted(sessionId: Long): Boolean = sessionId in completedIds
        override fun markSessionCompleted(sessionId: Long) {
            completedIds += sessionId
        }

        override fun getBackfilledRulesetVersion(): Int = rulesetVersion
        override fun setBackfilledRulesetVersion(version: Int) {
            rulesetVersion = version
        }
    }

    private fun walk(id: Long, day: Int, dist: Double, duration: Long = 600L) = RideSessionEntity(
        id = id,
        transportMode = "Walk",
        startTimeMillis = millis(2026, 12, day),
        endTimeMillis = millis(2026, 12, day) + duration * 1000L,
        durationSeconds = duration,
        distanceMeters = dist,
        avgSpeedKmH = (dist / 1000.0) / (duration / 3600.0),
        maxSpeedKmH = 8.0,
        minElevationMeters = 10.0,
        maxElevationMeters = 30.0,
        elevationGainMeters = 20.0,
        routeGeoJson = ""
    )

    @Test
    fun `first in mode does not set numeric isPersonalRecord flag and second beating it returns updated session`() = runBlocking {
        val store = FakeStore(listOf(walk(1, 20, 1000.0), walk(2, 21, 2000.0)))
        val useCase = CompleteTripUseCase(store, { utc }, { millis(2026, 12, 21, 12) })

        val r1 = useCase.complete(1).getOrThrow()
        assertTrue(r1.personalRecords.isFirstInMode)
        assertFalse(r1.session.isPersonalRecord)

        val r2 = useCase.complete(2).getOrThrow()
        assertFalse(r2.personalRecords.isFirstInMode)
        assertTrue(r2.personalRecords.hasAnyRecord)
        assertTrue(r2.session.isPersonalRecord)
    }

    @Test
    fun `concurrent and repeated completion calls are idempotent`() = runBlocking {
        val store = FakeStore(listOf(walk(1, 21, 1500.0)))
        val useCase = CompleteTripUseCase(store, { utc }, { millis(2026, 12, 21, 12) })

        val results = listOf(
            async { useCase.complete(1).getOrThrow() },
            async { useCase.complete(1).getOrThrow() }
        ).awaitAll()

        val firstIds = results[0].newlyUnlockedAchievements.map { it.id }.toSet()
        val secondIds = results[1].newlyUnlockedAchievements.map { it.id }.toSet()
        assertEquals(firstIds, secondIds)
        assertTrue(AchievementDefinition.FIRST_TRIP.id in firstIds)
        assertEquals(firstIds.size, store.getAllAchievements().size)
    }

    @Test
    fun `failed transaction rolls back and retry succeeds`() = runBlocking {
        val store = FakeStore(listOf(walk(1, 21, 1500.0))).apply { failNextInsert = true }
        val useCase = CompleteTripUseCase(store, { utc }, { millis(2026, 12, 21, 12) })

        val failed = useCase.complete(1)
        assertTrue(failed.isFailure)
        assertFalse(store.isSessionCompleted(1))
        assertTrue(store.getAllAchievements().isEmpty())

        val retried = useCase.complete(1).getOrThrow()
        assertTrue(store.isSessionCompleted(1))
        assertTrue(retried.newlyUnlockedAchievements.isNotEmpty())
    }

    @Test
    fun `reconcileAchievements recovers partially populated tables and saveMetadata sanitizes inputs`() = runBlocking {
        val store = FakeStore(
            sessions = listOf(walk(1, 20, 1500.0), walk(2, 21, 5500.0)),
            achievements = listOf(AchievementEntity(AchievementDefinition.FIRST_TRIP.id, millis(2026, 12, 20), 1L))
        )
        val useCase = CompleteTripUseCase(store, { utc }, { millis(2026, 12, 21, 12) })

        val added = useCase.reconcileAchievements().getOrThrow()
        assertTrue(added > 0)
        assertEquals(AchievementEvaluator.RULESET_VERSION, store.getBackfilledRulesetVersion())
        assertEquals(0, useCase.reconcileAchievements().getOrThrow())

        val saved = useCase.saveMetadata(1, "  My Walk  ", "  Great view  ", 4).getOrThrow()
        assertEquals("My Walk", saved.title)
        assertEquals("Great view", saved.note)
        assertEquals(4, saved.effortLevel)
        assertEquals("My Walk", store.getSessionById(1)?.title)

        val clamped = useCase.saveMetadata(1, "a".repeat(200), "b".repeat(800), 9).getOrThrow()
        assertEquals(80, clamped.title?.length)
        assertEquals(500, clamped.note?.length)
        assertEquals(null, clamped.effortLevel)
    }
}
