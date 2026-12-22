package com.example.aste

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.utils.TripHistoryGrouping
import com.example.aste.utils.TripModeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TripHistoryGroupingTest {

    private val dayMs = 86_400_000L

    private fun makeSession(id: Long, mode: String, startMillis: Long) = RideSessionEntity(
        id = id,
        transportMode = mode,
        startTimeMillis = startMillis,
        endTimeMillis = startMillis + 600_000L,
        durationSeconds = 600L,
        distanceMeters = 1000.0,
        avgSpeedKmH = 6.0,
        maxSpeedKmH = 8.0,
        minElevationMeters = 0.0,
        maxElevationMeters = 10.0,
        elevationGainMeters = 10.0,
        routeGeoJson = ""
    )

    @Test
    fun filterByMode_filtersCorrectly() {
        val sessions = listOf(
            makeSession(1, "Walk", 1000L),
            makeSession(2, "Bike", 2000L),
            makeSession(3, "Car", 3000L)
        )
        assertEquals(listOf(1L, 2L, 3L), TripHistoryGrouping.filterByMode(sessions, TripModeFilter.ALL).map { it.id })
        assertEquals(listOf(1L), TripHistoryGrouping.filterByMode(sessions, TripModeFilter.WALK).map { it.id })
        assertEquals(listOf(2L), TripHistoryGrouping.filterByMode(sessions, TripModeFilter.BIKE).map { it.id })
        assertEquals(listOf(3L), TripHistoryGrouping.filterByMode(sessions, TripModeFilter.CAR).map { it.id })
    }

    @Test
    fun groupByDate_groupsIntoChronologicalBuckets() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = nowCal.timeInMillis
        val olderCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val sessions = listOf(
            makeSession(1, "Walk", now - 3600_000L),          // Today
            makeSession(2, "Bike", now - dayMs),              // Yesterday
            makeSession(3, "Car", now - 4L * dayMs),          // This Week
            makeSession(4, "Walk", olderCal.timeInMillis)     // November 2026
        )

        val groups = TripHistoryGrouping.groupByDate(sessions, now)
        assertEquals(listOf("Today", "Yesterday", "This Week", "November 2026"), groups.map { it.title })
        assertEquals(listOf(1L), groups[0].sessions.map { it.id })
        assertEquals(listOf(2L), groups[1].sessions.map { it.id })
        assertEquals(listOf(3L), groups[2].sessions.map { it.id })
        assertEquals(listOf(4L), groups[3].sessions.map { it.id })
    }

    @Test
    fun groupByDate_emptyReturnsEmpty() {
        assertTrue(TripHistoryGrouping.groupByDate(emptyList()).isEmpty())
    }
}
