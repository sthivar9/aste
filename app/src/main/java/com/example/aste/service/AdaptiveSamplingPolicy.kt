package com.example.aste.service

/**
 * Pure-JVM representation of an effective fused-location request profile.
 */
data class SamplingProfile(
    val intervalMs: Long,
    val minUpdateIntervalMs: Long,
    val minUpdateDistanceMeters: Float,
    val maxUpdateDelayMs: Long,
    val useHighAccuracy: Boolean,
    val isHighSpeedBoost: Boolean
)

/**
 * Computes an adaptive GPS sampling profile that switches to 1 Hz high-accuracy
 * (zero batch delay) during fast Bike/Car movement to preserve curves and speed peaks,
 * while respecting battery-saving intervals at idle or low speeds.
 */
object AdaptiveSamplingPolicy {

    const val HIGH_SPEED_ENTER_KMH = 25.0
    const val HIGH_SPEED_EXIT_KMH = 18.0
    const val BOOST_INTERVAL_MS = 1_000L
    const val BOOST_MIN_INTERVAL_MS = 500L

    fun isMotorizedMode(transportMode: String): Boolean =
        transportMode == "Bike" || transportMode == "Car"

    fun resolve(
        configuredIntervalMs: Long,
        isRecording: Boolean,
        isPaused: Boolean,
        transportMode: String,
        currentSpeedKmH: Double,
        currentlyBoosted: Boolean
    ): SamplingProfile {
        val motorizedRecording = isRecording && !isPaused && isMotorizedMode(transportMode)
        val speedTriggersBoost = if (currentlyBoosted) {
            currentSpeedKmH >= HIGH_SPEED_EXIT_KMH
        } else {
            currentSpeedKmH >= HIGH_SPEED_ENTER_KMH
        }
        val shouldBoost = motorizedRecording && (configuredIntervalMs <= 2_000L || speedTriggersBoost)

        if (shouldBoost) {
            return SamplingProfile(
                intervalMs = BOOST_INTERVAL_MS,
                minUpdateIntervalMs = BOOST_MIN_INTERVAL_MS,
                minUpdateDistanceMeters = 0f,
                maxUpdateDelayMs = 0L,
                useHighAccuracy = true,
                isHighSpeedBoost = true
            )
        }

        return when {
            configuredIntervalMs >= 30_000L -> SamplingProfile(
                intervalMs = configuredIntervalMs,
                minUpdateIntervalMs = configuredIntervalMs / 2,
                minUpdateDistanceMeters = 10f,
                maxUpdateDelayMs = configuredIntervalMs * 2,
                useHighAccuracy = false,
                isHighSpeedBoost = false
            )
            configuredIntervalMs >= 10_000L -> SamplingProfile(
                intervalMs = configuredIntervalMs,
                minUpdateIntervalMs = configuredIntervalMs / 2,
                minUpdateDistanceMeters = 5f,
                maxUpdateDelayMs = configuredIntervalMs * 2,
                useHighAccuracy = false,
                isHighSpeedBoost = false
            )
            else -> SamplingProfile(
                intervalMs = configuredIntervalMs,
                minUpdateIntervalMs = (configuredIntervalMs * 3) / 4,
                minUpdateDistanceMeters = 3f,
                maxUpdateDelayMs = 0L,
                useHighAccuracy = true,
                isHighSpeedBoost = false
            )
        }
    }
}
