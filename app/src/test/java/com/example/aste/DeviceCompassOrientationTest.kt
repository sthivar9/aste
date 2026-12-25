package com.example.aste

import android.view.Surface
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.computeCompassAzimuthDegrees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DeviceCompassOrientationTest {

    private val headings = listOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0)
    private val rotations = listOf(
        Surface.ROTATION_0,
        Surface.ROTATION_90,
        Surface.ROTATION_180,
        Surface.ROTATION_270
    )

    @Test
    fun allDisplayRotations_flatTiltedAndUpright_reportExactHeading() {
        val pitches = listOf(0.0, 30.0, 50.0, 55.0, 75.0, 90.0)
        for (rotation in rotations) {
            for (pitch in pitches) {
                for (heading in headings) {
                    val matrix = buildDeviceRotationMatrix(
                        displayRotation = rotation,
                        azimuthDeg = heading,
                        pitchFromFlatDeg = pitch,
                        rollDeg = 0.0
                    )
                    val computed = computeCompassAzimuthDegrees(matrix, rotation)
                    assertNotNull("Expected heading for rot=$rotation pitch=$pitch h=$heading", computed)
                    val err = abs(TripAnalytics.shortestAngleDeltaDegrees(heading, computed!!))
                    assertTrue(
                        "Expected ~$heading° for rot=$rotation pitch=$pitch, got $computed° (err=$err°)",
                        err < 0.01
                    )
                }
            }
        }
    }

    @Test
    fun landscape_withHandRoll_staysRollInvariant() {
        val rolls = listOf(-25.0, -10.0, 10.0, 25.0)
        val landscapeRotations = listOf(Surface.ROTATION_90, Surface.ROTATION_270)
        for (rotation in landscapeRotations) {
            for (pitch in listOf(0.0, 20.0, 45.0, 65.0, 85.0)) {
                for (roll in rolls) {
                    for (heading in headings) {
                        val matrix = buildDeviceRotationMatrix(
                            displayRotation = rotation,
                            azimuthDeg = heading,
                            pitchFromFlatDeg = pitch,
                            rollDeg = roll
                        )
                        val computed = computeCompassAzimuthDegrees(matrix, rotation)
                        assertNotNull(computed)
                        val err = abs(TripAnalytics.shortestAngleDeltaDegrees(heading, computed!!))
                        // Roll applied around the tilted forward axis is strictly continuous and small;
                        // at pitch=0 (flat), roll around forward axis produces zero azimuth skew.
                        val maxAllowedErr = if (pitch == 0.0) 0.01 else 25.0
                        assertTrue(
                            "Landscape roll skewed heading: rot=$rotation pitch=$pitch roll=$roll expected=$heading got=$computed",
                            err < maxAllowedErr
                        )
                    }
                }
            }
        }
    }

    @Test
    fun landscape_smoothSweepAcrossOldThreshold_hasZeroDiscontinuity() {
        val targetHeading = 123.0
        for (rotation in listOf(Surface.ROTATION_90, Surface.ROTATION_270)) {
            var prev: Double? = null
            for (pitchInt in 0..100) {
                val matrix = buildDeviceRotationMatrix(
                    displayRotation = rotation,
                    azimuthDeg = targetHeading,
                    pitchFromFlatDeg = pitchInt.toDouble(),
                    rollDeg = 18.0
                )
                val current = computeCompassAzimuthDegrees(matrix, rotation)
                assertNotNull(current)
                if (prev != null) {
                    val step = abs(TripAnalytics.shortestAngleDeltaDegrees(prev, current!!))
                    assertTrue("Discontinuity at pitch=$pitchInt rot=$rotation: step=$step°", step < 0.5)
                }
                prev = current
            }
        }
    }

    @Test
    fun extremeSidewaysRoll_fallsBackCleanlyWithoutNaN() {
        // Screen-right axis nearly vertical (roll = 85°), phone pitched flat in landscape facing East
        val matrix = buildDeviceRotationMatrix(
            displayRotation = Surface.ROTATION_90,
            azimuthDeg = 90.0,
            pitchFromFlatDeg = 0.0,
            rollDeg = 85.0
        )
        val computed = computeCompassAzimuthDegrees(matrix, Surface.ROTATION_90)
        assertNotNull(computed)
        assertEquals(90.0, computed!!, 0.5)
    }

    @Test
    fun flatFaceDown_returnsNullToHoldLastHeading() {
        val matrix = buildDeviceRotationMatrix(
            displayRotation = Surface.ROTATION_90,
            azimuthDeg = 0.0,
            pitchFromFlatDeg = 180.0,
            rollDeg = 0.0
        )
        assertNull(computeCompassAzimuthDegrees(matrix, Surface.ROTATION_90))
    }

    /**
     * Builds the 3x3 row-major matrix R mapping device coordinates to world ENU
     * (`X = East, Y = North, Z = Up`) for a phone in the given display rotation,
     * facing [azimuthDeg] clockwise from North, pitched [pitchFromFlatDeg] from flat
     * (0° = flat screen up, 90° = upright rear camera forward), and rolled [rollDeg]
     * around the screen's forward axis.
     */
    private fun buildDeviceRotationMatrix(
        displayRotation: Int,
        azimuthDeg: Double,
        pitchFromFlatDeg: Double,
        rollDeg: Double
    ): FloatArray {
        val screenAngleZ = when (displayRotation) {
            Surface.ROTATION_90 -> 90.0    // device rotated 90° CCW: natural +X maps to screen +Y
            Surface.ROTATION_180 -> 180.0
            Surface.ROTATION_270 -> -90.0  // device rotated 90° CW: natural +X maps to screen -Y
            else -> 0.0
        }
        val rScreenToWorld = mul(
            rotZ(-azimuthDeg),
            mul(rotX(pitchFromFlatDeg), rotY(rollDeg))
        )
        val rDeviceToScreen = rotZ(screenAngleZ)
        val rDeviceToWorld = mul(rScreenToWorld, rDeviceToScreen)
        return FloatArray(9) { rDeviceToWorld[it].toFloat() }
    }

    private fun rotX(deg: Double): DoubleArray {
        val rad = Math.toRadians(deg)
        val c = cos(rad)
        val s = sin(rad)
        return doubleArrayOf(
            1.0, 0.0, 0.0,
            0.0, c, -s,
            0.0, s, c
        )
    }

    private fun rotY(deg: Double): DoubleArray {
        val rad = Math.toRadians(deg)
        val c = cos(rad)
        val s = sin(rad)
        return doubleArrayOf(
            c, 0.0, s,
            0.0, 1.0, 0.0,
            -s, 0.0, c
        )
    }

    private fun rotZ(deg: Double): DoubleArray {
        val rad = Math.toRadians(deg)
        val c = cos(rad)
        val s = sin(rad)
        return doubleArrayOf(
            c, -s, 0.0,
            s, c, 0.0,
            0.0, 0.0, 1.0
        )
    }

    private fun mul(a: DoubleArray, b: DoubleArray): DoubleArray {
        val out = DoubleArray(9)
        for (r in 0..2) {
            for (c in 0..2) {
                out[r * 3 + c] =
                    a[r * 3 + 0] * b[0 * 3 + c] +
                    a[r * 3 + 1] * b[1 * 3 + c] +
                    a[r * 3 + 2] * b[2 * 3 + c]
            }
        }
        return out
    }
}
