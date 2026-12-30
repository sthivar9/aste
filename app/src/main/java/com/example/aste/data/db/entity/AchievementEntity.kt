package com.example.aste.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "achievements",
    foreignKeys = [
        ForeignKey(
            entity = RideSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class AchievementEntity(
    @PrimaryKey val id: String,
    val unlockedAtMillis: Long,
    val sessionId: Long? = null,
    val valueSnapshot: String? = null
)
