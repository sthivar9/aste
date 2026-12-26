package com.example.aste

import com.example.aste.ui.screens.history.TripReplayController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripReplayControllerTest {

    @Test
    fun toggleSeekCycleSpeedAndStop_manageStateCleanly() {
        val controller = TripReplayController(
            speedMultipliers = listOf(1, 2, 5, 10),
            baseDurationSeconds = 10f
        )

        // Requires at least 2 points
        controller.toggle(pointCount = 1)
        assertFalse(controller.isReplaying)

        controller.toggle(pointCount = 5)
        assertTrue(controller.isReplaying)
        assertTrue(controller.isReplayActive)

        controller.cycleSpeed()
        assertEquals(2, controller.speedMultiplier)

        // 0.1s * (2 / 10s) = +0.02 progress
        val next = controller.stepFrame(dtSec = 0.5f) { p -> (p * 4).toInt() }
        assertEquals(0.02f, next, 0.0001f)
        assertEquals(0, controller.selectedPointIndex)

        controller.seek(newProgress = 0.75f, pointCount = 5, nearestPointIndex = 3)
        assertFalse(controller.isReplaying)
        assertTrue(controller.isReplayActive)
        assertEquals(0.75f, controller.replayProgress, 0.0001f)
        assertEquals(3, controller.selectedPointIndex)

        controller.stop()
        assertFalse(controller.isReplaying)
        assertFalse(controller.isReplayActive)
        assertEquals(0f, controller.replayProgress, 0.0001f)
        assertNull(controller.selectedPointIndex)
        assertFalse(controller.followReplayCamera)
    }

    @Test
    fun stepFrame_clampsAtEndAndStopsPlayback() {
        val controller = TripReplayController(
            speedMultipliers = listOf(10),
            baseDurationSeconds = 1f
        )
        controller.toggle(pointCount = 4)
        val result = controller.stepFrame(dtSec = 0.1f) { 3 }
        assertEquals(1f, result, 0.0001f)
        assertFalse(controller.isReplaying)
        assertTrue(controller.isReplayActive)
    }
}
