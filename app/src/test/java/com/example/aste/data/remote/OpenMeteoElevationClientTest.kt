package com.example.aste.data.remote

import com.example.aste.data.db.entity.TrackPointEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoElevationClientTest {

    private fun makePoint(
        index: Int,
        lat: Double,
        lng: Double,
        alt: Double = 100.0,
        rawAlt: Double? = null
    ) = TrackPointEntity(
        id = index.toLong() + 1L,
        sessionId = 42L,
        latitude = lat,
        longitude = lng,
        altitudeMeters = alt,
        rawAltitudeMeters = rawAlt,
        speedKmH = 10.0,
        timestampMillis = 1_700_000_000_000L + index * 1000L
    )

    @Test
    fun selectDemSampleIndices_spacesSamplesAndKeepsFirstAndLast() {
        // ~0.00018 deg latitude ≈ 20m per step
        val points = (0..10).map { i ->
            makePoint(index = i, lat = 18.5200 + i * 0.00018, lng = 73.8567)
        }
        val selected = OpenMeteoElevationClient.selectDemSampleIndices(points, spacingMeters = 40.0)
        assertEquals(0, selected.first())
        assertEquals(points.lastIndex, selected.last())
        assertTrue("Expected downsampling (< ${points.size}), got $selected", selected.size < points.size)
        assertTrue("Expected multiple samples, got $selected", selected.size >= 4)
        assertEquals(selected.sorted(), selected)
    }

    @Test
    fun parseElevationResponseJson_handlesValidEmptyAndMalformed() {
        assertEquals(
            listOf(165.0, 166.5, 170.25),
            OpenMeteoElevationClient.parseElevationResponseJson("""{"elevation":[165.0, 166.5, 170.25]}""")
        )
        assertEquals(
            emptyList<Double>(),
            OpenMeteoElevationClient.parseElevationResponseJson("""{"elevation":[]}""")
        )
        assertNull(OpenMeteoElevationClient.parseElevationResponseJson("""{"error":true}"""))
        assertNull(OpenMeteoElevationClient.parseElevationResponseJson("""{"elevation":[120.0, null]}"""))
        assertNull(OpenMeteoElevationClient.parseElevationResponseJson("""{"elevation":[120.0, NaN]}"""))
        assertNull(OpenMeteoElevationClient.parseElevationResponseJson("not json"))
    }

    @Test
    fun interpolateElevations_interpolatesLinearlyByRouteDistance() {
        val p0 = makePoint(0, lat = 18.5000, lng = 73.8000)
        val p1 = makePoint(1, lat = 18.5001, lng = 73.8000) // 25% of total distance
        val p2 = makePoint(2, lat = 18.5004, lng = 73.8000) // 100% of total distance
        val points = listOf(p0, p1, p2)

        val result = OpenMeteoElevationClient.interpolateElevations(
            points = points,
            sampleIndices = listOf(0, 2),
            sampleElevations = listOf(100.0, 140.0)
        )
        assertEquals(3, result.size)
        assertEquals(100.0, result[0], 0.01)
        assertEquals(110.0, result[1], 0.25)
        assertEquals(140.0, result[2], 0.01)
    }

    @Test
    fun enrichTrackPoints_chunksIntoBatchesOf100AndPreservesRawAltitude() = runBlocking {
        // 250 points spaced ~50m apart -> >200 sample points -> at least 3 batches (max 100 each)
        val points = (0 until 250).map { i ->
            makePoint(
                index = i,
                lat = 18.5000 + i * 0.00045,
                lng = 73.8000,
                alt = 500.0 + (i % 7),
                rawAlt = null
            )
        }
        val batchSizes = mutableListOf<Int>()
        val enriched = OpenMeteoElevationClient.enrichTrackPoints(
            trackPoints = points,
            spacingMeters = 40.0,
            fetcher = { lats, lngs ->
                batchSizes.add(lats.size)
                assertEquals(lats.size, lngs.size)
                lats.indices.map { idx -> 200.0 + idx }
            }
        )

        requireNotNull(enriched)
        assertTrue("Expected >= 3 batches, got $batchSizes", batchSizes.size >= 3)
        assertTrue("Every batch must be <= 100, got $batchSizes", batchSizes.all { it in 1..100 })
        assertEquals(points.size, enriched.size)
        // Original noisy GPS altitude must be preserved in rawAltitudeMeters
        assertEquals(points.first().altitudeMeters, enriched.first().rawAltitudeMeters!!, 0.001)
        assertEquals(200.0, enriched.first().altitudeMeters, 0.001)
    }

    @Test
    fun enrichTrackPoints_returnsNullSoftlyOnNetworkFailureOrNullResponse() = runBlocking {
        val points = listOf(
            makePoint(0, lat = 18.5000, lng = 73.8000, alt = 120.0),
            makePoint(1, lat = 18.5005, lng = 73.8000, alt = 122.0),
            makePoint(2, lat = 18.5010, lng = 73.8000, alt = 124.0)
        )

        val onNull = OpenMeteoElevationClient.enrichTrackPoints(
            trackPoints = points,
            fetcher = { _, _ -> null }
        )
        assertNull(onNull)

        val onException = OpenMeteoElevationClient.enrichTrackPoints(
            trackPoints = points,
            fetcher = { _, _ -> throw RuntimeException("offline") }
        )
        assertNull(onException)
    }
}
