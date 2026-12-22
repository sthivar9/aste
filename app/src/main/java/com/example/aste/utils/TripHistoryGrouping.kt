package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class TripModeFilter(val label: String, val modeValue: String?) {
    ALL("All", null),
    WALK("Walk", "Walk"),
    BIKE("Bike", "Bike"),
    CAR("Car", "Car")
}

data class TripDateGroup(
    val title: String,
    val sessions: List<RideSessionEntity>
)

object TripHistoryGrouping {

    private const val ONE_DAY_MILLIS = 86_400_000L

    fun filterByMode(
        sessions: List<RideSessionEntity>,
        filter: TripModeFilter
    ): List<RideSessionEntity> {
        val mode = filter.modeValue ?: return sessions
        return sessions.filter { it.transportMode == mode }
    }

    /**
     * Groups trips into human-friendly chronological sections:
     * Today, Yesterday, This Week, or "MMMM yyyy".
     */
    fun groupByDate(
        sessions: List<RideSessionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<TripDateGroup> {
        if (sessions.isEmpty()) return emptyList()

        val todayStart = startOfDayMillis(nowMillis)
        val yesterdayStart = todayStart - ONE_DAY_MILLIS
        val weekStart = todayStart - 6L * ONE_DAY_MILLIS
        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.US)

        val orderedGroups = linkedMapOf<String, MutableList<RideSessionEntity>>()

        for (session in sessions.sortedByDescending { it.startTimeMillis }) {
            val sessionDayStart = startOfDayMillis(session.startTimeMillis)
            val label = when {
                sessionDayStart >= todayStart -> "Today"
                sessionDayStart >= yesterdayStart -> "Yesterday"
                sessionDayStart >= weekStart -> "This Week"
                else -> monthFormat.format(Date(session.startTimeMillis))
            }
            orderedGroups.getOrPut(label) { mutableListOf() }.add(session)
        }

        return orderedGroups.map { (title, list) ->
            TripDateGroup(title = title, sessions = list)
        }
    }

    private fun startOfDayMillis(timeMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = timeMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
