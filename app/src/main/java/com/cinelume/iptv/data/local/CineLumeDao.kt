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

    @Query("DELETE FROM sources WHERE id = :sourceId")
    suspend fun deleteSource(sourceId: String)

    // --- Cached Catalog (Atomic preserve-last-valid-cache pattern) ---
    @Query("SELECT * FROM cached_media WHERE sourceId = :sourceId ORDER BY sortOrder ASC")
    fun observeCachedMedia(sourceId: String): Flow<List<CachedMediaEntity>>

    @Query("SELECT COUNT(*) FROM cached_media WHERE sourceId = :sourceId")
    suspend fun countCachedMedia(sourceId: String): Int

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
}
