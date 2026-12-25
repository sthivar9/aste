package com.example.aste.ui.screens.profile

import androidx.compose.ui.graphics.Color
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.utils.DailyActivity
import com.example.aste.utils.ModeSummary
import com.example.aste.utils.PersonalRecords
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileStatsCalculator
import com.example.aste.utils.ProfileTimeFilter
import com.example.aste.utils.TripStatsCalculator

internal val ProfileWalkColor = Color(0xFF00E676)
internal val ProfileBikeColor = Color(0xFFFFB300)
internal val ProfileCarColor = Color(0xFF4FC3F7)
internal val ProfileCardSurface = Color(0xFF151924)
internal val ProfileCardBorder = Color.White.copy(alpha = 0.06f)

/**
 * Aggregated pure-JVM dashboard model computed once per `(sessions, timeFilter, activityScope)` change.
 */
internal data class ProfileDashboardData(
    val filteredSessions: List<RideSessionEntity>,
    val weeklyBars: List<DailyActivity>,
    val activeStreakDays: Int,
    val weeklyActiveDistKm: Double,
    val records: PersonalRecords,
    val modeBreakdown: List<ModeSummary>,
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
        val activeOnly = ProfileStatsCalculator.filterSessions(
            sessions,
            ProfileTimeFilter.ALL,
            ProfileActivityScope.ACTIVE
        )
        val timeFilteredAllModes = ProfileStatsCalculator.filterSessions(
            sessions,
            timeFilter,
            ProfileActivityScope.ALL
        )

        val totalDistM = filteredSessions.sumOf { it.distanceMeters }
        val totalDurSec = filteredSessions.sumOf { it.durationSeconds }
        val avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(totalDistM, totalDurSec)

        return ProfileDashboardData(
            filteredSessions = filteredSessions,
            weeklyBars = ProfileStatsCalculator.computeWeeklyBars(scopedAllTimeSessions),
            activeStreakDays = ProfileStatsCalculator.computeActiveStreakDays(activeOnly),
            weeklyActiveDistKm = ProfileStatsCalculator.computeWeeklyActiveDistanceKm(sessions),
            records = ProfileStatsCalculator.computePersonalRecords(filteredSessions),
            modeBreakdown = ProfileStatsCalculator.computeModeBreakdown(timeFilteredAllModes),
            totalDistanceMeters = totalDistM,
            totalDurationSeconds = totalDurSec,
            avgSpeedKmH = avgSpeedKmH,
            bestMaxSpeedKmH = filteredSessions.maxOfOrNull { it.maxSpeedKmH } ?: 0.0,
            totalElevationGainMeters = filteredSessions.sumOf { it.elevationGainMeters }
        )
    }
}
