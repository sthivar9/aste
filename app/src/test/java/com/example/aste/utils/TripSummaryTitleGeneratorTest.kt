package com.example.aste.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TripSummaryTitleGeneratorTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    private fun millisAt(hour: Int, minute: Int = 30, tz: TimeZone = utc): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.DECEMBER, 26, hour, minute, 0)
        }.timeInMillis

    @Test
    fun `generates time-of-day titles for each mode`() {
        assertEquals("Morning Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", millisAt(8), utc))
        assertEquals("Afternoon Ride", TripSummaryTitleGenerator.generateDefaultTitle("Bike", millisAt(14), utc))
        assertEquals("Evening Drive", TripSummaryTitleGenerator.generateDefaultTitle("Car", millisAt(19), utc))
        assertEquals("Night Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", millisAt(23), utc))
    }

    @Test
    fun `generates calm greeting headlines`() {
        assertEquals(
            "Morning Walk saved — Well done",
            TripSummaryTitleGenerator.generateGreetingHeadline("Walk", millisAt(7), utc)
        )
        assertEquals(
            "Evening Ride complete",
            TripSummaryTitleGenerator.generateGreetingHeadline("Bike", millisAt(18), utc)
        )
    }

    @Test
    fun `respects explicit timezone offset`() {
        // 01:00 UTC is 06:30 IST (Morning)
        val utcNight = millisAt(1, 0, utc)
        assertEquals("Night Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", utcNight, utc))
        assertEquals("Morning Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", utcNight, ist))
    }
}
