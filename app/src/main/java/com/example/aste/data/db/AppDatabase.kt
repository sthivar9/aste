package com.example.aste.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity

@Database(
    entities = [RideSessionEntity::class, TrackPointEntity::class],
    version = 3,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun rideSessionDao(): RideSessionDao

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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "aste_ride_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
