package com.example.aste

import com.example.aste.ui.screens.home.CameraCenter
import com.example.aste.ui.screens.home.CameraPadding
import com.example.aste.ui.screens.home.CameraTransitionRequest
import com.example.aste.ui.screens.home.CameraTransitionSource
import com.example.aste.ui.screens.home.CameraTransitionState
import com.example.aste.ui.screens.home.DEFAULT_3D_PITCH_DEGREES
import com.example.aste.ui.screens.home.completeCameraTransition
import com.example.aste.ui.screens.home.planCameraTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCameraTransitionTest {

    private val userCenter = CameraCenter(latitude = 18.5204, longitude = 73.8567)

    @Test
    fun pitchToggle_2dTo3dAnd3dTo2d_emitAtomicCenterPaddingPitch() {
        val follow2dPad = CameraPadding(top = 320.0)
        val follow3dPad = CameraPadding(top = 560.0)

        val to3d = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = follow2dPad),
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_000L
        )
        assertTrue(to3d.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, to3d.pitch!!, 0.001)
        assertEquals(userCenter, to3d.center)
        assertEquals(follow3dPad, to3d.padding)
        assertEquals(550L, to3d.durationMs)
        assertTrue(to3d.nextState.isPitchActive(1_200L))
        assertFalse(to3d.nextState.isPitchActive(1_550L))

        val to2d = planCameraTransition(
            state = to3d.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = 0.0,
                padding = follow2dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 2_000L
        )
        assertTrue(to2d.shouldExecute)
        assertEquals(0.0, to2d.pitch!!, 0.001)
        assertEquals(userCenter, to2d.center)
        assertEquals(follow2dPad, to2d.padding)
        assertEquals(550L, to2d.durationMs)
    }

    @Test
    fun orientationToggle_northUpToFollowAndBack_preservesActivePitch() {
        val northPad = CameraPadding(top = 0.0)
        val follow3dPad = CameraPadding(top = 560.0)

        val pitchPlan = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = northPad),
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = northPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_000L
        )

        val toFollow = planCameraTransition(
            state = pitchPlan.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 125.0,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_200L
        )
        assertTrue(toFollow.shouldExecute)
        assertEquals(userCenter, toFollow.center)
        assertEquals(follow3dPad, toFollow.padding)
        assertEquals(125.0, toFollow.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, toFollow.pitch!!, 0.001)
        assertEquals(550L, toFollow.durationMs)

        val toNorth = planCameraTransition(
            state = toFollow.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 0.0,
                padding = northPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_400L
        )
        assertTrue(toNorth.shouldExecute)
        assertEquals(0.0, toNorth.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, toNorth.pitch!!, 0.001)
        assertEquals(northPad, toNorth.padding)
        assertEquals(userCenter, toNorth.center)
    }

    @Test
    fun pitchToggle_midOrientationRotation_preservesActiveBearingAndUsesMaxDuration() {
        val northPad = CameraPadding(top = 0.0)
        val follow2dPad = CameraPadding(top = 320.0)
        val follow3dPad = CameraPadding(top = 560.0)

        val orientPlan = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = northPad),
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 210.0,
                padding = follow2dPad,
                durationMs = 900L,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_000L
        )

        val pitchPlan = planCameraTransition(
            state = orientPlan.nextState,
            request = CameraTransitionRequest(
                center = userCenter,
                pitch = DEFAULT_3D_PITCH_DEGREES,
                padding = follow3dPad,
                durationMs = 550L,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_150L
        )
        assertTrue(pitchPlan.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, pitchPlan.pitch!!, 0.001)
        assertEquals(210.0, pitchPlan.bearing!!, 0.001)
        assertEquals(follow3dPad, pitchPlan.padding)
        assertEquals(750L, pitchPlan.durationMs)
    }

    @Test
    fun layoutPaddingSync_skipsNoOpAndInitialZero_andPreservesActiveTargetsWhenChanged() {
        val initialNoOp = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                center = userCenter,
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L
        )
        assertFalse(initialNoOp.shouldExecute)

        val samePad = CameraPadding(top = 560.0)
        val unchanged = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = samePad),
            request = CameraTransitionRequest(
                center = userCenter,
                padding = samePad,
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L
        )
        assertFalse(unchanged.shouldExecute)

        val activeState = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 1_550L,
            targetBearingDegrees = 90.0,
            bearingEndMs = 1_500L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )
        val hudChange = planCameraTransition(
            state = activeState,
            request = CameraTransitionRequest(
                center = userCenter,
                padding = CameraPadding(top = 280.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_050L
        )
        assertTrue(hudChange.shouldExecute)
        assertEquals(280.0, hudChange.padding!!.top, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, hudChange.pitch!!, 0.001)
        assertEquals(90.0, hudChange.bearing!!, 0.001)
        assertEquals(500L, hudChange.durationMs)
    }

    @Test
    fun sensorTicks_deferredDuringUserTransition_exceptInitialCompassFromHoldLast() {
        val activePitch = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 1_550L,
            targetBearingDegrees = 0.0,
            bearingEndMs = 1_550L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )

        val regularCompass = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 80.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_100L
        )
        assertFalse(regularCompass.shouldExecute)

        val gpsTick = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 85.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 550L,
                source = CameraTransitionSource.GPS_FOLLOW
            ),
            nowMs = 1_100L
        )
        assertFalse(gpsTick.shouldExecute)

        val initialCompass = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 140.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 400L,
                source = CameraTransitionSource.COMPASS_TICK,
                isInitialCompassFromHoldLast = true
            ),
            nowMs = 1_050L
        )
        assertTrue(initialCompass.shouldExecute)
        assertEquals(140.0, initialCompass.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, initialCompass.pitch!!, 0.001)
        assertEquals(500L, initialCompass.durationMs)

        val afterDone = planCameraTransition(
            state = activePitch,
            request = CameraTransitionRequest(
                center = userCenter,
                bearing = 95.0,
                padding = CameraPadding(top = 560.0),
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_600L
        )
        assertTrue(afterDone.shouldExecute)
        assertEquals(95.0, afterDone.bearing!!, 0.001)
        assertNull(afterDone.pitch)
    }

    @Test
    fun clearingPitchOrBearingOnManualGesture_onlyClearsCorrespondingAxis() {
        val bothActive = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 2_000L,
            targetBearingDegrees = 45.0,
            bearingEndMs = 2_000L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            activeTransitionId = 7L
        )

        val afterShove = bothActive.clearPitchTarget()
        assertFalse(afterShove.isPitchActive(1_500L))
        assertTrue(afterShove.isBearingActive(1_500L))
        assertEquals(45.0, afterShove.targetBearingDegrees!!, 0.001)

        val afterRotate = bothActive.clearBearingTarget()
        assertTrue(afterRotate.isPitchActive(1_500L))
        assertEquals(DEFAULT_3D_PITCH_DEGREES, afterRotate.targetPitchDegrees!!, 0.001)
        assertFalse(afterRotate.isBearingActive(1_500L))
    }

    @Test
    fun completeCameraTransition_ignoresStaleOrCanceledCallbacks() {
        val state = CameraTransitionState(
            targetPitchDegrees = DEFAULT_3D_PITCH_DEGREES,
            pitchEndMs = 2_000L,
            targetBearingDegrees = 180.0,
            bearingEndMs = 2_000L,
            bearingSource = CameraTransitionSource.USER_ORIENTATION_TOGGLE,
            activeTransitionId = 5L,
            lastRequestedPadding = CameraPadding(top = 560.0)
        )

        val afterStale = completeCameraTransition(state, transitionId = 4L, isFinished = true)
        assertEquals(state, afterStale)

        val afterCanceled = completeCameraTransition(state, transitionId = 5L, isFinished = false)
        assertEquals(state, afterCanceled)

        val afterFinished = completeCameraTransition(state, transitionId = 5L, isFinished = true)
        assertNull(afterFinished.targetPitchDegrees)
        assertNull(afterFinished.targetBearingDegrees)
        assertEquals(560.0, afterFinished.lastRequestedPadding!!.top, 0.001)
    }

    @Test
    fun immediateTransition_animateFalse_clearsBothPitchAndBearingTargets() {
        val bearingActive = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                bearing = 120.0,
                durationMs = 550L,
                animate = true,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 1_000L
        )
        val pitchSnap = planCameraTransition(
            state = bearingActive.nextState,
            request = CameraTransitionRequest(
                pitch = DEFAULT_3D_PITCH_DEGREES,
                durationMs = 0L,
                animate = false,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 1_100L
        )
        assertTrue(pitchSnap.shouldExecute)
        assertEquals(120.0, pitchSnap.bearing!!, 0.001)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, pitchSnap.pitch!!, 0.001)
        assertNull(pitchSnap.nextState.targetBearingDegrees)
        assertEquals(0L, pitchSnap.nextState.bearingEndMs)
        assertNull(pitchSnap.nextState.bearingSource)
        assertNull(pitchSnap.nextState.targetPitchDegrees)
        assertEquals(0L, pitchSnap.nextState.pitchEndMs)
        assertFalse(pitchSnap.nextState.isUserBearingActive(1_100L))

        val pitchActive = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                pitch = DEFAULT_3D_PITCH_DEGREES,
                durationMs = 550L,
                animate = true,
                source = CameraTransitionSource.USER_PITCH_TOGGLE
            ),
            nowMs = 2_000L
        )
        val bearingSnap = planCameraTransition(
            state = pitchActive.nextState,
            request = CameraTransitionRequest(
                bearing = 45.0,
                durationMs = 0L,
                animate = false,
                source = CameraTransitionSource.USER_ORIENTATION_TOGGLE
            ),
            nowMs = 2_100L
        )
        assertTrue(bearingSnap.shouldExecute)
        assertEquals(DEFAULT_3D_PITCH_DEGREES, bearingSnap.pitch!!, 0.001)
        assertEquals(45.0, bearingSnap.bearing!!, 0.001)
        assertNull(bearingSnap.nextState.targetPitchDegrees)
        assertEquals(0L, bearingSnap.nextState.pitchEndMs)
        assertNull(bearingSnap.nextState.targetBearingDegrees)
        assertEquals(0L, bearingSnap.nextState.bearingEndMs)
        assertFalse(bearingSnap.nextState.isPitchActive(2_100L))
    }

    @Test
    fun restoredCameraPadding_triggersPaddingSyncAndPostRotateResetWhenLastRequestedIsNull() {
        val restoredPadding = CameraPadding(top = 672.0)

        val layoutReset = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = null),
            request = CameraTransitionRequest(
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.LAYOUT_PADDING_SYNC
            ),
            nowMs = 1_000L,
            currentCameraPadding = restoredPadding
        )
        assertTrue(layoutReset.shouldExecute)
        assertEquals(0.0, layoutReset.padding!!.top, 0.001)
        assertEquals(0.0, layoutReset.nextState.lastRequestedPadding!!.top, 0.001)

        val postRotateReset = planCameraTransition(
            state = CameraTransitionState(lastRequestedPadding = null),
            request = CameraTransitionRequest(
                padding = CameraPadding(top = 0.0),
                durationMs = 450L,
                source = CameraTransitionSource.POST_ROTATE_PADDING_RESET
            ),
            nowMs = 1_000L,
            currentCameraPadding = restoredPadding
        )
        assertTrue(postRotateReset.shouldExecute)
        assertEquals(0.0, postRotateReset.padding!!.top, 0.001)
    }

    @Test
    fun userRecenter_preservesIsUserBearingActive() {
        val recenterPlan = planCameraTransition(
            state = CameraTransitionState(),
            request = CameraTransitionRequest(
                center = userCenter,
                zoom = 15.5,
                bearing = 95.0,
                durationMs = 650L,
                source = CameraTransitionSource.USER_RECENTER
            ),
            nowMs = 1_000L
        )
        assertTrue(recenterPlan.shouldExecute)
        assertTrue(recenterPlan.nextState.isUserBearingActive(1_100L))
        assertFalse(recenterPlan.nextState.isUserBearingActive(1_650L))

        val compassTickDuringRecenter = planCameraTransition(
            state = recenterPlan.nextState,
            request = CameraTransitionRequest(
                bearing = 110.0,
                durationMs = 100L,
                source = CameraTransitionSource.COMPASS_TICK
            ),
            nowMs = 1_200L
        )
        assertFalse(compassTickDuringRecenter.shouldExecute)
    }
}
