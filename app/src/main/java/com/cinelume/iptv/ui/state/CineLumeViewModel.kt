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
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.ChannelEpgRow
import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.FocusAnchor
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.SectionPreference
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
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
    val backStack: List<CineLumeDestination> = listOf(CineLumeDestination.Home)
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
    val backStack: List<CineLumeDestination> = listOf(CineLumeDestination.Home)
)

private data class RepoSnapshot(
    val items: List<MediaItem>,
    val epg: List<EpgProgram>,
    val history: List<WatchHistoryEntry>,
    val profiles: List<UserProfile>,
    val sources: List<IptvSource>
)

@OptIn(ExperimentalCoroutinesApi::class)
class CineLumeViewModel(
    private val catalogRepository: CatalogRepository,
    private val displayPreferencesRepository: DisplayPreferencesRepository,
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientUiState())
    private var activeSyncJob: Job? = null
    private var lastAutoSyncedSourceId: String? = null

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
    }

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
        }

    val uiState: StateFlow<CineLumeUiState> = combine(
        repoSnapshotFlow,
        displayPreferencesRepository.preferences,
        transientState
    ) { repo, prefs, transient ->
        val buildState = {
            StartupMetrics.markFirstCacheEmit(
                catalogItemCount = repo.items.size,
                favoriteCount = repo.items.count { it.isInMyList },
                historyCount = repo.history.size
            )
            transformUiState(repo, prefs, transient)
        }
        // Offload large catalogs & EPG joins onto Dispatchers.Default so Main never stalls
        if (repo.items.size > 30 || repo.epg.size > 40) {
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
        transient: TransientUiState
    ): CineLumeUiState {
        val activeProfile = repo.profiles.find { it.id == prefs.activeProfileId }
            ?: repo.profiles.firstOrNull()
            ?: UserProfile(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L)

        val activeSource = repo.sources.find { it.id == prefs.activeSourceId }
            ?: repo.sources.firstOrNull()

        val profileFilteredItems = if (activeProfile.isKids) {
            repo.items.filter { item ->
                item.maturityRating == "L" || item.maturityRating == "10+" || item.maturityRating == "12+"
            }.ifEmpty { repo.items }
        } else {
            repo.items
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
            sectionLimits = transient.sectionPageLimits
        )

        val defaultAnchor = transient.lastFocusAnchor
            ?.takeIf { anchor ->
                sections.any { sec -> sec.id == anchor.sectionId && sec.items.any { it.id == anchor.itemId } }
            }
            ?: sections.firstOrNull()?.let { firstSection ->
                firstSection.items.firstOrNull()?.let { firstItem ->
                    FocusAnchor(
                        sectionId = firstSection.id,
                        itemId = firstItem.id,
                        itemIndex = 0
                    )
                }
            }

        val resolvedHero = transient.heroMediaId?.let { id -> profileFilteredItems.find { it.id == id } }
            ?: defaultAnchor?.let { anchor -> profileFilteredItems.find { it.id == anchor.itemId } }
            ?: profileFilteredItems.firstOrNull()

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
                    item.genres.any { it.equals(activeCategory, ignoreCase = true) }
                val epgHit = item.epgChannelId?.let { chId ->
                    epgByChannel[chId]?.any {
                        it.title.contains(trimmedQuery, ignoreCase = true) ||
                            it.description.contains(trimmedQuery, ignoreCase = true)
                    }
                } == true
                matchesFilter && matchesCategory && (
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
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
            backStack = transient.backStack
        )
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
        lastAutoSyncedSourceId = null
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

    override fun onCleared() {
        activeSyncJob?.cancel()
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
            it.copy(mobileFilter = filter, sectionPageLimits = emptyMap())
        }
    }

    fun selectCategory(category: String?) {
        transientState.update { state ->
            val next = if (category != null && state.selectedCategory.equals(category, ignoreCase = true)) {
                null
            } else {
                category
            }
            state.copy(selectedCategory = next, sectionPageLimits = emptyMap())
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
                        alternateUrls = item.variants.map { it.streamUrl }
                    )
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = item.title,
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
                        title = item.title,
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
            val counts = linkedMapOf<String, Int>()
            filtered.forEach { item ->
                item.genres.forEach { genre ->
                    val trimmed = genre.trim()
                    if (trimmed.isNotEmpty()) {
                        counts[trimmed] = (counts[trimmed] ?: 0) + 1
                    }
                }
            }
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key }
                .take(24)
        }

        internal fun buildVisibleSections(
            items: List<MediaItem>,
            preferences: DisplayPreferences,
            mobileFilter: MobileCatalogFilter,
            selectedCategory: String? = null,
            sectionLimits: Map<CatalogSectionId, Int> = emptyMap()
        ): List<CatalogSection> {
            val filteredItems = items.filter { item ->
                val matchesType = when (mobileFilter) {
                    MobileCatalogFilter.ALL -> true
                    MobileCatalogFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                    MobileCatalogFilter.SERIES -> item.mediaType == MediaType.SERIES
                    MobileCatalogFilter.LIVE_TV -> item.mediaType == MediaType.LIVE_CHANNEL
                }
                val matchesCategory = selectedCategory == null ||
                    item.genres.any { it.equals(selectedCategory, ignoreCase = true) }
                matchesType && matchesCategory
            }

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
                        CatalogSectionId.RECENTLY_ADDED ->
                            filteredItems.filter { it.isRecentlyAdded }
                        CatalogSectionId.LIVE_TV ->
                            filteredItems
                                .filter { it.mediaType == MediaType.LIVE_CHANNEL }
                                .sortedBy { it.channelNumber ?: Int.MAX_VALUE }
                    }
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

        fun factory(
            catalogRepository: CatalogRepository,
            displayPreferencesRepository: DisplayPreferencesRepository,
            connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true }
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CineLumeViewModel(
                    catalogRepository = catalogRepository,
                    displayPreferencesRepository = displayPreferencesRepository,
                    connectivityChecker = connectivityChecker
                ) as T
            }
        }
    }
}
