package com.cinelume.iptv.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cinelume.iptv.data.AuthorizedDemoStreams
import com.cinelume.iptv.data.CatalogRepository
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.DisplayPreferencesRepository
import com.cinelume.iptv.data.NetworkConnectivityChecker
import com.cinelume.iptv.data.StartupMetrics
import com.cinelume.iptv.data.tmdb.InMemoryTmdbSettingsRepository
import com.cinelume.iptv.data.tmdb.NoOpTmdbRepository
import com.cinelume.iptv.data.tmdb.RoomTmdbRepository
import com.cinelume.iptv.data.tmdb.TitleNormalizer
import com.cinelume.iptv.data.tmdb.TmdbCredentialPolicy
import com.cinelume.iptv.data.tmdb.TmdbRepository
import com.cinelume.iptv.data.tmdb.TmdbSettingsRepository
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.CatalogLabels
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.ChannelEpgRow
import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.FocusAnchor
import com.cinelume.iptv.domain.model.GenreCatalogSection
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.SectionPreference
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
import com.cinelume.iptv.domain.model.TmdbCacheStats
import com.cinelume.iptv.domain.model.TmdbConnectionDiagnostic
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbEpisodeMetadata
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbSettings
import com.cinelume.iptv.domain.model.UserProfile
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CineLumeUiState(
    val isCacheInitializing: Boolean = true,
    val isOfflineMode: Boolean = false,
    val hasCompletedOnboarding: Boolean = true,
    val activeProfile: UserProfile = UserProfile(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L),
    val profiles: List<UserProfile> = emptyList(),
    val activeSource: IptvSource? = null,
    val sources: List<IptvSource> = emptyList(),
    val syncBanner: SyncBannerState = SyncBannerState.Idle,
    val allItems: List<MediaItem> = emptyList(),
    val sections: List<CatalogSection> = emptyList(),
    val genreSections: List<GenreCatalogSection> = emptyList(),
    val epgRows: List<ChannelEpgRow> = emptyList(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val heroItem: MediaItem? = null,
    val lastFocusAnchor: FocusAnchor? = null,
    val focusRestoreToken: Int = 0,
    val postersOnlyMode: Boolean = false,
    val heroVideoPreviewEnabled: Boolean = false,
    val sectionPreferences: List<SectionPreference> = emptyList(),
    val searchQuery: String = "",
    val mobileFilter: MobileCatalogFilter = MobileCatalogFilter.ALL,
    val selectedCategory: String? = null,
    val availableCategories: List<String> = emptyList(),
    val searchResults: List<MediaItem> = emptyList(),
    val loadingSeriesIds: Set<String> = emptySet(),
    val seriesEpisodeErrors: Map<String, String> = emptyMap(),
    val isCustomizeDialogOpen: Boolean = false,
    val backStack: List<CineLumeDestination> = listOf(CineLumeDestination.Home),
    val tmdbSettings: TmdbSettings = TmdbSettings(tmdbEnabled = false),
    val tmdbCacheStats: TmdbCacheStats = TmdbCacheStats(),
    val tmdbDiagnostic: TmdbConnectionDiagnostic? = null,
    val isTmdbSyncing: Boolean = false,
    val isTmdbTestingConnection: Boolean = false,
    val tmdbStatusMessage: String? = null,
    val activeDetailsSeasonEpisodes: Map<Int, List<TmdbEpisodeMetadata>> = emptyMap()
) {
    val currentDestination: CineLumeDestination
        get() = backStack.lastOrNull() ?: CineLumeDestination.Home

    val isSearching: Boolean
        get() = searchQuery.isNotBlank()
}

private data class TransientUiState(
    val heroMediaId: String? = null,
    val lastFocusAnchor: FocusAnchor? = null,
    val focusRestoreToken: Int = 0,
    val searchQuery: String = "",
    val mobileFilter: MobileCatalogFilter = MobileCatalogFilter.ALL,
    val selectedCategory: String? = null,
    val sectionPageLimits: Map<CatalogSectionId, Int> = emptyMap(),
    val loadingSeriesIds: Set<String> = emptySet(),
    val seriesEpisodeErrors: Map<String, String> = emptyMap(),
    val isCustomizeDialogOpen: Boolean = false,
    val syncBanner: SyncBannerState = SyncBannerState.Idle,
    val isOfflineMode: Boolean = false,
    val backStack: List<CineLumeDestination> = listOf(CineLumeDestination.Home),
    val tmdbDiagnostic: TmdbConnectionDiagnostic? = null,
    val isTmdbSyncing: Boolean = false,
    val isTmdbTestingConnection: Boolean = false,
    val tmdbStatusMessage: String? = null
)

private data class RepoSnapshot(
    val items: List<MediaItem>,
    val epg: List<EpgProgram>,
    val history: List<WatchHistoryEntry>,
    val profiles: List<UserProfile>,
    val sources: List<IptvSource>
)

private data class TmdbSnapshot(
    val enrichments: Map<String, TmdbEnrichment> = emptyMap(),
    val settings: TmdbSettings = TmdbSettings(tmdbEnabled = false),
    val cacheStats: TmdbCacheStats = TmdbCacheStats(),
    val activeDetailsSeasonEpisodes: Map<Int, List<TmdbEpisodeMetadata>> = emptyMap(),
    val detailsMediaId: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class CineLumeViewModel(
    private val catalogRepository: CatalogRepository,
    private val displayPreferencesRepository: DisplayPreferencesRepository,
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val tmdbRepository: TmdbRepository = NoOpTmdbRepository,
    private val tmdbSettingsRepository: TmdbSettingsRepository = InMemoryTmdbSettingsRepository(
        initialSettings = TmdbSettings(tmdbEnabled = false)
    )
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientUiState())
    private var activeSyncJob: Job? = null
    private var activeTmdbJob: Job? = null
    private var focusedEnrichmentJob: Job? = null
    private var lastAutoSyncedSourceId: String? = null
    private var lastEnrichedSignature: String? = null

    private val repoSnapshotFlow = displayPreferencesRepository.preferences
        .map { it.activeSourceId to it.activeProfileId }
        .distinctUntilChanged()
        .flatMapLatest { (sourceId, profileId) ->
            combine(
                catalogRepository.observeCatalog(sourceId, profileId),
                catalogRepository.observeEpg(sourceId),
                catalogRepository.observeHistory(profileId),
                catalogRepository.observeProfiles(),
                catalogRepository.observeSources()
            ) { items, epg, history, profiles, sources ->
                RepoSnapshot(
                    items = items,
                    epg = epg,
                    history = history,
                    profiles = profiles,
                    sources = sources
                )
            }
        }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val activeDetailsKeyFlow = combine(
        transientState.map { (it.backStack.lastOrNull() as? CineLumeDestination.Details)?.mediaId }.distinctUntilChanged(),
        repoSnapshotFlow.map { snap -> snap.items },
        tmdbRepository.observeEnrichments(),
        tmdbSettingsRepository.settings.map { it.preferredLanguage }.distinctUntilChanged()
    ) { detailsMediaId, items, enrichments, lang ->
        val item = detailsMediaId?.let { id -> items.find { it.id == id } }
        val tmdbId = if (item != null && item.mediaType == MediaType.SERIES) {
            val query = TitleNormalizer.normalize(item.title, item.mediaType, item.year.takeIf { it > 1900 })
            enrichments[query.cacheKey]?.tmdbId ?: item.tmdbId
        } else null
        Triple(detailsMediaId, tmdbId, lang)
    }.distinctUntilChanged()

    private val activeDetailsSeasonEpisodesFlow = activeDetailsKeyFlow
        .flatMapLatest { (mediaId, tmdbId, lang) ->
            if (mediaId == null || tmdbId == null || tmdbId <= 0) {
                flowOf(mediaId to emptyMap())
            } else {
                tmdbRepository.observeSeasonEpisodes(tmdbId, lang)
                    .map { mediaId to it }
            }
        }

    private val tmdbSnapshotFlow = combine(
        tmdbRepository.observeEnrichments(),
        tmdbSettingsRepository.settings,
        tmdbRepository.cacheStats,
        activeDetailsSeasonEpisodesFlow
    ) { enrichments, settings, stats, (detailsMediaId, seasonEpisodes) ->
        TmdbSnapshot(
            enrichments = enrichments,
            settings = settings,
            cacheStats = stats,
            activeDetailsSeasonEpisodes = seasonEpisodes,
            detailsMediaId = detailsMediaId
        )
    }

    init {
        viewModelScope.launch {
            catalogRepository.ensureSeeded()
        }
        // Trigger non-blocking background refresh when active remote source is uninitialized or stale
        viewModelScope.launch {
            combine(
                displayPreferencesRepository.preferences.map { it.activeSourceId to it.hasCompletedOnboarding }.distinctUntilChanged(),
                catalogRepository.observeSources()
            ) { (sourceId, completedOnboarding), sources ->
                val src = sources.find { it.id == sourceId }
                Triple(sourceId, completedOnboarding, src)
            }
                .distinctUntilChanged { old, new ->
                    old.first == new.first &&
                        old.second == new.second &&
                        old.third?.lastSyncMs == new.third?.lastSyncMs &&
                        old.third?.autoSyncEnabled == new.third?.autoSyncEnabled &&
                        old.third?.syncIntervalHours == new.third?.syncIntervalHours
                }
                .collect { (sourceId, completedOnboarding, source) ->
                    if (completedOnboarding &&
                        sourceId != DefaultIds.DEMO_SOURCE_ID &&
                        source != null &&
                        source.type != SourceType.DEMO &&
                        sourceId != lastAutoSyncedSourceId
                    ) {
                        val intervalMs = source.syncIntervalHours.coerceAtLeast(1) * 3_600_000L
                        val isStale = source.lastSyncMs <= 0L ||
                            (System.currentTimeMillis() - source.lastSyncMs) >= intervalMs
                        if (source.autoSyncEnabled && isStale) {
                            lastAutoSyncedSourceId = sourceId
                            refreshSourceInBackground(sourceId)
                        }
                    }
                }
        }

        // Progressive, non-blocking TMDB metadata enrichment when enabled & credentialed
        viewModelScope.launch {
            combine(
                displayPreferencesRepository.preferences.map { it.activeSourceId to it.hasCompletedOnboarding }.distinctUntilChanged(),
                repoSnapshotFlow.map { it.items.size to (it.items.firstOrNull()?.id ?: "") }.distinctUntilChanged(),
                tmdbSettingsRepository.settings.map {
                    Triple(it.tmdbEnabled, it.hasCredential, it.preferredLanguage)
                }.distinctUntilChanged()
            ) { (sourceId, onboardingDone), (itemCount, firstId), (tmdbEnabled, hasCredential, lang) ->
                Quadruple(sourceId, onboardingDone && itemCount > 0 && tmdbEnabled && hasCredential, "$sourceId|$itemCount|$firstId|$lang", firstId)
            }
                .distinctUntilChanged()
                .collect { (_, shouldEnrich, signature, _) ->
                    if (shouldEnrich && signature != lastEnrichedSignature) {
                        lastEnrichedSignature = signature
                        triggerProgressiveTmdbEnrichment(forceRefresh = false, sourceItems = repoSnapshotFlow.replayCache.lastOrNull()?.items)
                    }
                }
        }
    }

    private data class DerivedSnapshot(
        val repo: RepoSnapshot, val prefs: DisplayPreferences, val transient: TransientUiState,
        val tmdb: TmdbSnapshot, val state: CineLumeUiState, val itemsById: Map<String, MediaItem>
    )
    private var derivedSnapshot: DerivedSnapshot? = null

    val uiState: StateFlow<CineLumeUiState> = combine(
        repoSnapshotFlow,
        displayPreferencesRepository.preferences,
        transientState,
        tmdbSnapshotFlow
    ) { repo, prefs, transient, tmdb ->
        val buildState = {
            val previous = derivedSnapshot
            if (previous != null && previous.repo === repo && previous.prefs == prefs &&
                previous.tmdb == tmdb && previous.transient.copy(
                    heroMediaId = transient.heroMediaId,
                    lastFocusAnchor = transient.lastFocusAnchor,
                    focusRestoreToken = transient.focusRestoreToken
                ) == transient) {
                val anchor = resolveFocusAnchor(previous.state.sections, transient.lastFocusAnchor)
                val hero = transient.heroMediaId?.let(previous.itemsById::get)
                    ?: anchor?.itemId?.let(previous.itemsById::get)
                    ?: previous.state.heroItem
                previous.state.copy(heroItem = hero, lastFocusAnchor = anchor,
                    focusRestoreToken = transient.focusRestoreToken)
            } else {
                StartupMetrics.markFirstCacheEmit(
                    catalogItemCount = repo.items.size,
                    favoriteCount = repo.items.count { it.isInMyList },
                    historyCount = repo.history.size
                )
                transformUiState(repo, prefs, transient, tmdb).also { result ->
                    derivedSnapshot = DerivedSnapshot(repo, prefs, transient, tmdb, result,
                        result.allItems.associateBy { it.id })
                }
            }
        }
        val shouldOffload = repo.items.size > 30 ||
            repo.epg.size > 40 ||
            (tmdb.settings.tmdbEnabled && tmdb.enrichments.isNotEmpty())
        if (shouldOffload) {
            withContext(computationDispatcher) { buildState() }
        } else {
            buildState()
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CineLumeUiState()
    )

    private fun transformUiState(
        repo: RepoSnapshot,
        prefs: DisplayPreferences,
        transient: TransientUiState,
        tmdb: TmdbSnapshot
    ): CineLumeUiState {
        val activeProfile = repo.profiles.find { it.id == prefs.activeProfileId }
            ?: repo.profiles.firstOrNull()
            ?: UserProfile(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L)

        val activeSource = repo.sources.find { it.id == prefs.activeSourceId }
            ?: repo.sources.firstOrNull()

        // Fast-path when TMDB is off or cache empty (preserves Stage 5 instant cold start)
        val mergedItemsRaw = if (!tmdb.settings.tmdbEnabled || tmdb.enrichments.isEmpty()) {
            repo.items
        } else {
            repo.items.map { item ->
                if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    item
                } else {
                    val query = TitleNormalizer.normalize(
                        rawTitle = item.title,
                        mediaType = item.mediaType,
                        fallbackYear = item.year.takeIf { it > 1900 }
                    )
                    val enrichment = tmdb.enrichments[query.cacheKey]
                    val seasonsMeta = if (item.id == tmdb.detailsMediaId) {
                        tmdb.activeDetailsSeasonEpisodes
                    } else {
                        emptyMap()
                    }
                    RoomTmdbRepository.mergeEnrichment(
                        item = item,
                        enrichment = enrichment,
                        settings = tmdb.settings,
                        seasonEpisodes = seasonsMeta
                    )
                }
            }
        }

        val mergedItems = mergedItemsRaw.map { item ->
            val labels = CatalogLabels.categories(item.genres)
            if (labels == item.genres) item else item.copy(genres = labels)
        }
        val profileFilteredItems = if (activeProfile.isKids) {
            mergedItems.filter { item ->
                item.maturityRating == "L" || item.maturityRating == "10+" || item.maturityRating == "12+"
            }.ifEmpty { mergedItems }
        } else {
            mergedItems
        }

        val availableCategories = computeAvailableCategories(profileFilteredItems, transient.mobileFilter)
        val activeCategory = transient.selectedCategory?.takeIf { cat ->
            availableCategories.any { it.equals(cat, ignoreCase = true) }
        }

        val sections = buildVisibleSections(
            items = profileFilteredItems,
            preferences = prefs,
            mobileFilter = transient.mobileFilter,
            selectedCategory = activeCategory,
            sectionLimits = transient.sectionPageLimits,
            history = repo.history
        )

        val genreSections = if (activeCategory == null) {
            buildGenreSections(
                items = profileFilteredItems,
                mobileFilter = transient.mobileFilter
            )
        } else {
            emptyList()
        }

        val defaultAnchor = resolveFocusAnchor(sections, transient.lastFocusAnchor)

        val resolvedHero = transient.heroMediaId?.let { id -> profileFilteredItems.find { it.id == id } }
            ?: defaultAnchor?.let { anchor -> profileFilteredItems.find { it.id == anchor.itemId } }
            ?: profileFilteredItems.firstOrNull { item ->
                activeCategory == null && transient.mobileFilter == MobileCatalogFilter.ALL
            }

        val trimmedQuery = transient.searchQuery.trim()
        val epgByChannel = repo.epg.groupBy { it.channelId }
        val nowMs = System.currentTimeMillis()

        val searchResults = if (trimmedQuery.isEmpty()) {
            emptyList()
        } else {
            profileFilteredItems.asSequence().filter { item ->
                val matchesFilter = when (transient.mobileFilter) {
                    MobileCatalogFilter.ALL -> true
                    MobileCatalogFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                    MobileCatalogFilter.SERIES -> item.mediaType == MediaType.SERIES
                    MobileCatalogFilter.LIVE_TV -> item.mediaType == MediaType.LIVE_CHANNEL
                }
                val matchesCategory = activeCategory == null ||
                    item.genres.any { CatalogLabels.key(it) == CatalogLabels.key(activeCategory) }
                val epgHit = item.epgChannelId?.let { chId ->
                    epgByChannel[chId]?.any {
                        it.title.contains(trimmedQuery, ignoreCase = true) ||
                            it.description.contains(trimmedQuery, ignoreCase = true)
                    }
                } == true
                matchesFilter && matchesCategory && (
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
                        item.cinemaTitle.contains(trimmedQuery, ignoreCase = true) ||
                        (item.originalTitle?.contains(trimmedQuery, ignoreCase = true) == true) ||
                        item.synopsis.contains(trimmedQuery, ignoreCase = true) ||
                        item.genres.any { it.contains(trimmedQuery, ignoreCase = true) } ||
                        (item.currentProgram?.contains(trimmedQuery, ignoreCase = true) == true) ||
                        epgHit
                    )
            }.take(120).toList()
        }

        val epgRows = profileFilteredItems
            .asSequence()
            .filter { it.mediaType == MediaType.LIVE_CHANNEL }
            .sortedBy { it.channelNumber ?: Int.MAX_VALUE }
            .map { channel ->
                val channelPrograms = channel.epgChannelId?.let { epgByChannel[it] }.orEmpty()
                val liveNow = channelPrograms.firstOrNull { it.isLiveAt(nowMs) }
                val upcoming = channelPrograms
                    .filter { it.startTimeMs >= (liveNow?.endTimeMs ?: nowMs) }
                    .take(3)
                ChannelEpgRow(
                    channel = channel,
                    currentProgram = liveNow,
                    upcomingPrograms = upcoming
                )
            }
            .toList()

        return CineLumeUiState(
            isCacheInitializing = false,
            isOfflineMode = transient.isOfflineMode,
            hasCompletedOnboarding = prefs.hasCompletedOnboarding,
            activeProfile = activeProfile,
            profiles = repo.profiles,
            activeSource = activeSource,
            sources = repo.sources,
            syncBanner = transient.syncBanner,
            allItems = profileFilteredItems,
            sections = sections,
            genreSections = genreSections,
            epgRows = epgRows,
            history = repo.history,
            heroItem = resolvedHero,
            lastFocusAnchor = defaultAnchor,
            focusRestoreToken = transient.focusRestoreToken,
            postersOnlyMode = prefs.postersOnlyMode,
            heroVideoPreviewEnabled = prefs.heroVideoPreviewEnabled,
            sectionPreferences = prefs.sections,
            searchQuery = transient.searchQuery,
            mobileFilter = transient.mobileFilter,
            selectedCategory = activeCategory,
            availableCategories = availableCategories,
            searchResults = searchResults,
            loadingSeriesIds = transient.loadingSeriesIds,
            seriesEpisodeErrors = transient.seriesEpisodeErrors,
            isCustomizeDialogOpen = transient.isCustomizeDialogOpen,
            backStack = transient.backStack,
            tmdbSettings = tmdb.settings,
            tmdbCacheStats = tmdb.cacheStats,
            tmdbDiagnostic = transient.tmdbDiagnostic,
            isTmdbSyncing = transient.isTmdbSyncing,
            isTmdbTestingConnection = transient.isTmdbTestingConnection,
            tmdbStatusMessage = transient.tmdbStatusMessage,
            activeDetailsSeasonEpisodes = tmdb.activeDetailsSeasonEpisodes
        )
    }

    private fun resolveFocusAnchor(sections: List<CatalogSection>, requested: FocusAnchor?): FocusAnchor? =
        requested?.takeIf { anchor -> sections.any { sec ->
            sec.id == anchor.sectionId && sec.items.any { it.id == anchor.itemId }
        } } ?: sections.firstOrNull()?.let { section ->
            section.items.firstOrNull()?.let { FocusAnchor(section.id, it.id, 0) }
        }

    // --- Onboarding ---

    fun exploreDemoFromOnboarding() {
        viewModelScope.launch {
            catalogRepository.ensureSeeded()
            displayPreferencesRepository.setActiveSourceId(DefaultIds.DEMO_SOURCE_ID)
            displayPreferencesRepository.setOnboardingCompleted(true)
            transientState.update {
                it.copy(
                    backStack = listOf(CineLumeDestination.Home),
                    focusRestoreToken = it.focusRestoreToken + 1
                )
            }
        }
    }

    fun openAddSourceFromOnboarding() {
        viewModelScope.launch {
            catalogRepository.ensureSeeded()
            displayPreferencesRepository.setOnboardingCompleted(true)
            transientState.update {
                it.copy(backStack = listOf(CineLumeDestination.Home, CineLumeDestination.Sources))
            }
        }
    }

    // --- Focus & Navigation ---

    fun onCardFocused(sectionId: CatalogSectionId, item: MediaItem, itemIndex: Int) {
        transientState.update { state ->
            state.copy(
                heroMediaId = item.id,
                lastFocusAnchor = FocusAnchor(
                    sectionId = sectionId,
                    itemId = item.id,
                    itemIndex = itemIndex
                )
            )
        }
        focusedEnrichmentJob?.cancel()
        if (item.mediaType != MediaType.LIVE_CHANNEL && !item.isTmdbEnriched) {
            focusedEnrichmentJob = viewModelScope.launch {
                kotlinx.coroutines.delay(350)
                tmdbRepository.enrichItemIfNeeded(item, forceRefresh = false)
            }
        }
    }

    fun openDetails(
        mediaId: String,
        sourceSectionId: CatalogSectionId? = null,
        sourceIndex: Int? = null
    ) {
        transientState.update { state ->
            val anchor = if (sourceSectionId != null && sourceIndex != null) {
                FocusAnchor(sourceSectionId, mediaId, sourceIndex)
            } else {
                state.lastFocusAnchor
            }
            state.copy(
                heroMediaId = mediaId,
                lastFocusAnchor = anchor,
                backStack = state.backStack + CineLumeDestination.Details(mediaId)
            )
        }
        loadSeriesEpisodesIfNeeded(mediaId)
        enrichItemAndInitialSeason(mediaId)
    }

    private fun enrichItemAndInitialSeason(mediaId: String) {
        val item = getMediaById(mediaId) ?: return
        if (item.mediaType == MediaType.LIVE_CHANNEL) return
        viewModelScope.launch {
            val enriched = tmdbRepository.enrichItemIfNeeded(item, forceRefresh = false)
            val resolvedTmdbId = enriched?.tmdbId ?: item.tmdbId
            if (item.mediaType == MediaType.SERIES && resolvedTmdbId != null && resolvedTmdbId > 0) {
                val targetSeason = item.activeEpisode?.seasonNumber
                    ?: item.seasons.firstOrNull()?.number
                    ?: 1
                tmdbRepository.enrichSeriesSeasonIfNeeded(resolvedTmdbId, targetSeason)
            }
        }
    }

    fun loadTmdbSeasonMetadataIfNeeded(mediaId: String, seasonNumber: Int) {
        val item = getMediaById(mediaId) ?: return
        val tmdbId = item.tmdbId ?: return
        if (item.mediaType != MediaType.SERIES || tmdbId <= 0) return
        viewModelScope.launch {
            tmdbRepository.enrichSeriesSeasonIfNeeded(tmdbId, seasonNumber)
        }
    }

    fun loadSeriesEpisodesIfNeeded(mediaId: String) {
        val item = getMediaById(mediaId) ?: return
        if (item.mediaType != MediaType.SERIES || item.seasons.isNotEmpty() || item.xtreamSeriesId == null) {
            return
        }
        if (mediaId in transientState.value.loadingSeriesIds) return
        val sourceId = uiState.value.activeSource?.id ?: return

        transientState.update { state ->
            state.copy(
                loadingSeriesIds = state.loadingSeriesIds + mediaId,
                seriesEpisodeErrors = state.seriesEpisodeErrors - mediaId
            )
        }
        viewModelScope.launch {
            val result = catalogRepository.loadSeriesEpisodes(sourceId, mediaId)
            transientState.update { state ->
                val errorMsg = result.exceptionOrNull()?.message
                state.copy(
                    loadingSeriesIds = state.loadingSeriesIds - mediaId,
                    seriesEpisodeErrors = if (errorMsg != null) {
                        state.seriesEpisodeErrors + (mediaId to errorMsg)
                    } else {
                        state.seriesEpisodeErrors - mediaId
                    }
                )
            }
        }
    }

    fun openDestination(destination: CineLumeDestination) {
        transientState.update { state ->
            state.copy(backStack = state.backStack + destination)
        }
    }

    fun playMedia(
        item: MediaItem,
        selectedVariant: MediaVariant? = null,
        selectedEpisode: Episode? = null,
        sourceSectionId: CatalogSectionId? = null,
        sourceIndex: Int? = null
    ) {
        val request = buildPlaybackRequest(item, selectedVariant, selectedEpisode) ?: return
        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.recordWatchHistory(
                profileId = profileId,
                mediaId = request.mediaItemId,
                episodeId = request.episodeId,
                title = request.title,
                subtitle = request.subtitle,
                mediaType = request.mediaType
            )
        }
        transientState.update { state ->
            val anchor = if (sourceSectionId != null && sourceIndex != null) {
                FocusAnchor(sourceSectionId, item.id, sourceIndex)
            } else {
                state.lastFocusAnchor
            }
            state.copy(
                heroMediaId = item.id,
                lastFocusAnchor = anchor,
                backStack = state.backStack + CineLumeDestination.Player(request)
            )
        }
    }

    fun switchToNextEpisode(currentRequest: PlaybackRequest): PlaybackRequest? {
        val item = getMediaById(currentRequest.mediaItemId) ?: return null
        val flattened = item.seasons.flatMap { it.episodes }
        val index = flattened.indexOfFirst { it.id == currentRequest.episodeId }
        val nextEpisode = if (index >= 0 && index + 1 < flattened.size) flattened[index + 1] else null
        nextEpisode ?: return null

        val nextRequest = buildPlaybackRequest(item, selectedEpisode = nextEpisode) ?: return null
        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.recordWatchHistory(
                profileId = profileId,
                mediaId = nextRequest.mediaItemId,
                episodeId = nextRequest.episodeId,
                title = nextRequest.title,
                subtitle = nextRequest.subtitle,
                mediaType = nextRequest.mediaType
            )
        }
        transientState.update { state ->
            val updatedStack = state.backStack.dropLast(1) + CineLumeDestination.Player(nextRequest)
            state.copy(backStack = updatedStack)
        }
        return nextRequest
    }

    fun switchLiveChannel(currentRequest: PlaybackRequest, offset: Int): PlaybackRequest? {
        val channels = uiState.value.allItems
            .filter { it.mediaType == MediaType.LIVE_CHANNEL }
            .sortedBy { it.channelNumber ?: Int.MAX_VALUE }
        if (channels.size <= 1) return null
        val currentIndex = channels.indexOfFirst { it.id == currentRequest.mediaItemId }
        val nextIndex = if (currentIndex < 0) 0 else (currentIndex + offset).mod(channels.size)
        val nextChannel = channels[nextIndex]
        val nextRequest = buildPlaybackRequest(nextChannel) ?: return null

        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.recordWatchHistory(
                profileId = profileId,
                mediaId = nextRequest.mediaItemId,
                episodeId = null,
                title = nextRequest.title,
                subtitle = nextRequest.subtitle,
                mediaType = MediaType.LIVE_CHANNEL
            )
        }
        transientState.update { state ->
            val updatedStack = state.backStack.dropLast(1) + CineLumeDestination.Player(nextRequest)
            state.copy(
                heroMediaId = nextChannel.id,
                backStack = updatedStack
            )
        }
        return nextRequest
    }

    fun navigateBack(): Boolean {
        val currentStack = transientState.value.backStack
        if (currentStack.size <= 1) return false
        val newStack = currentStack.dropLast(1)
        val returningToHome = newStack.lastOrNull() is CineLumeDestination.Home
        transientState.update { state ->
            state.copy(
                backStack = newStack,
                focusRestoreToken = if (returningToHome) {
                    state.focusRestoreToken + 1
                } else {
                    state.focusRestoreToken
                }
            )
        }
        return true
    }

    // --- Per-Profile Favorites, Progress & History ---

    fun toggleMyList(mediaId: String) {
        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.toggleMyList(profileId, mediaId)
        }
    }

    fun onPlaybackProgress(
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    ) {
        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.updatePlaybackProgress(
                profileId = profileId,
                mediaId = mediaId,
                episodeId = episodeId,
                positionMs = positionMs,
                durationMs = durationMs
            )
        }
    }

    fun clearHistory() {
        val profileId = uiState.value.activeProfile.id
        viewModelScope.launch {
            catalogRepository.clearWatchHistory(profileId)
        }
    }

    // --- Profiles ---

    fun selectProfile(profileId: String) {
        viewModelScope.launch {
            displayPreferencesRepository.setActiveProfileId(profileId)
            transientState.update {
                it.copy(
                    lastFocusAnchor = null,
                    heroMediaId = null,
                    sectionPageLimits = emptyMap(),
                    backStack = listOf(CineLumeDestination.Home),
                    focusRestoreToken = it.focusRestoreToken + 1
                )
            }
        }
    }

    fun createProfile(name: String, avatarColorArgb: Long, isKids: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val created = catalogRepository.createProfile(name, avatarColorArgb, isKids)
            displayPreferencesRepository.setActiveProfileId(created.id)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            if (uiState.value.activeProfile.id == profileId) {
                displayPreferencesRepository.setActiveProfileId(DefaultIds.DEFAULT_PROFILE_ID)
            }
            catalogRepository.deleteProfile(profileId)
        }
    }

    // --- Sources & Background Sync ---

    fun selectSource(sourceId: String) {
        activeSyncJob?.cancel()
        activeTmdbJob?.cancel()
        tmdbRepository.cancelOngoingEnrichment()
        lastAutoSyncedSourceId = null
        lastEnrichedSignature = null
        viewModelScope.launch {
            displayPreferencesRepository.setActiveSourceId(sourceId)
            transientState.update {
                it.copy(
                    lastFocusAnchor = null,
                    heroMediaId = null,
                    selectedCategory = null,
                    sectionPageLimits = emptyMap(),
                    syncBanner = SyncBannerState.Idle,
                    backStack = listOf(CineLumeDestination.Home),
                    focusRestoreToken = it.focusRestoreToken + 1
                )
            }
            if (sourceId != DefaultIds.DEMO_SOURCE_ID) {
                lastAutoSyncedSourceId = sourceId
                refreshSourceInBackground(sourceId)
            }
        }
    }

    fun addAndSyncM3uSource(name: String, m3uUrl: String, inlineM3u: String, epgUrl: String) {
        viewModelScope.launch {
            val source = catalogRepository.addM3uSource(name, m3uUrl, inlineM3u, epgUrl)
            lastAutoSyncedSourceId = source.id
            displayPreferencesRepository.setActiveSourceId(source.id)
            transientState.update {
                it.copy(selectedCategory = null, sectionPageLimits = emptyMap())
            }
            refreshSourceInBackground(source.id)
        }
    }

    fun addAndSyncXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        epgUrl: String
    ) {
        viewModelScope.launch {
            val source = catalogRepository.addXtreamSource(name, serverUrl, username, password, epgUrl)
            lastAutoSyncedSourceId = source.id
            displayPreferencesRepository.setActiveSourceId(source.id)
            transientState.update {
                it.copy(selectedCategory = null, sectionPageLimits = emptyMap())
            }
            refreshSourceInBackground(source.id)
        }
    }

    fun deleteSource(sourceId: String) {
        viewModelScope.launch {
            if (uiState.value.activeSource?.id == sourceId) {
                activeSyncJob?.cancel()
                activeTmdbJob?.cancel()
                tmdbRepository.cancelOngoingEnrichment()
                displayPreferencesRepository.setActiveSourceId(DefaultIds.DEMO_SOURCE_ID)
            }
            catalogRepository.deleteSource(sourceId)
        }
    }

    fun updateSourceAutoSync(sourceId: String, enabled: Boolean, intervalHours: Int) {
        viewModelScope.launch {
            catalogRepository.updateSourceAutoSync(sourceId, enabled, intervalHours)
        }
    }

    fun refreshActiveSource() {
        val sourceId = uiState.value.activeSource?.id ?: DefaultIds.DEMO_SOURCE_ID
        refreshSourceInBackground(sourceId)
    }

    fun refreshSourceInBackground(sourceId: String) {
        activeSyncJob?.cancel()
        activeSyncJob = viewModelScope.launch {
            if (!connectivityChecker.isOnline() && sourceId != DefaultIds.DEMO_SOURCE_ID) {
                transientState.update {
                    it.copy(
                        isOfflineMode = true,
                        syncBanner = SyncBannerState.PreservedCache(
                            "Modo offline • Último catálogo válido preservado"
                        )
                    )
                }
                return@launch
            }

            transientState.update {
                it.copy(isOfflineMode = false, syncBanner = SyncBannerState.Syncing)
            }
            val result = catalogRepository.syncSource(sourceId)
            result.fold(
                onSuccess = { count ->
                    transientState.update {
                        it.copy(isOfflineMode = false, syncBanner = SyncBannerState.Updated(count))
                    }
                    lastEnrichedSignature = null
                    triggerProgressiveTmdbEnrichment(forceRefresh = false)
                },
                onFailure = { err ->
                    val offlineDetected = !connectivityChecker.isOnline() ||
                        (err.message?.contains("offline", ignoreCase = true) == true)
                    transientState.update {
                        it.copy(
                            isOfflineMode = offlineDetected,
                            syncBanner = SyncBannerState.PreservedCache(
                                err.message ?: "Último catálogo válido preservado"
                            )
                        )
                    }
                }
            )
        }
    }

    // --- Stage 6: TMDB Settings & Actions ---

    fun setTmdbEnabled(enabled: Boolean) {
        viewModelScope.launch {
            tmdbSettingsRepository.setTmdbEnabled(enabled)
            if (enabled) {
                lastEnrichedSignature = null
                triggerProgressiveTmdbEnrichment(forceRefresh = false)
            } else {
                activeTmdbJob?.cancel()
                tmdbRepository.cancelOngoingEnrichment()
            }
        }
    }

    fun saveTmdbCredential(rawCredential: String) {
        val normalized = TmdbCredentialPolicy.normalize(rawCredential)
        if (normalized.isBlank()) {
            transientState.update { it.copy(tmdbDiagnostic = null, tmdbStatusMessage = "Informe uma chave ou token TMDB válido.") }
            return
        }
        viewModelScope.launch {
            tmdbSettingsRepository.setCredential(normalized)
            lastEnrichedSignature = null
            transientState.update {
                it.copy(
                    tmdbDiagnostic = null,
                    tmdbStatusMessage = if (rawCredential.isBlank()) null else "Credencial TMDB salva com segurança."
                )
            }
            if (rawCredential.isNotBlank()) {
                triggerProgressiveTmdbEnrichment(forceRefresh = false)
            }
        }
    }

    fun clearTmdbCredential() {
        viewModelScope.launch {
            activeTmdbJob?.cancel()
            tmdbRepository.cancelOngoingEnrichment()
            tmdbSettingsRepository.clearCredential()
            lastEnrichedSignature = null
            transientState.update {
                it.copy(
                    tmdbDiagnostic = null,
                    tmdbStatusMessage = "Credencial pessoal removida. A integrada, se disponível, continua ativa."
                )
            }
            if (tmdbSettingsRepository.settings.first().hasCredential) {
                triggerProgressiveTmdbEnrichment(forceRefresh = false)
            }
        }
    }

    fun setTmdbPreferredLanguage(language: String) {
        viewModelScope.launch {
            tmdbSettingsRepository.setPreferredLanguage(language)
            lastEnrichedSignature = null
            triggerProgressiveTmdbEnrichment(forceRefresh = true)
        }
    }

    fun setTmdbImageQuality(quality: TmdbImageQuality) {
        viewModelScope.launch {
            tmdbSettingsRepository.setImageQuality(quality)
        }
    }

    fun setTmdbLogosEnabled(enabled: Boolean) {
        viewModelScope.launch {
            tmdbSettingsRepository.setLogosEnabled(enabled)
        }
    }

    fun setTmdbTrailersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            tmdbSettingsRepository.setTrailersEnabled(enabled)
        }
    }

    fun setTmdbCastEnabled(enabled: Boolean) {
        viewModelScope.launch {
            tmdbSettingsRepository.setCastEnabled(enabled)
        }
    }

    fun refreshTmdbMetadataNow() {
        lastEnrichedSignature = null
        triggerProgressiveTmdbEnrichment(forceRefresh = true)
    }

    fun clearTmdbCacheOnly() {
        viewModelScope.launch {
            activeTmdbJob?.cancel()
            tmdbRepository.clearTmdbCacheOnly()
            lastEnrichedSignature = null
            transientState.update {
                it.copy(
                    tmdbStatusMessage = "Somente o cache do TMDB foi limpo. Fontes IPTV, favoritos e progresso continuam intactos."
                )
            }
        }
    }

    fun testTmdbConnection() {
        viewModelScope.launch {
            transientState.update {
                it.copy(isTmdbTestingConnection = true, tmdbStatusMessage = null)
            }
            val diagnostic = tmdbRepository.testConnection()
            transientState.update {
                it.copy(
                    isTmdbTestingConnection = false,
                    tmdbDiagnostic = diagnostic,
                    tmdbStatusMessage = diagnostic.message
                )
            }
        }
    }

    private fun triggerProgressiveTmdbEnrichment(forceRefresh: Boolean, sourceItems: List<MediaItem>? = null) {
        val itemsSnapshot = sourceItems ?: uiState.value.allItems
        if (itemsSnapshot.isEmpty()) return
        activeTmdbJob?.cancel()
        activeTmdbJob = viewModelScope.launch {
            transientState.update { it.copy(isTmdbSyncing = true) }
            try {
                // Prioritize hero + personal items first, then general catalog progressively
                val hero = uiState.value.heroItem
                val ordered = buildList {
                    if (hero != null && itemsSnapshot.any { it.id == hero.id }) add(hero)
                    addAll(itemsSnapshot.filter { it.hasContinueWatchingProgress || it.isInMyList })
                    addAll(itemsSnapshot)
                }.distinctBy { it.id }

                tmdbRepository.enrichCatalogProgressively(
                    items = ordered,
                    maxItems = 24,
                    forceRefresh = forceRefresh
                )
            } finally {
                transientState.update { it.copy(isTmdbSyncing = false) }
            }
        }
    }

    override fun onCleared() {
        activeSyncJob?.cancel()
        activeTmdbJob?.cancel()
        tmdbRepository.cancelOngoingEnrichment()
        super.onCleared()
    }

    // --- Helpers, Rail Pagination & Display Preferences ---

    fun loadMoreInSection(sectionId: CatalogSectionId) {
        val section = uiState.value.sections.find { it.id == sectionId } ?: return
        if (!section.hasMore) return
        transientState.update { state ->
            val currentLimit = state.sectionPageLimits[sectionId] ?: DEFAULT_RAIL_PAGE_SIZE
            val nextLimit = (currentLimit + RAIL_PAGE_STEP).coerceAtMost(section.totalCount)
            if (nextLimit == currentLimit) state
            else state.copy(sectionPageLimits = state.sectionPageLimits + (sectionId to nextLimit))
        }
    }

    fun getMediaById(mediaId: String): MediaItem? =
        uiState.value.allItems.find { it.id == mediaId }

    fun hasNextEpisode(mediaId: String, currentEpisodeId: String?): Boolean {
        val item = getMediaById(mediaId) ?: return false
        val flattened = item.seasons.flatMap { it.episodes }
        val idx = flattened.indexOfFirst { it.id == currentEpisodeId }
        return idx >= 0 && idx + 1 < flattened.size
    }

    fun onSearchQueryChanged(query: String) {
        transientState.update { it.copy(searchQuery = query) }
    }

    fun onMobileFilterSelected(filter: MobileCatalogFilter) {
        transientState.update {
            it.copy(mobileFilter = filter, selectedCategory = null, sectionPageLimits = emptyMap(), heroMediaId = null, lastFocusAnchor = null)
        }
    }

    fun selectCategory(category: String?) {
        transientState.update { state ->
            val next = if (category != null && state.selectedCategory.equals(category, ignoreCase = true)) {
                null
            } else {
                category
            }
            state.copy(selectedCategory = next, sectionPageLimits = emptyMap(), heroMediaId = null, lastFocusAnchor = null)
        }
    }

    fun setCustomizeDialogOpen(open: Boolean) {
        transientState.update { state ->
            state.copy(
                isCustomizeDialogOpen = open,
                focusRestoreToken = if (!open) state.focusRestoreToken + 1 else state.focusRestoreToken
            )
        }
    }

    fun setPostersOnlyMode(enabled: Boolean) {
        viewModelScope.launch {
            displayPreferencesRepository.setPostersOnlyMode(enabled)
        }
    }

    fun setHeroVideoPreviewEnabled(enabled: Boolean) {
        viewModelScope.launch {
            displayPreferencesRepository.setHeroVideoPreviewEnabled(enabled)
        }
    }

    fun toggleSectionVisibility(sectionId: CatalogSectionId) {
        viewModelScope.launch {
            displayPreferencesRepository.toggleSectionVisibility(sectionId)
        }
    }

    fun moveSection(sectionId: CatalogSectionId, direction: Int) {
        viewModelScope.launch {
            displayPreferencesRepository.moveSection(sectionId, direction)
        }
    }

    fun resetDisplayPreferences() {
        viewModelScope.launch {
            displayPreferencesRepository.resetToDefaults()
        }
    }

    companion object {
        const val DEFAULT_RAIL_PAGE_SIZE = 30
        const val RAIL_PAGE_STEP = 30

        fun buildPlaybackRequest(
            item: MediaItem,
            selectedVariant: MediaVariant? = null,
            selectedEpisode: Episode? = null
        ): PlaybackRequest? {
            return when (item.mediaType) {
                MediaType.MOVIE -> {
                    val variant = selectedVariant ?: item.defaultVariant ?: return null
                    val fallbacks = buildFallbackUrls(
                        primaryUrl = variant.streamUrl,
                        alternateUrls = item.variants.filter {
                            selectedVariant == null || (it.quality == variant.quality &&
                                it.isDubbed == variant.isDubbed && it.audioLabel == variant.audioLabel)
                        }.map { it.streamUrl }
                    )
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = item.cinemaTitle,
                        subtitle = variant.displayLabel,
                        streamUrl = variant.streamUrl,
                        mediaType = MediaType.MOVIE,
                        startPositionMs = item.resolveResumePositionMs(),
                        variantId = variant.id,
                        fallbackStreamUrls = fallbacks
                    )
                }
                MediaType.SERIES -> {
                    val episode = selectedEpisode ?: item.activeEpisode ?: return null
                    val fallbacks = buildFallbackUrls(
                        primaryUrl = episode.streamUrl,
                        alternateUrls = emptyList()
                    )
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = item.cinemaTitle,
                        subtitle = "T${episode.seasonNumber} E${episode.episodeNumber} • ${episode.title}",
                        streamUrl = episode.streamUrl,
                        mediaType = MediaType.SERIES,
                        startPositionMs = item.resolveResumePositionMs(episode.id),
                        episodeId = episode.id,
                        fallbackStreamUrls = fallbacks
                    )
                }
                MediaType.LIVE_CHANNEL -> {
                    val variant = selectedVariant ?: item.defaultVariant ?: return null
                    val channelPrefix = item.channelNumber?.let { "CH ${it.toString().padStart(2, '0')} • " }.orEmpty()
                    val fallbacks = buildFallbackUrls(
                        primaryUrl = variant.streamUrl,
                        alternateUrls = item.variants.map { it.streamUrl }
                    )
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = "$channelPrefix${item.title}",
                        subtitle = item.currentProgram ?: variant.displayLabel,
                        streamUrl = variant.streamUrl,
                        mediaType = MediaType.LIVE_CHANNEL,
                        startPositionMs = 0L,
                        variantId = variant.id,
                        fallbackStreamUrls = fallbacks
                    )
                }
            }
        }

        private fun buildFallbackUrls(
            primaryUrl: String,
            alternateUrls: List<String>
        ): List<String> {
            val isDemoStream = primaryUrl in AuthorizedDemoStreams.ALL_DEMO_URLS
            val combined = if (isDemoStream) {
                alternateUrls + AuthorizedDemoStreams.FALLBACK_STREAMS
            } else {
                alternateUrls
            }
            return combined
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != primaryUrl }
                .distinct()
        }

        internal fun computeAvailableCategories(
            items: List<MediaItem>,
            mobileFilter: MobileCatalogFilter
        ): List<String> {
            val filtered = when (mobileFilter) {
                MobileCatalogFilter.ALL -> items
                MobileCatalogFilter.MOVIES -> items.filter { it.mediaType == MediaType.MOVIE }
                MobileCatalogFilter.SERIES -> items.filter { it.mediaType == MediaType.SERIES }
                MobileCatalogFilter.LIVE_TV -> items.filter { it.mediaType == MediaType.LIVE_CHANNEL }
            }
            return CatalogLabels.sortedCategories(filtered.flatMap { it.genres })
        }

        internal fun buildVisibleSections(
            items: List<MediaItem>,
            preferences: DisplayPreferences,
            mobileFilter: MobileCatalogFilter,
            selectedCategory: String? = null,
            sectionLimits: Map<CatalogSectionId, Int> = emptyMap(),
            history: List<WatchHistoryEntry> = emptyList()
        ): List<CatalogSection> {
            val filteredItems = items.filter { item ->
                val matchesType = when (mobileFilter) {
                    MobileCatalogFilter.ALL -> true
                    MobileCatalogFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                    MobileCatalogFilter.SERIES -> item.mediaType == MediaType.SERIES
                    MobileCatalogFilter.LIVE_TV -> item.mediaType == MediaType.LIVE_CHANNEL
                }
                val matchesCategory = selectedCategory == null ||
                    item.genres.any { CatalogLabels.key(it) == CatalogLabels.key(selectedCategory) }
                matchesType && matchesCategory
            }.distinctBy { it.id }

            if (selectedCategory != null) {
                return listOf(CatalogSectionId.MOVIES to MediaType.MOVIE,
                    CatalogSectionId.SERIES to MediaType.SERIES,
                    CatalogSectionId.LIVE_TV to MediaType.LIVE_CHANNEL).mapNotNull { (id, type) ->
                    val matches = filteredItems.filter { it.mediaType == type }
                    if (matches.isEmpty()) null else CatalogSection(id, id.titleRes,
                        matches.take(sectionLimits[id] ?: DEFAULT_RAIL_PAGE_SIZE), id.isWideLayout, matches.size)
                }
            }
            val vodItems = filteredItems.filter { it.mediaType != MediaType.LIVE_CHANNEL }
            val trendingMovies = vodItems
                .filter { it.mediaType == MediaType.MOVIE }
                .sortedWith(
                    compareByDescending<MediaItem> { it.popularityScore }
                        .thenByDescending { it.voteAverage ?: 0.0 }
                        .thenByDescending { it.year }
                )
                .distinctBy { it.id }

            val featuredSeries = vodItems
                .filter { it.mediaType == MediaType.SERIES }
                .sortedWith(
                    compareByDescending<MediaItem> { it.popularityScore }
                        .thenByDescending { it.voteAverage ?: 0.0 }
                        .thenByDescending { it.seasons.size }
                )
                .distinctBy { it.id }

            val newReleases = vodItems
                .filter { it.year >= 2022 || !it.releaseDateIso.isNullOrBlank() }
                .ifEmpty { vodItems }
                .sortedWith(
                    compareByDescending<MediaItem> { it.releaseDateIso.orEmpty() }
                        .thenByDescending { it.year }
                        .thenByDescending { it.voteAverage ?: 0.0 }
                )
                .distinctBy { it.id }

            val recommendedForYou = computePersonalizedRecommendations(
                allPlayableVod = vodItems,
                history = history
            )

            return preferences.sections
                .filter { it.isVisible }
                .mapNotNull { sectionPref ->
                    val sectionItems = when (sectionPref.id) {
                        CatalogSectionId.CONTINUE_WATCHING ->
                            filteredItems
                                .filter { it.hasContinueWatchingProgress }
                                .sortedByDescending { it.lastWatchedTimestampMs }
                        CatalogSectionId.MY_LIST ->
                            filteredItems.filter { it.isInMyList }
                        CatalogSectionId.MOVIES ->
                            filteredItems.filter { it.mediaType == MediaType.MOVIE }
                        CatalogSectionId.SERIES ->
                            filteredItems.filter { it.mediaType == MediaType.SERIES }
                        CatalogSectionId.TRENDING_MOVIES ->
                            trendingMovies
                        CatalogSectionId.FEATURED_SERIES ->
                            featuredSeries
                        CatalogSectionId.NEW_RELEASES ->
                            newReleases
                        CatalogSectionId.RECOMMENDED_FOR_YOU ->
                            recommendedForYou
                        CatalogSectionId.RECENTLY_ADDED ->
                            filteredItems.filter { it.isRecentlyAdded }
                        CatalogSectionId.LIVE_TV ->
                            filteredItems
                                .filter { it.mediaType == MediaType.LIVE_CHANNEL }
                                .sortedBy { it.channelNumber ?: Int.MAX_VALUE }
                    }.distinctBy { it.id }
                    if (sectionItems.isEmpty()) {
                        null
                    } else {
                        val pageLimit = sectionLimits[sectionPref.id] ?: DEFAULT_RAIL_PAGE_SIZE
                        CatalogSection(
                            id = sectionPref.id,
                            titleRes = sectionPref.id.titleRes,
                            items = if (sectionItems.size > pageLimit) sectionItems.take(pageLimit) else sectionItems,
                            isWideLayout = sectionPref.id.isWideLayout,
                            totalCount = sectionItems.size
                        )
                    }
                }
        }

        internal fun buildGenreSections(
            items: List<MediaItem>,
            mobileFilter: MobileCatalogFilter
        ): List<GenreCatalogSection> {
            if (mobileFilter == MobileCatalogFilter.LIVE_TV) return emptyList()
            val vod = items.filter { item ->
                item.mediaType != MediaType.LIVE_CHANNEL && when (mobileFilter) {
                    MobileCatalogFilter.ALL -> true
                    MobileCatalogFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                    MobileCatalogFilter.SERIES -> item.mediaType == MediaType.SERIES
                    MobileCatalogFilter.LIVE_TV -> false
                }
            }.distinctBy { it.id }
            if (vod.isEmpty()) return emptyList()

            val byGenre = linkedMapOf<String, MutableList<MediaItem>>()
            vod.forEach { item ->
                item.genres.forEach { rawGenre ->
                    val genre = CatalogLabels.category(rawGenre)
                    if (genre.isNotEmpty()) {
                        byGenre.getOrPut(genre) { mutableListOf() }.add(item)
                    }
                }
            }
            return byGenre.entries
                .asSequence()
                .map { (genre, list) ->
                    val deduped = list.distinctBy { it.id }
                        .sortedWith(
                            compareByDescending<MediaItem> { it.voteAverage ?: 0.0 }
                                .thenByDescending { it.year }
                        )
                    GenreCatalogSection(genre = genre, items = deduped, totalCount = deduped.size)
                }
                .filter { it.items.isNotEmpty() }
                .sortedByDescending { it.items.size }
                .take(4)
                .toList()
        }

        private fun computePersonalizedRecommendations(
            allPlayableVod: List<MediaItem>,
            history: List<WatchHistoryEntry>
        ): List<MediaItem> {
            if (allPlayableVod.isEmpty()) return emptyList()

            val historyIds = history.map { it.mediaId }.toSet()
            val seedItems = allPlayableVod.filter {
                it.isInMyList || it.hasContinueWatchingProgress || it.id in historyIds
            }
            val seedTmdbTargetIds = seedItems
                .flatMap { it.recommendedTmdbIds + it.similarTmdbIds }
                .toSet()

            val preferredGenres = seedItems
                .flatMap { it.genres }
                .groupingBy { it.lowercase() }
                .eachCount()

            val seedItemIds = seedItems.map { it.id }.toSet()
            val candidates = allPlayableVod.filter { it.id !in seedItemIds }
                .ifEmpty { allPlayableVod }

            return candidates
                .sortedWith(
                    compareByDescending<MediaItem> { item ->
                        if (item.tmdbId != null && item.tmdbId in seedTmdbTargetIds) 1 else 0
                    }.thenByDescending { item ->
                        item.genres.sumOf { preferredGenres[it.lowercase()] ?: 0 }
                    }.thenByDescending { it.voteAverage ?: 0.0 }
                        .thenByDescending { it.popularityScore }
                )
                .distinctBy { it.id }
                .take(DEFAULT_RAIL_PAGE_SIZE)
        }

        fun computeRelatedItems(
            item: MediaItem,
            allPlayableItems: List<MediaItem>,
            limit: Int = 12
        ): Pair<List<MediaItem>, List<MediaItem>> {
            val pool = allPlayableItems.filter {
                it.id != item.id && it.mediaType != MediaType.LIVE_CHANNEL
            }.distinctBy { it.id }
            if (pool.isEmpty()) return emptyList<MediaItem>() to emptyList()

            val byTmdbId = pool.mapNotNull { candidate ->
                candidate.tmdbId?.let { id -> id to candidate }
            }.toMap()

            val tmdbSimilar = item.similarTmdbIds.mapNotNull { byTmdbId[it] }
            val tmdbRecommended = item.recommendedTmdbIds.mapNotNull { byTmdbId[it] }

            val itemGenresLower = item.genres.map { it.lowercase() }.toSet()
            val fallbackSimilar = pool
                .filter { it.id !in tmdbSimilar.map { s -> s.id }.toSet() }
                .sortedWith(
                    compareByDescending<MediaItem> { candidate ->
                        (if (candidate.mediaType == item.mediaType) 2 else 0) +
                            candidate.genres.count { it.lowercase() in itemGenresLower }
                    }.thenByDescending { it.voteAverage ?: 0.0 }
                )

            val similarList = (tmdbSimilar + fallbackSimilar)
                .filter { candidate ->
                    candidate in tmdbSimilar ||
                        candidate.genres.any { it.lowercase() in itemGenresLower } ||
                        candidate.mediaType == item.mediaType
                }
                .distinctBy { it.id }
                .take(limit)

            val similarIds = similarList.map { it.id }.toSet()
            val fallbackRecommended = pool
                .filter { it.id !in tmdbRecommended.map { r -> r.id }.toSet() && it.id !in similarIds }
                .sortedWith(
                    compareByDescending<MediaItem> { candidate ->
                        candidate.genres.count { it.lowercase() in itemGenresLower }
                    }.thenByDescending { it.popularityScore }
                        .thenByDescending { it.voteAverage ?: 0.0 }
                )

            val recommendedList = (tmdbRecommended + fallbackRecommended)
                .distinctBy { it.id }
                .take(limit)

            return similarList to recommendedList
        }

        fun factory(
            catalogRepository: CatalogRepository,
            displayPreferencesRepository: DisplayPreferencesRepository,
            connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
            tmdbRepository: TmdbRepository = NoOpTmdbRepository,
            tmdbSettingsRepository: TmdbSettingsRepository = InMemoryTmdbSettingsRepository(
                initialSettings = TmdbSettings(tmdbEnabled = false)
            )
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CineLumeViewModel(
                    catalogRepository = catalogRepository,
                    displayPreferencesRepository = displayPreferencesRepository,
                    connectivityChecker = connectivityChecker,
                    tmdbRepository = tmdbRepository,
                    tmdbSettingsRepository = tmdbSettingsRepository
                ) as T
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
