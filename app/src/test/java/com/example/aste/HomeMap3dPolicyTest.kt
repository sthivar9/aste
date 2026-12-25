package com.example.aste

import com.example.aste.ui.screens.home.ActiveGestureTracker
import com.example.aste.ui.screens.home.STYLE_STANDARD_URI
import com.example.aste.ui.screens.home.Style3dDecision
import com.example.aste.ui.screens.home.compute3dStyleDecision
import com.example.aste.ui.screens.home.computeCameraTopPaddingPx
import com.example.aste.ui.screens.home.resolve3dStateFromPitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMap3dPolicyTest {

    @Test
    fun activeGestureTracker_handlesConcurrentMoveAndShove() {
        val tracker = ActiveGestureTracker()
        assertFalse(tracker.isActive)

        tracker.begin(ActiveGestureTracker.MOVE)
        tracker.begin(ActiveGestureTracker.SHOVE)
        assertTrue(tracker.isActive)

        tracker.end(ActiveGestureTracker.SHOVE)
        assertTrue(tracker.isActive) // MOVE is still active

        tracker.end(ActiveGestureTracker.MOVE)
        assertFalse(tracker.isActive)
    }

    @Test
    fun map3dHysteresis_matchesThresholds() {
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 4.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 12.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = false, pitch = 19.9))
        assertTrue(resolve3dStateFromPitch(currentIs3d = false, pitch = 20.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = false, pitch = 25.0))

        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 25.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 12.0))
        assertTrue(resolve3dStateFromPitch(currentIs3d = true, pitch = 5.1))
        assertFalse(resolve3dStateFromPitch(currentIs3d = true, pitch = 5.0))
        assertFalse(resolve3dStateFromPitch(currentIs3d = true, pitch = 4.0))
    }

    @Test
    fun compute3dStyleDecision_handlesStandardAndMismatchGuard() {
        assertEquals(
            Style3dDecision.STANDARD_3D,
            compute3dStyleDecision(STYLE_STANDARD_URI, STYLE_STANDARD_URI, is3dEnabled = true)
        )
        assertEquals(
            Style3dDecision.STANDARD_2D,
            compute3dStyleDecision(STYLE_STANDARD_URI, STYLE_STANDARD_URI, is3dEnabled = false)
        )
        assertEquals(
            Style3dDecision.CLASSIC_3D,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", "mapbox://styles/mapbox/dark-v11", is3dEnabled = true)
        )
        assertEquals(
            Style3dDecision.CLASSIC_2D,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", "mapbox://styles/mapbox/dark-v11", is3dEnabled = false)
        )
        assertEquals(
            Style3dDecision.SKIP_STYLE_MISMATCH,
            compute3dStyleDecision("mapbox://styles/mapbox/dark-v11", STYLE_STANDARD_URI, is3dEnabled = true)
        )
    }

    @Test
    fun puckScreenAnchor_matchesComputedTopPadding() {
        val mapHeightPx = 2000
        val padTop3d = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = true,
            isHeadingFollowEnabled = true,
            isCompactHeight = false,
            isRecording = false
        )
        assertEquals(0.64 * mapHeightPx, (mapHeightPx + padTop3d - 0.0) / 2.0, 0.01)

        val padTop2d = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = false,
            isHeadingFollowEnabled = true,
            isCompactHeight = false,
            isRecording = false
        )
        assertEquals(0.58 * mapHeightPx, (mapHeightPx + padTop2d - 0.0) / 2.0, 0.01)

        val padTopNorth = computeCameraTopPaddingPx(
            mapHeightPx = mapHeightPx,
            is3dEnabled = true,
            isHeadingFollowEnabled = false,
            isCompactHeight = false,
            isRecording = false
        )
        assertEquals(0.50 * mapHeightPx, (mapHeightPx + padTopNorth - 0.0) / 2.0, 0.01)
    }
}
