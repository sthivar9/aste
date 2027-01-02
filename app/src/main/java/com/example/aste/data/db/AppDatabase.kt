package com.example.aste.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.db.entity.VehicleEntity

@Database(
    entities = [
        RideSessionEntity::class,
        TrackPointEntity::class,
        AchievementEntity::class,
        VehicleEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun rideSessionDao(): RideSessionDao
    abstract fun achievementDao(): AchievementDao
    abstract fun vehicleDao(): VehicleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Clean up any orphan track points before enforcing the foreign key constraint.
                db.execSQL(
                    """
                    DELETE FROM `track_points`
                    WHERE `sessionId` NOT IN (SELECT `id` FROM `ride_sessions`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_points_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `timestampMillis` INTEGER NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `altitudeMeters` REAL NOT NULL,
                        `speedKmH` REAL NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `ride_sessions`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `track_points_new`
                        (`id`, `sessionId`, `timestampMillis`, `latitude`, `longitude`, `altitudeMeters`, `speedKmH`)
                    SELECT `id`, `sessionId`, `timestampMillis`, `latitude`, `longitude`, `altitudeMeters`, `speedKmH`
                    FROM `track_points`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `track_points`")
                db.execSQL("ALTER TABLE `track_points_new` RENAME TO `track_points`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_track_points_sessionId` ON `track_points` (`sessionId`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `track_points` ADD COLUMN `rawAltitudeMeters` REAL")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ride_sessions` ADD COLUMN `title` TEXT")
                db.execSQL("ALTER TABLE `ride_sessions` ADD COLUMN `note` TEXT")
                db.execSQL("ALTER TABLE `ride_sessions` ADD COLUMN `effortLevel` INTEGER")
                db.execSQL("ALTER TABLE `ride_sessions` ADD COLUMN `isPersonalRecord` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `achievements` (
                        `id` TEXT NOT NULL,
                        `unlockedAtMillis` INTEGER NOT NULL,
                        `sessionId` INTEGER,
                        `valueSnapshot` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`sessionId`) REFERENCES `ride_sessions`(`id`)
                            ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_achievements_sessionId` ON `achievements` (`sessionId`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vehicles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `initialOdometerKm` REAL NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `ride_sessions` ADD COLUMN `vehicleId` INTEGER")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ride_sessions_vehicleId` ON `ride_sessions` (`vehicleId`)"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "aste_ride_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}