package com.example.aste

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.screens.history.TripReplayController
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.TripAnalytics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripReplayControllerTest {

    private fun buildPoints(): List<EnrichedTrackPoint> {
        // 10-second trip: moving north from t=0..2s, stationary t=2..8s (6s), moving east t=8..10s
        val base = 1_700_000_000_000L
        val raw = listOf(
            TrackPointEntity(1, 1, base + 0L, 12.9700, 77.5900, 900.0, 18.0),
            TrackPointEntity(2, 1, base + 1_900L, 12.9701, 77.5900, 901.0, 18.0),
            TrackPointEntity(3, 1, base + 2_000L, 12.9701, 77.5900, 901.0, 0.2),
            TrackPointEntity(4, 1, base + 5_000L, 12.9701, 77.5900, 901.0, 0.2),
            TrackPointEntity(5, 1, base + 8_000L, 12.9701, 77.5900, 901.0, 0.1),
            TrackPointEntity(6, 1, base + 10_000L, 12.9701, 77.5902, 903.0, 20.0)
        )
        return TripAnalytics.enrichTrackPoints(raw).first
    }

    @Test
    fun realtimePlayback_respectsSpeedMultipliersAndInterpolates() {
        val points = buildPoints()
        val controller = TripReplayController()
        controller.bindTripDuration(points)
        controller.skipStopsEnabled = false

        controller.toggle(pointCount = points.size)
        assertTrue(controller.isReplaying)
        assertTrue(controller.isReplayActive)
        assertEquals(1, controller.speedMultiplier)

        // Advance 100ms real time at 1x -> 100ms trip time (1% of 10,000ms)
        val p1 = controller.stepRealtime(dtNanos = 100_000_000L, points = points)
        assertEquals(100L, controller.currentElapsedMs)
        assertEquals(0.01f, p1, 0.0001f)

        // Cycle through 1x -> 2x -> 4x -> 8x -> 1x
        controller.cycleSpeed()
        assertEquals(2, controller.speedMultiplier)
        controller.cycleSpeed()
        assertEquals(4, controller.speedMultiplier)
        controller.cycleSpeed()
        assertEquals(8, controller.speedMultiplier)

        // Advance 100ms real time at 8x -> +800ms trip time (total 900ms)
        controller.stepRealtime(dtNanos = 100_000_000L, points = points)
        assertEquals(900L, controller.currentElapsedMs)

        // Seek and stop
        controller.seek(newProgress = 0.5f, pointCount = points.size, nearestPointIndex = 2)
        assertFalse(controller.isReplaying)
        assertEquals(5_000L, controller.currentElapsedMs)
        assertEquals(2, controller.selectedPointIndex)

        controller.stop()
        assertFalse(controller.isReplayActive)
        assertEquals(0L, controller.currentElapsedMs)
        assertNull(controller.selectedPointIndex)
    }

    @Test
    fun skipStops_detectsAndFastForwardsStationarySegment() {
        val points = buildPoints()
        val stops = TripReplayController.detectStationaryRanges(points)
        assertEquals(1, stops.size)
        assertEquals(2_000L..8_000L, stops.first())

        val controller = TripReplayController()
        controller.bindTripDuration(points)
        controller.skipStopsEnabled = true
        controller.seek(newProgress = 0.195f, pointCount = points.size, nearestPointIndex = 1)
        controller.toggle(pointCount = points.size)

        // Stepping into the 2..8s stationary range should jump past 8_000ms
        controller.stepRealtime(dtNanos = 100_000_000L, points = points, stationaryRanges = stops)
        assertTrue("Expected elapsed ${controller.currentElapsedMs} > 8000", controller.currentElapsedMs > 8_000L)
    }

    @Test
    fun sampleAtElapsedMs_freezesBearingWhenStationaryAndWrapsShortestArc() {
        val points = buildPoints()
        val moving = TripAnalytics.sampleAtElapsedMs(points, elapsedMs = 1_000L, lastValidBearing = 90.0)
        assertTrue(moving != null && moving.bearingDegrees != null)

        val stationary = TripAnalytics.sampleAtElapsedMs(points, elapsedMs = 6_000L, lastValidBearing = 123.0)
        assertEquals(123.0, stationary?.bearingDegrees ?: -1.0, 0.001)

        // Shortest angle wraparound crossing 359 -> 1 should be +2 degrees, not -358
        val delta = TripAnalytics.shortestAngleDeltaDegrees(current = 359.0, target = 1.0)
        assertEquals(2.0, delta, 0.001)
    }
}
