package com.cinelume.iptv.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cinelume.iptv.data.CatalogRepository
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.DisplayPreferencesRepository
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

data class CineLumeUiState(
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
    val searchResults: List<MediaItem> = emptyList(),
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
    val isCustomizeDialogOpen: Boolean = false,
    val syncBanner: SyncBannerState = SyncBannerState.Idle,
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
    private val displayPreferencesRepository: DisplayPreferencesRepository
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientUiState())
    private var activeSyncJob: Job? = null
    private var lastAutoSyncedSourceId: String? = null

    init {
        viewModelScope.launch {
            catalogRepository.ensureSeeded()
        }
        // Trigger non-blocking background refresh for remote sources whenever active source changes
        viewModelScope.launch {
            displayPreferencesRepository.preferences
                .map { it.activeSourceId to it.hasCompletedOnboarding }
                .distinctUntilChanged()
                .collect { (sourceId, completedOnboarding) ->
                    if (completedOnboarding && sourceId != DefaultIds.DEMO_SOURCE_ID && sourceId != lastAutoSyncedSourceId) {
                        lastAutoSyncedSourceId = sourceId
                        refreshSourceInBackground(sourceId)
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

        val sections = buildVisibleSections(
            items = profileFilteredItems,
            preferences = prefs,
            mobileFilter = transient.mobileFilter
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
            profileFilteredItems.filter { item ->
                val matchesFilter = when (transient.mobileFilter) {
                    MobileCatalogFilter.ALL -> true
                    MobileCatalogFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                    MobileCatalogFilter.SERIES -> item.mediaType == MediaType.SERIES
                    MobileCatalogFilter.LIVE_TV -> item.mediaType == MediaType.LIVE_CHANNEL
                }
                val epgHit = item.epgChannelId?.let { chId ->
                    epgByChannel[chId]?.any {
                        it.title.contains(trimmedQuery, ignoreCase = true) ||
                            it.description.contains(trimmedQuery, ignoreCase = true)
                    }
                } == true
                matchesFilter && (
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
                        item.synopsis.contains(trimmedQuery, ignoreCase = true) ||
                        item.genres.any { it.contains(trimmedQuery, ignoreCase = true) } ||
                        (item.currentProgram?.contains(trimmedQuery, ignoreCase = true) == true) ||
                        epgHit
                    )
            }
        }

        val epgRows = profileFilteredItems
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

        CineLumeUiState(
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
            searchResults = searchResults,
            isCustomizeDialogOpen = transient.isCustomizeDialogOpen,
            backStack = transient.backStack
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CineLumeUiState()
    )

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
        viewModelScope.launch {
            displayPreferencesRepository.setActiveSourceId(sourceId)
            transientState.update {
                it.copy(
                    lastFocusAnchor = null,
                    heroMediaId = null,
                    syncBanner = SyncBannerState.Idle,
                    backStack = listOf(CineLumeDestination.Home),
                    focusRestoreToken = it.focusRestoreToken + 1
                )
            }
            if (sourceId != DefaultIds.DEMO_SOURCE_ID) {
                refreshSourceInBackground(sourceId)
            }
        }
    }

    fun addAndSyncM3uSource(name: String, m3uUrl: String, inlineM3u: String, epgUrl: String) {
        viewModelScope.launch {
            val source = catalogRepository.addM3uSource(name, m3uUrl, inlineM3u, epgUrl)
            displayPreferencesRepository.setActiveSourceId(source.id)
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
            displayPreferencesRepository.setActiveSourceId(source.id)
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

    fun refreshActiveSource() {
        val sourceId = uiState.value.activeSource?.id ?: DefaultIds.DEMO_SOURCE_ID
        refreshSourceInBackground(sourceId)
    }

    fun refreshSourceInBackground(sourceId: String) {
        activeSyncJob?.cancel()
        activeSyncJob = viewModelScope.launch {
            transientState.update { it.copy(syncBanner = SyncBannerState.Syncing) }
            val result = catalogRepository.syncSource(sourceId)
            result.fold(
                onSuccess = { count ->
                    transientState.update { it.copy(syncBanner = SyncBannerState.Updated(count)) }
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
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

    // --- Helpers & Display Preferences ---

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
        transientState.update { it.copy(mobileFilter = filter) }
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
        fun buildPlaybackRequest(
            item: MediaItem,
            selectedVariant: MediaVariant? = null,
            selectedEpisode: Episode? = null
        ): PlaybackRequest? {
            return when (item.mediaType) {
                MediaType.MOVIE -> {
                    val variant = selectedVariant ?: item.defaultVariant ?: return null
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = item.title,
                        subtitle = variant.displayLabel,
                        streamUrl = variant.streamUrl,
                        mediaType = MediaType.MOVIE,
                        startPositionMs = item.resolveResumePositionMs(),
                        variantId = variant.id
                    )
                }
                MediaType.SERIES -> {
                    val episode = selectedEpisode ?: item.activeEpisode ?: return null
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = item.title,
                        subtitle = "T${episode.seasonNumber} E${episode.episodeNumber} • ${episode.title}",
                        streamUrl = episode.streamUrl,
                        mediaType = MediaType.SERIES,
                        startPositionMs = item.resolveResumePositionMs(episode.id),
                        episodeId = episode.id
                    )
                }
                MediaType.LIVE_CHANNEL -> {
                    val variant = selectedVariant ?: item.defaultVariant ?: return null
                    val channelPrefix = item.channelNumber?.let { "CH ${it.toString().padStart(2, '0')} • " }.orEmpty()
                    PlaybackRequest(
                        mediaItemId = item.id,
                        title = "$channelPrefix${item.title}",
                        subtitle = item.currentProgram ?: variant.displayLabel,
                        streamUrl = variant.streamUrl,
                        mediaType = MediaType.LIVE_CHANNEL,
                        startPositionMs = 0L,
                        variantId = variant.id
                    )
                }
            }
        }

        internal fun buildVisibleSections(
            items: List<MediaItem>,
            preferences: DisplayPreferences,
            mobileFilter: MobileCatalogFilter
        ): List<CatalogSection> {
            val filteredItems = when (mobileFilter) {
                MobileCatalogFilter.ALL -> items
                MobileCatalogFilter.MOVIES -> items.filter { it.mediaType == MediaType.MOVIE }
                MobileCatalogFilter.SERIES -> items.filter { it.mediaType == MediaType.SERIES }
                MobileCatalogFilter.LIVE_TV -> items.filter { it.mediaType == MediaType.LIVE_CHANNEL }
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
                        CatalogSection(
                            id = sectionPref.id,
                            titleRes = sectionPref.id.titleRes,
                            items = sectionItems,
                            isWideLayout = sectionPref.id.isWideLayout
                        )
                    }
                }
        }

        fun factory(
            catalogRepository: CatalogRepository,
            displayPreferencesRepository: DisplayPreferencesRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CineLumeViewModel(
                    catalogRepository = catalogRepository,
                    displayPreferencesRepository = displayPreferencesRepository
                ) as T
            }
        }
    }
}
