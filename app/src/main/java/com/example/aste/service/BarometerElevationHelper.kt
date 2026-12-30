package com.example.aste.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Optional barometer helper fusing relative pressure-altitude changes when
 * [Sensor.TYPE_PRESSURE] is available on the device. Cleanly no-ops otherwise.
 */
internal class BarometerElevationHelper(context: Context) : SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val pressureSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val lock = Any()

    private var isRegistered = false
    private var lastReportedAltitudeMeters: Double? = null
    private var latestAltitudeMeters: Double? = null

    val isAvailable: Boolean
        get() = pressureSensor != null

    fun start() {
        val sensor = pressureSensor ?: return
        synchronized(lock) {
            if (isRegistered) return
            lastReportedAltitudeMeters = null
            latestAltitudeMeters = null
            isRegistered = sensorManager?.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_NORMAL
            ) == true
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!isRegistered) return
            sensorManager?.unregisterListener(this)
            isRegistered = false
            lastReportedAltitudeMeters = null
            latestAltitudeMeters = null
        }
    }

    fun resetBaseline() {
        synchronized(lock) {
            lastReportedAltitudeMeters = latestAltitudeMeters
        }
    }

    /**
     * Returns relative altitude change (meters) since the previous call, or `null` if unavailable
     * or no fresh barometer sample has arrived yet.
     */
    fun consumeRelativeDeltaMeters(): Double? = synchronized(lock) {
        val latest = latestAltitudeMeters ?: return null
        val prev = lastReportedAltitudeMeters
        lastReportedAltitudeMeters = latest
        if (prev == null) return null
        val delta = latest - prev
        // Reject extreme transient pressure spikes (e.g., slamming a car door or sensor glitch)
        return delta.takeIf { it.isFinite() && kotlin.math.abs(it) <= MAX_STEP_DELTA_METERS }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val pressureHpa = event?.values?.firstOrNull() ?: return
        if (!pressureHpa.isFinite() || pressureHpa <= 0f) return
        val altMeters = SensorManager.getAltitude(
            SensorManager.PRESSURE_STANDARD_ATMOSPHERE,
            pressureHpa
        ).toDouble()
        if (!altMeters.isFinite()) return
        synchronized(lock) {
            latestAltitudeMeters = altMeters
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val MAX_STEP_DELTA_METERS = 15.0
    }
}
