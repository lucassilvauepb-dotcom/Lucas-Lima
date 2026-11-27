package com.cinelume.iptv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CineLumeDao {

    // --- Profiles ---
    @Query("SELECT * FROM profiles ORDER BY createdAtMs ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT COUNT(*) FROM profiles")
    suspend fun countProfiles(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :profileId")
    suspend fun deleteProfile(profileId: String)

    // --- Sources ---
    @Query("SELECT * FROM sources ORDER BY CASE WHEN type = 'DEMO' THEN 0 ELSE 1 END, name ASC")
    fun observeSources(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE id = :sourceId LIMIT 1")
    suspend fun getSourceById(sourceId: String): SourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSource(source: SourceEntity)

    @Query("UPDATE sources SET lastSyncMs = :syncMs, lastSyncItemCount = :itemCount, lastSyncStatus = :status WHERE id = :sourceId")
    suspend fun updateSourceSyncMeta(sourceId: String, syncMs: Long, itemCount: Int, status: String)

    @Query("UPDATE sources SET autoSyncEnabled = :enabled, syncIntervalHours = :intervalHours WHERE id = :sourceId")
    suspend fun updateSourceAutoSync(sourceId: String, enabled: Boolean, intervalHours: Int)

    @Query("DELETE FROM sources WHERE id = :sourceId")
    suspend fun deleteSource(sourceId: String)

    // --- Cached Catalog (Atomic preserve-last-valid-cache pattern) ---
    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId ORDER BY sortOrder ASC")
    fun observeCachedMedia(sourceId: String): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId ORDER BY sortOrder ASC LIMIT :limit OFFSET :offset")
    suspend fun getCachedMediaPage(sourceId: String, limit: Int, offset: Int): List<CachedMediaEntity>

    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId AND mediaType = :mediaType ORDER BY sortOrder ASC LIMIT :limit OFFSET :offset")
    suspend fun getCachedMediaPageByType(
        sourceId: String,
        mediaType: String,
        limit: Int,
        offset: Int
    ): List<CachedMediaEntity>

    @Query("SELECT * FROM cached_media WHERE id = :mediaId AND sourceId = :sourceId LIMIT 1")
    suspend fun getCachedMediaById(sourceId: String, mediaId: String): CachedMediaEntity?

    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId")
    suspend fun getAllCachedMediaForSource(sourceId: String): List<CachedMediaEntity>

    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId AND xtreamSeriesId IS NOT NULL")
    suspend fun getCachedXtreamSeries(sourceId: String): List<CachedMediaEntity>

    @Query("UPDATE cached_media SET seasonsJson = :seasonsJson, tagline = :tagline WHERE id = :mediaId AND sourceId = :sourceId")
    suspend fun updateMediaSeasons(sourceId: String, mediaId: String, seasonsJson: String, tagline: String)

    @Query("UPDATE cached_media SET seasonsJson = :seasonsJson WHERE id = :mediaId AND sourceId = :sourceId")
    suspend fun updateMediaSeasonsJson(sourceId: String, mediaId: String, seasonsJson: String)

    @Query("UPDATE cached_media SET variantsJson = :variantsJson, durationMinutes = :durationMinutes WHERE id = :mediaId AND sourceId = :sourceId")
    suspend fun updateMediaVariantsAndDuration(
        sourceId: String,
        mediaId: String,
        variantsJson: String,
        durationMinutes: Int
    )

    @Query("SELECT COUNT(*) FROM cached_media WHERE sourceId = :sourceId")
    suspend fun countCachedMedia(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM cached_media WHERE sourceId = :sourceId AND mediaType = :mediaType")
    suspend fun countCachedMediaByType(sourceId: String, mediaType: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCachedMedia(items: List<CachedMediaEntity>)

    @Query("DELETE FROM cached_media WHERE sourceId = :sourceId")
    suspend fun deleteCachedMediaForSource(sourceId: String)

    @Transaction
    suspend fun replaceCatalogIfValid(sourceId: String, items: List<CachedMediaEntity>): Boolean {
        if (items.isEmpty()) return false
        deleteCachedMediaForSource(sourceId)
        insertCachedMedia(items)
        return true
    }

    // --- Favorites (Per Profile) ---
    @Query("SELECT mediaId FROM favorites WHERE profileId = :profileId")
    fun observeFavoriteIds(profileId: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM favorites WHERE profileId = :profileId AND mediaId = :mediaId")
    suspend fun isFavorite(profileId: String, mediaId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE profileId = :profileId AND mediaId = :mediaId")
    suspend fun deleteFavorite(profileId: String, mediaId: String)

    @Query("DELETE FROM favorites WHERE profileId = :profileId")
    suspend fun deleteFavoritesForProfile(profileId: String)

    // --- Watch Progress (Per Profile) ---
    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId")
    fun observeProgressForProfile(profileId: String): Flow<List<WatchProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId")
    suspend fun deleteProgressForProfile(profileId: String)

    // --- Watch History (Per Profile) ---
    @Query("SELECT * FROM watch_history WHERE profileId = :profileId ORDER BY watchedAtMs DESC LIMIT 60")
    fun observeHistoryForProfile(profileId: String): Flow<List<WatchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE profileId = :profileId AND mediaId = :mediaId AND IFNULL(episodeId, '') = IFNULL(:episodeId, '')")
    suspend fun deleteDuplicateHistory(profileId: String, mediaId: String, episodeId: String?)

    @Query("DELETE FROM watch_history WHERE profileId = :profileId")
    suspend fun clearHistoryForProfile(profileId: String)

    @Transaction
    suspend fun recordHistoryEntry(entry: WatchHistoryEntity) {
        deleteDuplicateHistory(entry.profileId, entry.mediaId, entry.episodeId)
        insertHistory(entry)
    }

    // --- EPG XMLTV Programs ---
    @Query("SELECT * FROM epg_programs WHERE sourceId = :sourceId ORDER BY startTimeMs ASC")
    fun observeEpgForSource(sourceId: String): Flow<List<EpgProgramEntity>>

    @Query("SELECT * FROM epg_programs WHERE sourceId = :sourceId AND endTimeMs >= :minEndTimeMs ORDER BY startTimeMs ASC")
    fun observeActiveEpgForSource(sourceId: String, minEndTimeMs: Long): Flow<List<EpgProgramEntity>>

    @Query("SELECT COUNT(*) FROM epg_programs WHERE sourceId = :sourceId")
    suspend fun countEpgForSource(sourceId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE sourceId = :sourceId")
    suspend fun deleteEpgForSource(sourceId: String)

    @Transaction
    suspend fun replaceEpgIfValid(sourceId: String, programs: List<EpgProgramEntity>): Boolean {
        if (programs.isEmpty()) return false
        deleteEpgForSource(sourceId)
        insertEpgPrograms(programs)
        return true
    }

    @Transaction
    suspend fun deleteSourceAndCache(sourceId: String) {
        deleteCachedMediaForSource(sourceId)
        deleteEpgForSource(sourceId)
        deleteSource(sourceId)
    }

    @Transaction
    suspend fun deleteProfileAndData(profileId: String) {
        deleteFavoritesForProfile(profileId)
        deleteProgressForProfile(profileId)
        clearHistoryForProfile(profileId)
        deleteProfile(profileId)
    }

    // --- Stage 6: TMDB Persistent Cache ---
    @Query("SELECT * FROM tmdb_metadata")
    fun observeAllTmdbMetadata(): Flow<List<TmdbMetadataEntity>>

    @Query("SELECT * FROM tmdb_metadata WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getTmdbMetadata(cacheKey: String): TmdbMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTmdbMetadata(entity: TmdbMetadataEntity)

    @Query("SELECT * FROM tmdb_season_episodes WHERE tmdbId = :tmdbId AND languageTag = :languageTag")
    fun observeTmdbSeasonEpisodes(tmdbId: Int, languageTag: String): Flow<List<TmdbSeasonEpisodesEntity>>

    @Query("SELECT * FROM tmdb_season_episodes WHERE seasonCacheKey = :seasonCacheKey LIMIT 1")
    suspend fun getTmdbSeasonEpisodes(seasonCacheKey: String): TmdbSeasonEpisodesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTmdbSeasonEpisodes(entity: TmdbSeasonEpisodesEntity)

    @Query("SELECT COUNT(*) FROM tmdb_metadata")
    suspend fun countTmdbMetadata(): Int

    @Query("SELECT COUNT(*) FROM tmdb_metadata WHERE isMiss = 0")
    suspend fun countEnrichedTmdbMetadata(): Int

    @Query("SELECT COUNT(*) FROM tmdb_season_episodes")
    suspend fun countTmdbSeasonEpisodes(): Int

    @Query("DELETE FROM tmdb_metadata")
    suspend fun clearTmdbMetadataCache()

    @Query("DELETE FROM tmdb_season_episodes")
    suspend fun clearTmdbSeasonEpisodesCache()

    @Transaction
    suspend fun clearOnlyTmdbCache() {
        clearTmdbMetadataCache()
        clearTmdbSeasonEpisodesCache()
    }
}
