package com.example.aste.data.repository

import android.content.Context
import android.content.Intent
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.GpxExporter
import com.example.aste.utils.TripSummaryCardExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates PNG summary-card and GPX exports off the UI thread so composables
 * never touch Room DAOs or file I/O directly.
 */
class TripExportUseCase(
    private val context: Context,
    private val db: AppDatabase
) {
    suspend fun exportSummaryCardPng(
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int,
        trackPoints: List<TrackPointEntity>,
        currentStreakDays: Int,
        longestStreakDays: Int = currentStreakDays,
        isFirstInMode: Boolean = false,
        unlockedAchievements: List<com.example.aste.data.db.entity.AchievementEntity> = emptyList(),
        mapStyleUri: String = if (isLight) com.mapbox.maps.Style.LIGHT else com.mapbox.maps.Style.DARK
    ): Result<Intent> {
        val resolvedPoints = if (trackPoints.isNotEmpty()) {
            trackPoints
        } else {
            withContext(Dispatchers.IO) {
                db.rideSessionDao().getTrackPointsForSession(session.id)
            }
        }
        return TripSummaryCardExporter.createShareIntent(
            context = context,
            session = session,
            title = title,
            isLight = isLight,
            prCount = prCount,
            achievementCount = achievementCount,
            trackPoints = resolvedPoints,
            currentStreakDays = currentStreakDays,
            longestStreakDays = longestStreakDays,
            isFirstInMode = isFirstInMode,
            unlockedAchievements = unlockedAchievements,
            mapStyleUri = mapStyleUri
        )
    }

    suspend fun exportGpx(
        session: RideSessionEntity,
        trackPoints: List<TrackPointEntity>
    ): Result<Intent> {
        val resolvedPoints = if (trackPoints.isNotEmpty()) {
            trackPoints
        } else {
            withContext(Dispatchers.IO) {
                db.rideSessionDao().getTrackPointsForSession(session.id)
            }
        }
        return GpxExporter.createShareIntent(
            context = context,
            session = session,
            points = resolvedPoints
        )
    }
}
