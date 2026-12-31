package com.example.aste

import com.example.aste.utils.formatDuration
import com.example.aste.utils.formatTotalDuration
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun formatDuration_underOneHour() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("00:45", formatDuration(45))
        assertEquals("12:05", formatDuration(725))
        assertEquals("59:59", formatDuration(3599))
    }

    @Test
    fun formatDuration_overOneHour() {
        assertEquals("1:00:00", formatDuration(3600))
        assertEquals("1:30:05", formatDuration(5405))
    }

    @Test
    fun formatDuration_alwaysShowHours() {
        assertEquals("00:00:00", formatDuration(0, alwaysShowHours = true))
        assertEquals("00:05:12", formatDuration(312, alwaysShowHours = true))
        assertEquals("02:15:30", formatDuration(8130, alwaysShowHours = true))
    }

    @Test
    fun formatDuration_clampsNegativeToZero() {
        assertEquals("00:00", formatDuration(-15))
    }

    @Test
    fun formatTotalDuration_formatsHoursAndMinutes() {
        assertEquals("0m", formatTotalDuration(0))
        assertEquals("45m", formatTotalDuration(2700))
        assertEquals("1h 30m", formatTotalDuration(5400))
    }

    @Test
    fun formatCompactDuration_matchesProfileAndTripComplete() {
        assertEquals("0s", com.example.aste.utils.formatCompactDuration(0))
        assertEquals("38s", com.example.aste.utils.formatCompactDuration(38))
        assertEquals("4m 31s", com.example.aste.utils.formatCompactDuration(271))
        assertEquals("1h 05m", com.example.aste.utils.formatCompactDuration(3900))
    }
}
