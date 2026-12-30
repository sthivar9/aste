package com.example.aste

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.screens.profile.ProfileStatsAggregator
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileTimeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProfileStatsAggregatorTest {

    @Test
    fun compute_aggregatesFilteredStatsAndKeepsAllModesInBreakdown() {
        val now = System.currentTimeMillis()
        val sessions = listOf(
            RideSessionEntity(
                id = 1L,
                transportMode = "Walk",
                startTimeMillis = now - 3_600_000L,
                endTimeMillis = now - 1_800_000L,
                durationSeconds = 1800L,
                distanceMeters = 3000.0,
                avgSpeedKmH = 6.0,
                maxSpeedKmH = 8.0,
                minElevationMeters = 100.0,
                maxElevationMeters = 120.0,
                elevationGainMeters = 20.0,
                routeGeoJson = ""
            ),
            RideSessionEntity(
                id = 2L,
                transportMode = "Car",
                startTimeMillis = now - 7_200_000L,
                endTimeMillis = now - 3_600_000L,
                durationSeconds = 3600L,
                distanceMeters = 50_000.0,
                avgSpeedKmH = 50.0,
                maxSpeedKmH = 80.0,
                minElevationMeters = 100.0,
                maxElevationMeters = 150.0,
                elevationGainMeters = 50.0,
                routeGeoJson = ""
            )
        )

        val activeDashboard = ProfileStatsAggregator.compute(
            sessions = sessions,
            timeFilter = ProfileTimeFilter.ALL,
            activityScope = ProfileActivityScope.ACTIVE
        )

        assertEquals(1, activeDashboard.filteredSessions.size)
        assertEquals(3000.0, activeDashboard.totalDistanceMeters, 0.01)
        assertEquals(1800L, activeDashboard.totalDurationSeconds)
        assertEquals(20.0, activeDashboard.totalElevationGainMeters, 0.01)
        assertEquals(8.0, activeDashboard.bestMaxSpeedKmH, 0.01)
        val byMode = activeDashboard.modeBreakdown.associateBy { it.mode }
        assertEquals(3, activeDashboard.modeBreakdown.size) // All 3 modes stay in showcase breakdown
        assertEquals(1, byMode["Walk"]?.count)
        assertEquals(0, byMode["Bike"]?.count)
        assertEquals(1, byMode["Car"]?.count)
        assertNotNull(activeDashboard.records.longestDistance)
        assertEquals(1L, activeDashboard.records.longestDistance?.id)
        assertEquals(53_000.0, activeDashboard.allTimeDistanceMeters, 0.01)
        assertEquals(5400L, activeDashboard.allTimeDurationSeconds)
        assertEquals(2, activeDashboard.athleteLevel) // 53 km -> Level 2
    }
}
