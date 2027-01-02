package com.example.aste.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RideSessionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: RideSessionEntity): Long

    @Update
    suspend fun updateSession(session: RideSessionEntity)

    @Query("UPDATE ride_sessions SET title = :title, note = :note, effortLevel = :effortLevel WHERE id = :sessionId")
    suspend fun updateSessionMetadata(sessionId: Long, title: String?, note: String?, effortLevel: Int?)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrackPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM ride_sessions ORDER BY startTimeMillis DESC")
    fun getAllSessions(): Flow<List<RideSessionEntity>>

    @Query("SELECT * FROM ride_sessions ORDER BY startTimeMillis DESC")
    suspend fun getAllSessionsList(): List<RideSessionEntity>

    @Query("SELECT * FROM ride_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): RideSessionEntity?

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampMillis ASC")
    suspend fun getTrackPointsForSession(sessionId: Long): List<TrackPointEntity>

    @Query("DELETE FROM ride_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM track_points WHERE sessionId = :sessionId")
    suspend fun deleteTrackPointsForSession(sessionId: Long)

    @Update
    suspend fun updateTrackPoints(points: List<TrackPointEntity>)

    @Query("UPDATE ride_sessions SET vehicleId = :vehicleId WHERE id = :sessionId")
    suspend fun updateSessionVehicle(sessionId: Long, vehicleId: Long?)

    @Query(
        "UPDATE ride_sessions SET minElevationMeters = :minElev, maxElevationMeters = :maxElev, " +
            "elevationGainMeters = :elevGain WHERE id = :sessionId"
    )
    suspend fun updateSessionElevationStats(
        sessionId: Long,
        minElev: Double,
        maxElev: Double,
        elevGain: Double
    )

    @Transaction
    suspend fun applyDemElevationUpdate(
        sessionId: Long,
        updatedPoints: List<TrackPointEntity>,
        minElev: Double,
        maxElev: Double,
        elevGain: Double
    ) {
        updateTrackPoints(updatedPoints)
        updateSessionElevationStats(sessionId, minElev, maxElev, elevGain)
    }

    @Transaction
    suspend fun deleteSessionWithPoints(sessionId: Long) {
        deleteTrackPointsForSession(sessionId)
        deleteSession(sessionId)
    }
}
