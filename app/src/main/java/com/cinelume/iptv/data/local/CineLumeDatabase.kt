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
        EpgProgramEntity::class,
        TmdbMetadataEntity::class,
        TmdbSeasonEpisodesEntity::class
    ],
    version = 6,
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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tmdb_metadata` (
                        `cacheKey` TEXT NOT NULL,
                        `tmdbId` INTEGER NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `localizedTitle` TEXT,
                        `originalTitle` TEXT,
                        `tagline` TEXT,
                        `synopsis` TEXT,
                        `year` INTEGER,
                        `runtimeMinutes` INTEGER,
                        `maturityRating` TEXT,
                        `voteAverage` REAL,
                        `popularity` REAL NOT NULL,
                        `posterUrl` TEXT,
                        `backdropUrl` TEXT,
                        `logoUrl` TEXT,
                        `genresJson` TEXT NOT NULL,
                        `castJson` TEXT NOT NULL,
                        `directorsJson` TEXT NOT NULL,
                        `trailersJson` TEXT NOT NULL,
                        `recommendedIdsJson` TEXT NOT NULL,
                        `similarIdsJson` TEXT NOT NULL,
                        `releaseDateIso` TEXT,
                        `languageTag` TEXT NOT NULL,
                        `fetchedAtMs` INTEGER NOT NULL,
                        `isMiss` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tmdb_metadata_tmdbId` ON `tmdb_metadata` (`tmdbId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tmdb_metadata_fetchedAtMs` ON `tmdb_metadata` (`fetchedAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tmdb_season_episodes` (
                        `seasonCacheKey` TEXT NOT NULL,
                        `tmdbId` INTEGER NOT NULL,
                        `seasonNumber` INTEGER NOT NULL,
                        `languageTag` TEXT NOT NULL,
                        `episodesJson` TEXT NOT NULL,
                        `fetchedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`seasonCacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tmdb_season_episodes_tmdbId_seasonNumber` ON `tmdb_season_episodes` (`tmdbId`, `seasonNumber`)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_media ADD COLUMN providerCategoriesJson TEXT")
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)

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
                    .addMigrations(*ALL_MIGRATIONS)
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
