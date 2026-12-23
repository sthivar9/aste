package com.example.aste

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.GpxExporter
import com.example.aste.utils.TripAnalytics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAnalyticsTest {

    @Test
    fun enrichTrackPoints_derivesFallbackSpeedWhenProviderSpeedIsZero() {
        val start = 1_000_000L
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 0.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 60_000L, latitude = 37.7767, longitude = -122.4194, altitudeMeters = 0.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 120_000L, latitude = 37.7785, longitude = -122.4194, altitudeMeters = 0.0, speedKmH = 0.0)
        )

        val (enriched, isDerived) = TripAnalytics.enrichTrackPoints(points)
        assertTrue(isDerived)
        assertEquals(3, enriched.size)
        // ~200m in 60s = ~12 km/h
        assertTrue("Expected derived speed > 10 km/h, got ${enriched[1].effectiveSpeedKmH}", enriched[1].effectiveSpeedKmH in 10.0..14.0)
        assertEquals(enriched[1].effectiveSpeedKmH, enriched[0].effectiveSpeedKmH, 0.001)
    }

    @Test
    fun computeRelativeSpeedRange_usesPercentilesToIgnoreSingleSpike() {
        val speeds = listOf(5.0, 5.2, 5.5, 5.8, 6.0, 6.1, 6.2, 6.4, 6.5, 100.0)
        val points = speeds.mapIndexed { idx, spd ->
            TrackPointEntity(sessionId = 1, timestampMillis = idx * 1000L, latitude = 37.0, longitude = -122.0, altitudeMeters = 0.0, speedKmH = spd)
        }
        val (enriched, isDerived) = TripAnalytics.enrichTrackPoints(points)
        assertFalse(isDerived)

        val range = TripAnalytics.computeRelativeSpeedRange(enriched)
        assertTrue("95th percentile should dampen 100 km/h spike, got ${range.maxKmH}", range.maxKmH < 60.0)
    }

    @Test
    fun computeSpeedColorArgb_interpolatesGreenYellowOrangeRed() {
        assertEquals(TripAnalytics.COLOR_GREEN, TripAnalytics.computeSpeedColorArgb(0.0))
        assertEquals(TripAnalytics.COLOR_YELLOW, TripAnalytics.computeSpeedColorArgb(1.0 / 3.0))
        assertEquals(TripAnalytics.COLOR_ORANGE, TripAnalytics.computeSpeedColorArgb(2.0 / 3.0))
        assertEquals(TripAnalytics.COLOR_RED, TripAnalytics.computeSpeedColorArgb(1.0))
    }

    @Test
    fun computeSpeedDistribution_sumsTo100() {
        val points = (1..9).map { i ->
            TrackPointEntity(sessionId = 1, timestampMillis = i * 1000L, latitude = 37.0, longitude = -122.0, altitudeMeters = 0.0, speedKmH = i.toDouble())
        }
        val (enriched, _) = TripAnalytics.enrichTrackPoints(points)
        val range = TripAnalytics.computeRelativeSpeedRange(enriched)
        val dist = TripAnalytics.computeSpeedDistribution(enriched, range)
        assertEquals(100, dist.slowPercent + dist.moderatePercent + dist.fastPercent)
    }

    @Test
    fun computeKmSplits_createsFullAndPartialSplits() {
        val start = 0L
        // ~0.009 degrees latitude ≈ 1000m per step -> ~2.5 km total
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = start, latitude = 37.0000, longitude = -122.0, altitudeMeters = 10.0, speedKmH = 12.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 300_000L, latitude = 37.0095, longitude = -122.0, altitudeMeters = 20.0, speedKmH = 12.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 600_000L, latitude = 37.0190, longitude = -122.0, altitudeMeters = 35.0, speedKmH = 12.0),
            TrackPointEntity(sessionId = 1, timestampMillis = start + 750_000L, latitude = 37.0235, longitude = -122.0, altitudeMeters = 30.0, speedKmH = 12.0)
        )
        val (enriched, _) = TripAnalytics.enrichTrackPoints(points)
        val splits = TripAnalytics.computeKmSplits(enriched)
        assertEquals(3, splits.size)
        assertEquals(1, splits[0].splitNumber)
        assertEquals(2, splits[1].splitNumber)
        assertEquals(3, splits[2].splitNumber)
        assertTrue(splits[2].distanceMeters in 400.0..700.0)
    }

    @Test
    fun formatPaceMinPerKm_handlesNormalAndZeroSpeed() {
        assertEquals("10:00 /km", TripAnalytics.formatPaceMinPerKm(6.0))
        assertEquals("12:00 /km", TripAnalytics.formatPaceMinPerKm(5.0))
        assertEquals("--", TripAnalytics.formatPaceMinPerKm(0.0))
    }

    @Test
    fun hasValidElevationData_detectsAllZero() {
        val flat = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 1L, latitude = 37.0, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 2L, latitude = 37.1, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 5.0)
        )
        assertFalse(TripAnalytics.hasValidElevationData(flat))

        val hilly = flat + TrackPointEntity(sessionId = 1, timestampMillis = 3L, latitude = 37.2, longitude = -122.0, altitudeMeters = 45.0, speedKmH = 5.0)
        assertTrue(TripAnalytics.hasValidElevationData(hilly))
    }

    @Test
    fun buildGpxXml_containsValidStructureAndCoordinates() {
        val session = RideSessionEntity(
            id = 42,
            transportMode = "Walk",
            startTimeMillis = 1_700_000_000_000L,
            endTimeMillis = 1_700_000_060_000L,
            durationSeconds = 60L,
            distanceMeters = 100.0,
            avgSpeedKmH = 6.0,
            maxSpeedKmH = 6.5,
            minElevationMeters = 10.0,
            maxElevationMeters = 12.0,
            elevationGainMeters = 2.0,
            routeGeoJson = ""
        )
        val points = listOf(
            TrackPointEntity(sessionId = 42, timestampMillis = 1_700_000_000_000L, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 10.5, speedKmH = 6.0),
            TrackPointEntity(sessionId = 42, timestampMillis = 1_700_000_060_000L, latitude = 37.7758, longitude = -122.4194, altitudeMeters = 0.0, speedKmH = 6.5)
        )

        val xml = GpxExporter.buildGpxXml(session, points)
        assertTrue(xml.contains("""<gpx version="1.1""""))
        assertTrue(xml.contains("<name>Walk Trip #42</name>"))
        assertTrue(xml.contains("<type>Walk</type>"))
        assertTrue(xml.contains("""lat="37.7749000" lon="-122.4194000""""))
        assertTrue(xml.contains("<ele>10.50</ele>"))
        assertTrue(xml.contains("</trkseg>"))
        assertTrue(xml.contains("</gpx>"))
    }

    @Test
    fun computeMovingTimeStats_separatesMovingAndStoppedTime() {
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 0L, latitude = 37.000, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 12.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 60_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 12.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 90_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 120_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 180_000L, latitude = 37.004, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 12.0)
        )
        val (enriched, _) = TripAnalytics.enrichTrackPoints(points)
        val moving = TripAnalytics.computeMovingTimeStats(enriched, mode = "Bike")
        assertEquals(180L, moving.totalSeconds)
        assertEquals(150L, moving.movingSeconds)
        assertEquals(30L, moving.stoppedSeconds)
        assertTrue(moving.movingAvgSpeedKmH > 0.0)
    }

    @Test
    fun findTripPeaks_andComputeHighlights() {
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 0L, latitude = 37.000, longitude = -122.0, altitudeMeters = 10.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 30_000L, latitude = 37.001, longitude = -122.0, altitudeMeters = 85.0, speedKmH = 8.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 60_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 40.0, speedKmH = 22.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 90_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 40.0, speedKmH = 0.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 120_000L, latitude = 37.002, longitude = -122.0, altitudeMeters = 40.0, speedKmH = 0.0)
        )
        val (enriched, _) = TripAnalytics.enrichTrackPoints(points)
        val peaks = TripAnalytics.findTripPeaks(enriched, hasElevation = true)
        assertEquals(2, peaks.topSpeedIndex)
        assertEquals(1, peaks.highestElevationIndex)

        val moving = TripAnalytics.computeMovingTimeStats(enriched, mode = "Bike")
        val highlights = TripAnalytics.computeHighlights(enriched, moving, peaks, hasElevation = true)
        assertTrue(highlights.any { it.title == "Top Speed" && it.targetIndex == 2 })
        assertTrue(highlights.any { it.title == "Highest Point" && it.targetIndex == 1 })
        assertTrue(highlights.any { it.title == "Stopped" })
    }

    @Test
    fun sampleAtProgress_interpolatesSmoothly() {
        val points = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 0L, latitude = 37.0, longitude = -122.0, altitudeMeters = 10.0, speedKmH = 10.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 100_000L, latitude = 37.1, longitude = -122.1, altitudeMeters = 50.0, speedKmH = 20.0)
        )
        val (enriched, _) = TripAnalytics.enrichTrackPoints(points)
        val start = TripAnalytics.sampleAtProgress(enriched, 0f)!!
        val mid = TripAnalytics.sampleAtProgress(enriched, 0.5f)!!
        val end = TripAnalytics.sampleAtProgress(enriched, 1f)!!

        assertEquals(37.0, start.latitude, 0.0001)
        assertEquals(37.05, mid.latitude, 0.0001)
        assertEquals(15.0, mid.speedKmH, 0.001)
        assertEquals(30.0, mid.altitudeMeters, 0.001)
        assertEquals(50L, mid.elapsedSeconds)
        assertEquals(37.1, end.latitude, 0.0001)
    }

    @Test
    fun computeBearingDegrees_cardinalDirections() {
        assertEquals(0.0, TripAnalytics.computeBearingDegrees(37.0, -122.0, 38.0, -122.0), 0.5)
        assertEquals(90.0, TripAnalytics.computeBearingDegrees(0.0, 0.0, 0.0, 1.0), 0.5)
        assertEquals(180.0, TripAnalytics.computeBearingDegrees(38.0, -122.0, 37.0, -122.0), 0.5)
        assertEquals(270.0, TripAnalytics.computeBearingDegrees(0.0, 1.0, 0.0, 0.0), 0.5)
    }

    @Test
    fun computeRouteDirectionBearing_handlesOverallAndReplay() {
        val northRoute = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 0L, latitude = 37.000, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 10.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 60_000L, latitude = 37.010, longitude = -122.0, altitudeMeters = 0.0, speedKmH = 10.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 120_000L, latitude = 37.010, longitude = -121.990, altitudeMeters = 0.0, speedKmH = 10.0)
        )
        val (enriched, _) = TripAnalytics.enrichTrackPoints(northRoute)
        val overall = TripAnalytics.computeRouteDirectionBearing(enriched)
        assertTrue("Expected NE bearing (20..70), got $overall", overall in 20.0..70.0)

        val replayMid = TripAnalytics.sampleAtProgress(enriched, 0.55f)!!
        val replayBearing = TripAnalytics.computeRouteDirectionBearing(enriched, replayMid)
        assertEquals(90.0, replayBearing, 5.0)
    }

    @Test
    fun downsampleIndices_preservesEndpointsAndCapsSize() {
        assertEquals(emptyList<Int>(), TripAnalytics.downsampleIndices(0, 260))
        assertEquals(listOf(0, 1, 2, 3, 4), TripAnalytics.downsampleIndices(5, 260))

        val sampled = TripAnalytics.downsampleIndices(7200, maxPoints = 260)
        assertEquals(260, sampled.size)
        assertEquals(0, sampled.first())
        assertEquals(7199, sampled.last())
        assertTrue("Expected strictly increasing indices", sampled.zipWithNext().all { (a, b) -> b > a })
    }
}
