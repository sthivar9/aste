package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import java.util.Calendar
import java.util.Locale

enum class ProfileTimeFilter(val label: String) {
    WEEK("Week"),
    MONTH("Month"),
    ALL("All"),
    YEAR("Year")
}

enum class ProfileActivityScope(val label: String) {
    ACTIVE("Active"),   // Walk + Bike
    ALL("All"),         // Walk + Bike + Car
    DRIVE("Drive")      // Car only
}

data class DailyActivity(
    val dayLabel: String,
    val distanceMeters: Double,
    val isToday: Boolean
)

data class PersonalRecords(
    val longestDistance: RideSessionEntity? = null,
    val fastestSpeed: RideSessionEntity? = null,
    val bestWalkPace: RideSessionEntity? = null,
    val longestDuration: RideSessionEntity? = null,
    val biggestClimb: RideSessionEntity? = null
)

data class ModeSummary(
    val mode: String,
    val count: Int,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val avgSpeedKmH: Double
)

object ProfileStatsCalculator {

    private const val ONE_DAY_MILLIS = 86_400_000L

    fun filterSessions(
        sessions: List<RideSessionEntity>,
        timeFilter: ProfileTimeFilter,
        scope: ProfileActivityScope,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RideSessionEntity> {
        val minTime = when (timeFilter) {
            // Match calendar-day boundaries used by computeWeeklyBars & computeWeeklyActiveDistanceKm.
            ProfileTimeFilter.WEEK -> startOfDayMillis(nowMillis) - 6L * ONE_DAY_MILLIS
            ProfileTimeFilter.MONTH -> startOfDayMillis(nowMillis) - 29L * ONE_DAY_MILLIS
            ProfileTimeFilter.YEAR -> startOfDayMillis(nowMillis) - 364L * ONE_DAY_MILLIS
            ProfileTimeFilter.ALL -> Long.MIN_VALUE
        }

        return sessions.filter { session ->
            val inTime = session.startTimeMillis >= minTime
            val inScope = when (scope) {
                ProfileActivityScope.ACTIVE -> session.transportMode == "Walk" || session.transportMode == "Bike"
                ProfileActivityScope.ALL -> true
                ProfileActivityScope.DRIVE -> session.transportMode == "Car"
            }
            inTime && inScope
        }
    }

    fun computeWeeklyBars(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DailyActivity> {
        val dayLabels = arrayOf("S", "M", "T", "W", "T", "F", "S")
        val todayStart = startOfDayMillis(nowMillis)
        val buckets = DoubleArray(7)

        for (session in sessions) {
            val sessionDayStart = startOfDayMillis(session.startTimeMillis)
            val daysAgo = ((todayStart - sessionDayStart) / ONE_DAY_MILLIS).toInt()
            if (daysAgo in 0..6) {
                buckets[6 - daysAgo] += session.distanceMeters
            }
        }

        val cal = Calendar.getInstance()
        return (0..6).map { idx ->
            val daysAgo = 6 - idx
            cal.timeInMillis = todayStart - daysAgo * ONE_DAY_MILLIS
            val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0..6 (Sun..Sat)
            DailyActivity(
                dayLabel = dayLabels[dow],
                distanceMeters = buckets[idx],
                isToday = idx == 6
            )
        }
    }

    fun computeActiveStreakDays(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        if (sessions.isEmpty()) return 0
        val activeDays = sessions.map { startOfDayMillis(it.startTimeMillis) }.toSet()
        val todayStart = startOfDayMillis(nowMillis)

        // Allow streak to stay alive if user hasn't recorded today yet but was active yesterday.
        var cursor = if (activeDays.contains(todayStart)) {
            todayStart
        } else if (activeDays.contains(todayStart - ONE_DAY_MILLIS)) {
            todayStart - ONE_DAY_MILLIS
        } else {
            return 0
        }

        var streak = 0
        while (activeDays.contains(cursor)) {
            streak++
            cursor -= ONE_DAY_MILLIS
        }
        return streak
    }

    fun computePersonalRecords(sessions: List<RideSessionEntity>): PersonalRecords {
        if (sessions.isEmpty()) return PersonalRecords()
        val walkSessions = sessions.filter { it.transportMode == "Walk" && it.avgSpeedKmH >= 0.5 }
        return PersonalRecords(
            longestDistance = sessions.filter { it.distanceMeters > 0.0 }.maxByOrNull { it.distanceMeters },
            fastestSpeed = sessions.filter { it.maxSpeedKmH > 0.0 }.maxByOrNull { it.maxSpeedKmH },
            bestWalkPace = walkSessions.maxByOrNull { it.avgSpeedKmH },
            longestDuration = sessions.filter { it.durationSeconds > 0L }.maxByOrNull { it.durationSeconds },
            biggestClimb = sessions.filter { it.elevationGainMeters > 0.0 }.maxByOrNull { it.elevationGainMeters }
        )
    }

    fun computeModeBreakdown(sessions: List<RideSessionEntity>): List<ModeSummary> {
        return listOf("Walk", "Bike", "Car").map { mode ->
            val filtered = sessions.filter { it.transportMode == mode }
            val dist = filtered.sumOf { it.distanceMeters }
            val dur = filtered.sumOf { it.durationSeconds }
            ModeSummary(
                mode = mode,
                count = filtered.size,
                distanceMeters = dist,
                durationSeconds = dur,
                avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(dist, dur)
            )
        }
    }

    fun computeWeeklyActiveDistanceKm(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Double {
        val weekStart = startOfDayMillis(nowMillis) - 6L * ONE_DAY_MILLIS
        return sessions
            .filter {
                it.startTimeMillis >= weekStart &&
                    (it.transportMode == "Walk" || it.transportMode == "Bike")
            }
            .sumOf { it.distanceMeters } / 1000.0
    }

    fun initialsFromName(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "A"
            parts.size == 1 -> parts[0].take(1).uppercase(Locale.US)
            else -> (parts[0].take(1) + parts[1].take(1)).uppercase(Locale.US)
        }
    }

    private fun startOfDayMillis(timeMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = timeMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
