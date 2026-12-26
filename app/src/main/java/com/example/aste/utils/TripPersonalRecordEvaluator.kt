package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import java.util.Locale

enum class PersonalRecordType(val label: String, val scopeNote: String) {
    LONGEST_DISTANCE("Longest Distance", "Per transport mode"),
    TOP_SPEED("Top Speed", "Per transport mode"),
    BEST_WALK_PACE("Best Walk Pace", "Walk only (lower min/km wins)"),
    LONGEST_DURATION("Longest Duration", "Per transport mode"),
    BIGGEST_CLIMB("Biggest Climb", "Per transport mode")
}

data class PersonalRecordBadge(
    val type: PersonalRecordType,
    val label: String,
    val previousBestFormatted: String?,
    val newBestFormatted: String
)

data class PersonalRecordEvaluation(
    /** True when this is the user's first qualifying trip in this transport mode. */
    val isFirstInMode: Boolean,
    /** Numeric personal records beaten against prior eligible same-mode sessions. */
    val records: List<PersonalRecordBadge>
) {
    /** Strictly true only when at least one numeric record was beaten (distinct from [isFirstInMode]). */
    val hasAnyRecord: Boolean get() = records.isNotEmpty()
}

/**
 * Evaluates personal records strictly within the session's transport mode using
 * [SessionQualityValidator] to exclude noisy, invalid, or sub-threshold sessions.
 */
object TripPersonalRecordEvaluator {

    const val MIN_DISTANCE_METERS = SessionQualityValidator.MIN_DISTANCE_METERS
    const val MIN_DURATION_SECONDS = SessionQualityValidator.MIN_DURATION_SECONDS

    fun evaluate(
        session: RideSessionEntity,
        allSessions: List<RideSessionEntity>
    ): PersonalRecordEvaluation {
        if (!SessionQualityValidator.isEligibleSession(session)) {
            return PersonalRecordEvaluation(isFirstInMode = false, records = emptyList())
        }

        val priorSameMode = SessionQualityValidator.sanitizeAndOrder(allSessions)
            .filter { candidate ->
                candidate.transportMode == session.transportMode &&
                    candidate.id != session.id &&
                    isPriorOrDifferentSession(candidate, session)
            }

        if (priorSameMode.isEmpty()) {
            return PersonalRecordEvaluation(isFirstInMode = true, records = emptyList())
        }

        val records = mutableListOf<PersonalRecordBadge>()

        // 1. Longest Distance (strictly greater, distance-eligible)
        if (SessionQualityValidator.isDistanceEligible(session)) {
            val prevMaxDist = priorSameMode
                .filter { SessionQualityValidator.isDistanceEligible(it) }
                .maxOfOrNull { it.distanceMeters }
            if (prevMaxDist != null && session.distanceMeters > prevMaxDist) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.LONGEST_DISTANCE,
                    label = PersonalRecordType.LONGEST_DISTANCE.label,
                    previousBestFormatted = formatDistance(prevMaxDist),
                    newBestFormatted = formatDistance(session.distanceMeters)
                )
            }
        }

        // 2. Top Speed (strictly greater, distance-eligible)
        if (SessionQualityValidator.isDistanceEligible(session) &&
            SessionQualityValidator.isFinitePositive(session.maxSpeedKmH)
        ) {
            val prevMaxSpeed = priorSameMode
                .filter {
                    SessionQualityValidator.isDistanceEligible(it) &&
                        SessionQualityValidator.isFinitePositive(it.maxSpeedKmH)
                }
                .maxOfOrNull { it.maxSpeedKmH }
            if (prevMaxSpeed != null && session.maxSpeedKmH > prevMaxSpeed) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.TOP_SPEED,
                    label = PersonalRecordType.TOP_SPEED.label,
                    previousBestFormatted = formatSpeed(prevMaxSpeed),
                    newBestFormatted = formatSpeed(session.maxSpeedKmH)
                )
            }
        }

        // 3. Best Walk Pace (Walk only; compares pace in seconds/km where LOWER is better)
        if (session.transportMode == "Walk" &&
            SessionQualityValidator.isDistanceEligible(session) &&
            SessionQualityValidator.isFinitePositive(session.avgSpeedKmH)
        ) {
            val currentPaceSecPerKm = paceSecondsPerKm(session.avgSpeedKmH)
            val prevBestPaceSecPerKm = priorSameMode
                .filter {
                    SessionQualityValidator.isDistanceEligible(it) &&
                        SessionQualityValidator.isFinitePositive(it.avgSpeedKmH)
                }
                .minOfOrNull { paceSecondsPerKm(it.avgSpeedKmH) }
            if (prevBestPaceSecPerKm != null && currentPaceSecPerKm < prevBestPaceSecPerKm) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.BEST_WALK_PACE,
                    label = PersonalRecordType.BEST_WALK_PACE.label,
                    previousBestFormatted = formatPaceSeconds(prevBestPaceSecPerKm),
                    newBestFormatted = formatPaceSeconds(currentPaceSecPerKm)
                )
            }
        }

        // 4. Longest Duration (strictly greater, duration-eligible)
        if (SessionQualityValidator.isDurationEligible(session)) {
            val prevMaxDuration = priorSameMode
                .filter { SessionQualityValidator.isDurationEligible(it) }
                .maxOfOrNull { it.durationSeconds }
            if (prevMaxDuration != null && session.durationSeconds > prevMaxDuration) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.LONGEST_DURATION,
                    label = PersonalRecordType.LONGEST_DURATION.label,
                    previousBestFormatted = formatDuration(prevMaxDuration),
                    newBestFormatted = formatDuration(session.durationSeconds)
                )
            }
        }

        // 5. Biggest Climb (strictly greater, climb-eligible)
        if (SessionQualityValidator.isClimbEligible(session)) {
            val prevMaxClimb = priorSameMode
                .filter { SessionQualityValidator.isClimbEligible(it) }
                .maxOfOrNull { it.elevationGainMeters }
            if (prevMaxClimb != null && session.elevationGainMeters > prevMaxClimb) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.BIGGEST_CLIMB,
                    label = PersonalRecordType.BIGGEST_CLIMB.label,
                    previousBestFormatted = formatElevation(prevMaxClimb),
                    newBestFormatted = formatElevation(session.elevationGainMeters)
                )
            }
        }

        return PersonalRecordEvaluation(isFirstInMode = false, records = records)
    }

    private fun isPriorOrDifferentSession(
        candidate: RideSessionEntity,
        current: RideSessionEntity
    ): Boolean {
        if (current.id > 0L && candidate.id > 0L && candidate.id == current.id) return false
        if (candidate === current) return false
        return candidate.startTimeMillis < current.startTimeMillis ||
            (candidate.startTimeMillis == current.startTimeMillis && candidate.id < current.id)
    }

    internal fun paceSecondsPerKm(avgSpeedKmH: Double): Double = 3600.0 / avgSpeedKmH

    private fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", meters)
        }
    }

    private fun formatSpeed(kmh: Double): String =
        String.format(Locale.US, "%.1f km/h", kmh)

    private fun formatPaceSeconds(paceSecondsPerKm: Double): String {
        val totalSeconds = Math.round(paceSecondsPerKm).coerceAtLeast(0L)
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d /km", mins, secs)
    }

    private fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%dh %02dm", h, m)
        else String.format(Locale.US, "%dm %02ds", m, s)
    }

    private fun formatElevation(meters: Double): String =
        String.format(Locale.US, "%.0f m", meters)
}
