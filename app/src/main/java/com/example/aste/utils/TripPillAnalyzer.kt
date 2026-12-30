package com.example.aste.utils

import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class TripTileBadgeTone(val colorArgb: Int) {
    GOLD(0xFFFBBF24.toInt()),
    AMBER(0xFFF59E0B.toInt()),
    TEAL(0xFF2DD4BF.toInt()),
    BLUE(0xFF38BDF8.toInt()),
    PURPLE(0xFFA855F7.toInt()),
    CORAL(0xFFFB923C.toInt()),
    GREEN(0xFF10B981.toInt())
}

data class TripTileBadge(
    val id: String,
    val label: String,
    val iconKey: String,
    val tone: TripTileBadgeTone
)

data class TripPillDecision(
    val badge: TripTileBadge?,
    val score: Int,
    val reason: String
)

/**
 * Analyses a saved trip against the user's history and linked achievements to decide
 * whether to show a uniqueness/achievement pill on the Trips tile and which single
 * highest-priority pill best represents the trip.
 *
 * Pure-JVM (API 24+ compatible via Calendar/TimeZone) and unit-testable.
 */
object TripPillAnalyzer {

    const val MIN_PILL_SCORE = 50
    private const val MIN_QUALITY_DISTANCE_METERS = 100.0
    private const val MIN_QUALITY_DURATION_SECONDS = 60L

    /**
     * Evaluates candidate uniqueness and achievement signals for [session] and returns
     * the winning pill or `null` when nothing clears [MIN_PILL_SCORE].
     */
    fun analyze(
        session: RideSessionEntity,
        allSessions: List<RideSessionEntity>,
        unlockedForSession: List<AchievementEntity>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): TripPillDecision {
        val candidates = mutableListOf<TripPillDecision>()
        val linkedIds = unlockedForSession.map { it.id }.toSet()

        // 1. Persisted Personal Best (highest priority, always shown even on short milestones)
        if (session.isPersonalRecord) {
            candidates += TripPillDecision(
                badge = TripTileBadge("pr", "Personal Best", "medal", TripTileBadgeTone.GOLD),
                score = 100,
                reason = "Set a new personal record in ${session.transportMode} mode"
            )
        }

        val eligibleAll = allSessions.filter { SessionQualityValidator.isEligibleSession(it) }
        val sameMode = eligibleAll.filter { it.transportMode == session.transportMode }
        val isQualityTrip = SessionQualityValidator.isEligibleSession(session) &&
            (session.distanceMeters >= MIN_QUALITY_DISTANCE_METERS ||
                session.durationSeconds >= MIN_QUALITY_DURATION_SECONDS)

        // 2. Relative standout comparisons (requires >= 2 eligible trips to avoid false crowns)
        if (isQualityTrip && eligibleAll.size >= 2) {
            val maxDist = eligibleAll.maxOf { it.distanceMeters }
            if (session.distanceMeters >= maxDist && session.distanceMeters >= 250.0 &&
                eligibleAll.count { it.distanceMeters == maxDist } == 1
            ) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("longest_trip", "Longest Trip", "trophy", TripTileBadgeTone.GOLD),
                    score = 95,
                    reason = "Unique longest trip recorded overall"
                )
            }

            val maxClimb = eligibleAll.maxOf { it.elevationGainMeters }
            if (session.elevationGainMeters >= maxClimb && maxClimb >= 25.0 &&
                eligibleAll.count { it.elevationGainMeters == maxClimb } == 1
            ) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("biggest_climb", "Biggest Climb", "mountain", TripTileBadgeTone.TEAL),
                    score = 90,
                    reason = "Unique highest elevation gain overall"
                )
            }
        }

        if (isQualityTrip && sameMode.size >= 2) {
            val maxSpeed = sameMode.maxOf { it.maxSpeedKmH }
            if (session.maxSpeedKmH >= maxSpeed && maxSpeed >= 10.0 &&
                sameMode.count { it.maxSpeedKmH == maxSpeed } == 1
            ) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("fastest_mode", "Fastest", "bolt", TripTileBadgeTone.AMBER),
                    score = 86,
                    reason = "Fastest peak speed in ${session.transportMode} mode"
                )
            }

            if (session.transportMode == "Walk" && session.avgSpeedKmH > 0.0) {
                val bestAvgSpeed = sameMode.filter { it.distanceMeters >= 100.0 && it.avgSpeedKmH > 0.0 }
                    .maxOfOrNull { it.avgSpeedKmH }
                if (bestAvgSpeed != null && session.avgSpeedKmH >= bestAvgSpeed &&
                    sameMode.count { it.distanceMeters >= 100.0 && it.avgSpeedKmH == bestAvgSpeed } == 1
                ) {
                    candidates += TripPillDecision(
                        badge = TripTileBadge("best_pace", "Best Pace", "speed", TripTileBadgeTone.GREEN),
                        score = 82,
                        reason = "Fastest average walking pace"
                    )
                }
            }
        }

        // 3. Linked persisted achievements earned on this trip
        linkedIds.forEach { id ->
            achievementToCandidate(id, session.transportMode)?.let { candidates += it }
        }

        // 4. Contextual uniqueness signals (only for valid quality trips)
        if (isQualityTrip) {
            if (session.distanceMeters >= 25_000.0) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("long_haul", "Long Haul", "route", TripTileBadgeTone.BLUE),
                    score = 74,
                    reason = "Single trip of 25 km or more"
                )
            }

            if (session.elevationGainMeters >= 100.0) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("climber", "Climber", "mountain", TripTileBadgeTone.TEAL),
                    score = 70,
                    reason = "Climbed 100 m or more"
                )
            }

            val cal = Calendar.getInstance(timeZone).apply { timeInMillis = session.startTimeMillis }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)

            if (hour >= 21 || hour < 5) {
                val nightLabel = when (session.transportMode) {
                    "Bike" -> "Night Ride"
                    "Car" -> "Night Drive"
                    else -> "Night Walk"
                }
                candidates += TripPillDecision(
                    badge = TripTileBadge("night_trip", nightLabel, "night", TripTileBadgeTone.PURPLE),
                    score = 64,
                    reason = "Started between 9 PM and 5 AM"
                )
            } else if (hour in 5..6) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("early_bird", "Early Bird", "sunrise", TripTileBadgeTone.BLUE),
                    score = 62,
                    reason = "Started before 7 AM"
                )
            }

            if ((session.transportMode == "Bike" || session.transportMode == "Car") &&
                session.maxSpeedKmH >= 50.0
            ) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("speedster", "Speedster", "bolt", TripTileBadgeTone.AMBER),
                    score = 58,
                    reason = "Reached 50 km/h or higher"
                )
            }

            if (session.effortLevel == 5) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("max_effort", "Max Effort", "fire", TripTileBadgeTone.CORAL),
                    score = 56,
                    reason = "Logged as maximum effort"
                )
            }

            if ((dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) &&
                session.distanceMeters >= 1_000.0
            ) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("weekend", "Weekend", "weekend", TripTileBadgeTone.CORAL),
                    score = 52,
                    reason = "Weekend trip of 1 km or more"
                )
            }

            if (session.durationSeconds >= 1_800L) {
                candidates += TripPillDecision(
                    badge = TripTileBadge("long_session", "30m+", "timer", TripTileBadgeTone.BLUE),
                    score = 48, // Below MIN_PILL_SCORE unless raised later — keeps ordinary long trips clean
                    reason = "Duration 30 minutes or longer"
                )
            }
        }

        val winner = candidates.maxWithOrNull(
            compareBy<TripPillDecision> { it.score }.thenBy { it.badge?.id.orEmpty() }
        )
        return if (winner != null && winner.score >= MIN_PILL_SCORE) {
            winner
        } else {
            TripPillDecision(badge = null, score = winner?.score ?: 0, reason = "No standout pill warranted")
        }
    }

    /**
     * Convenience map computing one optional [TripTileBadge] per session ID for a list screen.
     */
    fun analyzeAll(
        sessions: List<RideSessionEntity>,
        achievements: List<AchievementEntity>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Map<Long, TripTileBadge?> {
        val bySession = achievements.filter { it.sessionId != null }.groupBy { it.sessionId!! }
        return sessions.associate { session ->
            val decision = analyze(
                session = session,
                allSessions = sessions,
                unlockedForSession = bySession[session.id].orEmpty(),
                timeZone = timeZone
            )
            session.id to decision.badge
        }
    }

    /**
     * Builds compact flat pills representing the user's real unlocked achievements for
     * the top Trips page strip (deduplicated, ordered most recent first).
     */
    fun buildUnlockedStripPills(
        achievements: List<AchievementEntity>,
        maxCount: Int = 10
    ): List<TripTileBadge> {
        if (achievements.isEmpty() || maxCount <= 0) return emptyList()
        val seen = mutableSetOf<String>()
        return achievements
            .sortedByDescending { it.unlockedAtMillis }
            .mapNotNull { entity ->
                if (!seen.add(entity.id)) return@mapNotNull null
                val def = AchievementDefinition.fromId(entity.id) ?: return@mapNotNull null
                val tone = when (def.category) {
                    AchievementCategory.TRIP_COUNT -> TripTileBadgeTone.GOLD
                    AchievementCategory.DISTANCE -> TripTileBadgeTone.BLUE
                    AchievementCategory.STREAK -> TripTileBadgeTone.CORAL
                    AchievementCategory.ELEVATION -> TripTileBadgeTone.TEAL
                    AchievementCategory.SPECIAL -> when (def) {
                        AchievementDefinition.SPEED_STARTER -> TripTileBadgeTone.AMBER
                        AchievementDefinition.NIGHT_OWL -> TripTileBadgeTone.PURPLE
                        AchievementDefinition.PIONEER -> TripTileBadgeTone.BLUE
                        else -> TripTileBadgeTone.CORAL
                    }
                }
                val iconKey = when (def) {
                    AchievementDefinition.FIRST_WALK -> "walk"
                    AchievementDefinition.FIRST_BIKE -> "bike"
                    AchievementDefinition.FIRST_CAR -> "car"
                    AchievementDefinition.SPEED_STARTER -> "bolt"
                    AchievementDefinition.EARLY_BIRD -> "sunrise"
                    AchievementDefinition.NIGHT_OWL -> "night"
                    AchievementDefinition.WEEKEND_WARRIOR -> "weekend"
                    AchievementDefinition.PIONEER -> "flag"
                    else -> when (def.category) {
                        AchievementCategory.TRIP_COUNT -> "trophy"
                        AchievementCategory.DISTANCE -> "route"
                        AchievementCategory.STREAK -> "fire"
                        AchievementCategory.ELEVATION -> "mountain"
                        AchievementCategory.SPECIAL -> "medal"
                    }
                }
                TripTileBadge(id = def.id, label = def.title, iconKey = iconKey, tone = tone)
            }
            .take(maxCount)
    }

    fun formatRightDistance(distanceMeters: Double): String {
        val safe = distanceMeters.coerceAtLeast(0.0)
        return if (safe >= 1000.0) {
            String.format(Locale.US, "%.2f km", safe / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", safe)
        }
    }

    fun formatRightMeta(durationSeconds: Long, elevationGainMeters: Double): String {
        val dur = formatDuration(durationSeconds.coerceAtLeast(0L))
        return if (elevationGainMeters >= 1.0) {
            String.format(Locale.US, "%s • +%.0fm", dur, elevationGainMeters)
        } else {
            dur
        }
    }

    private fun achievementToCandidate(id: String, mode: String): TripPillDecision? {
        val def = AchievementDefinition.fromId(id) ?: return null
        return when (def) {
            AchievementDefinition.FIRST_TRIP ->
                TripPillDecision(TripTileBadge(id, "First Trip", "trophy", TripTileBadgeTone.GOLD), 79, def.description)
            AchievementDefinition.FIRST_BIKE ->
                TripPillDecision(TripTileBadge(id, "First Ride", "bike", TripTileBadgeTone.AMBER), 78, def.description)
            AchievementDefinition.FIRST_WALK ->
                TripPillDecision(TripTileBadge(id, "First Walk", "walk", TripTileBadgeTone.GREEN), 78, def.description)
            AchievementDefinition.FIRST_CAR ->
                TripPillDecision(TripTileBadge(id, "First Drive", "car", TripTileBadgeTone.BLUE), 78, def.description)
            AchievementDefinition.TRIPS_100, AchievementDefinition.TRIPS_50,
            AchievementDefinition.TRIPS_25, AchievementDefinition.TRIPS_10, AchievementDefinition.TRIPS_5 ->
                TripPillDecision(TripTileBadge(id, def.title, "trophy", TripTileBadgeTone.GOLD), 77, def.description)
            AchievementDefinition.SINGLE_25KM, AchievementDefinition.SINGLE_10KM,
            AchievementDefinition.SINGLE_5KM, AchievementDefinition.SINGLE_1KM ->
                TripPillDecision(TripTileBadge(id, def.title, "route", TripTileBadgeTone.BLUE), 75, def.description)
            AchievementDefinition.CLIMB_300M, AchievementDefinition.CLIMB_150M, AchievementDefinition.CLIMB_50M ->
                TripPillDecision(TripTileBadge(id, def.title, "mountain", TripTileBadgeTone.TEAL), 72, def.description)
            AchievementDefinition.STREAK_30, AchievementDefinition.STREAK_14,
            AchievementDefinition.STREAK_7, AchievementDefinition.STREAK_3 ->
                TripPillDecision(TripTileBadge(id, def.title, "fire", TripTileBadgeTone.CORAL), 71, def.description)
            AchievementDefinition.NIGHT_OWL -> {
                val label = if (mode == "Bike") "Night Ride" else if (mode == "Car") "Night Drive" else "Night Owl"
                TripPillDecision(TripTileBadge(id, label, "night", TripTileBadgeTone.PURPLE), 68, def.description)
            }
            AchievementDefinition.EARLY_BIRD ->
                TripPillDecision(TripTileBadge(id, "Early Bird", "sunrise", TripTileBadgeTone.BLUE), 66, def.description)
            AchievementDefinition.SPEED_STARTER ->
                TripPillDecision(TripTileBadge(id, "Speedster", "bolt", TripTileBadgeTone.AMBER), 65, def.description)
            AchievementDefinition.PIONEER ->
                TripPillDecision(TripTileBadge(id, "Pioneer", "flag", TripTileBadgeTone.BLUE), 60, def.description)
            AchievementDefinition.WEEKEND_WARRIOR ->
                TripPillDecision(TripTileBadge(id, "Weekend", "weekend", TripTileBadgeTone.CORAL), 55, def.description)
            AchievementDefinition.TOTAL_500KM, AchievementDefinition.TOTAL_100KM,
            AchievementDefinition.TOTAL_50KM, AchievementDefinition.TOTAL_10KM,
            AchievementDefinition.TOTAL_CLIMB_1000M, AchievementDefinition.TOTAL_CLIMB_500M ->
                TripPillDecision(TripTileBadge(id, def.title, "medal", TripTileBadgeTone.PURPLE), 67, def.description)
        }
    }
}
