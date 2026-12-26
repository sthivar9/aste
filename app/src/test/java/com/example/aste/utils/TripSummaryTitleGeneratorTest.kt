package com.example.aste.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TripSummaryTitleGeneratorTest {

    private val zone = ZoneId.of("UTC")

    private fun millisAt(hour: Int): Long =
        LocalDateTime.of(2026, 12, 26, hour, 30).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `generates time-of-day titles for each mode`() {
        assertEquals("Morning Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", millisAt(8), zone))
        assertEquals("Afternoon Ride", TripSummaryTitleGenerator.generateDefaultTitle("Bike", millisAt(14), zone))
        assertEquals("Evening Drive", TripSummaryTitleGenerator.generateDefaultTitle("Car", millisAt(19), zone))
        assertEquals("Night Walk", TripSummaryTitleGenerator.generateDefaultTitle("Walk", millisAt(23), zone))
    }

    @Test
    fun `generates calm greeting headlines`() {
        assertEquals(
            "Morning Walk saved — Well done",
            TripSummaryTitleGenerator.generateGreetingHeadline("Walk", millisAt(7), zone)
        )
        assertEquals(
            "Evening Ride complete",
            TripSummaryTitleGenerator.generateGreetingHeadline("Bike", millisAt(18), zone)
        )
    }
}
