package com.example.aste.utils

import java.util.Locale

/**
 * Formats a duration in seconds as a clock string using Locale.US.
 * - When [alwaysShowHours] is true: `HH:mm:ss` (e.g., `00:05:12`, `01:30:00`).
 * - When [alwaysShowHours] is false: `mm:ss` under 1 hour, `H:mm:ss` for 1 hour or more.
 */
fun formatDuration(seconds: Long, alwaysShowHours: Boolean = false): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600L
    val minutes = (safeSeconds % 3600L) / 60L
    val secs = safeSeconds % 60L

    return if (alwaysShowHours || hours > 0L) {
        if (alwaysShowHours) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        }
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}

/**
 * Formats a cumulative lifetime duration as `"Xh Ym"` or `"Ym"`.
 */
fun formatTotalDuration(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600L
    val minutes = (safeSeconds % 3600L) / 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

/**
 * Formats a duration concisely to match Profile & Trip Complete:
 * - Under 1 min: `38s`
 * - Under 1 hour: `4m 31s`
 * - 1 hour or more: `1h 05m`
 */
fun formatCompactDuration(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600L
    val minutes = (safeSeconds % 3600L) / 60L
    val secs = safeSeconds % 60L
    return when {
        hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
        minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, secs)
        else -> "${secs}s"
    }
}

