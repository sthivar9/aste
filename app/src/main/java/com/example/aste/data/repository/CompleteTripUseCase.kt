package com.example.aste.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.room.withTransaction
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.AchievementEvaluator
import com.example.aste.utils.PersonalRecordEvaluation
import com.example.aste.utils.SessionQualityValidator
import com.example.aste.utils.StreakCalculator
import com.example.aste.utils.TripPersonalRecordEvaluator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.TimeZone

data class TripCompletionResult(
    val session: RideSessionEntity,
    val trackPoints: List<TrackPointEntity>,
    val personalRecords: PersonalRecordEvaluation,
    val newlyUnlockedAchievements: List<AchievementEntity>,
    val currentStreakDays: Int,
    val longestStreakDays: Int
)

/**
 * Persistence abstraction for atomic, idempotent trip completion and achievement backfill.
 * Pure interface so completion concurrency, retry, and stale-state logic are JVM unit-testable.
 */
interface TripCompletionStore {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
    suspend fun getSessionById(sessionId: Long): RideSessionEntity?
    suspend fun getAllSessions(): List<RideSessionEntity>
    suspend fun getTrackPointsForSession(sessionId: Long): List<TrackPointEntity>
    suspend fun updateSession(session: RideSessionEntity)
    suspend fun updateSessionMetadata(sessionId: Long, title: String?, note: String?, effortLevel: Int?)
    suspend fun getAllAchievements(): List<AchievementEntity>
    suspend fun insertAchievements(achievements: List<AchievementEntity>)
    fun isSessionCompleted(sessionId: Long): Boolean
    fun markSessionCompleted(sessionId: Long)
    fun getBackfilledRulesetVersion(): Int
    fun setBackfilledRulesetVersion(version: Int)
}

/**
 * Room + SharedPreferences implementation of [TripCompletionStore].
 */
class RoomTripCompletionStore(
    private val db: AppDatabase,
    private val prefs: SharedPreferences
) : TripCompletionStore {

    constructor(context: Context, db: AppDatabase) : this(
        db = db,
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        db.withTransaction { block() }

    override suspend fun getSessionById(sessionId: Long): RideSessionEntity? =
        db.rideSessionDao().getSessionById(sessionId)

    override suspend fun getAllSessions(): List<RideSessionEntity> =
        db.rideSessionDao().getAllSessionsList()

    override suspend fun getTrackPointsForSession(sessionId: Long): List<TrackPointEntity> =
        db.rideSessionDao().getTrackPointsForSession(sessionId)

    override suspend fun updateSession(session: RideSessionEntity) =
        db.rideSessionDao().updateSession(session)

    override suspend fun updateSessionMetadata(
        sessionId: Long,
        title: String?,
        note: String?,
        effortLevel: Int?
    ) = db.rideSessionDao().updateSessionMetadata(sessionId, title, note, effortLevel)

    override suspend fun getAllAchievements(): List<AchievementEntity> =
        db.achievementDao().getAllAchievementsList()

    override suspend fun insertAchievements(achievements: List<AchievementEntity>) =
        db.achievementDao().insertAchievements(achievements)

    override fun isSessionCompleted(sessionId: Long): Boolean =
        getCompletedSet().contains(sessionId.toString())

    override fun markSessionCompleted(sessionId: Long) {
        val updated = getCompletedSet().toMutableSet().apply { add(sessionId.toString()) }
        // Keep bounded to the latest 1,000 sessions to avoid unbounded preference growth.
        val bounded = if (updated.size > MAX_TRACKED_COMPLETED_IDS) {
            updated.mapNotNull { it.toLongOrNull() }.sortedDescending().take(MAX_TRACKED_COMPLETED_IDS)
                .map { it.toString() }.toSet()
        } else {
            updated
        }
        prefs.edit().putStringSet(KEY_COMPLETED_SESSION_IDS, bounded).apply()
    }

    override fun getBackfilledRulesetVersion(): Int =
        prefs.getInt(KEY_RULESET_VERSION, 0)

    override fun setBackfilledRulesetVersion(version: Int) {
        prefs.edit().putInt(KEY_RULESET_VERSION, version).apply()
    }

    private fun getCompletedSet(): Set<String> =
        prefs.getStringSet(KEY_COMPLETED_SESSION_IDS, emptySet()) ?: emptySet()

    companion object {
        private const val PREFS_NAME = "trip_completion_prefs"
        private const val KEY_COMPLETED_SESSION_IDS = "completed_session_ids"
        private const val KEY_RULESET_VERSION = "achievement_ruleset_version"
        private const val MAX_TRACKED_COMPLETED_IDS = 1000
    }
}

/**
 * Coordinates atomic, idempotent trip completion, PR/achievement persistence,
 * metadata updates, and reliable partial-table achievement backfill.
 */
class CompleteTripUseCase(
    private val store: TripCompletionStore,
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val completionMutex = Mutex()
    private val backfillMutex = Mutex()

    suspend fun complete(sessionId: Long): Result<TripCompletionResult> =
        completionMutex.withLock {
            runCatching {
                val tz = timeZoneProvider()
                val now = clockMillis()
                val result = store.runInTransaction {
                    val existing = store.getSessionById(sessionId)
                        ?: throw IllegalStateException("Session $sessionId not found")
                    val allSessions = store.getAllSessions()
                    val trackPoints = store.getTrackPointsForSession(sessionId)
                    val alreadyCompleted = store.isSessionCompleted(sessionId)

                    val prEval = TripPersonalRecordEvaluator.evaluate(existing, allSessions)
                    val streak = StreakCalculator.calculate(
                        sessions = allSessions,
                        nowMillis = now,
                        timeZone = tz
                    )

                    if (alreadyCompleted) {
                        val existingForSession = store.getAllAchievements()
                            .filter { it.sessionId == sessionId }
                        return@runInTransaction TripCompletionResult(
                            session = existing,
                            trackPoints = trackPoints,
                            personalRecords = prEval,
                            newlyUnlockedAchievements = existingForSession,
                            currentStreakDays = streak.currentStreakDays,
                            longestStreakDays = streak.longestStreakDays
                        )
                    }

                    // Persist isPersonalRecord strictly for numeric PRs (distinct from isFirstInMode).
                    val updatedSession = if (existing.isPersonalRecord != prEval.hasAnyRecord) {
                        existing.copy(isPersonalRecord = prEval.hasAnyRecord).also {
                            store.updateSession(it)
                        }
                    } else {
                        existing
                    }

                    val alreadyUnlocked = store.getAllAchievements().map { it.id }.toSet()
                    val sessionsWithUpdated = allSessions.map {
                        if (it.id == updatedSession.id) updatedSession else it
                    }
                    val newlyUnlocked = AchievementEvaluator.evaluateNewAchievements(
                        session = updatedSession,
                        allSessionsIncludingCurrent = sessionsWithUpdated,
                        alreadyUnlockedIds = alreadyUnlocked,
                        timeZone = tz
                    )
                    if (newlyUnlocked.isNotEmpty()) {
                        store.insertAchievements(newlyUnlocked)
                    }

                    TripCompletionResult(
                        session = updatedSession,
                        trackPoints = trackPoints,
                        personalRecords = prEval,
                        newlyUnlockedAchievements = newlyUnlocked,
                        currentStreakDays = streak.currentStreakDays,
                        longestStreakDays = streak.longestStreakDays
                    )
                }
                // Mark completed only after the DB transaction commits successfully so failures are retryable.
                store.markSessionCompleted(sessionId)
                result
            }
        }

    /**
     * Loads a previously completed session (e.g., after process recreation) without mutating DB state.
     */
    suspend fun loadSummary(sessionId: Long): Result<TripCompletionResult> = runCatching {
        val tz = timeZoneProvider()
        val now = clockMillis()
        val session = store.getSessionById(sessionId)
            ?: throw IllegalStateException("Session $sessionId not found")
        val allSessions = store.getAllSessions()
        val trackPoints = store.getTrackPointsForSession(sessionId)
        val prEval = TripPersonalRecordEvaluator.evaluate(session, allSessions)
        val streak = StreakCalculator.calculate(allSessions, nowMillis = now, timeZone = tz)
        val unlockedForSession = store.getAllAchievements().filter { it.sessionId == sessionId }
        TripCompletionResult(
            session = session,
            trackPoints = trackPoints,
            personalRecords = prEval,
            newlyUnlockedAchievements = unlockedForSession,
            currentStreakDays = streak.currentStreakDays,
            longestStreakDays = streak.longestStreakDays
        )
    }

    /**
     * Idempotently reconciles any missing eligible achievements regardless of whether the table
     * is empty or partially populated. Safe to call on every startup.
     */
    suspend fun reconcileAchievements(): Result<Int> = backfillMutex.withLock {
        runCatching {
            val tz = timeZoneProvider()
            val insertedCount = store.runInTransaction {
                val allSessions = store.getAllSessions()
                if (allSessions.isEmpty()) return@runInTransaction 0
                val existingIds = store.getAllAchievements().map { it.id }.toSet()
                val missing = AchievementEvaluator.evaluateBackfill(
                    allSessions = allSessions,
                    alreadyUnlockedIds = existingIds,
                    timeZone = tz
                )
                if (missing.isNotEmpty()) {
                    store.insertAchievements(missing)
                }
                missing.size
            }
            if (store.getBackfilledRulesetVersion() < AchievementEvaluator.RULESET_VERSION) {
                store.setBackfilledRulesetVersion(AchievementEvaluator.RULESET_VERSION)
            }
            insertedCount
        }
    }

    /**
     * Sanitizes, persists, and returns the updated [RideSessionEntity].
     */
    suspend fun saveMetadata(
        sessionId: Long,
        title: String?,
        note: String?,
        effortLevel: Int?
    ): Result<RideSessionEntity> = runCatching {
        val cleanTitle = SessionQualityValidator.sanitizeTitle(title)
        val cleanNote = SessionQualityValidator.sanitizeNote(note)
        val cleanEffort = SessionQualityValidator.sanitizeEffort(effortLevel)

        store.runInTransaction {
            val existing = store.getSessionById(sessionId)
                ?: throw IllegalStateException("Session $sessionId not found")
            store.updateSessionMetadata(sessionId, cleanTitle, cleanNote, cleanEffort)
            existing.copy(
                title = cleanTitle,
                note = cleanNote,
                effortLevel = cleanEffort
            )
        }
    }
}
