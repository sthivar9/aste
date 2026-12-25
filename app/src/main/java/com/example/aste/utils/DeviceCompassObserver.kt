package com.example.aste.utils

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class CompassReading(
    val azimuthTrueDegrees: Double,
    val isReliable: Boolean,
    val accuracy: Int
)

/**
 * Computes a continuous, gimbal-lock-free, roll-invariant magnetic azimuth (0..360°)
 * from an Android rotation matrix (`v_world = R * v_device`, ENU world frame) and
 * the active display rotation (`Surface.ROTATION_*`).
 *
 * Uses the horizontal projection of the screen's left-to-right axis (`screenRight`),
 * whose perpendicular `(-rightY, rightX)` points cleanly along the user's forward
 * viewing direction whether the phone is held flat (top edge forward), tilted, or
 * upright (rear camera forward) — avoiding the jump/skew that discrete flat↔upright
 * `remapCoordinateSystem` switching causes in landscape grips.
 *
 * Returns `null` when the device is degenerate or held flat face-down so callers can
 * hold the last valid heading instead of flipping.
 */
internal fun computeCompassAzimuthDegrees(
    rotationMatrix: FloatArray,
    displayRotation: Int
): Double? {
    if (rotationMatrix.size < 9) return null

    // Columns of the 3x3 row-major matrix R are the device axes in world ENU (East, North, Up).
    val xx = rotationMatrix[0].toDouble()
    val xy = rotationMatrix[3].toDouble()
    val yx = rotationMatrix[1].toDouble()
    val yy = rotationMatrix[4].toDouble()
    val zx = rotationMatrix[2].toDouble()
    val zy = rotationMatrix[5].toDouble()
    val zz = rotationMatrix[8].toDouble()

    // Ignore readings while the phone is held nearly flat face-down (within ~32° of inverted flat).
    if (zz < FACE_DOWN_Z_THRESHOLD) return null

    val rightX: Double
    val rightY: Double
    val topX: Double
    val topY: Double
    when (displayRotation) {
        Surface.ROTATION_90 -> {
            // Device rotated 90° CCW: landscape right = -Y_dev, landscape top = +X_dev
            rightX = -yx; rightY = -yy
            topX = xx; topY = xy
        }
        Surface.ROTATION_180 -> {
            // Upside-down portrait: screen right = -X_dev, screen top = -Y_dev
            rightX = -xx; rightY = -xy
            topX = -yx; topY = -yy
        }
        Surface.ROTATION_270 -> {
            // Device rotated 90° CW: landscape right = +Y_dev, landscape top = -X_dev
            rightX = yx; rightY = yy
            topX = -xx; topY = -xy
        }
        else -> {
            // Natural portrait (ROTATION_0): screen right = +X_dev, screen top = +Y_dev
            rightX = xx; rightY = xy
            topX = yx; topY = yy
        }
    }

    val rightHorizNorm = hypot(rightX, rightY)
    val forwardEast: Double
    val forwardNorth: Double
    if (rightHorizNorm >= MIN_HORIZONTAL_NORM) {
        // Rotate horizontal right vector 90° CCW in (East, North) plane to get forward.
        forwardEast = -rightY
        forwardNorth = rightX
    } else {
        // Extreme sideways roll where screen-right is nearly vertical: fall back to
        // whichever of screen-top or rear-camera has the stronger horizontal component.
        val backX = -zx
        val backY = -zy
        val topHorizNorm = hypot(topX, topY)
        val backHorizNorm = hypot(backX, backY)
        if (topHorizNorm >= backHorizNorm && topHorizNorm >= MIN_HORIZONTAL_NORM) {
            forwardEast = topX
            forwardNorth = topY
        } else if (backHorizNorm >= MIN_HORIZONTAL_NORM) {
            forwardEast = backX
            forwardNorth = backY
        } else {
            return null
        }
    }

    val deg = Math.toDegrees(atan2(forwardEast, forwardNorth))
    return ((deg % 360.0) + 360.0) % 360.0
}

private const val MIN_HORIZONTAL_NORM = 0.25
private const val FACE_DOWN_Z_THRESHOLD = -0.85

/**
 * Lifecycle- and demand-aware true-north compass stream.
 *
 * Uses TYPE_ROTATION_VECTOR when available (falling back to accelerometer + magnetometer),
 * tracks display rotation changes via [DisplayManager.DisplayListener] (handling portrait,
 * landscape, and reverse-landscape accurately without per-sample binder IPC), applies
 * geomagnetic declination for true north, and smooths out micro-jitter.
 */
class DeviceCompassObserver(private val context: Context) {

    fun observe(
        enabled: Boolean,
        referenceLocationProvider: () -> Location?
    ): Flow<CompassReading> = callbackFlow {
        if (!enabled) {
            awaitClose { }
            return@callbackFlow
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sensorManager == null) {
            awaitClose { }
            return@callbackFlow
        }

        val rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = if (rotationVectorSensor == null) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } else null
        val magnetSensor = if (rotationVectorSensor == null) {
            sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        } else null

        if (rotationVectorSensor == null && (accelSensor == null || magnetSensor == null)) {
            awaitClose { }
            return@callbackFlow
        }

        val rawMatrix = FloatArray(9)
        val accelValues = FloatArray(3)
        val magnetValues = FloatArray(3)
        var hasAccel = false
        var hasMagnet = false

        var currentRotation = readDisplayRotation()
        var currentAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
        var smoothedAzimuth = 0.0
        var hasSmoothedAzimuth = false
        var lastEmittedAzimuth = 0.0
        var lastEmittedReliability = false

        var cachedDeclination = 0f
        var lastDeclinationTimeMs = 0L
        var lastDeclinationLat = Double.NaN
        var lastDeclinationLon = Double.NaN

        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                val updated = readDisplayRotation()
                if (updated != currentRotation) {
                    currentRotation = updated
                    // Reset smoothing across orientation flips (e.g. ROTATION_90 <-> ROTATION_270)
                    // so the compass snaps cleanly to the new screen frame instead of lagging.
                    hasSmoothedAzimuth = false
                }
            }
        }
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))

        fun resolveDeclination(location: Location?): Float {
            if (location == null) return cachedDeclination
            val now = SystemClock.elapsedRealtime()
            val movedEnough = lastDeclinationLat.isNaN() ||
                TripStatsCalculator.haversineDistanceMeters(
                    lastDeclinationLat, lastDeclinationLon,
                    location.latitude, location.longitude
                ) > DECLINATION_REFRESH_DISTANCE_M
            val stale = now - lastDeclinationTimeMs > DECLINATION_REFRESH_INTERVAL_MS
            if (movedEnough || stale) {
                val field = GeomagneticField(
                    location.latitude.toFloat(),
                    location.longitude.toFloat(),
                    location.altitude.toFloat(),
                    System.currentTimeMillis()
                )
                cachedDeclination = field.declination
                lastDeclinationTimeMs = now
                lastDeclinationLat = location.latitude
                lastDeclinationLon = location.longitude
            }
            return cachedDeclination
        }

        fun emitFromRotationMatrix() {
            val magneticDeg = computeCompassAzimuthDegrees(rawMatrix, currentRotation) ?: return
            val declination = resolveDeclination(referenceLocationProvider())
            val trueDeg = normalizeDegrees(magneticDeg + declination)

            val isFirstReading = !hasSmoothedAzimuth
            smoothedAzimuth = if (isFirstReading) {
                hasSmoothedAzimuth = true
                trueDeg
            } else {
                TripAnalytics.smoothBearingDegrees(
                    current = smoothedAzimuth,
                    target = trueDeg,
                    alpha = SMOOTH_ALPHA
                )
            }

            val isReliable = currentAccuracy >= SensorManager.SENSOR_STATUS_ACCURACY_LOW
            val delta = abs(TripAnalytics.shortestAngleDeltaDegrees(lastEmittedAzimuth, smoothedAzimuth))
            if (isFirstReading || delta >= MIN_EMIT_DELTA_DEG || isReliable != lastEmittedReliability) {
                lastEmittedAzimuth = smoothedAzimuth
                lastEmittedReliability = isReliable
                trySend(
                    CompassReading(
                        azimuthTrueDegrees = smoothedAzimuth,
                        isReliable = isReliable,
                        accuracy = currentAccuracy
                    )
                )
            }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rawMatrix, event.values)
                        emitFromRotationMatrix()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, accelValues, 0, 3)
                        hasAccel = true
                        if (hasMagnet && SensorManager.getRotationMatrix(rawMatrix, null, accelValues, magnetValues)) {
                            emitFromRotationMatrix()
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, magnetValues, 0, 3)
                        hasMagnet = true
                        if (hasAccel && SensorManager.getRotationMatrix(rawMatrix, null, accelValues, magnetValues)) {
                            emitFromRotationMatrix()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                if (sensor.type == Sensor.TYPE_ROTATION_VECTOR || sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                    currentAccuracy = accuracy
                    if (hasSmoothedAzimuth) {
                        val isReliable = accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_LOW
                        if (isReliable != lastEmittedReliability) {
                            lastEmittedReliability = isReliable
                            trySend(
                                CompassReading(
                                    azimuthTrueDegrees = smoothedAzimuth,
                                    isReliable = isReliable,
                                    accuracy = accuracy
                                )
                            )
                        }
                    }
                }
            }
        }

        if (rotationVectorSensor != null) {
            sensorManager.registerListener(listener, rotationVectorSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            accelSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            magnetSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
            displayManager?.unregisterDisplayListener(displayListener)
        }
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRotation(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation
                    ?: (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                        ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                    ?: Surface.ROTATION_0
            } else {
                val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                    ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
                    ?: Surface.ROTATION_0
            }
        } catch (_: Throwable) {
            Surface.ROTATION_0
        }
    }

    private fun normalizeDegrees(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    companion object {
        private const val SMOOTH_ALPHA = 0.22
        private const val MIN_EMIT_DELTA_DEG = 1.5
        private const val DECLINATION_REFRESH_DISTANCE_M = 1_000.0
        private const val DECLINATION_REFRESH_INTERVAL_MS = 5 * 60_000L
    }
}
