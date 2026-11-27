package com.cinelume.iptv.ui.mobile

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinelume.iptv.R
import com.cinelume.iptv.ui.components.VoiceSearchButton
import com.cinelume.iptv.data.ImagePrefetcher
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.catalogWaitingForContent
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.GenreCatalogSection
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
import com.cinelume.iptv.player.HeroPreviewUiSnapshot
import com.cinelume.iptv.player.HeroPreviewVideoSurface
import com.cinelume.iptv.ui.components.CatalogCategoryDialog
import com.cinelume.iptv.ui.components.CineLumeArtworkSurface
import com.cinelume.iptv.ui.components.CineLumeBrandMark
import com.cinelume.iptv.ui.components.CineLumeTitleLogoOrText
import com.cinelume.iptv.ui.components.HdrBadge
import com.cinelume.iptv.ui.components.LiveBadge
import com.cinelume.iptv.ui.components.MediaQualityBadge
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.state.CineLumeUiState
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.CinemaSurfaceElevated
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextMuted
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary
import com.cinelume.iptv.ui.tv.HomeScrollMemory

@Composable
fun MobileHomeScreen(
    uiState: CineLumeUiState,
    scrollMemory: HomeScrollMemory,
    onCardFocused: (CatalogSectionId, MediaItem, Int) -> Unit,
    onOpenDetails: (MediaItem, CatalogSectionId, Int) -> Unit,
    onPlayItem: (MediaItem, CatalogSectionId?, Int?) -> Unit,
    onToggleMyList: (String) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (MobileCatalogFilter) -> Unit,
    onTogglePostersOnly: (Boolean) -> Unit,
    onOpenCustomize: () -> Unit,
    heroPreviewSnapshot: HeroPreviewUiSnapshot = HeroPreviewUiSnapshot(),
    onOpenEpg: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenTmdbSettings: () -> Unit = {},
    onSelectCategory: (String?) -> Unit = {},
    onRefreshActiveSource: () -> Unit = {},
    onLoadMoreInSection: (CatalogSectionId) -> Unit = {}
) {
    val context = LocalContext.current
    var showCategoryBrowser by remember { mutableStateOf(false) }
    if (showCategoryBrowser) {
        CatalogCategoryDialog(uiState.availableCategories, false, onSelectCategory) { showCategoryBrowser = false }
    }
    val cardFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val isDemoSource = uiState.activeSource == null || uiState.activeSource.type == SourceType.DEMO
    val showCategoryStrip = uiState.availableCategories.isNotEmpty() && (!isDemoSource || uiState.selectedCategory != null)

    LaunchedEffect(
        uiState.heroItem?.id,
        uiState.sections.size,
        uiState.sections.firstOrNull()?.items?.firstOrNull()?.id
    ) {
        if (!uiState.isCacheInitializing) {
            ImagePrefetcher.prefetchHomeArtwork(
                context = context,
                heroItem = uiState.heroItem,
                sections = uiState.sections
            )
        }
    }

    // Restore exact card scroll & focus when returning from Details or Player
    LaunchedEffect(uiState.focusRestoreToken) {
        if (uiState.focusRestoreToken == 0 || uiState.isSearching) return@LaunchedEffect
        val anchor = uiState.lastFocusAnchor ?: return@LaunchedEffect
        val sectionIndex = uiState.sections.indexOfFirst { it.id == anchor.sectionId }
        if (sectionIndex >= 0) {
            val section = uiState.sections[sectionIndex]
            val itemIndex = section.items.indexOfFirst { it.id == anchor.itemId }
                .takeIf { it >= 0 } ?: anchor.itemIndex.coerceIn(0, section.items.lastIndex)
            val headerOffset = (if (uiState.heroItem != null) 1 else 0) + (if (showCategoryStrip) 1 else 0)
            scrollMemory.verticalListState.scrollToItem(sectionIndex + headerOffset)
            scrollMemory.rowStateFor(section.id).scrollToItem(itemIndex)
            withFrameNanos { }
            runCatching {
                cardFocusRequesters[anchor.cardKey]?.requestFocus()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .statusBarsPadding()
            .testTag("mobile_home_screen")
    ) {
        // Pinned Header & Search Bar — stays visible above soft keyboard at all times
        Surface(
            color = ObsidianBase.copy(alpha = 0.97f),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CineLumeBrandMark(
                            iconSize = 28.dp,
                            showDemoBadge = isDemoSource,
                            compact = true,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenSources,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_nav_sources_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = stringResource(R.string.nav_sources),
                                tint = LumeTeal
                            )
                        }
                        IconButton(
                            onClick = onOpenTmdbSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_nav_tmdb_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.nav_tmdb_settings),
                                tint = LumeAmber
                            )
                        }
                        IconButton(
                            onClick = onOpenProfiles,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_nav_profiles_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = stringResource(R.string.nav_profiles),
                                tint = Color(uiState.activeProfile.avatarColorArgb)
                            )
                        }
                        IconButton(
                            onClick = { onTogglePostersOnly(!uiState.postersOnlyMode) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_toggle_posters_only_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = stringResource(
                                    if (uiState.postersOnlyMode) R.string.action_show_titles
                                    else R.string.action_posters_only
                                ),
                                tint = if (uiState.postersOnlyMode) LumeAmber else TextSecondary
                            )
                        }
                        IconButton(
                            onClick = onOpenCustomize,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_customize_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.action_customize_home),
                                tint = TextPrimary
                            )
                        }
                    }
                }

                if (uiState.syncBanner is SyncBannerState.Syncing || uiState.syncBanner is SyncBannerState.PreservedCache) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CinemaSurfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("mobile_sync_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = if (uiState.syncBanner is SyncBannerState.Syncing) LumeTeal else LumeAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when (uiState.syncBanner) {
                                SyncBannerState.Syncing -> stringResource(R.string.sync_refreshing)
                                is SyncBannerState.PreservedCache -> uiState.syncBanner.reason
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Always-visible search field pinned above keyboard
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = LumeAmber
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChanged("") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mobile_search_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.search_clear),
                                    tint = TextSecondary
                                )
                            }
                        } else {
                            VoiceSearchButton(onResult = onSearchQueryChanged)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LumeAmber,
                        unfocusedBorderColor = CinemaOutline,
                        focusedContainerColor = CinemaSurface,
                        unfocusedContainerColor = CinemaSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = LumeAmber
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mobile_search_input")
                )

                // Quick Category Filter + EPG / History Shortcuts Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val filters = listOf(
                        MobileCatalogFilter.ALL to R.string.filter_all,
                        MobileCatalogFilter.MOVIES to R.string.filter_movies,
                        MobileCatalogFilter.SERIES to R.string.filter_series,
                        MobileCatalogFilter.LIVE_TV to R.string.filter_live
                    )
                    items(filters) { (filter, labelRes) ->
                        val selected = uiState.mobileFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { onFilterSelected(filter) },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LumeAmber,
                                selectedLabelColor = OnLumeAmber,
                                containerColor = CinemaSurfaceElevated,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = CinemaOutline,
                                selectedBorderColor = LumeAmber
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_filter_${filter.name.lowercase()}")
                        )
                    }
                    item(key = "quick_epg") {
                        AssistChip(
                            onClick = onOpenEpg,
                            label = { Text(text = stringResource(R.string.nav_epg)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.LiveTv,
                                    contentDescription = null,
                                    tint = LumeTeal,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = CinemaSurfaceElevated,
                                labelColor = TextPrimary
                            ),
                            border = BorderStroke(1.dp, LumeTeal.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_nav_epg_button")
                        )
                    }
                    item(key = "quick_history") {
                        AssistChip(
                            onClick = onOpenHistory,
                            label = { Text(text = stringResource(R.string.nav_history)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = LumeAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = CinemaSurfaceElevated,
                                labelColor = TextPrimary
                            ),
                            border = BorderStroke(1.dp, CinemaOutline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_nav_history_button")
                        )
                    }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CinemaOutline.copy(alpha = 0.45f))
                )
            }
        }

        // Scrollable Body with IME & Navigation Bar padding
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) {
            if (uiState.isSearching) {
                MobileSearchResultsList(
                    results = uiState.searchResults,
                    onItemClick = { item ->
                        val sectionId = when (item.mediaType) {
                            MediaType.MOVIE -> CatalogSectionId.MOVIES
                            MediaType.SERIES -> CatalogSectionId.SERIES
                            MediaType.LIVE_CHANNEL -> CatalogSectionId.LIVE_TV
                        }
                        onOpenDetails(item, sectionId, 0)
                    }
                )
            } else {
                LazyColumn(
                    state = scrollMemory.verticalListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("mobile_catalog_list"),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    // Featured Hero Card
                    uiState.heroItem?.let { hero ->
                        item(key = "mobile_hero") {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                MobileHeroCard(
                                    item = hero,
                                    logosEnabled = uiState.tmdbSettings.logosEnabled,
                                    heroPreviewSnapshot = heroPreviewSnapshot,
                                    onPlay = {
                                        val anchor = uiState.lastFocusAnchor
                                        onPlayItem(hero, anchor?.sectionId, anchor?.itemIndex)
                                    },
                                    onDetails = {
                                        val anchor = uiState.lastFocusAnchor
                                        onOpenDetails(
                                            hero,
                                            anchor?.sectionId ?: CatalogSectionId.MOVIES,
                                            anchor?.itemIndex ?: 0
                                        )
                                    },
                                    onToggleMyList = { onToggleMyList(hero.id) },
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .widthIn(max = 760.dp)
                                        .padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }

                    // Smart Normalized Category Filter Strip (for real catalogs or active category filter)
                    if (showCategoryStrip) {
                        item(key = "mobile_category_strip") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mobile_category_filter_row")
                            ) {
                                item(key = "cat_all") {
                                    val selected = uiState.selectedCategory == null
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectCategory(null) },
                                        label = { Text(text = stringResource(R.string.category_all)) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = LumeTeal.copy(alpha = 0.24f),
                                            selectedLabelColor = LumeTeal,
                                            containerColor = CinemaSurfaceElevated,
                                            labelColor = TextSecondary
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = CinemaOutline,
                                            selectedBorderColor = LumeTeal
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("category_chip_all")
                                    )
                                }
                                item(key = "cat_browser") {
                                    FilterChip(selected = false, onClick = { showCategoryBrowser = true },
                                        label = { Text("Todas as categorias") },
                                        modifier = Modifier.testTag("category_browser_button"),
                                        colors = FilterChipDefaults.filterChipColors(containerColor = CinemaSurfaceElevated, labelColor = TextSecondary))
                                }
                                items(uiState.availableCategories, key = { it }) { category ->
                                    val selected = uiState.selectedCategory.equals(category, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectCategory(category) },
                                        label = { Text(text = category, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = LumeTeal.copy(alpha = 0.24f),
                                            selectedLabelColor = LumeTeal,
                                            containerColor = CinemaSurfaceElevated,
                                            labelColor = TextSecondary
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = CinemaOutline,
                                            selectedBorderColor = LumeTeal
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("category_chip_$category")
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.sections.isEmpty() && uiState.genreSections.isEmpty()) {
                        item(key = "mobile_empty_state", contentType = "empty_state") {
                            MobileEmptyCatalogCard(
                                selectedCategory = uiState.selectedCategory,
                                waitingForCatalog = catalogWaitingForContent(uiState.isCacheInitializing, uiState.syncBanner),
                                filtered = uiState.mobileFilter != MobileCatalogFilter.ALL || uiState.allItems.isNotEmpty(),
                                onClearCategory = { onSelectCategory(null) },
                                onRetrySync = onRefreshActiveSource,
                                onOpenSources = onOpenSources
                            )
                        }
                    } else {
                        // Dynamic Non-Empty Catalog Sections
                        itemsIndexed(
                            items = uiState.sections,
                            key = { _, section -> section.id.name },
                            contentType = { _, section -> section.id }
                        ) { _, section ->
                            MobileCatalogRail(
                                section = section,
                                rowListState = scrollMemory.rowStateFor(section.id),
                                postersOnlyMode = uiState.postersOnlyMode,
                                anchoredCardKey = uiState.lastFocusAnchor?.cardKey,
                                isActiveSection = uiState.lastFocusAnchor?.sectionId == section.id,
                                focusRequesterFor = { key ->
                                    cardFocusRequesters.getOrPut(key) { FocusRequester() }
                                },
                                onCardFocused = { item, index ->
                                    onCardFocused(section.id, item, index)
                                },
                                onCardClick = { item, index ->
                                    onOpenDetails(item, section.id, index)
                                },
                                onLoadMore = { onLoadMoreInSection(section.id) }
                            )
                        }

                        if (uiState.genreSections.isNotEmpty()) {
                            items(
                                items = uiState.genreSections,
                                key = { "genre_${it.genre}" },
                                contentType = { "genre_rail" }
                            ) { genreSection ->
                                MobileGenreRail(
                                    genreSection = genreSection,
                                    postersOnlyMode = uiState.postersOnlyMode,
                                    onCardFocused = { item, index ->
                                        val fallbackSection = if (item.mediaType == MediaType.SERIES) {
                                            CatalogSectionId.SERIES
                                        } else {
                                            CatalogSectionId.MOVIES
                                        }
                                        onCardFocused(fallbackSection, item, index)
                                    },
                                    onCardClick = { item, index ->
                                        val fallbackSection = if (item.mediaType == MediaType.SERIES) {
                                            CatalogSectionId.SERIES
                                        } else {
                                            CatalogSectionId.MOVIES
                                        }
                                        onOpenDetails(item, fallbackSection, index)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileEmptyCatalogCard(
    selectedCategory: String?,
    waitingForCatalog: Boolean,
    filtered: Boolean,
    onClearCategory: () -> Unit,
    onRetrySync: () -> Unit,
    onOpenSources: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaSurface)
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .padding(20.dp)
            .testTag("home_empty_state"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(when {
                waitingForCatalog -> R.string.home_loading_cache
                selectedCategory != null || filtered -> R.string.home_empty_filter_title
                else -> R.string.home_empty_source_title
            }),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Text(
            text = when {
                waitingForCatalog -> stringResource(R.string.home_waiting_catalog_subtitle)
                selectedCategory != null -> stringResource(R.string.home_empty_category_subtitle, selectedCategory)
                filtered -> stringResource(R.string.home_empty_filter_subtitle)
                else -> stringResource(R.string.home_empty_source_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        if (waitingForCatalog) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (selectedCategory != null) {
                Button(
                    onClick = onClearCategory,
                    colors = ButtonDefaults.buttonColors(containerColor = LumeAmber, contentColor = OnLumeAmber),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_empty_clear_category_button")
                ) {
                    Text(text = stringResource(R.string.action_clear_category))
                }
            } else {
                Button(
                    onClick = onRetrySync,
                    colors = ButtonDefaults.buttonColors(containerColor = LumeAmber, contentColor = OnLumeAmber),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_empty_retry_button")
                ) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_refresh_now))
                }
                OutlinedButton(
                    onClick = onOpenSources,
                    border = BorderStroke(1.dp, CinemaOutline),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_empty_sources_button")
                ) {
                    Text(text = stringResource(R.string.nav_sources), color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun MobileHeroCard(
    item: MediaItem,
    logosEnabled: Boolean,
    heroPreviewSnapshot: HeroPreviewUiSnapshot,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onToggleMyList: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 11.2f)
            .clip(RoundedCornerShape(18.dp))
            .background(CinemaCardSurface)
            .border(1.dp, CinemaOutline.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
            .testTag("mobile_hero_card")
    ) {
        Crossfade(
            targetState = item,
            animationSpec = tween(durationMillis = 280),
            label = "mobile_hero_backdrop_crossfade"
        ) { currentHero ->
            CineLumeArtworkSurface(
                item = currentHero,
                preferBackdrop = true,
                contentDescription = stringResource(R.string.cd_hero_backdrop, currentHero.title),
                targetWidthDp = 480.dp,
                targetHeightDp = 336.dp,
                modifier = Modifier.fillMaxSize()
            )
        }
        HeroPreviewVideoSurface(
            snapshot = heroPreviewSnapshot,
            item = item,
            modifier = Modifier.fillMaxSize()
        )

        // Ambient bottom accent glow + multi-stop reading scrim preserving clear artwork at top
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBase.copy(alpha = 0.25f),
                        0.26f to Color.Transparent,
                        0.50f to ObsidianBase.copy(alpha = 0.72f),
                        0.78f to ObsidianBase.copy(alpha = 0.94f),
                        1.0f to ObsidianBase
                    )
                )
        )
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(x = size.width * 0.16f, y = size.height * 0.72f)
            val radius = size.maxDimension * 0.55f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        item.artPalette.accent.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    LiveBadge()
                    item.channelNumber?.let { ch ->
                        QualityBadge(
                            label = "CH ${ch.toString().padStart(2, '0')}",
                            highlighted = true
                        )
                    }
                    item.genres.firstOrNull()?.let { genre ->
                        QualityBadge(label = genre, modifier = Modifier.widthIn(max = 130.dp))
                    }
                } else {
                    item.highestQualityInfo?.let { info ->
                        MediaQualityBadge(info = info, showOriginHint = true)
                    }
                    item.highestHdrFormat?.let { hdr ->
                        HdrBadge(
                            hdrFormat = hdr,
                            isVerified = item.highestQualityInfo?.isHdrVerified == true
                        )
                    }
                    item.effectiveYear?.let { year ->
                        QualityBadge(label = year.toString())
                    }
                    item.effectiveDurationMinutes?.let { minutes ->
                        QualityBadge(label = formatMobileRuntime(minutes))
                    }
                    item.rating?.takeIf { it.isNotBlank() }?.let { score ->
                        QualityBadge(label = "★ $score", highlighted = true)
                    }
                    item.effectiveMaturityRating?.let { rating ->
                        QualityBadge(label = rating)
                    }
                    if (item.mediaType == MediaType.SERIES && item.seasons.isNotEmpty()) {
                        QualityBadge(label = "${item.seasons.size} Temp.")
                    }
                }
            }

            CineLumeTitleLogoOrText(
                item = item,
                logosEnabled = logosEnabled,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    shadow = Shadow(
                        color = ObsidianBase.copy(alpha = 0.85f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 6f
                    )
                ),
                maxLogoWidth = 240.dp,
                maxLogoHeight = 60.dp,
                maxTextLines = 1,
                modifier = Modifier.testTag("mobile_hero_title")
            )

            Text(
                text = if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    item.currentProgram ?: item.synopsis
                } else {
                    item.synopsis
                },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = TextPrimary.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(1.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumeAmber,
                        contentColor = OnLumeAmber
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("mobile_hero_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            when {
                                item.mediaType == MediaType.LIVE_CHANNEL -> R.string.action_watch_live
                                item.hasContinueWatchingProgress -> R.string.action_resume
                                else -> R.string.action_watch
                            }
                        ), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onDetails,
                    border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.35f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ObsidianBase.copy(alpha = 0.65f),
                        contentColor = TextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("mobile_hero_details_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_details),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = TextPrimary
                    )
                }

                IconButton(
                    onClick = onToggleMyList,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBase.copy(alpha = 0.78f))
                        .border(
                            1.dp,
                            if (item.isInMyList) LumeAmber.copy(alpha = 0.7f) else CinemaOutline,
                            RoundedCornerShape(12.dp)
                        )
                        .testTag("mobile_hero_mylist_button")
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = stringResource(
                            if (item.isInMyList) R.string.action_my_list_added
                            else R.string.action_my_list_add
                        ),
                        tint = if (item.isInMyList) LumeAmber else TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileCatalogRail(
    section: CatalogSection,
    rowListState: LazyListState,
    postersOnlyMode: Boolean,
    anchoredCardKey: String?,
    isActiveSection: Boolean,
    focusRequesterFor: (String) -> FocusRequester,
    onCardFocused: (MediaItem, Int) -> Unit,
    onCardClick: (MediaItem, Int) -> Unit,
    onLoadMore: () -> Unit
) {
    LaunchedEffect(rowListState, section.items.size, section.hasMore) {
        if (!section.hasMore) return@LaunchedEffect
        snapshotFlow { rowListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                if (lastVisible >= (section.items.lastIndex - 5).coerceAtLeast(0)) {
                    onLoadMore()
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rail_${section.id.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(15.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isActiveSection) LumeAmber else CinemaOutline)
            )
            Text(
                text = stringResource(section.titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = section.totalCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }

        LazyRow(
            state = rowListState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = section.items,
                key = { _, item -> "${section.id.name}:${item.id}" },
                contentType = { _, item -> item.mediaType }
            ) { index, item ->
                val cardKey = "${section.id.name}:${item.id}"
                MobileMediaCard(
                    item = item,
                    sectionId = section.id,
                    isWide = section.isWideLayout,
                    postersOnlyMode = postersOnlyMode,
                    isAnchored = anchoredCardKey == cardKey,
                    focusRequester = focusRequesterFor(cardKey),
                    onFocused = { onCardFocused(item, index) },
                    onClick = { onCardClick(item, index) }
                )
            }
        }
    }
}

@Composable
private fun MobileMediaCard(
    item: MediaItem,
    sectionId: CatalogSectionId,
    isWide: Boolean,
    postersOnlyMode: Boolean,
    isAnchored: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val width = if (isWide) 216.dp else 128.dp
    val height = if (isWide) 122.dp else 192.dp

    Column(modifier = Modifier.width(width)) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaCardSurface)
                .border(
                    width = if (isAnchored) 2.dp else 1.dp,
                    color = if (isAnchored) LumeAmber else CinemaOutline.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp)
                )
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .clickable(onClick = onClick)
                .testTag("card_${sectionId.name.lowercase()}_${item.id}")
        ) {
            CineLumeArtworkSurface(
                item = item,
                preferBackdrop = isWide,
                contentDescription = stringResource(R.string.cd_poster_art, item.title),
                targetWidthDp = width,
                targetHeightDp = height,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle bottom edge vignette grounds the progress bar without hiding cover art
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, ObsidianBase.copy(alpha = 0.52f))
                        )
                    )
            )

            if (!postersOnlyMode) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (item.mediaType == MediaType.LIVE_CHANNEL) {
                        LiveBadge()
                    }
                    item.highestQualityInfo?.let { info ->
                        MediaQualityBadge(info = info, compact = true)
                    }
                }
            }

            if (sectionId == CatalogSectionId.CONTINUE_WATCHING && item.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(ObsidianBase.copy(alpha = 0.72f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction)
                            .height(3.5.dp)
                            .background(LumeAmber)
                    )
                }
            }
        }

        if (!postersOnlyMode) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.cinemaTitle,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isAnchored) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = when {
                item.mediaType == MediaType.LIVE_CHANNEL -> item.currentProgram.orEmpty()
                sectionId == CatalogSectionId.CONTINUE_WATCHING && item.activeEpisode != null -> {
                    val ep = item.activeEpisode!!
                    "T${ep.seasonNumber} E${ep.episodeNumber} • ${ep.title}"
                }
                item.mediaType == MediaType.SERIES -> listOfNotNull(
                    item.seasons.size.takeIf { it > 0 }?.let { "$it Temp." },
                    item.genres.firstOrNull()?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                else -> listOfNotNull(
                    item.effectiveYear?.toString(),
                    item.genres.firstOrNull()?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MobileSearchResultsList(
    results: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit
) {
    if (results.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp)
                .testTag("mobile_search_empty"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.search_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.search_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mobile_search_results"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(results, key = { it.id }) { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CinemaSurface)
                    .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                    .clickable { onItemClick(item) }
                    .padding(10.dp)
                    .testTag("search_result_${item.id}"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    CineLumeArtworkSurface(
                        item = item,
                        preferBackdrop = false,
                        contentDescription = stringResource(R.string.cd_poster_art, item.title),
                        targetWidthDp = 64.dp,
                        targetHeightDp = 96.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.mediaType == MediaType.LIVE_CHANNEL) {
                            LiveBadge()
                        }
                        item.highestQualityInfo?.let { info ->
                            MediaQualityBadge(info = info, compact = true)
                        }
                        item.highestHdrFormat?.let { hdr ->
                            HdrBadge(
                                hdrFormat = hdr,
                                isVerified = item.highestQualityInfo?.isHdrVerified == true
                            )
                        }
                        item.effectiveYear?.let { year ->
                            Text(
                                text = year.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                    Text(
                        text = item.cinemaTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.genres.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.mediaType == MediaType.LIVE_CHANNEL) {
                            item.currentProgram ?: item.synopsis
                        } else {
                            item.synopsis
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileGenreRail(
    genreSection: GenreCatalogSection,
    postersOnlyMode: Boolean,
    onCardFocused: (MediaItem, Int) -> Unit,
    onCardClick: (MediaItem, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rail_genre_${genreSection.genre.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(15.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LumeTeal)
            )
            Text(
                text = genreSection.genre,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = genreSection.totalCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = genreSection.items,
                key = { _, item -> "genre:${genreSection.genre}:${item.id}" },
                contentType = { _, item -> item.mediaType }
            ) { index, item ->
                val requester = remember { FocusRequester() }
                MobileMediaCard(
                    item = item,
                    sectionId = if (item.mediaType == MediaType.SERIES) CatalogSectionId.SERIES else CatalogSectionId.MOVIES,
                    isWide = false,
                    postersOnlyMode = postersOnlyMode,
                    isAnchored = false,
                    focusRequester = requester,
                    onFocused = { onCardFocused(item, index) },
                    onClick = { onCardClick(item, index) }
                )
            }
        }
    }
}

private fun formatMobileRuntime(minutes: Int): String {
    if (minutes <= 0) return ""
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0 && m > 0) "${h}h ${m}m"
    else if (h > 0) "${h}h"
    else "$minutes min"
}

