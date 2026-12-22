package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import java.util.Locale
import kotlin.math.roundToInt

data class EnrichedTrackPoint(
    val index: Int,
    val point: TrackPointEntity,
    val effectiveSpeedKmH: Double,
    val cumulativeDistanceMeters: Double,
    val elapsedSeconds: Long
)

data class SpeedRange(
    val minKmH: Double,
    val midKmH: Double,
    val maxKmH: Double,
    val isDerivedFromPosition: Boolean
)

data class SpeedDistribution(
    val slowPercent: Int,
    val moderatePercent: Int,
    val fastPercent: Int
)

data class KmSplit(
    val splitNumber: Int,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val avgSpeedKmH: Double,
    val elevationDeltaMeters: Double
)

object TripAnalytics {

    // Green -> Yellow -> Orange -> Red gradient stops
    const val COLOR_GREEN = 0xFF00E676.toInt()
    const val COLOR_YELLOW = 0xFFFFEA00.toInt()
    const val COLOR_ORANGE = 0xFFFF9100.toInt()
    const val COLOR_RED = 0xFFFF1744.toInt()

    private const val MIN_PARTIAL_SPLIT_METERS = 50.0

    /**
     * Sorts points chronologically and enriches them with cumulative distance, elapsed time,
     * and effective speed (falling back to segment distance/time if provider speeds are all zero).
     */
    fun enrichTrackPoints(points: List<TrackPointEntity>): Pair<List<EnrichedTrackPoint>, Boolean> {
        if (points.isEmpty()) return Pair(emptyList(), false)

        val sorted = points.sortedBy { it.timestampMillis }
        val hasProviderSpeed = sorted.any { it.speedKmH > 0.01 }
        val startMillis = sorted.first().timestampMillis

        val result = ArrayList<EnrichedTrackPoint>(sorted.size)
        var cumulativeDist = 0.0

        for (i in sorted.indices) {
            val curr = sorted[i]
            var segmentSpeed = curr.speedKmH.coerceAtLeast(0.0)

            if (i > 0) {
                val prev = sorted[i - 1]
                val deltaDist = TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    curr.latitude, curr.longitude
                )
                cumulativeDist += deltaDist

                if (!hasProviderSpeed) {
                    val deltaSec = (curr.timestampMillis - prev.timestampMillis) / 1000.0
                    segmentSpeed = if (deltaSec > 0.1) {
                        ((deltaDist / 1000.0) / (deltaSec / 3600.0)).coerceAtLeast(0.0)
                    } else {
                        result.lastOrNull()?.effectiveSpeedKmH ?: 0.0
                    }
                }
            }

            result.add(
                EnrichedTrackPoint(
                    index = i,
                    point = curr,
                    effectiveSpeedKmH = segmentSpeed,
                    cumulativeDistanceMeters = cumulativeDist,
                    elapsedSeconds = ((curr.timestampMillis - startMillis) / 1000L).coerceAtLeast(0L)
                )
            )
        }

        // If derived from position, copy the second point's speed into the first so index 0 isn't artificially 0.
        if (!hasProviderSpeed && result.size >= 2) {
            result[0] = result[0].copy(effectiveSpeedKmH = result[1].effectiveSpeedKmH)
        }

        return Pair(result, !hasProviderSpeed)
    }

    /**
     * Computes a relative speed range using the 5th and 95th percentiles so a single GPS spike
     * does not compress the rest of the route into one flat color.
     */
    fun computeRelativeSpeedRange(
        points: List<EnrichedTrackPoint>,
        isDerivedFromPosition: Boolean = false
    ): SpeedRange {
        if (points.isEmpty()) {
            return SpeedRange(0.0, 0.0, 0.0, isDerivedFromPosition)
        }

        val speeds = points.map { it.effectiveSpeedKmH }.sorted()
        val p5 = percentile(speeds, 0.05)
        val p95 = percentile(speeds, 0.95)

        val minVal = if (p95 - p5 < 0.01) speeds.first() else p5
        val maxVal = if (p95 - p5 < 0.01) speeds.last() else p95
        val midVal = (minVal + maxVal) / 2.0

        return SpeedRange(
            minKmH = minVal,
            midKmH = midVal,
            maxKmH = maxVal,
            isDerivedFromPosition = isDerivedFromPosition
        )
    }

    private fun percentile(sortedValues: List<Double>, p: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        if (sortedValues.size == 1) return sortedValues[0]
        val index = p.coerceIn(0.0, 1.0) * (sortedValues.size - 1)
        val lower = index.toInt()
        val upper = (lower + 1).coerceAtMost(sortedValues.size - 1)
        val weight = index - lower
        return sortedValues[lower] * (1.0 - weight) + sortedValues[upper] * weight
    }

    /**
     * Normalizes a speed into [0.0, 1.0] relative to [range].
     */
    fun normalizeSpeed(speedKmH: Double, range: SpeedRange): Double {
        val span = range.maxKmH - range.minKmH
        if (span <= 0.01) return 0.0
        return ((speedKmH - range.minKmH) / span).coerceIn(0.0, 1.0)
    }

    /**
     * Smoothly interpolates RGB color along Green -> Yellow -> Orange -> Red.
     */
    fun computeSpeedColorArgb(t: Double): Int {
        val clamped = t.coerceIn(0.0, 1.0)
        return when {
            clamped <= 1.0 / 3.0 -> lerpColor(COLOR_GREEN, COLOR_YELLOW, clamped / (1.0 / 3.0))
            clamped <= 2.0 / 3.0 -> lerpColor(COLOR_YELLOW, COLOR_ORANGE, (clamped - 1.0 / 3.0) / (1.0 / 3.0))
            else -> lerpColor(COLOR_ORANGE, COLOR_RED, (clamped - 2.0 / 3.0) / (1.0 / 3.0))
        }
    }

    fun argbToHexRgb(argb: Int): String {
        return String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
    }

    private fun lerpColor(startArgb: Int, endArgb: Int, fraction: Double): Int {
        val f = fraction.coerceIn(0.0, 1.0)
        val r = (((startArgb shr 16) and 0xFF) * (1.0 - f) + ((endArgb shr 16) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val g = (((startArgb shr 8) and 0xFF) * (1.0 - f) + ((endArgb shr 8) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val b = ((startArgb and 0xFF) * (1.0 - f) + (endArgb and 0xFF) * f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Computes percentage of track points falling into Slow / Moderate / Fast relative zones.
     * Percentages are adjusted so they sum to 100 when points is non-empty.
     */
    fun computeSpeedDistribution(
        points: List<EnrichedTrackPoint>,
        range: SpeedRange
    ): SpeedDistribution {
        if (points.isEmpty()) return SpeedDistribution(0, 0, 0)

        var slow = 0
        var moderate = 0
        var fast = 0
        for (p in points) {
            val t = normalizeSpeed(p.effectiveSpeedKmH, range)
            when {
                t < 1.0 / 3.0 -> slow++
                t < 2.0 / 3.0 -> moderate++
                else -> fast++
            }
        }

        val total = points.size.toDouble()
        val slowPct = (slow / total * 100.0).roundToInt()
        val modPct = (moderate / total * 100.0).roundToInt()
        val fastPct = (100 - slowPct - modPct).coerceAtLeast(0)
        return SpeedDistribution(slowPct, modPct, fastPct)
    }

    /**
     * Builds per-kilometer splits from enriched track points (plus a final partial split if >= 50m).
     */
    fun computeKmSplits(points: List<EnrichedTrackPoint>): List<KmSplit> {
        if (points.size < 2) return emptyList()

        val splits = mutableListOf<KmSplit>()
        var splitStart = points.first()
        var nextBoundaryMeters = 1000.0
        var splitNum = 1

        for (i in 1 until points.size) {
            val curr = points[i]
            while (curr.cumulativeDistanceMeters >= nextBoundaryMeters) {
                val dist = nextBoundaryMeters - splitStart.cumulativeDistanceMeters
                val dur = (curr.elapsedSeconds - splitStart.elapsedSeconds).coerceAtLeast(0L)
                val elevDelta = if (curr.point.altitudeMeters != 0.0 && splitStart.point.altitudeMeters != 0.0) {
                    curr.point.altitudeMeters - splitStart.point.altitudeMeters
                } else {
                    0.0
                }
                splits.add(
                    KmSplit(
                        splitNumber = splitNum++,
                        distanceMeters = dist.coerceAtLeast(0.0),
                        durationSeconds = dur,
                        avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(dist, dur),
                        elevationDeltaMeters = elevDelta
                    )
                )
                splitStart = curr
                nextBoundaryMeters += 1000.0
            }
        }

        val last = points.last()
        val remainingDist = last.cumulativeDistanceMeters - splitStart.cumulativeDistanceMeters
        if (remainingDist >= MIN_PARTIAL_SPLIT_METERS) {
            val dur = (last.elapsedSeconds - splitStart.elapsedSeconds).coerceAtLeast(0L)
            val elevDelta = if (last.point.altitudeMeters != 0.0 && splitStart.point.altitudeMeters != 0.0) {
                last.point.altitudeMeters - splitStart.point.altitudeMeters
            } else {
                0.0
            }
            splits.add(
                KmSplit(
                    splitNumber = splitNum,
                    distanceMeters = remainingDist,
                    durationSeconds = dur,
                    avgSpeedKmH = TripStatsCalculator.computeAverageSpeedKmH(remainingDist, dur),
                    elevationDeltaMeters = elevDelta
                )
            )
        }

        return splits
    }

    /**
     * Formats speed as pace (min/km) for walking trips.
     */
    fun formatPaceMinPerKm(speedKmH: Double): String {
        if (speedKmH < 0.5 || !speedKmH.isFinite()) return "--"
        val totalSecondsPerKm = (3600.0 / speedKmH).roundToInt()
        val mins = totalSecondsPerKm / 60
        val secs = totalSecondsPerKm % 60
        return String.format(Locale.US, "%d:%02d /km", mins, secs)
    }

    /**
     * Formats a speed value cleanly with 1 decimal for low/moderate values or integer when large.
     */
    fun formatSpeedValue(speedKmH: Double): String {
        if (!speedKmH.isFinite()) return "0.0"
        return if (speedKmH >= 100.0) {
            String.format(Locale.US, "%.0f", speedKmH)
        } else {
            String.format(Locale.US, "%.1f", speedKmH)
        }
    }

    /**
     * Returns true when track points contain meaningful non-zero elevation readings.
     */
    fun hasValidElevationData(points: List<TrackPointEntity>): Boolean {
        return points.any { it.altitudeMeters != 0.0 }
    }
}
