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
    val isDerivedFromPosition: Boolean,
    val actualMaxKmH: Double = maxKmH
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
    val nearestIndex: Int,
    val elapsedMillis: Long = elapsedSeconds * 1000L,
    val segmentIndex: Int = nearestIndex,
    val bearingDegrees: Double? = null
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

data class LaunchRun(
    val durationSeconds: Double,
    val startIndex: Int,
    val endIndex: Int
)

data class LaunchPerformanceStats(
    val best0To60: LaunchRun? = null,
    val best0To100: LaunchRun? = null
) {
    val hasData: Boolean
        get() = best0To60 != null || best0To100 != null
}

data class TrafficFlowStats(
    val totalSeconds: Long = 0L,
    val stoppedSeconds: Long = 0L,
    val trafficSeconds: Long = 0L,
    val citySeconds: Long = 0L,
    val cruisingSeconds: Long = 0L,
    val stoppedPercent: Int = 0,
    val trafficPercent: Int = 0,
    val cityPercent: Int = 0,
    val cruisingPercent: Int = 0
) {
    val hasData: Boolean
        get() = totalSeconds > 0L
}

data class SmoothnessStats(
    val score: Int = 100,
    val label: String = "Silky Smooth",
    val hardEventsPer10Km: Double = 0.0,
    val hasData: Boolean = false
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
            isDerivedFromPosition = isDerivedFromPosition,
            actualMaxKmH = speeds.last()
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
                    value = formatCompactDuration(movingStats.stoppedSeconds),
                    targetIndex = null
                )
            )
        }

        return highlights
    }

    /**
     * Smoothly interpolates a [ReplaySample] at exact elapsed trip time [elapsedMs]
     * relative to `points.first().point.timestampMillis`. Uses true millisecond GPS
     * timestamps for frame-accurate real-time playback and holds [lastValidBearing]
     * when stationary or moving very slowly (`< 1.5 km/h`).
     */
    fun sampleAtElapsedMs(
        points: List<EnrichedTrackPoint>,
        elapsedMs: Long,
        lastValidBearing: Double? = null
    ): ReplaySample? {
        if (points.isEmpty()) return null
        val startMs = points.first().point.timestampMillis
        if (points.size == 1) {
            val first = points.first()
            return ReplaySample(
                latitude = first.point.latitude,
                longitude = first.point.longitude,
                speedKmH = first.effectiveSpeedKmH,
                altitudeMeters = first.point.altitudeMeters,
                distanceMeters = first.cumulativeDistanceMeters,
                elapsedSeconds = 0L,
                nearestIndex = first.index,
                elapsedMillis = 0L,
                segmentIndex = 0,
                bearingDegrees = lastValidBearing
            )
        }

        val totalMs = (points.last().point.timestampMillis - startMs).coerceAtLeast(0L)
        val clampedMs = elapsedMs.coerceIn(0L, totalMs)

        if (clampedMs <= 0L) {
            val first = points.first()
            val second = points[1]
            val segDist = TripStatsCalculator.haversineDistanceMeters(
                first.point.latitude, first.point.longitude,
                second.point.latitude, second.point.longitude
            )
            val initBearing = if (segDist >= 2.0) {
                computeBearingDegrees(
                    first.point.latitude, first.point.longitude,
                    second.point.latitude, second.point.longitude
                )
            } else {
                lastValidBearing
            }
            return ReplaySample(
                latitude = first.point.latitude,
                longitude = first.point.longitude,
                speedKmH = first.effectiveSpeedKmH,
                altitudeMeters = first.point.altitudeMeters,
                distanceMeters = first.cumulativeDistanceMeters,
                elapsedSeconds = 0L,
                nearestIndex = first.index,
                elapsedMillis = 0L,
                segmentIndex = 0,
                bearingDegrees = initBearing
            )
        }

        if (totalMs > 0L && clampedMs >= totalMs) {
            val last = points.last()
            return ReplaySample(
                latitude = last.point.latitude,
                longitude = last.point.longitude,
                speedKmH = last.effectiveSpeedKmH,
                altitudeMeters = last.point.altitudeMeters,
                distanceMeters = last.cumulativeDistanceMeters,
                elapsedSeconds = (totalMs / 1000L),
                nearestIndex = last.index,
                elapsedMillis = totalMs,
                segmentIndex = (points.lastIndex - 1).coerceAtLeast(0),
                bearingDegrees = lastValidBearing
            )
        }

        // Binary search for bracketing segment (p0, p1) where t(p0) <= targetTs <= t(p1)
        val targetTs = startMs + clampedMs
        var lo = 0
        var hi = points.lastIndex - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val tMid = points[mid].point.timestampMillis
            val tNext = points[mid + 1].point.timestampMillis
            when {
                targetTs < tMid -> hi = mid - 1
                targetTs > tNext -> lo = mid + 1
                else -> {
                    lo = mid
                    break
                }
            }
        }
        val segIdx = lo.coerceIn(0, points.lastIndex - 1)
        val a = points[segIdx]
        val b = points[segIdx + 1]
        val segDurMs = (b.point.timestampMillis - a.point.timestampMillis).toDouble()
        val t = if (segDurMs > 0.0) ((targetTs - a.point.timestampMillis) / segDurMs).coerceIn(0.0, 1.0) else 0.0

        return interpolateSample(a, b, t, segIdx, clampedMs, lastValidBearing)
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
        val startMs = points.first().point.timestampMillis
        val totalMs = (points.last().point.timestampMillis - startMs).coerceAtLeast(0L)
        if (totalMs > 0L) {
            return sampleAtElapsedMs(points, (p * totalMs).toLong())
        }
        val floatIdx = p * (points.size - 1)
        val lo = floatIdx.toInt().coerceIn(0, (points.lastIndex - 1).coerceAtLeast(0))
        val hi = (lo + 1).coerceAtMost(points.lastIndex)
        return interpolateSample(points[lo], points[hi], floatIdx - lo, lo, 0L, null)
    }

    private fun interpolateSample(
        a: EnrichedTrackPoint,
        b: EnrichedTrackPoint,
        t: Double,
        segmentIndex: Int,
        elapsedMillis: Long,
        lastValidBearing: Double?
    ): ReplaySample {
        val speed = a.effectiveSpeedKmH + (b.effectiveSpeedKmH - a.effectiveSpeedKmH) * t
        val segDist = TripStatsCalculator.haversineDistanceMeters(
            a.point.latitude, a.point.longitude,
            b.point.latitude, b.point.longitude
        )
        // Freeze bearing when stationary / very slow (< 1.5 km/h) or tiny GPS jitter
        val bearing = if (speed >= 1.5 && segDist >= 1.5) {
            computeBearingDegrees(
                a.point.latitude, a.point.longitude,
                b.point.latitude, b.point.longitude
            )
        } else {
            lastValidBearing
        }
        return ReplaySample(
            latitude = a.point.latitude + (b.point.latitude - a.point.latitude) * t,
            longitude = a.point.longitude + (b.point.longitude - a.point.longitude) * t,
            speedKmH = speed,
            altitudeMeters = a.point.altitudeMeters + (b.point.altitudeMeters - a.point.altitudeMeters) * t,
            distanceMeters = a.cumulativeDistanceMeters + (b.cumulativeDistanceMeters - a.cumulativeDistanceMeters) * t,
            elapsedSeconds = (elapsedMillis / 1000L).coerceAtLeast(0L),
            nearestIndex = if (t < 0.5) a.index else b.index,
            elapsedMillis = elapsedMillis,
            segmentIndex = segmentIndex,
            bearingDegrees = bearing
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

    /**
     * Auto-detects the fastest clean 0–60 km/h and 0–100 km/h acceleration runs from a near-stop
     * (`<= 3 km/h`), using linear interpolation at the crossing segment and rejecting GPS gaps/spikes.
     */
    fun computeLaunchPerformance(points: List<EnrichedTrackPoint>): LaunchPerformanceStats {
        if (points.size < 3) return LaunchPerformanceStats()

        var best60: LaunchRun? = null
        var best100: LaunchRun? = null

        var startIdx: Int? = null
        var runValid = false
        var hit60 = false
        var hit100 = false

        for (i in points.indices) {
            val curr = points[i]
            val speed = curr.effectiveSpeedKmH

            if (speed <= LAUNCH_START_MAX_KMH) {
                startIdx = i
                runValid = true
                hit60 = false
                hit100 = false
                continue
            }

            val sIdx = startIdx ?: continue
            if (!runValid || i == 0) continue

            val prev = points[i - 1]
            val dtSec = (curr.point.timestampMillis - prev.point.timestampMillis) / 1000.0
            if (dtSec <= 0.0 || dtSec > MAX_LAUNCH_GAP_SECONDS) {
                runValid = false
                continue
            }

            val dvMs = (speed - prev.effectiveSpeedKmH) / 3.6
            if (!dvMs.isFinite() || (dvMs / dtSec) > MAX_PLAUSIBLE_ACCEL_MS2) {
                runValid = false
                continue
            }

            val startMs = points[sIdx].point.timestampMillis
            val spanSpeed = speed - prev.effectiveSpeedKmH

            if (!hit60 && speed >= 60.0 && spanSpeed > 0.0) {
                val frac = ((60.0 - prev.effectiveSpeedKmH) / spanSpeed).coerceIn(0.0, 1.0)
                val crossMs = prev.point.timestampMillis + (frac * (curr.point.timestampMillis - prev.point.timestampMillis)).toLong()
                val elapsedSec = (crossMs - startMs) / 1000.0
                if (elapsedSec in MIN_0_TO_60_SECONDS..MAX_0_TO_60_SECONDS) {
                    if (best60 == null || elapsedSec < best60.durationSeconds) {
                        best60 = LaunchRun(elapsedSec, sIdx, curr.index)
                    }
                }
                hit60 = true
            }

            if (!hit100 && speed >= 100.0 && spanSpeed > 0.0) {
                val frac = ((100.0 - prev.effectiveSpeedKmH) / spanSpeed).coerceIn(0.0, 1.0)
                val crossMs = prev.point.timestampMillis + (frac * (curr.point.timestampMillis - prev.point.timestampMillis)).toLong()
                val elapsedSec = (crossMs - startMs) / 1000.0
                if (elapsedSec in MIN_0_TO_100_SECONDS..MAX_0_TO_100_SECONDS) {
                    if (best100 == null || elapsedSec < best100.durationSeconds) {
                        best100 = LaunchRun(elapsedSec, sIdx, curr.index)
                    }
                }
                hit100 = true
            }
        }

        return LaunchPerformanceStats(
            best0To60 = best60,
            best0To100 = best100
        )
    }

    /**
     * Buckets trip duration into Stopped (<2 km/h), Traffic (2–30 km/h), City (30–50 km/h),
     * and Cruising (>=50 km/h) so riders and drivers can see time lost in traffic vs open road.
     */
    fun computeTrafficFlowStats(points: List<EnrichedTrackPoint>): TrafficFlowStats {
        if (points.size < 2) return TrafficFlowStats()

        var stoppedSec = 0L
        var trafficSec = 0L
        var citySec = 0L
        var cruisingSec = 0L

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val deltaSec = (curr.elapsedSeconds - prev.elapsedSeconds).coerceAtLeast(0L)
            if (deltaSec == 0L) continue

            val avgSpeed = (prev.effectiveSpeedKmH + curr.effectiveSpeedKmH) / 2.0
            when {
                avgSpeed < TRAFFIC_STOPPED_MAX_KMH -> stoppedSec += deltaSec
                avgSpeed < TRAFFIC_CRAWL_MAX_KMH -> trafficSec += deltaSec
                avgSpeed < TRAFFIC_CITY_MAX_KMH -> citySec += deltaSec
                else -> cruisingSec += deltaSec
            }
        }

        val totalSec = stoppedSec + trafficSec + citySec + cruisingSec
        if (totalSec <= 0L) return TrafficFlowStats()

        val totalD = totalSec.toDouble()
        val stoppedPct = (stoppedSec / totalD * 100.0).roundToInt()
        val trafficPct = (trafficSec / totalD * 100.0).roundToInt()
        val cityPct = (citySec / totalD * 100.0).roundToInt()
        val cruisingPct = (100 - stoppedPct - trafficPct - cityPct).coerceAtLeast(0)

        return TrafficFlowStats(
            totalSeconds = totalSec,
            stoppedSeconds = stoppedSec,
            trafficSeconds = trafficSec,
            citySeconds = citySec,
            cruisingSeconds = cruisingSec,
            stoppedPercent = stoppedPct,
            trafficPercent = trafficPct,
            cityPercent = cityPct,
            cruisingPercent = cruisingPct
        )
    }

    /**
     * Scores riding/driving smoothness from 0–100 based on hard braking and hard acceleration
     * frequency per 10 km (with a 2 km floor to keep short trips fair).
     */
    fun computeSmoothnessStats(
        accelStats: AccelerationStats,
        distanceMeters: Double,
        pointCount: Int
    ): SmoothnessStats {
        if (pointCount < 5 || distanceMeters < 100.0) {
            return SmoothnessStats(hasData = false)
        }

        val effectiveKm = (distanceMeters / 1000.0).coerceAtLeast(2.0)
        val hardAccelPer10Km = accelStats.hardAccelCount / effectiveKm * 10.0
        val hardBrakePer10Km = accelStats.hardBrakeCount / effectiveKm * 10.0
        val totalEventsPer10Km = hardAccelPer10Km + hardBrakePer10Km

        val emergencyBrakePenalty = if (accelStats.peakDecelerationMs2 > 6.0) {
            ((accelStats.peakDecelerationMs2 - 6.0) * 3.0).coerceAtMost(12.0)
        } else {
            0.0
        }

        val rawScore = 100.0 - (hardBrakePer10Km * 4.5 + hardAccelPer10Km * 3.0 + emergencyBrakePenalty)
        val score = rawScore.roundToInt().coerceIn(0, 100)
        val label = when {
            score >= 90 -> "Silky Smooth"
            score >= 75 -> "Composed"
            score >= 55 -> "Spirited"
            else -> "Aggressive"
        }

        return SmoothnessStats(
            score = score,
            label = label,
            hardEventsPer10Km = totalEventsPer10Km,
            hasData = true
        )
    }

    fun formatLaunchTime(seconds: Double): String =
        String.format(Locale.US, "%.1fs", seconds.coerceAtLeast(0.0))

    fun formatAccelerationValue(valueMs2: Double): String =
        String.format(Locale.US, "%.2f", valueMs2.coerceAtLeast(0.0))

    private const val MIN_ACCEL_DELTA_SECONDS = 0.5
    private const val MAX_ACCEL_DELTA_SECONDS = 15.0
    private const val MAX_PLAUSIBLE_ACCEL_MS2 = 15.0
    private const val MEANINGFUL_ACCEL_MS2 = 0.3
    private const val HARD_ACCEL_THRESHOLD_MS2 = 3.0
    private const val HARD_BRAKE_THRESHOLD_MS2 = 3.5

    private const val LAUNCH_START_MAX_KMH = 3.0
    private const val MAX_LAUNCH_GAP_SECONDS = 5.0
    private const val MIN_0_TO_60_SECONDS = 1.8
    private const val MAX_0_TO_60_SECONDS = 30.0
    private const val MIN_0_TO_100_SECONDS = 3.0
    private const val MAX_0_TO_100_SECONDS = 45.0

    private const val TRAFFIC_STOPPED_MAX_KMH = 2.0
    private const val TRAFFIC_CRAWL_MAX_KMH = 30.0
    private const val TRAFFIC_CITY_MAX_KMH = 50.0
}