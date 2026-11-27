package com.cinelume.iptv.data

import com.cinelume.iptv.data.local.CineLumeDao
import com.cinelume.iptv.data.local.FavoriteEntity
import com.cinelume.iptv.data.local.ProfileEntity
import com.cinelume.iptv.data.local.SourceEntity
import com.cinelume.iptv.data.local.WatchHistoryEntity
import com.cinelume.iptv.data.local.WatchProgressEntity
import com.cinelume.iptv.data.local.decodeSeasons
import com.cinelume.iptv.data.local.encodeSeasons
import com.cinelume.iptv.data.local.toCachedEntity
import com.cinelume.iptv.data.local.toDomain
import com.cinelume.iptv.data.local.toEntity
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.data.remote.XmltvParser
import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.UserProfile
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

interface CatalogRepository {
    suspend fun ensureSeeded()
    fun observeProfiles(): Flow<List<UserProfile>>
    fun observeSources(): Flow<List<IptvSource>>
    fun observeCatalog(sourceId: String, profileId: String): Flow<List<MediaItem>>
    fun observeEpg(sourceId: String): Flow<List<EpgProgram>>
    fun observeHistory(profileId: String): Flow<List<WatchHistoryEntry>>
    suspend fun getCatalogPage(
        sourceId: String,
        profileId: String,
        limit: Int,
        offset: Int
    ): List<MediaItem> = emptyList()

    suspend fun toggleMyList(profileId: String, mediaId: String)
    suspend fun updatePlaybackProgress(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    )

    suspend fun recordWatchHistory(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        title: String,
        subtitle: String,
        mediaType: MediaType
    )

    suspend fun clearWatchHistory(profileId: String)

    suspend fun createProfile(name: String, avatarColorArgb: Long, isKids: Boolean): UserProfile
    suspend fun deleteProfile(profileId: String)

    suspend fun addM3uSource(
        name: String,
        m3uUrl: String,
        inlineM3u: String,
        epgUrl: String
    ): IptvSource

    suspend fun addXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        epgUrl: String
    ): IptvSource

    suspend fun deleteSource(sourceId: String)
    suspend fun updateSourceAutoSync(sourceId: String, enabled: Boolean, intervalHours: Int)
    suspend fun syncSource(sourceId: String): Result<Int>
    suspend fun loadSeriesEpisodes(sourceId: String, mediaId: String): Result<List<Season>>
}

class RoomCatalogRepository(
    private val dao: CineLumeDao,
    private val remoteFetcher: RemoteCatalogFetcher = RemoteCatalogFetcher(),
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default
) : CatalogRepository {

    private val seedMutex = Mutex()
    @Volatile
    private var seededDone = false

    override suspend fun ensureSeeded() {
        if (seededDone) return
        withContext(Dispatchers.IO) {
            seedMutex.withLock {
                if (seededDone) return@withLock
                if (dao.countProfiles() == 0) {
                    dao.upsertProfile(
                        ProfileEntity(
                            id = DefaultIds.DEFAULT_PROFILE_ID,
                            name = "Principal",
                            avatarColorArgb = 0xFFF5A623L,
                            isKids = false
                        )
                    )
                }

        val demoSource = dao.getSourceById(DefaultIds.DEMO_SOURCE_ID)
        if (demoSource == null) {
            val demoItems = DemoCatalogData.initialItems()
            dao.upsertSource(
                SourceEntity(
                    id = DefaultIds.DEMO_SOURCE_ID,
                    name = "Demonstração CineLume",
                    type = SourceType.DEMO.name,
                    serverUrl = "",
                    username = "",
                    password = "",
                    inlineM3u = "",
                    epgUrl = "",
                    lastSyncMs = System.currentTimeMillis(),
                    lastSyncItemCount = demoItems.size,
                    lastSyncStatus = DemoCatalogData.CATALOG_SYNC_TAG
                )
            )
            if (dao.countCachedMedia(DefaultIds.DEMO_SOURCE_ID) == 0) {
                dao.replaceCatalogIfValid(
                    DefaultIds.DEMO_SOURCE_ID,
                    demoItems.mapIndexed { idx, item -> item.toCachedEntity(DefaultIds.DEMO_SOURCE_ID, idx) }
                )
                // Seed initial favorites & demo continue-watching progress for the default profile
                demoItems.filter { it.isInMyList }.forEach { item ->
                    dao.insertFavorite(FavoriteEntity(DefaultIds.DEFAULT_PROFILE_ID, item.id))
                }
                demoItems.forEach { item ->
                    if (item.mediaType == MediaType.MOVIE && item.playbackPositionMs > 0L) {
                        dao.upsertProgress(
                            WatchProgressEntity(
                                profileId = DefaultIds.DEFAULT_PROFILE_ID,
                                mediaId = item.id,
                                episodeKey = "",
                                positionMs = item.playbackPositionMs,
                                durationMs = item.totalDurationMs,
                                updatedAtMs = item.lastWatchedTimestampMs.takeIf { it > 0L }
                                    ?: System.currentTimeMillis()
                            )
                        )
                    } else if (item.mediaType == MediaType.SERIES) {
                        item.seasons.flatMap { it.episodes }.filter { it.progressMs > 0L }.forEach { ep ->
                            dao.upsertProgress(
                                WatchProgressEntity(
                                    profileId = DefaultIds.DEFAULT_PROFILE_ID,
                                    mediaId = item.id,
                                    episodeKey = ep.id,
                                    positionMs = ep.progressMs,
                                    durationMs = ep.totalDurationMs,
                                    updatedAtMs = item.lastWatchedTimestampMs.takeIf { it > 0L }
                                        ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }
            if (dao.countEpgForSource(DefaultIds.DEMO_SOURCE_ID) == 0) {
                val demoEpg = XmltvParser.generateDemoEpg()
                dao.replaceEpgIfValid(
                    DefaultIds.DEMO_SOURCE_ID,
                    demoEpg.map { it.toEntity(DefaultIds.DEMO_SOURCE_ID) }
                )
            }
        } else if (demoSource.lastSyncStatus != DemoCatalogData.CATALOG_SYNC_TAG) {
            val demoItems = DemoCatalogData.initialItems()
            dao.replaceCatalogIfValid(
                DefaultIds.DEMO_SOURCE_ID,
                demoItems.mapIndexed { idx, item -> item.toCachedEntity(DefaultIds.DEMO_SOURCE_ID, idx) }
            )
            dao.updateSourceSyncMeta(
                sourceId = DefaultIds.DEMO_SOURCE_ID,
                syncMs = System.currentTimeMillis(),
                itemCount = demoItems.size,
                status = DemoCatalogData.CATALOG_SYNC_TAG
            )
        }
                seededDone = true
            }
        }
    }

    override fun observeProfiles(): Flow<List<UserProfile>> =
        dao.observeProfiles()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(computeDispatcher)

    override fun observeSources(): Flow<List<IptvSource>> =
        dao.observeSources()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(computeDispatcher)

    override fun observeCatalog(sourceId: String, profileId: String): Flow<List<MediaItem>> {
        val activeEpgThresholdMs = System.currentTimeMillis() - 3_600_000L
        return combine(
            dao.observeCachedMedia(sourceId),
            dao.observeFavoriteIds(profileId),
            dao.observeProgressForProfile(profileId),
            dao.observeActiveEpgForSource(sourceId, activeEpgThresholdMs)
        ) { cached, favoriteIds, progressList, epgEntities ->
            val favSet = favoriteIds.toHashSet()
            val progressByMedia = progressList.groupBy { it.mediaId }
            val epgByChannel = epgEntities.map { it.toDomain() }.groupBy { it.channelId }
            val nowMs = System.currentTimeMillis()

            cached.map { entity ->
                val channelEpg = entity.epgChannelId?.let { epgByChannel[it] }.orEmpty()
                entity.toDomain(
                    isFavorite = entity.id in favSet,
                    progressEntries = progressByMedia[entity.id].orEmpty(),
                    epgProgramsForChannel = channelEpg,
                    nowMs = nowMs
                )
            }
        }.flowOn(computeDispatcher)
    }

    override suspend fun getCatalogPage(
        sourceId: String,
        profileId: String,
        limit: Int,
        offset: Int
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val page = dao.getCachedMediaPage(sourceId, limit.coerceAtLeast(1), offset.coerceAtLeast(0))
        if (page.isEmpty()) return@withContext emptyList()
        val favSet = dao.observeFavoriteIds(profileId).first().toHashSet()
        val progressByMedia = dao.observeProgressForProfile(profileId).first().groupBy { it.mediaId }
        val nowMs = System.currentTimeMillis()
        withContext(computeDispatcher) {
            page.map { entity ->
                entity.toDomain(
                    isFavorite = entity.id in favSet,
                    progressEntries = progressByMedia[entity.id].orEmpty(),
                    epgProgramsForChannel = emptyList(),
                    nowMs = nowMs
                )
            }
        }
    }

    override fun observeEpg(sourceId: String): Flow<List<EpgProgram>> =
        dao.observeActiveEpgForSource(sourceId, System.currentTimeMillis() - 3_600_000L)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(computeDispatcher)

    override fun observeHistory(profileId: String): Flow<List<WatchHistoryEntry>> =
        dao.observeHistoryForProfile(profileId)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(computeDispatcher)

    override suspend fun toggleMyList(profileId: String, mediaId: String) = withContext(Dispatchers.IO) {
        if (dao.isFavorite(profileId, mediaId) > 0) {
            dao.deleteFavorite(profileId, mediaId)
        } else {
            dao.insertFavorite(FavoriteEntity(profileId, mediaId))
        }
    }

    override suspend fun updatePlaybackProgress(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        if (positionMs < 0L) return@withContext
        dao.upsertProgress(
            WatchProgressEntity(
                profileId = profileId,
                mediaId = mediaId,
                episodeKey = episodeId.orEmpty(),
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    override suspend fun recordWatchHistory(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        title: String,
        subtitle: String,
        mediaType: MediaType
    ) = withContext(Dispatchers.IO) {
        dao.recordHistoryEntry(
            WatchHistoryEntity(
                profileId = profileId,
                mediaId = mediaId,
                episodeId = episodeId,
                title = title,
                subtitle = subtitle,
                mediaType = mediaType.name,
                watchedAtMs = System.currentTimeMillis()
            )
        )
    }

    override suspend fun clearWatchHistory(profileId: String) = withContext(Dispatchers.IO) {
        dao.clearHistoryForProfile(profileId)
    }

    override suspend fun createProfile(
        name: String,
        avatarColorArgb: Long,
        isKids: Boolean
    ): UserProfile = withContext(Dispatchers.IO) {
        val profile = UserProfile(
            id = "profile_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            avatarColorArgb = avatarColorArgb,
            isKids = isKids
        )
        dao.upsertProfile(profile.toEntity())
        profile
    }

    override suspend fun deleteProfile(profileId: String) = withContext(Dispatchers.IO) {
        if (profileId == DefaultIds.DEFAULT_PROFILE_ID) return@withContext
        dao.deleteProfileAndData(profileId)
    }

    override suspend fun addM3uSource(
        name: String,
        m3uUrl: String,
        inlineM3u: String,
        epgUrl: String
    ): IptvSource = withContext(Dispatchers.IO) {
        val source = IptvSource(
            id = "src_m3u_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            type = SourceType.M3U,
            serverUrl = m3uUrl.trim(),
            inlineM3u = inlineM3u.trim(),
            epgUrl = epgUrl.trim(),
            lastSyncStatus = "Aguardando sincronização"
        )
        dao.upsertSource(source.toEntity())
        source
    }

    override suspend fun addXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        epgUrl: String
    ): IptvSource = withContext(Dispatchers.IO) {
        val extractedCreds = CredentialRedactor.extractUserInfo(serverUrl)
        val cleanUser = username.trim().ifBlank { extractedCreds?.first.orEmpty() }
        val cleanPass = password.ifBlank { extractedCreds?.second.orEmpty() }
        val source = IptvSource(
            id = "src_xt_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            type = SourceType.XTREAM,
            serverUrl = CredentialRedactor.normalizeServerBaseUrl(serverUrl),
            username = cleanUser,
            password = cleanPass,
            epgUrl = epgUrl.trim(),
            lastSyncStatus = "Aguardando sincronização"
        )
        dao.upsertSource(source.toEntity())
        source
    }

    override suspend fun deleteSource(sourceId: String) = withContext(Dispatchers.IO) {
        if (sourceId == DefaultIds.DEMO_SOURCE_ID) return@withContext
        dao.deleteSourceAndCache(sourceId)
    }

    override suspend fun updateSourceAutoSync(
        sourceId: String,
        enabled: Boolean,
        intervalHours: Int
    ) = withContext(Dispatchers.IO) {
        dao.updateSourceAutoSync(
            sourceId = sourceId,
            enabled = enabled,
            intervalHours = intervalHours.coerceIn(1, 168)
        )
    }

    override suspend fun syncSource(sourceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val sourceEntity = dao.getSourceById(sourceId)
            ?: return@withContext Result.failure(IllegalArgumentException("Fonte não encontrada."))
        val source = sourceEntity.toDomain()

        if (source.type == SourceType.DEMO) {
            val demoItems = DemoCatalogData.initialItems()
            dao.replaceCatalogIfValid(
                sourceId,
                demoItems.mapIndexed { idx, item -> item.toCachedEntity(sourceId, idx) }
            )
            val demoEpg = XmltvParser.generateDemoEpg()
            dao.replaceEpgIfValid(sourceId, demoEpg.map { it.toEntity(sourceId) })
            dao.updateSourceSyncMeta(
                sourceId = sourceId,
                syncMs = System.currentTimeMillis(),
                itemCount = demoItems.size,
                status = "Demonstração atualizada (${demoItems.size} itens)"
            )
            return@withContext Result.success(demoItems.size)
        }

        if (!connectivityChecker.isOnline() && source.inlineM3u.isBlank()) {
            val existingCount = dao.countCachedMedia(sourceId)
            val offlineMsg = "Modo offline • Último catálogo válido preservado"
            dao.updateSourceSyncMeta(
                sourceId = sourceId,
                syncMs = source.lastSyncMs,
                itemCount = existingCount,
                status = offlineMsg
            )
            return@withContext Result.failure(IllegalStateException(offlineMsg))
        }

        // Preserve any previously fetched Xtream series episodes when refreshing catalog
        val previouslyLoadedSeasons = if (source.type == SourceType.XTREAM) {
            dao.getCachedXtreamSeries(sourceId)
                .mapNotNull { entity ->
                    val sId = entity.xtreamSeriesId ?: return@mapNotNull null
                    val seasons = decodeSeasons(entity.seasonsJson)
                    if (seasons.isNotEmpty()) sId to seasons else null
                }
                .toMap()
        } else {
            emptyMap()
        }

        val fetchResult = remoteFetcher.fetchSource(source)
        return@withContext fetchResult.fold(
            onSuccess = { payload ->
                if (payload.items.isEmpty()) {
                    val existingCount = dao.countCachedMedia(sourceId)
                    dao.updateSourceSyncMeta(
                        sourceId = sourceId,
                        syncMs = source.lastSyncMs,
                        itemCount = existingCount,
                        status = "Resposta vazia • Cache anterior preservado"
                    )
                    Result.failure(IllegalStateException("Resposta vazia • Cache preservado."))
                } else {
                    val mergedItems = payload.items.map { item ->
                        if (item.mediaType == MediaType.SERIES && item.seasons.isEmpty() && item.xtreamSeriesId != null) {
                            val cachedSeasons = previouslyLoadedSeasons[item.xtreamSeriesId]
                            if (!cachedSeasons.isNullOrEmpty()) {
                                item.copy(
                                    seasons = cachedSeasons,
                                    tagline = "${cachedSeasons.size} Temporada(s)"
                                )
                            } else item
                        } else item
                    }
                    val replaced = dao.replaceCatalogIfValid(
                        sourceId,
                        mergedItems.mapIndexed { idx, item -> item.toCachedEntity(sourceId, idx) }
                    )
                    if (payload.epgPrograms.isNotEmpty()) {
                        dao.replaceEpgIfValid(
                            sourceId,
                            payload.epgPrograms.map { it.toEntity(sourceId) }
                        )
                    }
                    val now = System.currentTimeMillis()
                    if (replaced) {
                        if (source.type == SourceType.XTREAM && sourceEntity.serverUrl != source.serverUrl) {
                            // Persist normalized serverUrl if legacy entry stored /player_api.php or /get.php
                            dao.upsertSource(source.toEntity())
                        }
                        val moviesCount = mergedItems.count { it.mediaType == MediaType.MOVIE }
                        val seriesCount = mergedItems.count { it.mediaType == MediaType.SERIES }
                        val liveCount = mergedItems.count { it.mediaType == MediaType.LIVE_CHANNEL }
                        dao.updateSourceSyncMeta(
                            sourceId = sourceId,
                            syncMs = now,
                            itemCount = mergedItems.size,
                            status = "Sincronizado (${mergedItems.size} títulos • $moviesCount filmes, $seriesCount séries, $liveCount canais)"
                        )
                    }
                    Result.success(mergedItems.size)
                }
            },
            onFailure = { err ->
                val safeReason = CredentialRedactor.redact(
                    raw = err.message,
                    sensitiveValues = listOfNotNull(
                        source.username.takeIf { it.isNotBlank() },
                        source.password.takeIf { it.isNotBlank() }
                    )
                ).ifBlank { "Falha de rede • Cache preservado" }
                val existingCount = dao.countCachedMedia(sourceId)
                dao.updateSourceSyncMeta(
                    sourceId = sourceId,
                    syncMs = source.lastSyncMs,
                    itemCount = existingCount,
                    status = safeReason
                )
                Result.failure(IllegalStateException(safeReason))
            }
        )
    }

    override suspend fun loadSeriesEpisodes(
        sourceId: String,
        mediaId: String
    ): Result<List<Season>> = withContext(Dispatchers.IO) {
        val cached = dao.getCachedMediaById(sourceId, mediaId)
            ?: return@withContext Result.failure(IllegalArgumentException("Série não encontrada no cache."))
        val existingSeasons = decodeSeasons(cached.seasonsJson)
        if (existingSeasons.isNotEmpty()) {
            return@withContext Result.success(existingSeasons)
        }
        val seriesId = cached.xtreamSeriesId
            ?: return@withContext Result.success(emptyList())
        val source = dao.getSourceById(sourceId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Fonte não encontrada."))

        val result = remoteFetcher.fetchXtreamSeriesSeasons(
            source = source,
            seriesId = seriesId,
            seriesTitle = cached.title,
            fallbackSynopsis = cached.synopsis
        )
        result.onSuccess { seasons ->
            if (seasons.isNotEmpty()) {
                dao.updateMediaSeasons(
                    sourceId = sourceId,
                    mediaId = mediaId,
                    seasonsJson = encodeSeasons(seasons),
                    tagline = "${seasons.size} Temporada(s)"
                )
            }
        }
        result
    }
}

/**
 * Lightweight in-memory implementation used for fast JVM unit tests & Robolectric UI tests.
 */
class InMemoryCatalogRepository(
    initialItems: List<MediaItem> = DemoCatalogData.initialItems()
) : CatalogRepository {

    private val profiles = MutableStateFlow(
        listOf(UserProfile(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L, false))
    )
    private val sources = MutableStateFlow(
        listOf(
            IptvSource(
                id = DefaultIds.DEMO_SOURCE_ID,
                name = "Demonstração CineLume",
                type = SourceType.DEMO,
                lastSyncItemCount = initialItems.size,
                lastSyncStatus = "Demonstração ativa"
            )
        )
    )
    private val catalogBySource = MutableStateFlow(mapOf(DefaultIds.DEMO_SOURCE_ID to initialItems))
    private val favoritesByProfile = MutableStateFlow(
        mapOf(
            DefaultIds.DEFAULT_PROFILE_ID to initialItems.filter { it.isInMyList }.map { it.id }.toSet()
        )
    )
    private val progressByProfile = MutableStateFlow(
        mapOf(
            DefaultIds.DEFAULT_PROFILE_ID to buildMap<String, Pair<Long, Long>> {
                initialItems.forEach { item ->
                    if (item.mediaType == MediaType.MOVIE && item.playbackPositionMs > 0L) {
                        put("${item.id}:", item.playbackPositionMs to item.totalDurationMs)
                    } else if (item.mediaType == MediaType.SERIES) {
                        item.seasons.flatMap { it.episodes }.filter { it.progressMs > 0L }.forEach { ep ->
                            put("${item.id}:${ep.id}", ep.progressMs to ep.totalDurationMs)
                        }
                    }
                }
            }
        )
    )
    private val epgBySource = MutableStateFlow(
        mapOf(DefaultIds.DEMO_SOURCE_ID to XmltvParser.generateDemoEpg())
    )
    private val historyByProfile = MutableStateFlow<Map<String, List<WatchHistoryEntry>>>(emptyMap())

    override suspend fun ensureSeeded() = Unit

    override fun observeProfiles(): Flow<List<UserProfile>> = profiles
    override fun observeSources(): Flow<List<IptvSource>> = sources

    override fun observeCatalog(sourceId: String, profileId: String): Flow<List<MediaItem>> =
        combine(catalogBySource, favoritesByProfile, progressByProfile) { catalogs, favsMap, progMap ->
            val base = catalogs[sourceId].orEmpty()
            val favs = favsMap[profileId].orEmpty()
            val progs = progMap[profileId].orEmpty()
            base.map { item ->
                val movieProg = progs["${item.id}:"]
                val updatedSeasons = item.seasons.map { s ->
                    s.copy(
                        episodes = s.episodes.map { ep ->
                            val epProg = progs["${item.id}:${ep.id}"]
                            if (epProg != null) {
                                ep.copy(progressMs = epProg.first, totalDurationMs = epProg.second)
                            } else {
                                ep.copy(progressMs = 0L)
                            }
                        }
                    )
                }
                item.copy(
                    isInMyList = item.id in favs,
                    playbackPositionMs = movieProg?.first ?: 0L,
                    totalDurationMs = movieProg?.second ?: item.totalDurationMs,
                    seasons = updatedSeasons
                )
            }
        }

    override fun observeEpg(sourceId: String): Flow<List<EpgProgram>> =
        epgBySource.map { it[sourceId].orEmpty() }

    override fun observeHistory(profileId: String): Flow<List<WatchHistoryEntry>> =
        historyByProfile.map { it[profileId].orEmpty() }

    override suspend fun getCatalogPage(
        sourceId: String,
        profileId: String,
        limit: Int,
        offset: Int
    ): List<MediaItem> = catalogBySource.value[sourceId]
        .orEmpty()
        .drop(offset.coerceAtLeast(0))
        .take(limit.coerceAtLeast(1))

    override suspend fun toggleMyList(profileId: String, mediaId: String) {
        favoritesByProfile.update { map ->
            val current = map[profileId].orEmpty()
            val updated = if (mediaId in current) current - mediaId else current + mediaId
            map + (profileId to updated)
        }
    }

    override suspend fun updatePlaybackProgress(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    ) {
        progressByProfile.update { map ->
            val current = map[profileId].orEmpty()
            val key = "$mediaId:${episodeId.orEmpty()}"
            map + (profileId to (current + (key to (positionMs to durationMs))))
        }
    }

    override suspend fun recordWatchHistory(
        profileId: String,
        mediaId: String,
        episodeId: String?,
        title: String,
        subtitle: String,
        mediaType: MediaType
    ) {
        historyByProfile.update { map ->
            val existing = map[profileId].orEmpty()
                .filterNot { it.mediaId == mediaId && it.episodeId == episodeId }
            val entry = WatchHistoryEntry(
                id = System.nanoTime(),
                profileId = profileId,
                mediaId = mediaId,
                episodeId = episodeId,
                title = title,
                subtitle = subtitle,
                mediaType = mediaType,
                watchedAtMs = System.currentTimeMillis()
            )
            map + (profileId to (listOf(entry) + existing).take(60))
        }
    }

    override suspend fun clearWatchHistory(profileId: String) {
        historyByProfile.update { it + (profileId to emptyList()) }
    }

    override suspend fun createProfile(
        name: String,
        avatarColorArgb: Long,
        isKids: Boolean
    ): UserProfile {
        val created = UserProfile("profile_${UUID.randomUUID().toString().take(8)}", name.trim(), avatarColorArgb, isKids)
        profiles.update { it + created }
        return created
    }

    override suspend fun deleteProfile(profileId: String) {
        if (profileId == DefaultIds.DEFAULT_PROFILE_ID) return
        profiles.update { list -> list.filterNot { it.id == profileId } }
    }

    override suspend fun addM3uSource(
        name: String,
        m3uUrl: String,
        inlineM3u: String,
        epgUrl: String
    ): IptvSource {
        val created = IptvSource(
            id = "src_m3u_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            type = SourceType.M3U,
            serverUrl = m3uUrl.trim(),
            inlineM3u = inlineM3u.trim(),
            epgUrl = epgUrl.trim()
        )
        sources.update { it + created }
        return created
    }

    override suspend fun addXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        epgUrl: String
    ): IptvSource {
        val created = IptvSource(
            id = "src_xt_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            type = SourceType.XTREAM,
            serverUrl = serverUrl.trim(),
            username = username.trim(),
            password = password,
            epgUrl = epgUrl.trim()
        )
        sources.update { it + created }
        return created
    }

    override suspend fun deleteSource(sourceId: String) {
        if (sourceId == DefaultIds.DEMO_SOURCE_ID) return
        sources.update { list -> list.filterNot { it.id == sourceId } }
    }

    override suspend fun updateSourceAutoSync(sourceId: String, enabled: Boolean, intervalHours: Int) {
        sources.update { list ->
            list.map { src ->
                if (src.id == sourceId) src.copy(autoSyncEnabled = enabled, syncIntervalHours = intervalHours)
                else src
            }
        }
    }

    override suspend fun syncSource(sourceId: String): Result<Int> {
        val items = catalogBySource.value[sourceId].orEmpty()
        return Result.success(items.size)
    }

    override suspend fun loadSeriesEpisodes(sourceId: String, mediaId: String): Result<List<Season>> {
        val seasons = catalogBySource.value[sourceId].orEmpty()
            .find { it.id == mediaId }
            ?.seasons
            .orEmpty()
        return Result.success(seasons)
    }

    // Helper for stage 1 compatibility checks
    fun getNextEpisode(items: List<MediaItem>, mediaId: String, currentEpisodeId: String?): Episode? {
        val item = items.find { it.id == mediaId } ?: return null
        val flattened = item.seasons.flatMap { it.episodes }
        val idx = flattened.indexOfFirst { it.id == currentEpisodeId }
        return if (idx >= 0 && idx + 1 < flattened.size) flattened[idx + 1] else null
    }
}
