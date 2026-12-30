package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import java.util.Calendar
import java.util.TimeZone

data class StreakStats(
    val currentStreakDays: Int,
    val longestStreakDays: Int
)

/**
 * Computes current active streak and longest-ever streak using explicit [TimeZone]
 * calendar-day indices (immune to DST 23h/25h millisecond drift and compatible with API 24+).
 */
object StreakCalculator {

    fun calculate(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): StreakStats {
        val eligible = SessionQualityValidator.sanitizeAndOrder(sessions)
        if (eligible.isEmpty()) return StreakStats(currentStreakDays = 0, longestStreakDays = 0)

        val epochDays = eligible
            .map { localEpochDay(it.startTimeMillis, timeZone) }
            .distinct()
            .sorted()

        val longest = computeLongestStreak(epochDays)
        val today = localEpochDay(nowMillis, timeZone)
        val current = computeCurrentStreak(epochDays.toSet(), today)

        return StreakStats(
            currentStreakDays = current,
            longestStreakDays = longest
        )
    }

    internal fun localEpochDay(millis: Long, timeZone: TimeZone): Long {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = millis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1 // 1..12
        val day = cal.get(Calendar.DAY_OF_MONTH) // 1..31
        return civilToEpochDay(year, month, day)
    }

    /**
     * Howard Hinnant's proleptic Gregorian civil date -> days since 1970-01-01.
     */
    internal fun civilToEpochDay(year: Int, month: Int, day: Int): Long {
        val y = year.toLong() - if (month <= 2) 1L else 0L
        val era = (if (y >= 0) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val m = month.toLong()
        val doy = (153L * (m + if (m > 2) -3L else 9L) + 2L) / 5L + day.toLong() - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146_097L + doe - 719_468L
    }

    private fun computeLongestStreak(sortedDistinctDays: List<Long>): Int {
        if (sortedDistinctDays.isEmpty()) return 0
        var longest = 1
        var run = 1
        for (i in 1 until sortedDistinctDays.size) {
            if (sortedDistinctDays[i] == sortedDistinctDays[i - 1] + 1L) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }
        return longest
    }

    /**
     * Current streak stays active if the user completed an eligible trip today or yesterday.
     */
    private fun computeCurrentStreak(activeDays: Set<Long>, todayEpochDay: Long): Int {
        var cursor = when {
            todayEpochDay in activeDays -> todayEpochDay
            (todayEpochDay - 1L) in activeDays -> todayEpochDay - 1L
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor--
        }
        return streak
    }
}
