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

/**
 * Post-trip Digital Elevation Model (DEM) correction client powered by the free
 * Open-Meteo Elevation API (Copernicus 90m DEM, no API key required).
 *
 * Pipeline:
 * 1. Downsamples the track to ~1 query every 40m (always keeping first and last points).
 * 2. Chunks sampled coordinates into batches of max 100 points per HTTP GET request.
 * 3. Linearly interpolates returned DEM elevations by route distance across all track points.
 * 4. Fails softly on timeout/offline so GPS altitudes remain intact without blocking UI.
 */
object OpenMeteoElevationClient {

    private const val ENDPOINT = "https://api.open-meteo.com/v1/elevation"
    const val MAX_BATCH_SIZE = 100
    const val DEFAULT_SAMPLE_SPACING_METERS = 40.0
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

            val interpolated = interpolateElevations(trackPoints, sampleIndices, sampleElevations)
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

        // Precompute cumulative distance along the route for accurate distance-weighted interpolation.
        val cumDist = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cumDist[i] = cumDist[i - 1] + TripStatsCalculator.haversineDistanceMeters(
                points[i - 1].latitude, points[i - 1].longitude,
                points[i].latitude, points[i].longitude
            )
        }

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
