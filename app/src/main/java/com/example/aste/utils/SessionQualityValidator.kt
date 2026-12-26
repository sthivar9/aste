package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity

/**
 * Single source of truth for validating session metric integrity and eligibility
 * before computing personal records, streaks, or achievements.
 */
object SessionQualityValidator {

    const val MIN_DISTANCE_METERS = 100.0
    const val MIN_DURATION_SECONDS = 30L
    const val MAX_TITLE_LENGTH = 80
    const val MAX_NOTE_LENGTH = 500
    val VALID_EFFORT_RANGE = 1..5

    fun isFiniteNonNegative(value: Double): Boolean = value.isFinite() && value >= 0.0

    fun isFinitePositive(value: Double): Boolean = value.isFinite() && value > 0.0

    /**
     * Checks that persisted numeric metrics are finite, non-negative, and within
     * plausible transport-mode speed bounds to filter GPS spikes and corrupted rows.
     */
    fun hasValidMetrics(session: RideSessionEntity): Boolean {
        if (session.startTimeMillis <= 0L) return false
        if (session.durationSeconds < 0L) return false
        if (!isFiniteNonNegative(session.distanceMeters)) return false
        if (!isFiniteNonNegative(session.avgSpeedKmH)) return false
        if (!isFiniteNonNegative(session.maxSpeedKmH)) return false
        if (!isFiniteNonNegative(session.elevationGainMeters)) return false
        if (!session.minElevationMeters.isFinite() || !session.maxElevationMeters.isFinite()) return false

        val maxPlausible = TripStatsCalculator.maxPlausibleSpeedKmH(session.transportMode)
        if (session.avgSpeedKmH > maxPlausible) return false
        if (session.maxSpeedKmH > maxPlausible) return false
        return true
    }

    fun isDistanceEligible(session: RideSessionEntity): Boolean =
        hasValidMetrics(session) && session.distanceMeters >= MIN_DISTANCE_METERS

    fun isDurationEligible(session: RideSessionEntity): Boolean =
        hasValidMetrics(session) && session.durationSeconds >= MIN_DURATION_SECONDS

    fun isClimbEligible(session: RideSessionEntity): Boolean =
        isDistanceEligible(session) && isFinitePositive(session.elevationGainMeters)

    /**
     * A session qualifies for records/streaks/achievements when metrics are valid and
     * it meets at least one minimum threshold (distance or duration).
     */
    fun isEligibleSession(session: RideSessionEntity): Boolean =
        hasValidMetrics(session) && (
            session.distanceMeters >= MIN_DISTANCE_METERS ||
                session.durationSeconds >= MIN_DURATION_SECONDS
            )

    /**
     * Deduplicates sessions (by positive ID so duplicate DB reads never double-count),
     * keeps only eligible sessions, and orders chronologically with deterministic ID tie-break.
     */
    fun sanitizeAndOrder(sessions: List<RideSessionEntity>): List<RideSessionEntity> {
        val seenPositiveIds = mutableSetOf<Long>()
        val result = ArrayList<RideSessionEntity>(sessions.size)
        for (session in sessions) {
            if (!isEligibleSession(session)) continue
            if (session.id > 0L && !seenPositiveIds.add(session.id)) continue
            result += session
        }
        result.sortWith(compareBy<RideSessionEntity> { it.startTimeMillis }.thenBy { it.id })
        return result
    }

    fun sanitizeTitle(raw: String?): String? =
        raw?.trim()?.take(MAX_TITLE_LENGTH)?.takeIf { it.isNotEmpty() }

    fun sanitizeNote(raw: String?): String? =
        raw?.trim()?.take(MAX_NOTE_LENGTH)?.takeIf { it.isNotEmpty() }

    fun sanitizeEffort(raw: Int?): Int? =
        raw?.takeIf { it in VALID_EFFORT_RANGE }
}
