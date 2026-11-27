package com.cinelume.iptv.data.tmdb

import com.cinelume.iptv.data.NetworkConnectivityChecker
import com.cinelume.iptv.data.local.CineLumeDao
import com.cinelume.iptv.data.local.TmdbSeasonEpisodesEntity
import com.cinelume.iptv.data.local.decodeTmdbEpisodes
import com.cinelume.iptv.data.local.encodeTmdbEpisodes
import com.cinelume.iptv.data.local.toDomain
import com.cinelume.iptv.data.local.toEntity
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.TmdbCacheStats
import com.cinelume.iptv.domain.model.TmdbConnectionDiagnostic
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbEpisodeMetadata
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

interface TmdbRepository {
    fun observeEnrichments(): Flow<Map<String, TmdbEnrichment>>
    fun observeSeasonEpisodes(tmdbId: Int, languageTag: String): Flow<Map<Int, List<TmdbEpisodeMetadata>>>
    val cacheStats: Flow<TmdbCacheStats>
    suspend fun enrichItemIfNeeded(item: MediaItem, forceRefresh: Boolean = false): TmdbEnrichment?
    suspend fun enrichCatalogProgressively(
        items: List<MediaItem>,
        maxItems: Int = 24,
        forceRefresh: Boolean = false
    )
    suspend fun enrichSeriesSeasonIfNeeded(
        tmdbId: Int,
        seasonNumber: Int,
        forceRefresh: Boolean = false
    ): List<TmdbEpisodeMetadata>
    suspend fun testConnection(): TmdbConnectionDiagnostic
    suspend fun clearTmdbCacheOnly()
    fun cancelOngoingEnrichment()
}

object NoOpTmdbRepository : TmdbRepository {
    override fun observeEnrichments(): Flow<Map<String, TmdbEnrichment>> = flowOf(emptyMap())
    override fun observeSeasonEpisodes(
        tmdbId: Int,
        languageTag: String
    ): Flow<Map<Int, List<TmdbEpisodeMetadata>>> = flowOf(emptyMap())

    override val cacheStats: Flow<TmdbCacheStats> = flowOf(TmdbCacheStats())
    override suspend fun enrichItemIfNeeded(item: MediaItem, forceRefresh: Boolean): TmdbEnrichment? = null
    override suspend fun enrichCatalogProgressively(items: List<MediaItem>, maxItems: Int, forceRefresh: Boolean) = Unit
    override suspend fun enrichSeriesSeasonIfNeeded(
        tmdbId: Int,
        seasonNumber: Int,
        forceRefresh: Boolean
    ): List<TmdbEpisodeMetadata> = emptyList()

    override suspend fun testConnection(): TmdbConnectionDiagnostic = TmdbConnectionDiagnostic(
        isConfigured = false,
        isSuccess = false,
        message = "Integração TMDB inativa"
    )

    override suspend fun clearTmdbCacheOnly() = Unit
    override fun cancelOngoingEnrichment() = Unit
}

class RoomTmdbRepository(
    private val dao: CineLumeDao,
    private val settingsRepository: TmdbSettingsRepository,
    private val networkGateway: TmdbNetworkGateway = OkHttpTmdbNetworkGateway(),
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    maxConcurrency: Int = 3
) : TmdbRepository {

    private val requestSemaphore = Semaphore(maxConcurrency.coerceIn(1, 6))
    private val inFlightItems = ConcurrentHashMap<String, CompletableDeferred<TmdbEnrichment?>>()
    private val inFlightSeasons = ConcurrentHashMap<String, CompletableDeferred<List<TmdbEpisodeMetadata>>>()
    private val rateLimitedUntilFlow = MutableStateFlow(0L)

    @Volatile
    private var activeBatchJob: Job? = null

    override fun observeEnrichments(): Flow<Map<String, TmdbEnrichment>> =
        dao.observeAllTmdbMetadata()
            .map { entities ->
                entities
                    .filter { !it.isMiss && it.tmdbId > 0 }
                    .associate { it.cacheKey to it.toDomain() }
            }
            .flowOn(ioDispatcher)

    override fun observeSeasonEpisodes(
        tmdbId: Int,
        languageTag: String
    ): Flow<Map<Int, List<TmdbEpisodeMetadata>>> =
        dao.observeTmdbSeasonEpisodes(tmdbId, languageTag)
            .map { rows ->
                rows.associate { it.seasonNumber to decodeTmdbEpisodes(it.episodesJson) }
            }
            .flowOn(ioDispatcher)

    override val cacheStats: Flow<TmdbCacheStats> = combine(
        dao.observeAllTmdbMetadata(),
        rateLimitedUntilFlow
    ) { allMeta, rateLimitUntil ->
        TmdbCacheStats(
            totalCachedEntries = allMeta.size,
            enrichedEntries = allMeta.count { !it.isMiss && it.tmdbId > 0 },
            cachedSeasonEpisodes = dao.countTmdbSeasonEpisodes(),
            rateLimitedUntilMs = rateLimitUntil
        )
    }.flowOn(ioDispatcher)

    override suspend fun enrichItemIfNeeded(
        item: MediaItem,
        forceRefresh: Boolean
    ): TmdbEnrichment? = withContext(ioDispatcher) {
        if (item.mediaType == MediaType.LIVE_CHANNEL) return@withContext null

        val settings = settingsRepository.settings.first()
        if (!settings.tmdbEnabled) return@withContext null

        val query = TitleNormalizer.normalize(
            rawTitle = item.title,
            mediaType = item.mediaType,
            fallbackYear = item.year.takeIf { it > 1900 }
        )

        val now = clockMs()
        val cached = dao.getTmdbMetadata(query.cacheKey)
        if (!forceRefresh && cached != null) {
            val ageMs = now - cached.fetchedAtMs
            val isFresh = if (cached.isMiss) {
                ageMs < MISS_TTL_MS
            } else {
                ageMs < HIT_TTL_MS && cached.languageTag == settings.preferredLanguage
            }
            if (isFresh) {
                return@withContext if (cached.isMiss) null else cached.toDomain()
            }
        }

        val credential = settingsRepository.getActiveCredential().trim()
        if (credential.isEmpty() || !connectivityChecker.isOnline()) {
            return@withContext cached?.takeIf { !it.isMiss }?.toDomain()
        }

        if (now < rateLimitedUntilFlow.value) {
            return@withContext cached?.takeIf { !it.isMiss }?.toDomain()
        }

        val existingDeferred = inFlightItems[query.cacheKey]
        if (existingDeferred != null) {
            return@withContext existingDeferred.await()
        }

        val newDeferred = CompletableDeferred<TmdbEnrichment?>()
        val winner = inFlightItems.putIfAbsent(query.cacheKey, newDeferred)
        if (winner != null) {
            return@withContext winner.await()
        }

        try {
            val result = requestSemaphore.withPermit {
                // Requests already waiting for a slot must also honor a later HTTP 429.
                if (clockMs() < rateLimitedUntilFlow.value) return@withPermit cached?.takeIf { !it.isMiss }?.toDomain()
                fetchAndPersistEnrichment(
                    query = query,
                    credential = credential,
                    preferredLanguage = settings.preferredLanguage,
                    imageQuality = settings.imageQuality,
                    fallbackCached = cached?.takeIf { !it.isMiss }?.toDomain()
                )
            }
            newDeferred.complete(result)
            result
        } catch (cancelled: CancellationException) {
            // A waiting consumer can retry rather than inherit a cancelled owner's job.
            newDeferred.complete(cached?.takeIf { !it.isMiss }?.toDomain())
            throw cancelled
        } catch (t: Throwable) {
            newDeferred.complete(cached?.takeIf { !it.isMiss }?.toDomain())
            cached?.takeIf { !it.isMiss }?.toDomain()
        } finally {
            inFlightItems.remove(query.cacheKey, newDeferred)
        }
    }

    override suspend fun enrichCatalogProgressively(
        items: List<MediaItem>,
        maxItems: Int,
        forceRefresh: Boolean
    ) {
        val settings = settingsRepository.settings.first()
        if (!settings.tmdbEnabled) return
        val credential = settingsRepository.getActiveCredential().trim()
        if (credential.isEmpty() || !connectivityChecker.isOnline()) return

        coroutineScope {
            val batchJob = launch(ioDispatcher) {
                val eligible = items
                    .asSequence()
                    .filter { it.mediaType != MediaType.LIVE_CHANNEL }
                    .take(maxItems)
                    .toList()

                for (item in eligible) {
                    if (clockMs() < rateLimitedUntilFlow.value) break
                    launch {
                        enrichItemIfNeeded(item, forceRefresh = forceRefresh)
                    }
                }
            }
            activeBatchJob?.cancel()
            activeBatchJob = batchJob
            batchJob.join()
        }
    }

    override suspend fun enrichSeriesSeasonIfNeeded(
        tmdbId: Int,
        seasonNumber: Int,
        forceRefresh: Boolean
    ): List<TmdbEpisodeMetadata> = withContext(ioDispatcher) {
        if (tmdbId <= 0 || seasonNumber < 0) return@withContext emptyList()
        val settings = settingsRepository.settings.first()
        if (!settings.tmdbEnabled) return@withContext emptyList()

        val seasonKey = "${tmdbId}_S${seasonNumber}_${settings.preferredLanguage}"
        val now = clockMs()
        val cached = dao.getTmdbSeasonEpisodes(seasonKey)
        if (!forceRefresh && cached != null && (now - cached.fetchedAtMs) < HIT_TTL_MS) {
            return@withContext decodeTmdbEpisodes(cached.episodesJson)
        }

        val credential = settingsRepository.getActiveCredential().trim()
        if (credential.isEmpty() || !connectivityChecker.isOnline() || now < rateLimitedUntilFlow.value) {
            return@withContext cached?.let { decodeTmdbEpisodes(it.episodesJson) }.orEmpty()
        }

        val existing = inFlightSeasons[seasonKey]
        if (existing != null) return@withContext existing.await()

        val newDeferred = CompletableDeferred<List<TmdbEpisodeMetadata>>()
        val winner = inFlightSeasons.putIfAbsent(seasonKey, newDeferred)
        if (winner != null) return@withContext winner.await()

        try {
            val outcome = requestSemaphore.withPermit {
                if (clockMs() < rateLimitedUntilFlow.value) return@withPermit TmdbApiOutcome.NetworkFailure("TMDB temporariamente limitado")
                networkGateway.fetchSeasonEpisodes(
                    credential = credential,
                    tmdbId = tmdbId,
                    seasonNumber = seasonNumber,
                    preferredLanguage = settings.preferredLanguage,
                    imageQuality = settings.imageQuality
                )
            }
            val episodes = when (outcome) {
                is TmdbApiOutcome.Success -> {
                    dao.upsertTmdbSeasonEpisodes(
                        TmdbSeasonEpisodesEntity(
                            seasonCacheKey = seasonKey,
                            tmdbId = tmdbId,
                            seasonNumber = seasonNumber,
                            languageTag = settings.preferredLanguage,
                            episodesJson = encodeTmdbEpisodes(outcome.data),
                            fetchedAtMs = clockMs()
                        )
                    )
                    outcome.data
                }
                is TmdbApiOutcome.RateLimited -> {
                    rateLimitedUntilFlow.value = clockMs() + (outcome.retryAfterSeconds * 1_000L)
                    cached?.let { decodeTmdbEpisodes(it.episodesJson) }.orEmpty()
                }
                else -> cached?.let { decodeTmdbEpisodes(it.episodesJson) }.orEmpty()
            }
            newDeferred.complete(episodes)
            episodes
        } catch (cancelled: CancellationException) {
            newDeferred.complete(cached?.let { decodeTmdbEpisodes(it.episodesJson) }.orEmpty())
            throw cancelled
        } catch (_: Throwable) {
            val fallback = cached?.let { decodeTmdbEpisodes(it.episodesJson) }.orEmpty()
            newDeferred.complete(fallback)
            fallback
        } finally {
            inFlightSeasons.remove(seasonKey, newDeferred)
        }
    }

    override suspend fun testConnection(): TmdbConnectionDiagnostic = withContext(ioDispatcher) {
        val cred = settingsRepository.getActiveCredential().trim()
        if (cred.isEmpty()) {
            return@withContext TmdbConnectionDiagnostic(
                isConfigured = false,
                isSuccess = false,
                statusCode = null,
                message = "Informe uma API Key v3 ou Token Bearer v4 do TMDB.",
                checkedAtMs = clockMs()
            )
        }
        if (!connectivityChecker.isOnline()) {
            return@withContext TmdbConnectionDiagnostic(
                isConfigured = true,
                isSuccess = false,
                statusCode = null,
                message = "Sem conexão com a internet no momento.",
                checkedAtMs = clockMs()
            )
        }
        val outcome = networkGateway.getConfiguration(cred)
        if (outcome is TmdbApiOutcome.RateLimited) {
            rateLimitedUntilFlow.value = clockMs() + (outcome.retryAfterSeconds * 1_000L)
        }
        OkHttpTmdbNetworkGateway.buildDiagnosticFromOutcome(
            isConfigured = true,
            outcome = outcome,
            nowMs = clockMs()
        )
    }

    override suspend fun clearTmdbCacheOnly() = withContext(ioDispatcher) {
        cancelOngoingEnrichment()
        dao.clearOnlyTmdbCache()
    }

    override fun cancelOngoingEnrichment() {
        activeBatchJob?.cancel()
        activeBatchJob = null
    }

    private suspend fun fetchAndPersistEnrichment(
        query: NormalizedMediaQuery,
        credential: String,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality,
        fallbackCached: TmdbEnrichment?
    ): TmdbEnrichment? {
        val resolvedId = resolveTmdbId(query, credential, preferredLanguage)
            ?: return fallbackCached

        if (resolvedId <= 0) {
            // Cache negative miss briefly to prevent repetitive failed lookups, while preserving any prior valid hit
            if (fallbackCached == null) {
                dao.upsertTmdbMetadata(
                    TmdbEnrichment(
                        cacheKey = query.cacheKey,
                        tmdbId = 0,
                        mediaType = query.mediaType,
                        fetchedAtMs = clockMs(),
                        isMiss = true
                    ).toEntity(preferredLanguage)
                )
            }
            return fallbackCached
        }

        return when (
            val detailsOutcome = networkGateway.fetchDetails(
                credential = credential,
                tmdbId = resolvedId,
                mediaType = query.mediaType,
                preferredLanguage = preferredLanguage,
                imageQuality = imageQuality,
                cacheKey = query.cacheKey
            )
        ) {
            is TmdbApiOutcome.Success -> {
                val enriched = detailsOutcome.data.copy(fetchedAtMs = clockMs(), isMiss = false)
                dao.upsertTmdbMetadata(enriched.toEntity(preferredLanguage))
                enriched
            }
            is TmdbApiOutcome.RateLimited -> {
                rateLimitedUntilFlow.value = clockMs() + (detailsOutcome.retryAfterSeconds * 1_000L)
                fallbackCached
            }
            is TmdbApiOutcome.NotFound -> {
                if (fallbackCached == null) {
                    dao.upsertTmdbMetadata(
                        TmdbEnrichment(
                            cacheKey = query.cacheKey,
                            tmdbId = 0,
                            mediaType = query.mediaType,
                            fetchedAtMs = clockMs(),
                            isMiss = true
                        ).toEntity(preferredLanguage)
                    )
                }
                fallbackCached
            }
            is TmdbApiOutcome.AuthError,
            is TmdbApiOutcome.NetworkFailure -> fallbackCached
        }
    }

    /**
     * Returns >0 when matched, 0 when definitively not found, null when transient network/rate-limit failure occurred.
     */
    private suspend fun resolveTmdbId(
        query: NormalizedMediaQuery,
        credential: String,
        preferredLanguage: String
    ): Int? {
        if (query.embeddedTmdbId != null && query.embeddedTmdbId > 0) {
            return query.embeddedTmdbId
        }
        if (!query.embeddedImdbId.isNullOrBlank()) {
            when (val found = networkGateway.findByImdbId(credential, query.embeddedImdbId, query.mediaType, preferredLanguage)) {
                is TmdbApiOutcome.Success -> if (found.data != null) return found.data
                is TmdbApiOutcome.RateLimited -> {
                    rateLimitedUntilFlow.value = clockMs() + (found.retryAfterSeconds * 1_000L)
                    return null
                }
                is TmdbApiOutcome.AuthError,
                is TmdbApiOutcome.NetworkFailure -> return null
                TmdbApiOutcome.NotFound -> Unit
            }
        }

        val candidates = mutableListOf<TmdbSearchCandidate>()
        when (
            val primarySearch = networkGateway.searchCatalog(
                credential = credential,
                query = query.cleanTitle,
                mediaType = query.mediaType,
                year = query.year,
                language = preferredLanguage
            )
        ) {
            is TmdbApiOutcome.Success -> candidates.addAll(primarySearch.data)
            is TmdbApiOutcome.RateLimited -> {
                rateLimitedUntilFlow.value = clockMs() + (primarySearch.retryAfterSeconds * 1_000L)
                return null
            }
            is TmdbApiOutcome.AuthError,
            is TmdbApiOutcome.NetworkFailure -> return null
            TmdbApiOutcome.NotFound -> Unit
        }

        // Retry without year filter if year-constrained search returned nothing
        if (candidates.isEmpty() && query.year != null) {
            when (
                val broadSearch = networkGateway.searchCatalog(
                    credential = credential,
                    query = query.cleanTitle,
                    mediaType = query.mediaType,
                    year = null,
                    language = preferredLanguage
                )
            ) {
                is TmdbApiOutcome.Success -> candidates.addAll(broadSearch.data)
                is TmdbApiOutcome.RateLimited -> {
                    rateLimitedUntilFlow.value = clockMs() + (broadSearch.retryAfterSeconds * 1_000L)
                    return null
                }
                is TmdbApiOutcome.AuthError,
                is TmdbApiOutcome.NetworkFailure -> return null
                TmdbApiOutcome.NotFound -> Unit
            }
        }

        // ASCII fallback query if cleanTitle had special punctuation or accents that yielded 0 hits
        if (candidates.isEmpty() &&
            query.fallbackAsciiTitle.isNotBlank() &&
            !query.fallbackAsciiTitle.equals(query.cleanTitle, ignoreCase = true)
        ) {
            when (
                val asciiSearch = networkGateway.searchCatalog(
                    credential = credential,
                    query = query.fallbackAsciiTitle,
                    mediaType = query.mediaType,
                    year = query.year,
                    language = preferredLanguage
                )
            ) {
                is TmdbApiOutcome.Success -> candidates.addAll(asciiSearch.data)
                is TmdbApiOutcome.RateLimited -> {
                    rateLimitedUntilFlow.value = clockMs() + (asciiSearch.retryAfterSeconds * 1_000L)
                    return null
                }
                is TmdbApiOutcome.AuthError,
                is TmdbApiOutcome.NetworkFailure -> return null
                TmdbApiOutcome.NotFound -> Unit
            }
        }

        val best = TitleNormalizer.selectBestCandidate(query, candidates)
        return best?.tmdbId ?: 0
    }

    companion object {
        const val HIT_TTL_MS = 7L * 24L * 3_600_000L
        const val MISS_TTL_MS = 6L * 3_600_000L

        fun mergeEnrichment(
            item: MediaItem,
            enrichment: TmdbEnrichment?,
            settings: TmdbSettings,
            seasonEpisodes: Map<Int, List<TmdbEpisodeMetadata>> = emptyMap()
        ): MediaItem {
            if (!settings.tmdbEnabled || enrichment == null || enrichment.isMiss || item.mediaType == MediaType.LIVE_CHANNEL) {
                return item
            }

            val updatedSeasons = if (item.mediaType == MediaType.SERIES && seasonEpisodes.isNotEmpty()) {
                item.seasons.map { season ->
                    val epMap = seasonEpisodes[season.number]?.associateBy { it.episodeNumber }.orEmpty()
                    if (epMap.isEmpty()) season
                    else season.copy(
                        episodes = season.episodes.map { ep ->
                            val meta = epMap[ep.episodeNumber]
                            if (meta == null) ep
                            else ep.copy(
                                title = meta.title?.takeIf { it.isNotBlank() } ?: ep.title,
                                synopsis = meta.synopsis?.takeIf { it.isNotBlank() } ?: ep.synopsis,
                                stillUrl = meta.stillUrl ?: ep.stillUrl,
                                durationMinutes = meta.runtimeMinutes ?: ep.durationMinutes,
                                totalDurationMs = if (meta.runtimeMinutes != null && ep.totalDurationMs <= 0L) {
                                    meta.runtimeMinutes * 60_000L
                                } else {
                                    ep.totalDurationMs
                                }
                            )
                        }
                    )
                }
            } else {
                item.seasons
            }

            val formattedVote = enrichment.voteAverage?.let { String.format(Locale.US, "%.1f", it) }
            val mergedGenres = com.cinelume.iptv.domain.model.CatalogLabels.categories(item.genres + enrichment.genres)

            return item.copy(
                // Original IPTV item.title, variants, and streamUrls are strictly preserved!
                localizedTitle = enrichment.localizedTitle ?: item.localizedTitle,
                originalTitle = enrichment.originalTitle ?: item.originalTitle,
                tagline = enrichment.tagline?.takeIf { it.isNotBlank() } ?: item.tagline,
                synopsis = enrichment.synopsis?.takeIf { it.isNotBlank() } ?: item.synopsis,
                year = enrichment.year?.takeIf { it > 1900 } ?: item.year,
                durationMinutes = enrichment.runtimeMinutes?.takeIf { it > 0 } ?: item.durationMinutes,
                maturityRating = enrichment.maturityRating?.takeIf { it.isNotBlank() } ?: item.maturityRating,
                genres = mergedGenres,
                posterUrl = enrichment.posterUrl ?: item.posterUrl,
                backdropUrl = enrichment.backdropUrl ?: item.backdropUrl,
                logoUrl = if (settings.logosEnabled) enrichment.logoUrl else null,
                rating = formattedVote ?: item.rating,
                tmdbId = enrichment.tmdbId,
                voteAverage = enrichment.voteAverage,
                popularityScore = enrichment.popularity,
                releaseDateIso = enrichment.releaseDateIso,
                directors = if (settings.castEnabled) enrichment.directors else emptyList(),
                cast = if (settings.castEnabled) enrichment.cast else emptyList(),
                trailers = if (settings.trailersEnabled) enrichment.trailers else emptyList(),
                recommendedTmdbIds = enrichment.recommendedTmdbIds,
                similarTmdbIds = enrichment.similarTmdbIds,
                seasons = updatedSeasons,
                isTmdbEnriched = true
            )
        }
    }
}
