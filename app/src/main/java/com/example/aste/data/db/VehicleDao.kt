package com.example.aste.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.aste.data.db.entity.VehicleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {

    @Query("SELECT * FROM vehicles ORDER BY isDefault DESC, createdAtMillis ASC")
    fun observeAllVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles ORDER BY isDefault DESC, createdAtMillis ASC")
    suspend fun getAllVehicles(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles WHERE id = :id LIMIT 1")
    suspend fun getVehicleById(id: Long): VehicleEntity?

    @Query("SELECT * FROM vehicles WHERE type = :type AND isDefault = 1 LIMIT 1")
    suspend fun getDefaultVehicleForType(type: String): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicle(vehicle: VehicleEntity): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleEntity)

    @Query("UPDATE vehicles SET isDefault = 0 WHERE type = :type")
    suspend fun clearDefaultForType(type: String)

    @Query("UPDATE vehicles SET isDefault = 1 WHERE id = :vehicleId")
    suspend fun markAsDefault(vehicleId: Long)

    @Transaction
    suspend fun setDefaultVehicle(vehicleId: Long, type: String) {
        clearDefaultForType(type)
        markAsDefault(vehicleId)
    }

    @Query("UPDATE ride_sessions SET vehicleId = NULL WHERE vehicleId = :vehicleId")
    suspend fun detachSessionsForVehicle(vehicleId: Long)

    @Query("DELETE FROM vehicles WHERE id = :vehicleId")
    suspend fun deleteVehicleById(vehicleId: Long)

    /**
     * Safely deletes a vehicle while preserving all historical trips (detaching them to NULL).
     */
    @Transaction
    suspend fun deleteVehicleAndDetachTrips(vehicleId: Long) {
        detachSessionsForVehicle(vehicleId)
        deleteVehicleById(vehicleId)
    }
}