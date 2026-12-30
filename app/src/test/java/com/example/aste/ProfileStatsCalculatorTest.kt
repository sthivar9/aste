package com.example.aste

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileStatsCalculator
import com.example.aste.utils.ProfileTimeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileStatsCalculatorTest {

    private val dayMs = 86_400_000L

    private fun makeSession(
        id: Long,
        mode: String,
        startMillis: Long,
        distanceMeters: Double = 1000.0,
        durationSeconds: Long = 600L,
        avgSpeedKmH: Double = 6.0,
        maxSpeedKmH: Double = 8.0,
        elevationGainMeters: Double = 10.0
    ) = RideSessionEntity(
        id = id,
        transportMode = mode,
        startTimeMillis = startMillis,
        endTimeMillis = startMillis + durationSeconds * 1000L,
        durationSeconds = durationSeconds,
        distanceMeters = distanceMeters,
        avgSpeedKmH = avgSpeedKmH,
        maxSpeedKmH = maxSpeedKmH,
        minElevationMeters = 0.0,
        maxElevationMeters = elevationGainMeters,
        elevationGainMeters = elevationGainMeters,
        routeGeoJson = ""
    )

    @Test
    fun filterSessions_filtersByTimeAndScope() {
        val now = 100L * dayMs
        val sessions = listOf(
            makeSession(1, "Walk", now - 1L * dayMs),
            makeSession(2, "Bike", now - 10L * dayMs),
            makeSession(3, "Car", now - 2L * dayMs),
            makeSession(4, "Walk", now - 40L * dayMs)
        )

        assertEquals(
            listOf(1L),
            ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.WEEK, ProfileActivityScope.ACTIVE, now).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L),
            ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.WEEK, ProfileActivityScope.ALL, now).map { it.id }
        )
        assertEquals(
            listOf(1L, 2L),
            ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.MONTH, ProfileActivityScope.ACTIVE, now).map { it.id }
        )
        assertEquals(
            listOf(3L),
            ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.ALL, ProfileActivityScope.DRIVE, now).map { it.id }
        )
        assertEquals(
            listOf(1L, 2L, 4L),
            ProfileStatsCalculator.filterSessions(sessions, ProfileTimeFilter.YEAR, ProfileActivityScope.ACTIVE, now).map { it.id }
        )
    }

    @Test
    fun computeActiveStreakDays_countsConsecutiveDaysIncludingYesterday() {
        val now = 1_700_000_000_000L
        val sessions = listOf(
            makeSession(1, "Walk", now - 1L * dayMs),
            makeSession(2, "Bike", now - 2L * dayMs),
            makeSession(3, "Walk", now - 3L * dayMs),
            makeSession(4, "Walk", now - 5L * dayMs)
        )
        assertEquals(3, ProfileStatsCalculator.computeActiveStreakDays(sessions, now))
    }

    @Test
    fun computeWeeklyBars_placesDistancesInSevenBuckets() {
        val now = 1_700_000_000_000L
        val sessions = listOf(
            makeSession(1, "Walk", now, distanceMeters = 3000.0),
            makeSession(2, "Bike", now - 2L * dayMs, distanceMeters = 5000.0),
            makeSession(3, "Walk", now - 10L * dayMs, distanceMeters = 9000.0)
        )
        val bars = ProfileStatsCalculator.computeWeeklyBars(sessions, now)
        assertEquals(7, bars.size)
        assertEquals(3000.0, bars[6].distanceMeters, 0.01)
        assertEquals(5000.0, bars[4].distanceMeters, 0.01)
        assertEquals(0.0, bars[0].distanceMeters, 0.01)
    }

    @Test
    fun computePersonalRecords_picksCorrectTrips() {
        val now = 1_700_000_000_000L
        val sessions = listOf(
            makeSession(1, "Walk", now, distanceMeters = 2000.0, durationSeconds = 1200L, avgSpeedKmH = 6.0, maxSpeedKmH = 7.5, elevationGainMeters = 25.0),
            makeSession(2, "Bike", now, distanceMeters = 12000.0, durationSeconds = 2400L, avgSpeedKmH = 18.0, maxSpeedKmH = 34.0, elevationGainMeters = 180.0)
        )
        val prs = ProfileStatsCalculator.computePersonalRecords(sessions)
        assertEquals(2L, prs.longestDistance?.id)
        assertEquals(2L, prs.fastestSpeed?.id)
        assertEquals(1L, prs.bestWalkPace?.id)
        assertEquals(2L, prs.longestDuration?.id)
        assertEquals(2L, prs.biggestClimb?.id)
        assertNull(ProfileStatsCalculator.computePersonalRecords(emptyList()).longestDistance)
    }

    @Test
    fun initialsFromName_formatsCleanly() {
        assertEquals("A", ProfileStatsCalculator.initialsFromName(""))
        assertEquals("A", ProfileStatsCalculator.initialsFromName("Athlete"))
        assertEquals("SM", ProfileStatsCalculator.initialsFromName("Sthivar Magar"))
    }
}
