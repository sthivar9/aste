package com.example.aste.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,                    // e.g. "Chevrolet Beat", "My Bike"
    val type: String,                    // "Bike" or "Car"
    val initialOdometerKm: Double = 0.0, // Baseline odometer reading when added
    val isDefault: Boolean = false,      // Default vehicle for its type
    val createdAtMillis: Long = System.currentTimeMillis()
)