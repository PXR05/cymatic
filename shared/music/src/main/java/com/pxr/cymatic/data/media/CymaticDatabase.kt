package com.pxr.cymatic.data.media

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AudioEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        TrackLyricsEntity::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
    exportSchema = true
)
abstract class CymaticDatabase : RoomDatabase() {
    abstract fun audioDao(): AudioDao
    abstract fun playlistDao(): PlaylistDao
    internal abstract fun trackLyricsDao(): TrackLyricsDao

    companion object {
        @Volatile
        private var instance: CymaticDatabase? = null

        fun getInstance(context: Context): CymaticDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CymaticDatabase::class.java,
                    "audio_store.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
