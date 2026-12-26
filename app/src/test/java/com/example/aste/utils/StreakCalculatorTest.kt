package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StreakCalculatorTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val ny = TimeZone.getTimeZone("America/New_York")

    private fun dateMillis(year: Int, month: Int, day: Int, hour: Int = 10, tz: TimeZone = utc): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    private fun sessionAt(id: Long, millis: Long, distance: Double = 500.0) = RideSessionEntity(
        id = id,
        transportMode = "Walk",
        startTimeMillis = millis,
        endTimeMillis = millis + 600_000L,
        durationSeconds = 600L,
        distanceMeters = distance,
        avgSpeedKmH = 5.0,
        maxSpeedKmH = 6.0,
        minElevationMeters = 0.0,
        maxElevationMeters = 10.0,
        elevationGainMeters = 10.0,
        routeGeoJson = ""
    )

    @Test
    fun `distinguishes current streak from longest streak after a gap`() {
        val sessions = listOf(
            sessionAt(1, dateMillis(2026, 12, 1)),
            sessionAt(2, dateMillis(2026, 12, 2)),
            sessionAt(3, dateMillis(2026, 12, 3)),
            sessionAt(4, dateMillis(2026, 12, 4)),
            // Gap on Dec 5-8
            sessionAt(5, dateMillis(2026, 12, 9)),
            sessionAt(6, dateMillis(2026, 12, 10))
        )
        // As of Dec 10: current = 2, longest = 4
        val statsSameDay = StreakCalculator.calculate(sessions, nowMillis = dateMillis(2026, 12, 10, 18), timeZone = utc)
        assertEquals(2, statsSameDay.currentStreakDays)
        assertEquals(4, statsSameDay.longestStreakDays)

        // As of Dec 11 (yesterday active): current still 2
        val statsNextDay = StreakCalculator.calculate(sessions, nowMillis = dateMillis(2026, 12, 11, 9), timeZone = utc)
        assertEquals(2, statsNextDay.currentStreakDays)
        assertEquals(4, statsNextDay.longestStreakDays)

        // As of Dec 12 (two-day gap): current resets to 0, longest remains 4
        val statsExpired = StreakCalculator.calculate(sessions, nowMillis = dateMillis(2026, 12, 12, 9), timeZone = utc)
        assertEquals(0, statsExpired.currentStreakDays)
        assertEquals(4, statsExpired.longestStreakDays)
    }

    @Test
    fun `handles month year and leap year boundaries`() {
        val sessions = listOf(
            sessionAt(1, dateMillis(2024, 2, 28)),
            sessionAt(2, dateMillis(2024, 2, 29)),
            sessionAt(3, dateMillis(2024, 3, 1)),
            sessionAt(4, dateMillis(2025, 12, 31)),
            sessionAt(5, dateMillis(2026, 1, 1))
        )
        val stats = StreakCalculator.calculate(sessions, nowMillis = dateMillis(2026, 1, 1, 12), timeZone = utc)
        assertEquals(2, stats.currentStreakDays)
        assertEquals(3, stats.longestStreakDays)
    }

    @Test
    fun `handles DST spring-forward boundary in America New York`() {
        // US DST starts March 8, 2026 (23-hour day)
        val sessions = listOf(
            sessionAt(1, dateMillis(2026, 3, 7, 22, ny)),
            sessionAt(2, dateMillis(2026, 3, 8, 22, ny)),
            sessionAt(3, dateMillis(2026, 3, 9, 8, ny))
        )
        val stats = StreakCalculator.calculate(sessions, nowMillis = dateMillis(2026, 3, 9, 12, ny), timeZone = ny)
        assertEquals(3, stats.currentStreakDays)
        assertEquals(3, stats.longestStreakDays)
    }
}
