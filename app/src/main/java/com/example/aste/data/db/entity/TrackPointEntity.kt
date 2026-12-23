package com.example.aste.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = RideSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMillis: Long,
    val latitude: Double,
    val longitude: Double,
    /** Filtered / smoothed altitude used for graphs, analytics, and elevation gain. */
    val altitudeMeters: Double,
    val speedKmH: Double,
    /** Unfiltered GPS altitude retained for debugging and comparison (null for legacy v1/v2 rows). */
    val rawAltitudeMeters: Double? = null
)
