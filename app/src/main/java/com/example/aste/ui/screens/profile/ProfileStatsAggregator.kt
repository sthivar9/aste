package com.example.aste.ui.screens.profile

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.screens.profile.components.computeAthleteLevel
import com.example.aste.utils.DailyActivity
import com.example.aste.utils.ModeSummary
import com.example.aste.utils.PersonalRecords
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileStatsCalculator
import com.example.aste.utils.ProfileTimeFilter
import com.example.aste.utils.TripStatsCalculator

/**
 * Aggregated pure-JVM dashboard model computed once per `(sessions, timeFilter, activityScope)` change.
 */
internal data class ProfileDashboardData(
    val filteredSessions: List<RideSessionEntity>,
    val weeklyBars: List<DailyActivity>,
    val records: PersonalRecords,
    val modeBreakdown: List<ModeSummary>,
    val allTimeDistanceMeters: Double,
    val allTimeDurationSeconds: Long,
    val athleteLevel: Int,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Long,
    val avgSpeedKmH: Double,
    val bestMaxSpeedKmH: Double,
    val totalElevationGainMeters: Double
)

/**
 * Consolidates all [ProfileStatsCalculator] passes into a single deterministic computation.
 */
internal object ProfileStatsAggregator {
    fun compute(
        sessions: List<RideSessionEntity>,
        timeFilter: ProfileTimeFilter,
        activityScope: ProfileActivityScope
    ): ProfileDashboardData {
        val filteredSessions = ProfileStatsCalculator.filterSessions(sessions, timeFilter, activityScope)
        val scopedAllTimeSessions = ProfileStatsCalculator.filterSessions(
            sessions,
            ProfileTimeFilter.ALL,
            activityScope
        )
        val timeFilteredAllModes = ProfileStatsCalculator.filterSessions(
            sessions,
            timeFilter,
            ProfileActivityScope.ALL
        )

        val allTimeDistM = sessions.sumOf { it.distanceMeters }
        val allTimeDurSec = sessions.sumOf { it.durationSeconds }
        val totalDistM = filteredSessions.sumOf { it.distanceMeters }
        val totalDurSec = filteredSessions.sumOf { it.durationSeconds }
        val avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(totalDistM, totalDurSec)

        return ProfileDashboardData(
            filteredSessions = filteredSessions,
            weeklyBars = ProfileStatsCalculator.computeTrendBars(scopedAllTimeSessions, timeFilter),
            records = ProfileStatsCalculator.computePersonalRecords(filteredSessions),
            modeBreakdown = ProfileStatsCalculator.computeModeBreakdown(timeFilteredAllModes),
            allTimeDistanceMeters = allTimeDistM,
            allTimeDurationSeconds = allTimeDurSec,
            athleteLevel = computeAthleteLevel(sessions.size, allTimeDistM / 1000.0),
            totalDistanceMeters = totalDistM,
            totalDurationSeconds = totalDurSec,
            avgSpeedKmH = avgSpeedKmH,
            bestMaxSpeedKmH = filteredSessions.maxOfOrNull { it.maxSpeedKmH } ?: 0.0,
            totalElevationGainMeters = filteredSessions.sumOf { it.elevationGainMeters }
        )
    }
}
