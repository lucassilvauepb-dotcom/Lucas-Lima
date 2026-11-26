package com.cinelume.iptv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.concurrent.Executors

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
    version = 4,
    exportSchema = false
)
abstract class CineLumeDatabase : RoomDatabase() {
    abstract fun dao(): CineLumeDao

    companion object {
        @Volatile
        private var instance: CineLumeDatabase? = null

        private val dbQueryExecutor = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "cinelume-db-io").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sources ADD COLUMN autoSyncEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE sources ADD COLUMN syncIntervalHours INTEGER NOT NULL DEFAULT 6")
                db.execSQL("ALTER TABLE cached_media ADD COLUMN xtreamSeriesId TEXT")
                db.execSQL("ALTER TABLE cached_media ADD COLUMN rating TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS `index_cached_media_sourceId`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId_sortOrder` ON `cached_media` (`sourceId`, `sortOrder`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId_mediaType_sortOrder` ON `cached_media` (`sourceId`, `mediaType`, `sortOrder`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_epg_programs_sourceId_endTimeMs` ON `epg_programs` (`sourceId`, `endTimeMs`)"
                )
            }
        }

        fun getInstance(context: Context): CineLumeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CineLumeDatabase::class.java,
                    "cinelume_iptv.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .setQueryExecutor(dbQueryExecutor)
                    .setTransactionExecutor(dbQueryExecutor)
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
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
