package com.example.aste.utils

import java.util.Calendar
import java.util.TimeZone

/**
 * Generates calm time-of-day headlines and default trip titles (API 24+ compatible).
 */
object TripSummaryTitleGenerator {

    fun timeOfDayLabel(
        startTimeMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val hour = Calendar.getInstance(timeZone).apply {
            timeInMillis = startTimeMillis
        }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Night"
        }
    }

    fun modeNoun(transportMode: String): String = when (transportMode) {
        "Walk" -> "Walk"
        "Bike" -> "Ride"
        "Car" -> "Drive"
        else -> transportMode
    }

    fun generateDefaultTitle(
        transportMode: String,
        startTimeMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val tod = timeOfDayLabel(startTimeMillis, timeZone)
        val noun = modeNoun(transportMode)
        return "$tod $noun"
    }

    fun generateGreetingHeadline(
        transportMode: String,
        startTimeMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val hour = Calendar.getInstance(timeZone).apply {
            timeInMillis = startTimeMillis
        }.get(Calendar.HOUR_OF_DAY)
        val title = generateDefaultTitle(transportMode, startTimeMillis, timeZone)
        return when (hour) {
            in 5..11 -> "$title saved — Well done"
            in 12..16 -> "$title saved"
            in 17..20 -> "$title complete"
            else -> "$title complete — Rest well"
        }
    }
}
