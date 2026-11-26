package com.cinelume.iptv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.player.CineLumePlayerScreen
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
    isTv: Boolean
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Preserved across Details/Player navigation so Home restores exact scroll & card focus
    val scrollMemory = remember { HomeScrollMemory() }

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
                        sectionPreferences = uiState.sectionPreferences,
                        onTogglePostersOnly = viewModel::setPostersOnlyMode,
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
