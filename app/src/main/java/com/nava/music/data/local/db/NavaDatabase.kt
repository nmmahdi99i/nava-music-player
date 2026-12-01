package com.nava.music.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        FavoriteEntity::class,
        TrackStatsEntity::class,
        MetadataOverrideEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NavaDatabase : RoomDatabase() {

    abstract fun musicDao(): MusicDao

    companion object {
        private const val DB_NAME = "nava_music_db"

        @Volatile
        private var instance: NavaDatabase? = null

        fun getInstance(context: Context): NavaDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NavaDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
