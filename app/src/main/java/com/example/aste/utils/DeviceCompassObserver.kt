package com.example.aste.utils

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs

data class CompassReading(
    val azimuthTrueDegrees: Double,
    val isReliable: Boolean,
    val accuracy: Int
)

/**
 * Lifecycle- and demand-aware true-north compass stream.
 *
 * Uses TYPE_ROTATION_VECTOR when available (falling back to accelerometer + magnetometer),
 * remaps axes for portrait/landscape display rotation and upright navigation grip,
 * applies geomagnetic declination for true north, and smooths out micro-jitter.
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
        val displayMatrix = FloatArray(9)
        val uprightMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val accelValues = FloatArray(3)
        val magnetValues = FloatArray(3)
        var hasAccel = false
        var hasMagnet = false

        var currentAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
        var isUprightMode = false
        var smoothedAzimuth = 0.0
        var hasSmoothedAzimuth = false
        var lastEmittedAzimuth = 0.0
        var lastEmittedReliability = false

        var cachedDeclination = 0f
        var lastDeclinationTimeMs = 0L
        var lastDeclinationLat = Double.NaN
        var lastDeclinationLon = Double.NaN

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
            val rotation = readDisplayRotation()
            val (axisX, axisY) = when (rotation) {
                Surface.ROTATION_90 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            val baseMatrix = if (rotation == Surface.ROTATION_0) {
                rawMatrix
            } else if (SensorManager.remapCoordinateSystem(rawMatrix, axisX, axisY, displayMatrix)) {
                displayMatrix
            } else {
                rawMatrix
            }

            // Hysteresis switch between flat map grip (top edge forward) and upright grip (camera forward)
            // so tilting the phone around ~45-55° never flips or gimbal-locks the compass.
            val zCos = abs(baseMatrix[8])
            isUprightMode = if (isUprightMode) {
                zCos < UPRIGHT_EXIT_Z_COS
            } else {
                zCos < UPRIGHT_ENTER_Z_COS
            }

            val finalMatrix = if (isUprightMode &&
                SensorManager.remapCoordinateSystem(
                    baseMatrix,
                    SensorManager.AXIS_X,
                    SensorManager.AXIS_MINUS_Z,
                    uprightMatrix
                )
            ) {
                uprightMatrix
            } else {
                baseMatrix
            }

            SensorManager.getOrientation(finalMatrix, orientationAngles)
            val magneticDeg = Math.toDegrees(orientationAngles[0].toDouble())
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
        }
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRotation(): Int {
        return try {
            val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
                ?: Surface.ROTATION_0
        } catch (_: Throwable) {
            Surface.ROTATION_0
        }
    }

    private fun normalizeDegrees(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    companion object {
        private const val SMOOTH_ALPHA = 0.22
        private const val MIN_EMIT_DELTA_DEG = 1.5
        private const val UPRIGHT_ENTER_Z_COS = 0.60f
        private const val UPRIGHT_EXIT_Z_COS = 0.70f
        private const val DECLINATION_REFRESH_DISTANCE_M = 1_000.0
        private const val DECLINATION_REFRESH_INTERVAL_MS = 5 * 60_000L
    }
}
