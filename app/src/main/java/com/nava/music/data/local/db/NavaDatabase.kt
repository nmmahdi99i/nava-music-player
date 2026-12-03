package com.nava.music.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        FavoriteEntity::class,
        TrackStatsEntity::class,
        MetadataOverrideEntity::class,
        HiddenTrackEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class NavaDatabase : RoomDatabase() {

    abstract fun musicDao(): MusicDao

    companion object {
        private const val DB_NAME = "nava_music_db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hidden_tracks` (
                        `track_id` INTEGER NOT NULL,
                        `hidden_at` INTEGER NOT NULL,
                        PRIMARY KEY(`track_id`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: NavaDatabase? = null

        fun getInstance(context: Context): NavaDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NavaDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
