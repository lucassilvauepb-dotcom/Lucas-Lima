package com.cinelume.iptv.ui

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.player.CineLumePlayerScreen
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.player.HeroPreviewBackendFactory
import com.cinelume.iptv.player.HeroPreviewCoordinator
import com.cinelume.iptv.ui.components.CustomizeHomeDialog
import com.cinelume.iptv.ui.mobile.MobileDetailsScreen
import com.cinelume.iptv.ui.mobile.MobileHomeScreen
import com.cinelume.iptv.ui.screens.EpgGuideScreen
import com.cinelume.iptv.ui.screens.HistoryScreen
import com.cinelume.iptv.ui.screens.OnboardingScreen
import com.cinelume.iptv.ui.screens.ProfilesScreen
import com.cinelume.iptv.ui.screens.SourcesScreen
import com.cinelume.iptv.ui.screens.TvSearchScreen
import com.cinelume.iptv.ui.state.CineLumeDestination
import com.cinelume.iptv.ui.state.CineLumeViewModel
import com.cinelume.iptv.ui.theme.CineLumeTheme
import com.cinelume.iptv.ui.theme.ObsidianBase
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

    CineLumeTheme(isTv = isTv) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBase)
        ) {
            if (!uiState.hasCompletedOnboarding) {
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
                                    onOpenProfiles = { viewModel.openDestination(CineLumeDestination.Profiles) }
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
                                    onOpenProfiles = { viewModel.openDestination(CineLumeDestination.Profiles) }
                                )
                            }
                        }

                        is CineLumeDestination.Details -> {
                            val item = uiState.allItems.find { it.id == destination.mediaId }
                                ?: viewModel.getMediaById(destination.mediaId)
                            if (item != null) {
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
                                        onBack = { viewModel.navigateBack() }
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
                                        onBack = { viewModel.navigateBack() }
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
                                onBack = { viewModel.navigateBack() }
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
