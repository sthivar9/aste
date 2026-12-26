package com.example.aste.utils

import java.time.Instant
import java.time.ZoneId

object TripSummaryTitleGenerator {

    fun timeOfDayLabel(
        startTimeMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val hour = Instant.ofEpochMilli(startTimeMillis).atZone(zoneId).hour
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
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val tod = timeOfDayLabel(startTimeMillis, zoneId)
        val noun = modeNoun(transportMode)
        return "$tod $noun"
    }

    fun generateGreetingHeadline(
        transportMode: String,
        startTimeMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val hour = Instant.ofEpochMilli(startTimeMillis).atZone(zoneId).hour
        val title = generateDefaultTitle(transportMode, startTimeMillis, zoneId)
        return when (hour) {
            in 5..11 -> "$title saved — Well done"
            in 12..16 -> "$title saved"
            in 17..20 -> "$title complete"
            else -> "$title complete — Rest well"
        }
    }
}
