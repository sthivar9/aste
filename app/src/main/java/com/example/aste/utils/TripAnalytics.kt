package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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

data class MovingTimeStats(
    val totalSeconds: Long,
    val movingSeconds: Long,
    val stoppedSeconds: Long,
    val movingAvgSpeedKmH: Double
)

data class TripPeaks(
    val topSpeedIndex: Int?,
    val highestElevationIndex: Int?
)

data class TripHighlight(
    val title: String,
    val value: String,
    val targetIndex: Int?
)

data class ReplaySample(
    val latitude: Double,
    val longitude: Double,
    val speedKmH: Double,
    val altitudeMeters: Double,
    val distanceMeters: Double,
    val elapsedSeconds: Long,
    val nearestIndex: Int
)

data class AccelerationStats(
    val peakAccelerationMs2: Double = 0.0,
    val peakDecelerationMs2: Double = 0.0,
    val avgAccelerationMs2: Double = 0.0,
    val avgDecelerationMs2: Double = 0.0,
    val hardAccelCount: Int = 0,
    val hardBrakeCount: Int = 0,
    val peakAccelIndex: Int? = null,
    val peakDecelIndex: Int? = null
) {
    val hasData: Boolean
        get() = peakAccelerationMs2 > 0.0 || peakDecelerationMs2 > 0.0
}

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

    /**
     * Computes moving vs stopped duration using mode-aware speed thresholds.
     */
    fun computeMovingTimeStats(
        points: List<EnrichedTrackPoint>,
        mode: String,
        fallbackTotalSeconds: Long = 0L
    ): MovingTimeStats {
        if (points.size < 2) {
            return MovingTimeStats(
                totalSeconds = fallbackTotalSeconds.coerceAtLeast(0L),
                movingSeconds = fallbackTotalSeconds.coerceAtLeast(0L),
                stoppedSeconds = 0L,
                movingAvgSpeedKmH = 0.0
            )
        }

        val thresholdKmH = when (mode) {
            "Bike" -> 2.0
            "Car" -> 3.0
            else -> 0.8
        }

        var movingSec = 0L
        var stoppedSec = 0L
        var movingDist = 0.0

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val deltaSec = (curr.elapsedSeconds - prev.elapsedSeconds).coerceAtLeast(0L)
            val deltaDist = (curr.cumulativeDistanceMeters - prev.cumulativeDistanceMeters).coerceAtLeast(0.0)
            val avgSegSpeed = (prev.effectiveSpeedKmH + curr.effectiveSpeedKmH) / 2.0

            if (avgSegSpeed >= thresholdKmH) {
                movingSec += deltaSec
                movingDist += deltaDist
            } else {
                stoppedSec += deltaSec
            }
        }

        val totalSec = (movingSec + stoppedSec).coerceAtLeast(points.last().elapsedSeconds)
        val movingAvg = TripStatsCalculator.computeAverageSpeedKmH(movingDist, movingSec)
        return MovingTimeStats(
            totalSeconds = totalSec,
            movingSeconds = movingSec,
            stoppedSeconds = stoppedSec,
            movingAvgSpeedKmH = movingAvg
        )
    }

    /**
     * Finds indices for the peak speed and highest recorded elevation points.
     */
    fun findTripPeaks(
        points: List<EnrichedTrackPoint>,
        hasElevation: Boolean
    ): TripPeaks {
        if (points.isEmpty()) return TripPeaks(null, null)

        val topSpeedIndex = points
            .filter { it.effectiveSpeedKmH > 0.0 }
            .maxByOrNull { it.effectiveSpeedKmH }
            ?.index

        val highestElevationIndex = if (hasElevation) {
            points
                .filter { it.point.altitudeMeters != 0.0 }
                .maxByOrNull { it.point.altitudeMeters }
                ?.index
        } else {
            null
        }

        return TripPeaks(
            topSpeedIndex = topSpeedIndex,
            highestElevationIndex = highestElevationIndex
        )
    }

    /**
     * Builds auto-detected highlight chips summarizing standout trip moments.
     */
    fun computeHighlights(
        points: List<EnrichedTrackPoint>,
        movingStats: MovingTimeStats,
        peaks: TripPeaks,
        hasElevation: Boolean
    ): List<TripHighlight> {
        if (points.isEmpty()) return emptyList()
        val highlights = mutableListOf<TripHighlight>()

        peaks.topSpeedIndex?.let { idx ->
            val spd = points.getOrNull(idx)?.effectiveSpeedKmH ?: 0.0
            if (spd > 0.0) {
                highlights.add(
                    TripHighlight(
                        title = "Top Speed",
                        value = "${formatSpeedValue(spd)} km/h",
                        targetIndex = idx
                    )
                )
            }
        }

        peaks.highestElevationIndex?.let { idx ->
            val alt = points.getOrNull(idx)?.point?.altitudeMeters ?: 0.0
            if (hasElevation && alt != 0.0) {
                highlights.add(
                    TripHighlight(
                        title = "Highest Point",
                        value = String.format(Locale.US, "%.0f m", alt),
                        targetIndex = idx
                    )
                )
            }
        }

        // Fastest rolling window (up to 5 points or 20% of route)
        if (points.size >= 4) {
            val windowSize = (points.size / 5).coerceIn(3, 8)
            var bestAvg = 0.0
            var bestStart = 0
            for (start in 0..(points.size - windowSize)) {
                val pStart = points[start]
                val pEnd = points[start + windowSize - 1]
                val d = pEnd.cumulativeDistanceMeters - pStart.cumulativeDistanceMeters
                val t = pEnd.elapsedSeconds - pStart.elapsedSeconds
                val avg = TripStatsCalculator.computeAverageSpeedKmH(d, t)
                if (avg > bestAvg) {
                    bestAvg = avg
                    bestStart = start + windowSize / 2
                }
            }
            if (bestAvg >= 1.0) {
                highlights.add(
                    TripHighlight(
                        title = "Fastest Stretch",
                        value = "${formatSpeedValue(bestAvg)} km/h",
                        targetIndex = bestStart
                    )
                )
            }
        }

        if (movingStats.stoppedSeconds >= 15L) {
            highlights.add(
                TripHighlight(
                    title = "Stopped",
                    value = formatDuration(movingStats.stoppedSeconds),
                    targetIndex = null
                )
            )
        }

        return highlights
    }

    /**
     * Smoothly interpolates a ReplaySample along [points] at normalized [progress] in [0f, 1f].
     */
    fun sampleAtProgress(
        points: List<EnrichedTrackPoint>,
        progress: Float
    ): ReplaySample? {
        if (points.isEmpty()) return null
        val p = progress.coerceIn(0f, 1f).toDouble()
        if (points.size == 1 || p <= 0.0) {
            val first = points.first()
            return ReplaySample(
                latitude = first.point.latitude,
                longitude = first.point.longitude,
                speedKmH = first.effectiveSpeedKmH,
                altitudeMeters = first.point.altitudeMeters,
                distanceMeters = first.cumulativeDistanceMeters,
                elapsedSeconds = first.elapsedSeconds,
                nearestIndex = first.index
            )
        }
        if (p >= 1.0) {
            val last = points.last()
            return ReplaySample(
                latitude = last.point.latitude,
                longitude = last.point.longitude,
                speedKmH = last.effectiveSpeedKmH,
                altitudeMeters = last.point.altitudeMeters,
                distanceMeters = last.cumulativeDistanceMeters,
                elapsedSeconds = last.elapsedSeconds,
                nearestIndex = last.index
            )
        }

        val totalSec = points.last().elapsedSeconds.toDouble()
        if (totalSec > 0.0) {
            val targetSec = p * totalSec
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                if (targetSec <= b.elapsedSeconds.toDouble()) {
                    val segDur = (b.elapsedSeconds - a.elapsedSeconds).toDouble()
                    val t = if (segDur > 0.0) ((targetSec - a.elapsedSeconds) / segDur).coerceIn(0.0, 1.0) else 0.0
                    return interpolateSample(a, b, t)
                }
            }
        }

        val floatIdx = p * (points.size - 1)
        val lo = floatIdx.toInt().coerceIn(0, points.lastIndex)
        val hi = (lo + 1).coerceAtMost(points.lastIndex)
        return interpolateSample(points[lo], points[hi], floatIdx - lo)
    }

    private fun interpolateSample(
        a: EnrichedTrackPoint,
        b: EnrichedTrackPoint,
        t: Double
    ): ReplaySample {
        return ReplaySample(
            latitude = a.point.latitude + (b.point.latitude - a.point.latitude) * t,
            longitude = a.point.longitude + (b.point.longitude - a.point.longitude) * t,
            speedKmH = a.effectiveSpeedKmH + (b.effectiveSpeedKmH - a.effectiveSpeedKmH) * t,
            altitudeMeters = a.point.altitudeMeters + (b.point.altitudeMeters - a.point.altitudeMeters) * t,
            distanceMeters = a.cumulativeDistanceMeters + (b.cumulativeDistanceMeters - a.cumulativeDistanceMeters) * t,
            elapsedSeconds = (a.elapsedSeconds + (b.elapsedSeconds - a.elapsedSeconds) * t).toLong(),
            nearestIndex = if (t < 0.5) a.index else b.index
        )
    }

    /**
     * Computes forward azimuth bearing in degrees [0, 360) from point 1 to point 2.
     */
    fun computeBearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val deg = Math.toDegrees(atan2(y, x))
        return ((deg % 360.0) + 360.0) % 360.0
    }

    /**
     * Computes the travel direction bearing for a route (or current replay position).
     */
    fun computeRouteDirectionBearing(
        points: List<EnrichedTrackPoint>,
        replaySample: ReplaySample? = null
    ): Double {
        if (points.size < 2) return 0.0

        if (replaySample != null) {
            val startIdx = replaySample.nearestIndex.coerceIn(0, points.lastIndex)
            val fromLat = replaySample.latitude
            val fromLon = replaySample.longitude
            for (i in (startIdx + 1)..points.lastIndex) {
                val next = points[i].point
                val d = TripStatsCalculator.haversineDistanceMeters(fromLat, fromLon, next.latitude, next.longitude)
                if (d >= 5.0) {
                    return computeBearingDegrees(fromLat, fromLon, next.latitude, next.longitude)
                }
            }
            if (startIdx > 0) {
                val prev = points[startIdx - 1].point
                return computeBearingDegrees(prev.latitude, prev.longitude, fromLat, fromLon)
            }
        }

        val first = points.first().point
        val last = points.last().point
        val endDist = TripStatsCalculator.haversineDistanceMeters(
            first.latitude, first.longitude, last.latitude, last.longitude
        )
        if (endDist >= 20.0) {
            return computeBearingDegrees(first.latitude, first.longitude, last.latitude, last.longitude)
        }

        // Closed loop fallback: use first segment moving >= 20m from start.
        for (i in 1..points.lastIndex) {
            val pt = points[i].point
            val d = TripStatsCalculator.haversineDistanceMeters(
                first.latitude, first.longitude, pt.latitude, pt.longitude
            )
            if (d >= 20.0) {
                return computeBearingDegrees(first.latitude, first.longitude, pt.latitude, pt.longitude)
            }
        }
        return 0.0
    }

    /**
     * Shortest signed angular delta in degrees [-180, 180) from [current] to [target].
     */
    fun shortestAngleDeltaDegrees(current: Double, target: Double): Double {
        return ((((target - current + 540.0) % 360.0) + 360.0) % 360.0) - 180.0
    }

    /**
     * Exponentially smooths [current] heading toward [target] using shortest-arc wraparound.
     */
    fun smoothBearingDegrees(current: Double, target: Double, alpha: Double = 0.14): Double {
        val a = alpha.coerceIn(0.01, 1.0)
        val next = current + shortestAngleDeltaDegrees(current, target) * a
        return ((next % 360.0) + 360.0) % 360.0
    }

    /**
     * Downsamples a series to at most [maxPoints] representative indices while always preserving
     * the first and last point so long trips render smoothly at 60 fps.
     */
    fun downsampleIndices(totalSize: Int, maxPoints: Int = 260): List<Int> {
        if (totalSize <= 0) return emptyList()
        if (maxPoints <= 2) return if (totalSize == 1) listOf(0) else listOf(0, totalSize - 1)
        if (totalSize <= maxPoints) return (0 until totalSize).toList()

        val result = ArrayList<Int>(maxPoints)
        val step = (totalSize - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints) {
            val idx = (i * step).roundToInt().coerceIn(0, totalSize - 1)
            if (result.isEmpty() || result.last() != idx) {
                result.add(idx)
            }
        }
        if (result.last() != totalSize - 1) {
            result[result.lastIndex] = totalSize - 1
        }
        return result
    }

    /**
     * Computes acceleration and deceleration statistics (in m/s²) for Car and Bike trips.
     * Skips duplicate/tiny timestamps (< 0.5 s), large GPS gaps (> 15 s), and implausible spikes (> 15 m/s²).
     */
    fun computeAccelerationStats(points: List<EnrichedTrackPoint>): AccelerationStats {
        if (points.size < 2) return AccelerationStats()

        var peakAccel = 0.0
        var peakDecel = 0.0
        var peakAccelIdx: Int? = null
        var peakDecelIdx: Int? = null
        var accelSum = 0.0
        var accelCount = 0
        var decelSum = 0.0
        var decelCount = 0
        var hardAccelCount = 0
        var hardBrakeCount = 0

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val dtSec = (curr.point.timestampMillis - prev.point.timestampMillis) / 1000.0
            if (dtSec < MIN_ACCEL_DELTA_SECONDS || dtSec > MAX_ACCEL_DELTA_SECONDS) continue

            val dvMs = (curr.effectiveSpeedKmH - prev.effectiveSpeedKmH) / 3.6
            if (!dvMs.isFinite()) continue
            val accelMs2 = dvMs / dtSec
            if (!accelMs2.isFinite() || kotlin.math.abs(accelMs2) > MAX_PLAUSIBLE_ACCEL_MS2) continue

            if (accelMs2 > peakAccel) {
                peakAccel = accelMs2
                peakAccelIdx = curr.index
            }
            if (accelMs2 < -peakDecel) {
                peakDecel = -accelMs2
                peakDecelIdx = curr.index
            }

            if (accelMs2 >= MEANINGFUL_ACCEL_MS2) {
                accelSum += accelMs2
                accelCount++
            } else if (accelMs2 <= -MEANINGFUL_ACCEL_MS2) {
                decelSum += -accelMs2
                decelCount++
            }

            if (accelMs2 >= HARD_ACCEL_THRESHOLD_MS2) hardAccelCount++
            if (accelMs2 <= -HARD_BRAKE_THRESHOLD_MS2) hardBrakeCount++
        }

        return AccelerationStats(
            peakAccelerationMs2 = peakAccel,
            peakDecelerationMs2 = peakDecel,
            avgAccelerationMs2 = if (accelCount > 0) accelSum / accelCount else 0.0,
            avgDecelerationMs2 = if (decelCount > 0) decelSum / decelCount else 0.0,
            hardAccelCount = hardAccelCount,
            hardBrakeCount = hardBrakeCount,
            peakAccelIndex = peakAccelIdx,
            peakDecelIndex = peakDecelIdx
        )
    }

    fun formatAccelerationValue(valueMs2: Double): String =
        String.format(Locale.US, "%.2f", valueMs2.coerceAtLeast(0.0))

    private const val MIN_ACCEL_DELTA_SECONDS = 0.5
    private const val MAX_ACCEL_DELTA_SECONDS = 15.0
    private const val MAX_PLAUSIBLE_ACCEL_MS2 = 15.0
    private const val MEANINGFUL_ACCEL_MS2 = 0.3
    private const val HARD_ACCEL_THRESHOLD_MS2 = 3.0
    private const val HARD_BRAKE_THRESHOLD_MS2 = 3.5
}
