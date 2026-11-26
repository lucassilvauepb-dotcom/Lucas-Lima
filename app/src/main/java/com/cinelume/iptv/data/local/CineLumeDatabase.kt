package com.cinelume.iptv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        SourceEntity::class,
        CachedMediaEntity::class,
        FavoriteEntity::class,
        WatchProgressEntity::class,
        WatchHistoryEntity::class,
        EpgProgramEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CineLumeDatabase : RoomDatabase() {
    abstract fun dao(): CineLumeDao

    companion object {
        @Volatile
        private var instance: CineLumeDatabase? = null

        fun getInstance(context: Context): CineLumeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CineLumeDatabase::class.java,
                    "cinelume_iptv.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }

        fun createInMemory(context: Context): CineLumeDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                CineLumeDatabase::class.java
            )
                .allowMainThreadQueries()
                .build()
    }
}
