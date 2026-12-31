package com.example.aste.ui.screens.history

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.AccelerationStats
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.MovingTimeStats
import com.example.aste.utils.SpeedDistribution
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripHighlight
import com.example.aste.utils.TripPeaks

/**
 * Bundled analytics metrics derived from a trip's [TrackPointEntity] list.
 * Computed off the main thread in [computeTripAnalyticsData] to avoid jank on long trips.
 */
internal data class TripAnalyticsComputedData(
    val enrichedPoints: List<EnrichedTrackPoint> = emptyList(),
    val isDerivedSpeed: Boolean = false,
    val speedRange: SpeedRange = SpeedRange(minKmH = 0.0, midKmH = 0.0, maxKmH = 0.0, isDerivedFromPosition = false),
    val speedDistribution: SpeedDistribution = SpeedDistribution(0, 0, 0),
    val hasElevation: Boolean = false,
    val movingStats: MovingTimeStats = MovingTimeStats(
        movingSeconds = 0L,
        stoppedSeconds = 0L,
        totalSeconds = 0L,
        movingAvgSpeedKmH = 0.0
    ),
    val tripPeaks: TripPeaks = TripPeaks(topSpeedIndex = null, highestElevationIndex = null),
    val highlights: List<TripHighlight> = emptyList(),
    val accelerationStats: AccelerationStats = AccelerationStats(),
    val stationaryRanges: List<LongRange> = emptyList()
)

internal fun computeTripAnalyticsData(
    trackPoints: List<TrackPointEntity>,
    transportMode: String,
    fallbackDurationSeconds: Long
): TripAnalyticsComputedData {
    val (enrichedPoints, isDerivedSpeed) = TripAnalytics.enrichTrackPoints(trackPoints)
    val speedRange = TripAnalytics.computeRelativeSpeedRange(enrichedPoints, isDerivedSpeed)
    val speedDistribution = TripAnalytics.computeSpeedDistribution(enrichedPoints, speedRange)
    val hasElevation = TripAnalytics.hasValidElevationData(trackPoints)
    val movingStats = TripAnalytics.computeMovingTimeStats(
        points = enrichedPoints,
        mode = transportMode,
        fallbackTotalSeconds = fallbackDurationSeconds
    )
    val tripPeaks = TripAnalytics.findTripPeaks(enrichedPoints, hasElevation)
    val highlights = TripAnalytics.computeHighlights(enrichedPoints, movingStats, tripPeaks, hasElevation)
    val accelerationStats = if (transportMode == "Car" || transportMode == "Bike") {
        TripAnalytics.computeAccelerationStats(enrichedPoints)
    } else {
        AccelerationStats()
    }
    val stationaryRanges = TripReplayController.detectStationaryRanges(enrichedPoints)

    return TripAnalyticsComputedData(
        enrichedPoints = enrichedPoints,
        isDerivedSpeed = isDerivedSpeed,
        speedRange = speedRange,
        speedDistribution = speedDistribution,
        hasElevation = hasElevation,
        movingStats = movingStats,
        tripPeaks = tripPeaks,
        highlights = highlights,
        accelerationStats = accelerationStats,
        stationaryRanges = stationaryRanges
    )
}
