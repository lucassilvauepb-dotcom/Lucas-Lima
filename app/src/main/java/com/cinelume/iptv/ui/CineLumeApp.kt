package com.cinelume.iptv.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cinelume.iptv.R
import com.cinelume.iptv.data.StartupMetrics
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.player.CineLumePlayerScreen
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.player.HeroPreviewBackendFactory
import com.cinelume.iptv.player.HeroPreviewCoordinator
import com.cinelume.iptv.ui.components.CineLumeBrandMark
import com.cinelume.iptv.ui.components.CustomizeHomeDialog
import com.cinelume.iptv.ui.mobile.MobileDetailsScreen
import com.cinelume.iptv.ui.mobile.MobileHomeScreen
import com.cinelume.iptv.ui.screens.EpgGuideScreen
import com.cinelume.iptv.ui.screens.HistoryScreen
import com.cinelume.iptv.ui.screens.OnboardingScreen
import com.cinelume.iptv.ui.screens.ProfilesScreen
import com.cinelume.iptv.ui.screens.SourcesScreen
import com.cinelume.iptv.ui.screens.TmdbSettingsScreen
import com.cinelume.iptv.ui.screens.TvSearchScreen
import com.cinelume.iptv.ui.state.CineLumeDestination
import com.cinelume.iptv.ui.state.CineLumeViewModel
import com.cinelume.iptv.ui.theme.CineLumeTheme
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.TextSecondary
import com.cinelume.iptv.ui.tv.HomeScrollMemory
import com.cinelume.iptv.ui.tv.TvDetailsScreen
import com.cinelume.iptv.ui.tv.TvHomeScreen

@Composable
fun CineLumeApp(
    viewModel: CineLumeViewModel,
    isTv: Boolean,
    heroPreviewBackendFactory: ((Context) -> HeroPreviewBackend)? = null,
    heroPreviewDwellMs: Long = HeroPreviewCoordinator.DEFAULT_DWELL_DELAY_MS
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Preserved across Details/Player navigation so Home restores exact scroll & card focus
    val scrollMemory = remember { HomeScrollMemory() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewScope = rememberCoroutineScope()
    val heroPreviewCoordinator = remember(context, heroPreviewBackendFactory, heroPreviewDwellMs) {
        val backend = heroPreviewBackendFactory?.invoke(context)
            ?: HeroPreviewBackendFactory.create(context)
        HeroPreviewCoordinator(
            backend = backend,
            scope = previewScope,
            dwellDelayMs = heroPreviewDwellMs
        )
    }
    val heroPreviewSnapshot by heroPreviewCoordinator.snapshot.collectAsStateWithLifecycle()
    var isLifecycleActive by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner, heroPreviewCoordinator) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleActive = true
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    isLifecycleActive = false
                    heroPreviewCoordinator.deactivateAndRelease()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            heroPreviewCoordinator.deactivateAndRelease()
        }
    }

    val isHomePreviewActive = uiState.hasCompletedOnboarding &&
        uiState.currentDestination is CineLumeDestination.Home &&
        !uiState.isCustomizeDialogOpen &&
        isLifecycleActive &&
        (isTv || !uiState.isSearching)

    LaunchedEffect(
        isHomePreviewActive,
        uiState.heroVideoPreviewEnabled,
        uiState.heroItem?.id,
        uiState.heroItem?.previewUrl
    ) {
        heroPreviewCoordinator.updateTarget(
            isHomeActive = isHomePreviewActive,
            isPreviewEnabled = uiState.heroVideoPreviewEnabled,
            heroItem = uiState.heroItem
        )
    }

    LaunchedEffect(uiState.isCacheInitializing) {
        if (!uiState.isCacheInitializing) {
            withFrameNanos { }
            StartupMetrics.markFirstMeaningfulFrame(isOfflineFallback = uiState.isOfflineMode)
            runCatching { (context as? Activity)?.reportFullyDrawn() }
        }
    }

    CineLumeTheme(isTv = isTv) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBase)
        ) {
            if (uiState.isCacheInitializing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("startup_cache_loading"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CineLumeBrandMark(iconSize = 36.dp, showDemoBadge = false)
                        CircularProgressIndicator(
                            color = LumeAmber,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_loading_cache),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else if (!uiState.hasCompletedOnboarding) {
                OnboardingScreen(
                    isTv = isTv,
                    onAddSource = viewModel::openAddSourceFromOnboarding,
                    onExploreDemo = viewModel::exploreDemoFromOnboarding
                )
            } else {
                Crossfade(
                    targetState = uiState.currentDestination,
                    animationSpec = tween(durationMillis = 220),
                    label = "cinelume_screen_transition"
                ) { destination ->
                    when (destination) {
                        CineLumeDestination.Home -> {
                            if (isTv) {
                                TvHomeScreen(
                                    uiState = uiState,
                                    scrollMemory = scrollMemory,
                                    onCardFocused = viewModel::onCardFocused,
                                    onOpenDetails = { item, sectionId, index ->
                                        viewModel.openDetails(item.id, sectionId, index)
                                    },
                                    onPlayItem = { item, sectionId, index ->
                                        heroPreviewCoordinator.deactivateAndRelease()
                                        viewModel.playMedia(
                                            item = item,
                                            sourceSectionId = sectionId,
                                            sourceIndex = index
                                        )
                                    },
                                    onToggleMyList = viewModel::toggleMyList,
                                    onTogglePostersOnly = viewModel::setPostersOnlyMode,
                                    onOpenCustomize = { viewModel.setCustomizeDialogOpen(true) },
                                    heroPreviewSnapshot = heroPreviewSnapshot,
                                    onOpenSearch = { viewModel.openDestination(CineLumeDestination.TvSearch) },
                                    onOpenEpg = { viewModel.openDestination(CineLumeDestination.EpgGuide) },
                                    onOpenHistory = { viewModel.openDestination(CineLumeDestination.History) },
                                    onOpenSources = { viewModel.openDestination(CineLumeDestination.Sources) },
                                    onOpenProfiles = { viewModel.openDestination(CineLumeDestination.Profiles) },
                                    onOpenTmdbSettings = { viewModel.openDestination(CineLumeDestination.TmdbSettings) },
                                    onSelectCategory = viewModel::selectCategory,
                                    onFilterSelected = viewModel::onMobileFilterSelected,
                                    onRefreshActiveSource = viewModel::refreshActiveSource,
                                    onLoadMoreInSection = viewModel::loadMoreInSection
                                )
                            } else {
                                MobileHomeScreen(
                                    uiState = uiState,
                                    scrollMemory = scrollMemory,
                                    onCardFocused = viewModel::onCardFocused,
                                    onOpenDetails = { item, sectionId, index ->
                                        viewModel.openDetails(item.id, sectionId, index)
                                    },
                                    onPlayItem = { item, sectionId, index ->
                                        heroPreviewCoordinator.deactivateAndRelease()
                                        viewModel.playMedia(
                                            item = item,
                                            sourceSectionId = sectionId,
                                            sourceIndex = index
                                        )
                                    },
                                    onToggleMyList = viewModel::toggleMyList,
                                    onSearchQueryChanged = viewModel::onSearchQueryChanged,
                                    onFilterSelected = viewModel::onMobileFilterSelected,
                                    onTogglePostersOnly = viewModel::setPostersOnlyMode,
                                    onOpenCustomize = { viewModel.setCustomizeDialogOpen(true) },
                                    heroPreviewSnapshot = heroPreviewSnapshot,
                                    onOpenEpg = { viewModel.openDestination(CineLumeDestination.EpgGuide) },
                                    onOpenHistory = { viewModel.openDestination(CineLumeDestination.History) },
                                    onOpenSources = { viewModel.openDestination(CineLumeDestination.Sources) },
                                    onOpenProfiles = { viewModel.openDestination(CineLumeDestination.Profiles) },
                                    onOpenTmdbSettings = { viewModel.openDestination(CineLumeDestination.TmdbSettings) },
                                    onSelectCategory = viewModel::selectCategory,
                                    onRefreshActiveSource = viewModel::refreshActiveSource,
                                    onLoadMoreInSection = viewModel::loadMoreInSection
                                )
                            }
                        }

                        is CineLumeDestination.Details -> {
                            val item = uiState.allItems.find { it.id == destination.mediaId }
                                ?: viewModel.getMediaById(destination.mediaId)
                            if (item != null) {
                                val isLoadingEpisodes = item.id in uiState.loadingSeriesIds
                                val episodesLoadError = uiState.seriesEpisodeErrors[item.id]
                                val (similarItems, recommendedItems) = remember(item, uiState.allItems) {
                                    CineLumeViewModel.computeRelatedItems(item, uiState.allItems)
                                }
                                val launchOfficialTrailer: (com.cinelume.iptv.domain.model.TmdbTrailer) -> Unit = { trailer ->
                                    heroPreviewCoordinator.deactivateAndRelease()
                                    val trailerIntent = Intent(Intent.ACTION_VIEW, Uri.parse(trailer.externalUrl)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    val launched = runCatching {
                                        context.startActivity(trailerIntent)
                                    }.isSuccess
                                    if (!launched) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.details_trailer_unavailable),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                if (isTv) {
                                    TvDetailsScreen(
                                        item = item,
                                        onPlayMovieVariant = { variant ->
                                            viewModel.playMedia(item = item, selectedVariant = variant)
                                        },
                                        onPlayEpisode = { episode ->
                                            viewModel.playMedia(item = item, selectedEpisode = episode)
                                        },
                                        onPlayLive = {
                                            viewModel.playMedia(item = item)
                                        },
                                        onToggleMyList = { viewModel.toggleMyList(item.id) },
                                        onBack = { viewModel.navigateBack() },
                                        isLoadingEpisodes = isLoadingEpisodes,
                                        episodesLoadError = episodesLoadError,
                                        onRetryLoadEpisodes = { viewModel.loadSeriesEpisodesIfNeeded(item.id) },
                                        logosEnabled = uiState.tmdbSettings.logosEnabled,
                                        trailersEnabled = uiState.tmdbSettings.trailersEnabled,
                                        castEnabled = uiState.tmdbSettings.castEnabled,
                                        similarItems = similarItems,
                                        recommendedItems = recommendedItems,
                                        onWatchTrailer = launchOfficialTrailer,
                                        onOpenRelatedItem = { related -> viewModel.openDetails(related.id) },
                                        onSeasonSelected = { seasonNum ->
                                            viewModel.loadTmdbSeasonMetadataIfNeeded(item.id, seasonNum)
                                        }
                                    )
                                } else {
                                    MobileDetailsScreen(
                                        item = item,
                                        onPlayMovieVariant = { variant ->
                                            viewModel.playMedia(item = item, selectedVariant = variant)
                                        },
                                        onPlayEpisode = { episode ->
                                            viewModel.playMedia(item = item, selectedEpisode = episode)
                                        },
                                        onPlayLive = {
                                            viewModel.playMedia(item = item)
                                        },
                                        onToggleMyList = { viewModel.toggleMyList(item.id) },
                                        onBack = { viewModel.navigateBack() },
                                        isLoadingEpisodes = isLoadingEpisodes,
                                        episodesLoadError = episodesLoadError,
                                        onRetryLoadEpisodes = { viewModel.loadSeriesEpisodesIfNeeded(item.id) },
                                        logosEnabled = uiState.tmdbSettings.logosEnabled,
                                        trailersEnabled = uiState.tmdbSettings.trailersEnabled,
                                        castEnabled = uiState.tmdbSettings.castEnabled,
                                        similarItems = similarItems,
                                        recommendedItems = recommendedItems,
                                        onWatchTrailer = launchOfficialTrailer,
                                        onOpenRelatedItem = { related -> viewModel.openDetails(related.id) },
                                        onSeasonSelected = { seasonNum ->
                                            viewModel.loadTmdbSeasonMetadataIfNeeded(item.id, seasonNum)
                                        }
                                    )
                                }
                            } else {
                                viewModel.navigateBack()
                            }
                        }

                        is CineLumeDestination.Player -> {
                            CineLumePlayerScreen(
                                request = destination.request,
                                isTv = isTv,
                                hasNextEpisode = viewModel.hasNextEpisode(
                                    mediaId = destination.request.mediaItemId,
                                    currentEpisodeId = destination.request.episodeId
                                ),
                                onProgressUpdate = viewModel::onPlaybackProgress,
                                onNextEpisode = {
                                    viewModel.switchToNextEpisode(destination.request)
                                },
                                onSwitchChannel = { offset ->
                                    viewModel.switchLiveChannel(destination.request, offset)
                                },
                                onBack = { viewModel.navigateBack() },
                                onTelemetryVerified = viewModel::onPlaybackTelemetryVerified,
                                voiceSessionEnabled = destination == uiState.currentDestination
                            )
                        }

                        CineLumeDestination.Sources -> {
                            SourcesScreen(
                                sources = uiState.sources,
                                activeSourceId = uiState.activeSource?.id,
                                syncBanner = uiState.syncBanner,
                                isTv = isTv,
                                onSelectSource = viewModel::selectSource,
                                onAddM3u = viewModel::addAndSyncM3uSource,
                                onAddXtream = viewModel::addAndSyncXtreamSource,
                                onRefreshSource = viewModel::refreshSourceInBackground,
                                onDeleteSource = viewModel::deleteSource,
                                onUpdateAutoSync = viewModel::updateSourceAutoSync,
                                onBack = { viewModel.navigateBack() }
                            )
                        }

                        CineLumeDestination.Profiles -> {
                            ProfilesScreen(
                                profiles = uiState.profiles,
                                activeProfileId = uiState.activeProfile.id,
                                isTv = isTv,
                                onSelectProfile = viewModel::selectProfile,
                                onCreateProfile = viewModel::createProfile,
                                onDeleteProfile = viewModel::deleteProfile,
                                onBack = { viewModel.navigateBack() }
                            )
                        }

                        CineLumeDestination.EpgGuide -> {
                            EpgGuideScreen(
                                epgRows = uiState.epgRows,
                                isTv = isTv,
                                onWatchChannel = { channel ->
                                    heroPreviewCoordinator.deactivateAndRelease()
                                    viewModel.playMedia(channel)
                                },
                                onBack = { viewModel.navigateBack() }
                            )
                        }

                        CineLumeDestination.History -> {
                            HistoryScreen(
                                profileName = uiState.activeProfile.name,
                                entries = uiState.history,
                                isTv = isTv,
                                onOpenMedia = { mediaId ->
                                    viewModel.openDetails(mediaId)
                                },
                                onClearHistory = viewModel::clearHistory,
                                onBack = { viewModel.navigateBack() }
                            )
                        }

                        CineLumeDestination.TvSearch -> {
                            TvSearchScreen(
                                query = uiState.searchQuery,
                                results = uiState.searchResults,
                                onQueryChange = viewModel::onSearchQueryChanged,
                                onSelectItem = { item ->
                                    val sectionId = when (item.mediaType) {
                                        MediaType.MOVIE -> CatalogSectionId.MOVIES
                                        MediaType.SERIES -> CatalogSectionId.SERIES
                                        MediaType.LIVE_CHANNEL -> CatalogSectionId.LIVE_TV
                                    }
                                    viewModel.openDetails(item.id, sectionId, 0)
                                },
                                onBack = { viewModel.navigateBack() }
                            )
                        }

                        CineLumeDestination.TmdbSettings -> {
                            TmdbSettingsScreen(
                                settings = uiState.tmdbSettings,
                                cacheStats = uiState.tmdbCacheStats,
                                diagnostic = uiState.tmdbDiagnostic,
                                isSyncing = uiState.isTmdbSyncing,
                                isTestingConnection = uiState.isTmdbTestingConnection,
                                statusMessage = uiState.tmdbStatusMessage,
                                isTv = isTv,
                                onSetEnabled = viewModel::setTmdbEnabled,
                                onSaveCredential = viewModel::saveTmdbCredential,
                                onClearCredential = viewModel::clearTmdbCredential,
                                onSelectLanguage = viewModel::setTmdbPreferredLanguage,
                                onSelectQuality = viewModel::setTmdbImageQuality,
                                onSetLogosEnabled = viewModel::setTmdbLogosEnabled,
                                onSetTrailersEnabled = viewModel::setTmdbTrailersEnabled,
                                onSetCastEnabled = viewModel::setTmdbCastEnabled,
                                onRefreshMetadata = viewModel::refreshTmdbMetadataNow,
                                onClearTmdbCache = viewModel::clearTmdbCacheOnly,
                                onTestConnection = viewModel::testTmdbConnection,
                                onBack = { viewModel.navigateBack() }
                            )
                        }
                    }
                }

                if (uiState.isCustomizeDialogOpen) {
                    CustomizeHomeDialog(
                        postersOnlyMode = uiState.postersOnlyMode,
                        heroVideoPreviewEnabled = uiState.heroVideoPreviewEnabled,
                        sectionPreferences = uiState.sectionPreferences,
                        onTogglePostersOnly = viewModel::setPostersOnlyMode,
                        onToggleHeroVideoPreview = viewModel::setHeroVideoPreviewEnabled,
                        onToggleSectionVisibility = viewModel::toggleSectionVisibility,
                        onMoveSection = viewModel::moveSection,
                        onResetDefaults = viewModel::resetDisplayPreferences,
                        onDismiss = { viewModel.setCustomizeDialogOpen(false) }
                    )
                }
            }
        }
    }
}
