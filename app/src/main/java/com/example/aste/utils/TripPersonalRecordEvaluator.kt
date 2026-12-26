package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import java.util.Locale

enum class PersonalRecordType(val label: String) {
    LONGEST_DISTANCE("Longest Distance"),
    TOP_SPEED("Top Speed"),
    BEST_WALK_PACE("Best Walk Pace"),
    LONGEST_DURATION("Longest Duration"),
    BIGGEST_CLIMB("Biggest Climb")
}

data class PersonalRecordBadge(
    val type: PersonalRecordType,
    val label: String,
    val previousBestFormatted: String?,
    val newBestFormatted: String
)

data class PersonalRecordEvaluation(
    val isFirstInMode: Boolean,
    val records: List<PersonalRecordBadge>
) {
    val hasAnyRecord: Boolean get() = records.isNotEmpty()
}

object TripPersonalRecordEvaluator {

    const val MIN_DISTANCE_METERS = 100.0
    const val MIN_DURATION_SECONDS = 30L

    fun evaluate(
        session: RideSessionEntity,
        allSessions: List<RideSessionEntity>
    ): PersonalRecordEvaluation {
        val priorSameMode = allSessions.filter {
            it.transportMode == session.transportMode && it.id != session.id
        }

        val qualifiesDistance = session.distanceMeters >= MIN_DISTANCE_METERS
        val qualifiesDuration = session.durationSeconds >= MIN_DURATION_SECONDS

        if (priorSameMode.isEmpty()) {
            val isFirstQualifying = qualifiesDistance || qualifiesDuration
            return PersonalRecordEvaluation(
                isFirstInMode = isFirstQualifying,
                records = emptyList()
            )
        }

        val records = mutableListOf<PersonalRecordBadge>()

        // 1. Longest Distance
        if (qualifiesDistance) {
            val prevMaxDist = priorSameMode.maxOf { it.distanceMeters }
            if (session.distanceMeters > prevMaxDist) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.LONGEST_DISTANCE,
                    label = PersonalRecordType.LONGEST_DISTANCE.label,
                    previousBestFormatted = formatDistance(prevMaxDist),
                    newBestFormatted = formatDistance(session.distanceMeters)
                )
            }
        }

        // 2. Top Speed
        if (qualifiesDistance && session.maxSpeedKmH > 0.0) {
            val prevMaxSpeed = priorSameMode.maxOf { it.maxSpeedKmH }
            if (session.maxSpeedKmH > prevMaxSpeed) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.TOP_SPEED,
                    label = PersonalRecordType.TOP_SPEED.label,
                    previousBestFormatted = formatSpeed(prevMaxSpeed),
                    newBestFormatted = formatSpeed(session.maxSpeedKmH)
                )
            }
        }

        // 3. Best Walk Pace (only for Walk, fastest avgSpeedKmH)
        if (session.transportMode == "Walk" && qualifiesDistance && session.avgSpeedKmH > 0.0) {
            val prevBestAvgSpeed = priorSameMode
                .filter { it.distanceMeters >= MIN_DISTANCE_METERS && it.avgSpeedKmH > 0.0 }
                .maxOfOrNull { it.avgSpeedKmH } ?: 0.0
            if (session.avgSpeedKmH > prevBestAvgSpeed && prevBestAvgSpeed > 0.0) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.BEST_WALK_PACE,
                    label = PersonalRecordType.BEST_WALK_PACE.label,
                    previousBestFormatted = formatPace(prevBestAvgSpeed),
                    newBestFormatted = formatPace(session.avgSpeedKmH)
                )
            }
        }

        // 4. Longest Duration
        if (qualifiesDuration) {
            val prevMaxDuration = priorSameMode.maxOf { it.durationSeconds }
            if (session.durationSeconds > prevMaxDuration) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.LONGEST_DURATION,
                    label = PersonalRecordType.LONGEST_DURATION.label,
                    previousBestFormatted = formatDuration(prevMaxDuration),
                    newBestFormatted = formatDuration(session.durationSeconds)
                )
            }
        }

        // 5. Biggest Climb
        if (qualifiesDistance && session.elevationGainMeters > 0.0) {
            val prevMaxClimb = priorSameMode.maxOf { it.elevationGainMeters }
            if (session.elevationGainMeters > prevMaxClimb) {
                records += PersonalRecordBadge(
                    type = PersonalRecordType.BIGGEST_CLIMB,
                    label = PersonalRecordType.BIGGEST_CLIMB.label,
                    previousBestFormatted = formatElevation(prevMaxClimb),
                    newBestFormatted = formatElevation(session.elevationGainMeters)
                )
            }
        }

        return PersonalRecordEvaluation(
            isFirstInMode = false,
            records = records
        )
    }

    private fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", meters)
        }
    }

    private fun formatSpeed(kmh: Double): String =
        String.format(Locale.US, "%.1f km/h", kmh)

    private fun formatPace(avgSpeedKmH: Double): String {
        val paceMinPerKm = 60.0 / avgSpeedKmH
        val mins = paceMinPerKm.toInt()
        val secs = ((paceMinPerKm - mins) * 60).toInt().coerceIn(0, 59)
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
