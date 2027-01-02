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
    ALL("All"),         // Walk + Bike + Car
    BIKE("Bike"),       // Bike only
    CAR("Car"),         // Car only
    ACTIVE("Active"),   // Legacy: Walk + Bike
    DRIVE("Drive")      // Legacy alias for Car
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
    private val SHORT_MONTH_LABELS = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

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
                ProfileActivityScope.ALL -> true
                ProfileActivityScope.BIKE -> session.transportMode == "Bike"
                ProfileActivityScope.CAR, ProfileActivityScope.DRIVE -> session.transportMode == "Car"
                ProfileActivityScope.ACTIVE -> session.transportMode == "Walk" || session.transportMode == "Bike"
            }
            inTime && inScope
        }
    }

    /**
     * Computes chart buckets matching the active [timeFilter]:
     * - WEEK:  Last 7 days (S M T W T F S)
     * - MONTH: Last 30 days (day-of-month labels)
     * - YEAR:  Last 12 calendar months (Jan..Dec)
     * - ALL:   Monthly span from earliest trip to today (min 6 months; yearly if > 24 months)
     */
    fun computeTrendBars(
        sessions: List<RideSessionEntity>,
        timeFilter: ProfileTimeFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DailyActivity> = when (timeFilter) {
        ProfileTimeFilter.WEEK -> computeWeeklyBars(sessions, nowMillis)
        ProfileTimeFilter.MONTH -> computeLast30DaysBars(sessions, nowMillis)
        ProfileTimeFilter.YEAR -> computeMonthlyBars(sessions, monthCount = 12, nowMillis = nowMillis)
        ProfileTimeFilter.ALL -> computeAllTimeBars(sessions, nowMillis)
    }

    fun computeWeeklyBars(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DailyActivity> {
        val dayLabels = arrayOf("S", "M", "T", "W", "T", "F", "S")
        val distanceByDay = HashMap<Long, Double>()
        for (session in sessions) {
            val dayKey = startOfDayMillis(session.startTimeMillis)
            distanceByDay[dayKey] = (distanceByDay[dayKey] ?: 0.0) + session.distanceMeters
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDayMillis(nowMillis)
            add(Calendar.DAY_OF_YEAR, -6)
        }

        return (0..6).map { idx ->
            val bucketStart = cal.timeInMillis
            val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0..6 (Sun..Sat)
            val activity = DailyActivity(
                dayLabel = dayLabels[dow],
                distanceMeters = distanceByDay[bucketStart] ?: 0.0,
                isToday = idx == 6
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
            activity
        }
    }

    private fun computeLast30DaysBars(
        sessions: List<RideSessionEntity>,
        nowMillis: Long
    ): List<DailyActivity> {
        val distanceByDay = HashMap<Long, Double>()
        for (session in sessions) {
            val dayKey = startOfDayMillis(session.startTimeMillis)
            distanceByDay[dayKey] = (distanceByDay[dayKey] ?: 0.0) + session.distanceMeters
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDayMillis(nowMillis)
            add(Calendar.DAY_OF_YEAR, -29)
        }

        return (0..29).map { idx ->
            val bucketStart = cal.timeInMillis
            val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
            val activity = DailyActivity(
                dayLabel = dayOfMonth.toString(),
                distanceMeters = distanceByDay[bucketStart] ?: 0.0,
                isToday = idx == 29
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
            activity
        }
    }

    private fun computeMonthlyBars(
        sessions: List<RideSessionEntity>,
        monthCount: Int,
        nowMillis: Long
    ): List<DailyActivity> {
        val safeCount = monthCount.coerceAtLeast(2)
        val distanceByMonth = HashMap<Int, Double>()
        val tempCal = Calendar.getInstance()
        for (session in sessions) {
            tempCal.timeInMillis = session.startTimeMillis
            val key = tempCal.get(Calendar.YEAR) * 12 + tempCal.get(Calendar.MONTH)
            distanceByMonth[key] = (distanceByMonth[key] ?: 0.0) + session.distanceMeters
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -(safeCount - 1))
        }

        return (0 until safeCount).map { idx ->
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH)
            val key = year * 12 + month
            val activity = DailyActivity(
                dayLabel = SHORT_MONTH_LABELS[month],
                distanceMeters = distanceByMonth[key] ?: 0.0,
                isToday = idx == safeCount - 1
            )
            cal.add(Calendar.MONTH, 1)
            activity
        }
    }

    private fun computeAllTimeBars(
        sessions: List<RideSessionEntity>,
        nowMillis: Long
    ): List<DailyActivity> {
        if (sessions.isEmpty()) {
            return computeMonthlyBars(sessions, monthCount = 6, nowMillis = nowMillis)
        }

        val earliestMillis = sessions.minOf { it.startTimeMillis }.coerceAtMost(nowMillis)
        val startCal = Calendar.getInstance().apply { timeInMillis = earliestMillis }
        val endCal = Calendar.getInstance().apply { timeInMillis = nowMillis }

        val monthsSpan = (endCal.get(Calendar.YEAR) - startCal.get(Calendar.YEAR)) * 12 +
                (endCal.get(Calendar.MONTH) - startCal.get(Calendar.MONTH)) + 1

        // Use monthly buckets up to 24 months (minimum 6 so the chart always has a clean curve)
        if (monthsSpan <= 24) {
            return computeMonthlyBars(
                sessions = sessions,
                monthCount = monthsSpan.coerceAtLeast(6),
                nowMillis = nowMillis
            )
        }

        // For multi-year histories (> 24 months), group by calendar year
        val distanceByYear = HashMap<Int, Double>()
        val tempCal = Calendar.getInstance()
        for (session in sessions) {
            tempCal.timeInMillis = session.startTimeMillis
            val year = tempCal.get(Calendar.YEAR)
            distanceByYear[year] = (distanceByYear[year] ?: 0.0) + session.distanceMeters
        }

        val firstYear = startCal.get(Calendar.YEAR)
        val currentYear = endCal.get(Calendar.YEAR)
        return (firstYear..currentYear).map { year ->
            DailyActivity(
                dayLabel = year.toString(),
                distanceMeters = distanceByYear[year] ?: 0.0,
                isToday = year == currentYear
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