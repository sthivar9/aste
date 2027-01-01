package com.example.aste.data.remote

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.TripStatsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Post-trip Digital Elevation Model (DEM) correction client powered by the free
 * Open-Meteo Elevation API (Copernicus 90m DEM, no API key required).
 *
 * Pipeline:
 * 1. Downsamples the track to ~1 query every 40m (always keeping first and last points).
 * 2. Chunks sampled coordinates into batches of max 100 points per HTTP GET request.
 * 3. Applies distance-weighted Gaussian smoothing to remove 90m DEM stair-step plateaus.
 * 4. Interpolates smoothly (monotone cubic) by route distance across all track points.
 * 5. Fails softly on timeout/offline so GPS altitudes remain intact without blocking UI.
 */
object OpenMeteoElevationClient {

    private const val ENDPOINT = "https://api.open-meteo.com/v1/elevation"
    const val MAX_BATCH_SIZE = 100
    const val DEFAULT_SAMPLE_SPACING_METERS = 40.0
    private const val DEFAULT_SMOOTHING_SIGMA_METERS = 55.0
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 6_000

    /**
     * Fetches DEM elevations for [trackPoints] and returns a new list with smoothed
     * `altitudeMeters` (preserving `rawAltitudeMeters`), or `null` if unavailable/failed.
     */
    suspend fun enrichTrackPoints(
        trackPoints: List<TrackPointEntity>,
        spacingMeters: Double = DEFAULT_SAMPLE_SPACING_METERS,
        fetcher: suspend (latitudes: List<Double>, longitudes: List<Double>) -> List<Double>? = ::fetchElevationBatch
    ): List<TrackPointEntity>? = withContext(Dispatchers.IO) {
        if (trackPoints.size < 2) return@withContext null

        runCatching {
            val sampleIndices = selectDemSampleIndices(trackPoints, spacingMeters)
            if (sampleIndices.size < 2) return@runCatching null

            val sampleElevations = ArrayList<Double>(sampleIndices.size)
            for (batch in sampleIndices.chunked(MAX_BATCH_SIZE)) {
                val lats = batch.map { trackPoints[it].latitude }
                val lngs = batch.map { trackPoints[it].longitude }
                val elevations = fetcher(lats, lngs) ?: return@runCatching null
                if (elevations.size != batch.size || elevations.any { !it.isFinite() }) {
                    return@runCatching null
                }
                sampleElevations.addAll(elevations)
            }

            val cumDist = computeCumulativeDistances(trackPoints)
            val smoothedSamples = smoothSampleElevations(
                cumDist = cumDist,
                sampleIndices = sampleIndices,
                sampleElevations = sampleElevations,
                sigmaMeters = DEFAULT_SMOOTHING_SIGMA_METERS
            )
            val interpolated = interpolateElevationsSmooth(
                cumDist = cumDist,
                sampleIndices = sampleIndices,
                sampleElevations = smoothedSamples
            )
            if (interpolated.size != trackPoints.size) return@runCatching null

            trackPoints.mapIndexed { idx, pt ->
                pt.copy(
                    altitudeMeters = interpolated[idx],
                    // Keep original unfiltered GPS altitude for debugging/comparison
                    rawAltitudeMeters = pt.rawAltitudeMeters ?: pt.altitudeMeters
                )
            }
        }.getOrNull()
    }

    /**
     * Selects representative indices along the track roughly every [spacingMeters] (30–50m),
     * always retaining the first (`0`) and last (`lastIndex`) points.
     */
    fun selectDemSampleIndices(
        points: List<TrackPointEntity>,
        spacingMeters: Double = DEFAULT_SAMPLE_SPACING_METERS
    ): List<Int> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) return listOf(0)

        val selected = mutableListOf(0)
        var accumulated = 0.0
        for (i in 1 until points.lastIndex) {
            accumulated += TripStatsCalculator.haversineDistanceMeters(
                points[i - 1].latitude, points[i - 1].longitude,
                points[i].latitude, points[i].longitude
            )
            if (accumulated >= spacingMeters) {
                selected.add(i)
                accumulated = 0.0
            }
        }
        val lastIdx = points.lastIndex
        if (selected.last() != lastIdx) {
            selected.add(lastIdx)
        }
        return selected
    }

    /**
     * Applies a distance-weighted Gaussian smoothing pass over the downsampled DEM values
     * to remove 90m grid cell stair-stepping while preserving real hills.
     */
    fun smoothSampleElevations(
        cumDist: DoubleArray,
        sampleIndices: List<Int>,
        sampleElevations: List<Double>,
        sigmaMeters: Double = DEFAULT_SMOOTHING_SIGMA_METERS
    ): List<Double> {
        if (sampleElevations.size < 3 || sigmaMeters <= 0.0) return sampleElevations

        val maxRadius = sigmaMeters * 2.5
        val twoSigmaSq = 2.0 * sigmaMeters * sigmaMeters
        val smoothed = DoubleArray(sampleElevations.size)

        for (i in sampleElevations.indices) {
            val centerDist = cumDist[sampleIndices[i]]
            var weightedSum = 0.0
            var weightTotal = 0.0

            // Walk backward within radius
            var j = i
            while (j >= 0) {
                val delta = centerDist - cumDist[sampleIndices[j]]
                if (delta > maxRadius) break
                val w = exp(-(delta * delta) / twoSigmaSq)
                weightedSum += sampleElevations[j] * w
                weightTotal += w
                j--
            }

            // Walk forward within radius
            j = i + 1
            while (j < sampleElevations.size) {
                val delta = cumDist[sampleIndices[j]] - centerDist
                if (delta > maxRadius) break
                val w = exp(-(delta * delta) / twoSigmaSq)
                weightedSum += sampleElevations[j] * w
                weightTotal += w
                j++
            }

            smoothed[i] = if (weightTotal > 0.0) weightedSum / weightTotal else sampleElevations[i]
        }
        return smoothed.toList()
    }

    /**
     * Monotone Cubic Hermite (Fritsch-Carlson) interpolation across all track points by
     * cumulative route distance. Produces smooth curves with zero overshoot.
     */
    private fun interpolateElevationsSmooth(
        cumDist: DoubleArray,
        sampleIndices: List<Int>,
        sampleElevations: List<Double>
    ): List<Double> {
        val pointCount = cumDist.size
        val n = sampleIndices.size
        if (pointCount == 0 || n == 0 || n != sampleElevations.size) return emptyList()
        if (n == 1) return List(pointCount) { sampleElevations[0] }

        val xs = DoubleArray(n) { cumDist[sampleIndices[it]] }
        val ys = DoubleArray(n) { sampleElevations[it] }

        // Secant slopes between consecutive samples
        val d = DoubleArray(n - 1)
        for (k in 0 until n - 1) {
            val dx = xs[k + 1] - xs[k]
            d[k] = if (dx > 1e-6) (ys[k + 1] - ys[k]) / dx else 0.0
        }

        // Tangents at sample points
        val m = DoubleArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (k in 1 until n - 1) {
            m[k] = if (d[k - 1] * d[k] <= 0.0) 0.0 else 0.5 * (d[k - 1] + d[k])
        }

        // Fritsch-Carlson monotonicity clamp (prevents overshoot/ringing)
        for (k in 0 until n - 1) {
            if (abs(d[k]) < 1e-9) {
                m[k] = 0.0
                m[k + 1] = 0.0
            } else {
                val alpha = m[k] / d[k]
                val beta = m[k + 1] / d[k]
                val mag = hypot(alpha, beta)
                if (mag > 3.0) {
                    val tau = 3.0 / mag
                    m[k] = tau * alpha * d[k]
                    m[k + 1] = tau * beta * d[k]
                }
            }
        }

        val result = DoubleArray(pointCount)
        for (k in 0 until n - 1) {
            val startIdx = sampleIndices[k]
            val endIdx = sampleIndices[k + 1]
            val h = xs[k + 1] - xs[k]
            val spanIdx = (endIdx - startIdx).coerceAtLeast(1)

            for (i in startIdx..endIdx) {
                if (h > 1e-6) {
                    val t = ((cumDist[i] - xs[k]) / h).coerceIn(0.0, 1.0)
                    val t2 = t * t
                    val t3 = t2 * t
                    val h00 = 2.0 * t3 - 3.0 * t2 + 1.0
                    val h10 = t3 - 2.0 * t2 + t
                    val h01 = -2.0 * t3 + 3.0 * t2
                    val h11 = t3 - t2
                    result[i] = h00 * ys[k] + h10 * h * m[k] + h01 * ys[k + 1] + h11 * h * m[k + 1]
                } else {
                    val t = ((i - startIdx).toDouble() / spanIdx.toDouble()).coerceIn(0.0, 1.0)
                    result[i] = ys[k] + t * (ys[k + 1] - ys[k])
                }
            }
        }
        return result.toList()
    }

    /**
     * Linearly interpolates [sampleElevations] at [sampleIndices] across every point in [points],
     * weighted by cumulative route distance (falling back to index fraction for zero-distance spans).
     */
    fun interpolateElevations(
        points: List<TrackPointEntity>,
        sampleIndices: List<Int>,
        sampleElevations: List<Double>
    ): List<Double> {
        if (points.isEmpty() || sampleIndices.isEmpty() || sampleIndices.size != sampleElevations.size) {
            return emptyList()
        }
        if (sampleIndices.size == 1) {
            return List(points.size) { sampleElevations[0] }
        }

        val cumDist = computeCumulativeDistances(points)
        val result = DoubleArray(points.size)
        for (s in 0 until sampleIndices.lastIndex) {
            val startIdx = sampleIndices[s]
            val endIdx = sampleIndices[s + 1]
            val startElev = sampleElevations[s]
            val endElev = sampleElevations[s + 1]
            val startDist = cumDist[startIdx]
            val spanDist = cumDist[endIdx] - startDist
            val spanIdx = (endIdx - startIdx).coerceAtLeast(1)

            for (i in startIdx..endIdx) {
                val t = if (spanDist > 0.0) {
                    ((cumDist[i] - startDist) / spanDist).coerceIn(0.0, 1.0)
                } else {
                    ((i - startIdx).toDouble() / spanIdx.toDouble()).coerceIn(0.0, 1.0)
                }
                result[i] = startElev + t * (endElev - startElev)
            }
        }
        return result.toList()
    }

    private fun computeCumulativeDistances(points: List<TrackPointEntity>): DoubleArray {
        val cumDist = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cumDist[i] = cumDist[i - 1] + TripStatsCalculator.haversineDistanceMeters(
                points[i - 1].latitude, points[i - 1].longitude,
                points[i].latitude, points[i].longitude
            )
        }
        return cumDist
    }

    /**
     * Pure-JVM parser for Open-Meteo `{"elevation":[165.0,166.5,...]}` responses.
     */
    fun parseElevationResponseJson(json: String): List<Double>? {
        val keyIndex = json.indexOf("\"elevation\"")
        if (keyIndex < 0) return null
        val arrayStart = json.indexOf('[', startIndex = keyIndex)
        if (arrayStart < 0) return null
        val arrayEnd = json.indexOf(']', startIndex = arrayStart)
        if (arrayEnd < 0) return null
        val body = json.substring(arrayStart + 1, arrayEnd).trim()
        if (body.isEmpty()) return emptyList()
        val parsed = body.split(',').map { token ->
            token.trim().toDoubleOrNull() ?: return null
        }
        return if (parsed.any { !it.isFinite() }) null else parsed
    }

    /**
     * Builds the Open-Meteo batch GET URL for up to 100 coordinate pairs.
     */
    fun buildRequestUrl(latitudes: List<Double>, longitudes: List<Double>): String {
        val latParam = latitudes.joinToString(",") { String.format(Locale.US, "%.6f", it) }
        val lngParam = longitudes.joinToString(",") { String.format(Locale.US, "%.6f", it) }
        return "$ENDPOINT?latitude=$latParam&longitude=$lngParam"
    }

    private suspend fun fetchElevationBatch(
        latitudes: List<Double>,
        longitudes: List<Double>
    ): List<Double>? = withContext(Dispatchers.IO) {
        if (latitudes.isEmpty() || latitudes.size != longitudes.size || latitudes.size > MAX_BATCH_SIZE) {
            return@withContext null
        }
        var connection: HttpURLConnection? = null
        try {
            val url = URL(buildRequestUrl(latitudes, longitudes))
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext null
            }
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            parseElevationResponseJson(body)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}