package com.example.aste.utils

import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class AchievementCategory(val label: String) {
    TRIP_COUNT("Milestones"),
    DISTANCE("Distance"),
    STREAK("Consistency"),
    ELEVATION("Elevation"),
    SPECIAL("Special")
}

enum class AchievementDefinition(
    val id: String,
    val title: String,
    val description: String,
    val category: AchievementCategory
) {
    // 1. Trip count & mode milestones
    FIRST_TRIP("first_trip", "First Trip", "Completed your very first trip", AchievementCategory.TRIP_COUNT),
    FIRST_WALK("first_walk", "First Walk", "Completed your first walk", AchievementCategory.TRIP_COUNT),
    FIRST_BIKE("first_bike", "First Ride", "Completed your first bike ride", AchievementCategory.TRIP_COUNT),
    FIRST_CAR("first_car", "First Drive", "Completed your first drive", AchievementCategory.TRIP_COUNT),
    TRIPS_5("trips_5", "5 Trips", "Completed 5 trips", AchievementCategory.TRIP_COUNT),
    TRIPS_10("trips_10", "10 Trips", "Completed 10 trips", AchievementCategory.TRIP_COUNT),
    TRIPS_25("trips_25", "25 Trips", "Completed 25 trips", AchievementCategory.TRIP_COUNT),
    TRIPS_50("trips_50", "50 Trips", "Completed 50 trips", AchievementCategory.TRIP_COUNT),
    TRIPS_100("trips_100", "100 Trips", "Completed 100 trips", AchievementCategory.TRIP_COUNT),

    // 2. Distance milestones (Single & Cumulative)
    SINGLE_1KM("single_1km", "1 km Trip", "Covered 1 km in a single trip", AchievementCategory.DISTANCE),
    SINGLE_5KM("single_5km", "5 km Trip", "Covered 5 km in a single trip", AchievementCategory.DISTANCE),
    SINGLE_10KM("single_10km", "10 km Trip", "Covered 10 km in a single trip", AchievementCategory.DISTANCE),
    SINGLE_25KM("single_25km", "25 km Trip", "Covered 25 km in a single trip", AchievementCategory.DISTANCE),
    TOTAL_10KM("total_10km", "10 km Total", "Reached 10 km cumulative distance", AchievementCategory.DISTANCE),
    TOTAL_50KM("total_50km", "50 km Total", "Reached 50 km cumulative distance", AchievementCategory.DISTANCE),
    TOTAL_100KM("total_100km", "100 km Total", "Reached 100 km cumulative distance", AchievementCategory.DISTANCE),
    TOTAL_500KM("total_500km", "500 km Total", "Reached 500 km cumulative distance", AchievementCategory.DISTANCE),

    // 3. Consistency streaks
    STREAK_3("streak_3", "3-Day Streak", "Active 3 days in a row", AchievementCategory.STREAK),
    STREAK_7("streak_7", "7-Day Streak", "Active 7 days in a row", AchievementCategory.STREAK),
    STREAK_14("streak_14", "14-Day Streak", "Active 14 days in a row", AchievementCategory.STREAK),
    STREAK_30("streak_30", "30-Day Streak", "Active 30 days in a row", AchievementCategory.STREAK),

    // 4. Elevation climb milestones
    CLIMB_50M("climb_50m", "50 m Climb", "Climbed 50 m in a single trip", AchievementCategory.ELEVATION),
    CLIMB_150M("climb_150m", "150 m Climb", "Climbed 150 m in a single trip", AchievementCategory.ELEVATION),
    CLIMB_300M("climb_300m", "300 m Climb", "Climbed 300 m in a single trip", AchievementCategory.ELEVATION),
    TOTAL_CLIMB_500M("total_climb_500m", "500 m Climbed", "Climbed 500 m total", AchievementCategory.ELEVATION),
    TOTAL_CLIMB_1000M("total_climb_1000m", "1,000 m Climbed", "Climbed 1,000 m total", AchievementCategory.ELEVATION),

    // 5. Time-of-day / special badges
    EARLY_BIRD("early_bird", "Early Bird", "Started a trip before 7:00 AM", AchievementCategory.SPECIAL),
    NIGHT_OWL("night_owl", "Night Owl", "Started a trip at or after 9:00 PM", AchievementCategory.SPECIAL),
    WEEKEND_WARRIOR("weekend_warrior", "Weekend Warrior", "Completed a trip on a weekend", AchievementCategory.SPECIAL);

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String): AchievementDefinition? = byId[id]
    }
}

object AchievementEvaluator {

    fun evaluateNewAchievements(
        session: RideSessionEntity,
        allSessionsIncludingCurrent: List<RideSessionEntity>,
        alreadyUnlockedIds: Set<String>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AchievementEntity> {
        val unlocked = mutableListOf<AchievementEntity>()
        val now = session.endTimeMillis.takeIf { it > 0L } ?: session.startTimeMillis

        fun unlock(def: AchievementDefinition, snapshot: String? = null) {
            if (def.id !in alreadyUnlockedIds && unlocked.none { it.id == def.id }) {
                unlocked += AchievementEntity(
                    id = def.id,
                    unlockedAtMillis = now,
                    sessionId = session.id.takeIf { it > 0L },
                    valueSnapshot = snapshot
                )
            }
        }

        val totalTrips = allSessionsIncludingCurrent.size
        val totalDistanceMeters = allSessionsIncludingCurrent.sumOf { it.distanceMeters }
        val totalClimbMeters = allSessionsIncludingCurrent.sumOf { it.elevationGainMeters }
        val maxStreak = computeMaxStreakDays(allSessionsIncludingCurrent, zoneId)

        // 1. Trip count & mode
        if (totalTrips >= 1) unlock(AchievementDefinition.FIRST_TRIP)
        when (session.transportMode) {
            "Walk" -> unlock(AchievementDefinition.FIRST_WALK)
            "Bike" -> unlock(AchievementDefinition.FIRST_BIKE)
            "Car" -> unlock(AchievementDefinition.FIRST_CAR)
        }
        if (totalTrips >= 5) unlock(AchievementDefinition.TRIPS_5, "$totalTrips trips")
        if (totalTrips >= 10) unlock(AchievementDefinition.TRIPS_10, "$totalTrips trips")
        if (totalTrips >= 25) unlock(AchievementDefinition.TRIPS_25, "$totalTrips trips")
        if (totalTrips >= 50) unlock(AchievementDefinition.TRIPS_50, "$totalTrips trips")
        if (totalTrips >= 100) unlock(AchievementDefinition.TRIPS_100, "$totalTrips trips")

        // 2. Distance
        if (session.distanceMeters >= 1_000.0) unlock(AchievementDefinition.SINGLE_1KM)
        if (session.distanceMeters >= 5_000.0) unlock(AchievementDefinition.SINGLE_5KM)
        if (session.distanceMeters >= 10_000.0) unlock(AchievementDefinition.SINGLE_10KM)
        if (session.distanceMeters >= 25_000.0) unlock(AchievementDefinition.SINGLE_25KM)

        if (totalDistanceMeters >= 10_000.0) unlock(AchievementDefinition.TOTAL_10KM)
        if (totalDistanceMeters >= 50_000.0) unlock(AchievementDefinition.TOTAL_50KM)
        if (totalDistanceMeters >= 100_000.0) unlock(AchievementDefinition.TOTAL_100KM)
        if (totalDistanceMeters >= 500_000.0) unlock(AchievementDefinition.TOTAL_500KM)

        // 3. Consistency streaks
        if (maxStreak >= 3) unlock(AchievementDefinition.STREAK_3, "$maxStreak days")
        if (maxStreak >= 7) unlock(AchievementDefinition.STREAK_7, "$maxStreak days")
        if (maxStreak >= 14) unlock(AchievementDefinition.STREAK_14, "$maxStreak days")
        if (maxStreak >= 30) unlock(AchievementDefinition.STREAK_30, "$maxStreak days")

        // 4. Elevation climb
        if (session.elevationGainMeters >= 50.0) unlock(AchievementDefinition.CLIMB_50M)
        if (session.elevationGainMeters >= 150.0) unlock(AchievementDefinition.CLIMB_150M)
        if (session.elevationGainMeters >= 300.0) unlock(AchievementDefinition.CLIMB_300M)
        if (totalClimbMeters >= 500.0) unlock(AchievementDefinition.TOTAL_CLIMB_500M)
        if (totalClimbMeters >= 1_000.0) unlock(AchievementDefinition.TOTAL_CLIMB_1000M)

        // 5. Time-of-day / special
        val zonedStart = Instant.ofEpochMilli(session.startTimeMillis).atZone(zoneId)
        if (zonedStart.hour < 7) unlock(AchievementDefinition.EARLY_BIRD)
        if (zonedStart.hour >= 21) unlock(AchievementDefinition.NIGHT_OWL)
        if (zonedStart.dayOfWeek == DayOfWeek.SATURDAY || zonedStart.dayOfWeek == DayOfWeek.SUNDAY) {
            unlock(AchievementDefinition.WEEKEND_WARRIOR)
        }

        return unlocked
    }

    fun evaluateBackfill(
        allSessions: List<RideSessionEntity>,
        alreadyUnlockedIds: Set<String>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AchievementEntity> {
        if (allSessions.isEmpty()) return emptyList()
        val sorted = allSessions.sortedBy { it.startTimeMillis }
        val seenIds = alreadyUnlockedIds.toMutableSet()
        val results = mutableListOf<AchievementEntity>()
        val runningHistory = mutableListOf<RideSessionEntity>()

        for (session in sorted) {
            runningHistory += session
            val newlyUnlocked = evaluateNewAchievements(
                session = session,
                allSessionsIncludingCurrent = runningHistory,
                alreadyUnlockedIds = seenIds,
                zoneId = zoneId
            )
            results += newlyUnlocked
            seenIds += newlyUnlocked.map { it.id }
        }
        return results
    }

    internal fun computeMaxStreakDays(
        sessions: List<RideSessionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        if (sessions.isEmpty()) return 0
        val dates: List<LocalDate> = sessions
            .map { Instant.ofEpochMilli(it.startTimeMillis).atZone(zoneId).toLocalDate() }
            .distinct()
            .sorted()

        var maxStreak = 1
        var currentStreak = 1
        for (i in 1 until dates.size) {
            if (dates[i] == dates[i - 1].plusDays(1)) {
                currentStreak++
                if (currentStreak > maxStreak) maxStreak = currentStreak
            } else {
                currentStreak = 1
            }
        }
        return maxStreak
    }
}
