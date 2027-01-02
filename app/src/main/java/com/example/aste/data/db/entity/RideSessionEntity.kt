package com.example.aste.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ride_sessions",
    indices = [Index(value = ["vehicleId"])]
)
data class RideSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transportMode: String,        // "Walk", "Bike", "Car"
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKmH: Double,
    val maxSpeedKmH: Double,
    val minElevationMeters: Double,
    val maxElevationMeters: Double,
    val elevationGainMeters: Double,
    val routeGeoJson: String,
    val title: String? = null,
    val note: String? = null,
    val effortLevel: Int? = null,
    val isPersonalRecord: Boolean = false,
    val vehicleId: Long? = null
)