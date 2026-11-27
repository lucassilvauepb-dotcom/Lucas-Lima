package com.cinelume.iptv.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import com.cinelume.iptv.R
import com.cinelume.iptv.data.ImagePrefetcher
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.catalogWaitingForContent
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.GenreCatalogSection
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.MediaType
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
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeAmberBright
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextMuted
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

class HomeScrollMemory {
    val verticalListState = LazyListState()
    private val rowStates = mutableMapOf<CatalogSectionId, LazyListState>()

    fun rowStateFor(sectionId: CatalogSectionId): LazyListState =
        rowStates.getOrPut(sectionId) { LazyListState() }
}

@Composable
fun TvHomeScreen(
    uiState: CineLumeUiState,
    scrollMemory: HomeScrollMemory,
    onCardFocused: (CatalogSectionId, MediaItem, Int) -> Unit,
    onOpenDetails: (MediaItem, CatalogSectionId, Int) -> Unit,
    onPlayItem: (MediaItem, CatalogSectionId?, Int?) -> Unit,
    onToggleMyList: (String) -> Unit,
    onTogglePostersOnly: (Boolean) -> Unit,
    onOpenCustomize: () -> Unit,
    heroPreviewSnapshot: HeroPreviewUiSnapshot = HeroPreviewUiSnapshot(),
    onOpenSearch: () -> Unit = {},
    onOpenEpg: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenTmdbSettings: () -> Unit = {},
    onSelectCategory: (String?) -> Unit = {},
    onFilterSelected: (MobileCatalogFilter) -> Unit = {},
    onRefreshActiveSource: () -> Unit = {},
    onLoadMoreInSection: (CatalogSectionId) -> Unit = {}
) {
    val context = LocalContext.current
    var showCategoryBrowser by remember { mutableStateOf(false) }
    if (showCategoryBrowser) {
        CatalogCategoryDialog(uiState.availableCategories, true, onSelectCategory) { showCategoryBrowser = false }
    }
    val cardFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val isDemoSource = uiState.activeSource == null || uiState.activeSource.type == SourceType.DEMO
    var showCategoryStripOnDemo by remember { mutableStateOf(false) }
    val showCategoryRow = uiState.availableCategories.isNotEmpty() &&
        (!isDemoSource || uiState.selectedCategory != null || showCategoryStripOnDemo)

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

    // Deterministic focus & scroll restoration on initial load and whenever returning to Home
    LaunchedEffect(uiState.focusRestoreToken, uiState.isCacheInitializing, uiState.sections.isNotEmpty()) {
        val anchor = uiState.lastFocusAnchor
        val targetSectionIndex = if (anchor != null) {
            uiState.sections.indexOfFirst { it.id == anchor.sectionId }
                .takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        val targetSection = uiState.sections.getOrNull(targetSectionIndex) ?: return@LaunchedEffect
        val targetItemIndex = if (anchor != null && targetSection.id == anchor.sectionId) {
            targetSection.items.indexOfFirst { it.id == anchor.itemId }
                .takeIf { it >= 0 } ?: anchor.itemIndex.coerceIn(0, targetSection.items.lastIndex)
        } else {
            0
        }
        val targetItem = targetSection.items.getOrNull(targetItemIndex) ?: return@LaunchedEffect

        // Ensure vertical rail and horizontal card are scrolled into viewport
        val categoryOffset = if (showCategoryRow) 1 else 0
        scrollMemory.verticalListState.scrollToItem(targetSectionIndex + categoryOffset)
        scrollMemory.rowStateFor(targetSection.id).scrollToItem(targetItemIndex)

        // Wait one composition/layout frame so the FocusRequester node is attached
        withFrameNanos { }
        val key = "${targetSection.id.name}:${targetItem.id}"
        runCatching {
            cardFocusRequesters[key]?.requestFocus()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .testTag("tv_home_screen")
    ) {
        val heroHeight = (maxHeight * 0.50f).coerceIn(256.dp, 368.dp)

        Column(modifier = Modifier.fillMaxSize()) {
            val hero = uiState.heroItem
            if (hero != null) {
                // Wide Cinematic Hero Spotlight (keeps first row immediately visible below)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                ) {
                    TvHeroSpotlight(
                        item = hero,
                        logosEnabled = uiState.tmdbSettings.logosEnabled,
                        heroPreviewSnapshot = heroPreviewSnapshot,
                        isDemoSource = isDemoSource,
                        activeProfileName = uiState.activeProfile.name,
                        syncBanner = uiState.syncBanner,
                        postersOnlyMode = uiState.postersOnlyMode,
                        showCategoryToggle = uiState.availableCategories.isNotEmpty() && isDemoSource,
                        onToggleCategories = { showCategoryStripOnDemo = !showCategoryStripOnDemo },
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
                        onTogglePostersOnly = { onTogglePostersOnly(!uiState.postersOnlyMode) },
                        onOpenCustomize = onOpenCustomize,
                        onOpenSearch = onOpenSearch,
                        onOpenEpg = onOpenEpg,
                        onOpenHistory = onOpenHistory,
                        onOpenSources = onOpenSources,
                        onOpenProfiles = onOpenProfiles,
                        onOpenTmdbSettings = onOpenTmdbSettings
                    )
                }
            } else {
                // Top navigation bar remains accessible even when a real source has 0 items
                TvTopHeaderBar(
                    isDemoSource = isDemoSource,
                    activeProfileName = uiState.activeProfile.name,
                    syncBanner = uiState.syncBanner,
                    postersOnlyMode = uiState.postersOnlyMode,
                    showCategoryToggle = false,
                    onToggleCategories = {},
                    onTogglePostersOnly = { onTogglePostersOnly(!uiState.postersOnlyMode) },
                    onOpenCustomize = onOpenCustomize,
                    onOpenSearch = onOpenSearch,
                    onOpenEpg = onOpenEpg,
                    onOpenHistory = onOpenHistory,
                    onOpenSources = onOpenSources,
                    onOpenProfiles = onOpenProfiles,
                    onOpenTmdbSettings = onOpenTmdbSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp, vertical = 14.dp)
                )
            }

            // Catalog Rails (first row visible without scrolling)
            LazyColumn(
                state = scrollMemory.verticalListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("tv_catalog_rails"),
                contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showCategoryRow) {
                    item(key = "tv_category_strip") {
                        Column {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(MobileCatalogFilter.entries, key = { it.name }) { filter ->
                                    val label = stringResource(when (filter) {
                                        MobileCatalogFilter.ALL -> R.string.filter_all
                                        MobileCatalogFilter.MOVIES -> R.string.filter_movies
                                        MobileCatalogFilter.SERIES -> R.string.filter_series
                                        MobileCatalogFilter.LIVE_TV -> R.string.filter_live
                                    })
                                    TvCategoryChip(label, uiState.mobileFilter == filter,
                                        "tv_type_${filter.name}", { onFilterSelected(filter) })
                                }
                            }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_category_filter_row")
                        ) {
                            item(key = "cat_all") {
                                val selected = uiState.selectedCategory == null
                                TvCategoryChip(
                                    label = stringResource(R.string.category_all),
                                    selected = selected,
                                    testTag = "category_chip_all",
                                    onClick = { onSelectCategory(null) }
                                )
                            }
                            item(key = "cat_browser") {
                                TvCategoryChip("Todas as categorias", false, "category_browser_button") { showCategoryBrowser = true }
                            }
                            items(uiState.availableCategories, key = { it }) { category ->
                                val selected = uiState.selectedCategory.equals(category, ignoreCase = true)
                                TvCategoryChip(
                                    label = category,
                                    selected = selected,
                                    testTag = "category_chip_$category",
                                    onClick = { onSelectCategory(category) }
                                )
                            }
                        }
                        }
                    }
                }

                if (uiState.sections.isEmpty() && uiState.genreSections.isEmpty()) {
                    item(key = "tv_empty_state", contentType = "empty_state") {
                        TvEmptyCatalogCard(
                            selectedCategory = uiState.selectedCategory,
                            waitingForCatalog = catalogWaitingForContent(uiState.isCacheInitializing, uiState.syncBanner),
                            filtered = uiState.mobileFilter != MobileCatalogFilter.ALL || uiState.allItems.isNotEmpty(),
                            onClearCategory = { onSelectCategory(null) },
                            onRetrySync = onRefreshActiveSource,
                            onOpenSources = onOpenSources
                        )
                    }
                } else {
                    itemsIndexed(
                        items = uiState.sections,
                        key = { _, section -> section.id.name },
                        contentType = { _, section -> section.id }
                    ) { _, section ->
                        TvCatalogRail(
                            section = section,
                            rowListState = scrollMemory.rowStateFor(section.id),
                            postersOnlyMode = uiState.postersOnlyMode,
                            focusedCardKey = uiState.lastFocusAnchor?.cardKey,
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
                            TvGenreRail(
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

@Composable
private fun TvHeroSpotlight(
    item: MediaItem,
    logosEnabled: Boolean,
    heroPreviewSnapshot: HeroPreviewUiSnapshot,
    isDemoSource: Boolean,
    activeProfileName: String,
    syncBanner: SyncBannerState,
    postersOnlyMode: Boolean,
    showCategoryToggle: Boolean,
    onToggleCategories: () -> Unit,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onToggleMyList: () -> Unit,
    onTogglePostersOnly: () -> Unit,
    onOpenCustomize: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenEpg: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenTmdbSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .testTag("tv_hero_spotlight")
    ) {
        // End-weighted cinema backdrop stage prevents extreme horizontal stretching and preserves reading contrast
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.76f)
                .fillMaxSize()
        ) {
            Crossfade(
                targetState = item,
                animationSpec = tween(durationMillis = 320),
                label = "tv_hero_backdrop_crossfade"
            ) { currentHero ->
                CineLumeArtworkSurface(
                    item = currentHero,
                    preferBackdrop = true,
                    contentDescription = stringResource(R.string.cd_hero_backdrop, currentHero.title),
                    targetWidthDp = 720.dp,
                    targetHeightDp = 360.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            HeroPreviewVideoSurface(
                snapshot = heroPreviewSnapshot,
                item = item,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle ambient cinema projector glow anchored at artwork transition
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(x = size.width * 0.34f, y = size.height * 0.55f)
            val radius = size.maxDimension * 0.45f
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

        // Smooth multi-stop left-to-right reading feather scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ObsidianBase,
                        0.26f to ObsidianBase,
                        0.44f to ObsidianBase.copy(alpha = 0.88f),
                        0.66f to ObsidianBase.copy(alpha = 0.34f),
                        0.95f to Color.Transparent
                    )
                )
        )

        // Top protective scrim for D-Pad navigation bar
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBase.copy(alpha = 0.72f),
                        0.32f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to ObsidianBase
                    )
                )
        )

        // Top Bar: Brand + Sync Indicator + Quick TV D-Pad Navigation
        TvTopHeaderBar(
            isDemoSource = isDemoSource,
            activeProfileName = activeProfileName,
            syncBanner = syncBanner,
            postersOnlyMode = postersOnlyMode,
            showCategoryToggle = showCategoryToggle,
            onToggleCategories = onToggleCategories,
            onTogglePostersOnly = onTogglePostersOnly,
            onOpenCustomize = onOpenCustomize,
            onOpenSearch = onOpenSearch,
            onOpenEpg = onOpenEpg,
            onOpenHistory = onOpenHistory,
            onOpenSources = onOpenSources,
            onOpenProfiles = onOpenProfiles,
            onOpenTmdbSettings = onOpenTmdbSettings,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 44.dp, vertical = 12.dp)
        )

        // Hero Content (10-foot legible hierarchy over dark obsidian stage)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.56f)
                .padding(start = 48.dp, end = 24.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    LiveBadge()
                    item.channelNumber?.let { ch ->
                        QualityBadge(
                            label = "CH ${ch.toString().padStart(2, '0')}",
                            highlighted = true
                        )
                    }
                    item.genres.firstOrNull()?.let { genre ->
                        QualityBadge(label = genre, modifier = Modifier.widthIn(max = 150.dp))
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
                        QualityBadge(label = formatRuntimeLabel(minutes))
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
                textStyle = MaterialTheme.typography.displayMedium.copy(
                    shadow = Shadow(
                        color = ObsidianBase.copy(alpha = 0.85f),
                        offset = Offset(0f, 2f),
                        blurRadius = 8f
                    )
                ),
                maxLogoWidth = 300.dp,
                maxLogoHeight = 76.dp,
                maxTextLines = 1,
                modifier = Modifier.testTag("tv_hero_title")
            )

            Text(
                text = if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    item.currentProgram ?: item.synopsis
                } else {
                    item.synopsis
                },
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = TextPrimary.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.colors(
                        containerColor = LumeAmber,
                        contentColor = OnLumeAmber,
                        focusedContainerColor = LumeAmberBright,
                        focusedContentColor = OnLumeAmber
                    ),
                    glow = ButtonDefaults.glow(
                        focusedGlow = Glow(elevationColor = LumeAmber.copy(alpha = 0.45f), elevation = 14.dp)
                    ),
                    modifier = Modifier.testTag("tv_hero_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            when {
                                item.mediaType == MediaType.LIVE_CHANNEL -> R.string.action_watch_live
                                item.hasContinueWatchingProgress -> R.string.action_resume
                                else -> R.string.action_watch
                            }
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onDetails,
                    border = OutlinedButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, TextPrimary.copy(alpha = 0.32f))),
                        focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                    ),
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ObsidianBase.copy(alpha = 0.72f),
                        contentColor = TextPrimary,
                        focusedContainerColor = CinemaCardSurface,
                        focusedContentColor = TextPrimary
                    ),
                    modifier = Modifier.testTag("tv_hero_details_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_details),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onToggleMyList,
                    border = OutlinedButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, TextPrimary.copy(alpha = 0.32f))),
                        focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                    ),
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ObsidianBase.copy(alpha = 0.72f),
                        contentColor = if (item.isInMyList) LumeAmber else TextPrimary,
                        focusedContainerColor = CinemaCardSurface,
                        focusedContentColor = LumeAmber
                    ),
                    modifier = Modifier.testTag("tv_hero_mylist_button")
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = stringResource(
                            if (item.isInMyList) R.string.action_my_list_added else R.string.action_my_list_add
                        ),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvCatalogRail(
    section: CatalogSection,
    rowListState: LazyListState,
    postersOnlyMode: Boolean,
    focusedCardKey: String?,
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
            .testTag("rail_${section.id.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isActiveSection) LumeAmber else CinemaOutline)
            )
            Text(
                text = stringResource(section.titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = if (isActiveSection) TextPrimary else TextPrimary.copy(alpha = 0.90f)
            )
            Text(
                text = section.totalCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }

        // Generous vertical & horizontal contentPadding prevents any clipping or row shifting on 1.055x focus scale
        LazyRow(
            state = rowListState,
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = section.items,
                key = { _, item -> "${section.id.name}:${item.id}" },
                contentType = { _, item -> item.mediaType }
            ) { index, item ->
                val cardKey = "${section.id.name}:${item.id}"
                TvMediaCard(
                    item = item,
                    sectionId = section.id,
                    isWide = section.isWideLayout,
                    postersOnlyMode = postersOnlyMode,
                    isAnchor = focusedCardKey == cardKey,
                    focusRequester = focusRequesterFor(cardKey),
                    onFocused = { onCardFocused(item, index) },
                    onClick = { onCardClick(item, index) }
                )
            }
        }
    }
}

@Composable
private fun TvMediaCard(
    item: MediaItem,
    sectionId: CatalogSectionId,
    isWide: Boolean,
    postersOnlyMode: Boolean,
    isAnchor: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    // Strictly proportional dimensions: 16:9 for wide cards, 2:3 for cinema posters
    val cardWidth = if (isWide) 240.dp else 144.dp
    val cardHeight = if (isWide) 135.dp else 216.dp

    Column(
        modifier = Modifier.width(cardWidth)
    ) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
            scale = CardDefaults.scale(focusedScale = 1.055f),
            border = CardDefaults.border(
                border = Border(
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isAnchor) LumeAmber.copy(alpha = 0.55f) else CinemaOutline.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ),
                focusedBorder = Border(
                    border = BorderStroke(2.5.dp, LumeAmber),
                    shape = RoundedCornerShape(12.dp)
                )
            ),
            glow = CardDefaults.glow(
                focusedGlow = Glow(
                    elevationColor = LumeAmber.copy(alpha = 0.42f),
                    elevation = 16.dp
                )
            ),
            colors = CardDefaults.colors(containerColor = CinemaCardSurface),
            modifier = Modifier
                .width(cardWidth)
                .height(cardHeight)
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        onFocused()
                    }
                }
                .testTag("card_${sectionId.name.lowercase()}_${item.id}")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                CineLumeArtworkSurface(
                    item = item,
                    preferBackdrop = isWide,
                    contentDescription = stringResource(R.string.cd_poster_art, item.title),
                    targetWidthDp = cardWidth,
                    targetHeightDp = cardHeight,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom edge vignette keeps cover artwork clear while grounding badges & progress bar
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ObsidianBase.copy(alpha = 0.55f))
                            )
                        )
                )

                // Top-start compact badge inside card bounds (hidden in posters-only mode)
                if (!postersOnlyMode) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.mediaType == MediaType.LIVE_CHANNEL) {
                            LiveBadge()
                        }
                        item.highestQualityInfo?.let { info ->
                            MediaQualityBadge(info = info, compact = true)
                        }
                    }
                }

                // Sleek playback progress bar integrated at bottom edge of Continue Watching cards
                if (sectionId == CatalogSectionId.CONTINUE_WATCHING && item.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(ObsidianBase.copy(alpha = 0.72f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.progressFraction)
                                .height(4.dp)
                                .background(LumeAmber)
                        )
                    }
                }
            }
        }

        // Crisp title & metadata placed below the artwork frame for unobstructed covers and 10-foot legibility
        if (!postersOnlyMode) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = item.cinemaTitle,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isAnchor) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (isAnchor) TextPrimary else TextPrimary.copy(alpha = 0.92f),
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
private fun TvGenreRail(
    genreSection: GenreCatalogSection,
    postersOnlyMode: Boolean,
    onCardFocused: (MediaItem, Int) -> Unit,
    onCardClick: (MediaItem, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rail_genre_${genreSection.genre.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LumeTeal)
            )
            Text(
                text = genreSection.genre,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary.copy(alpha = 0.92f)
            )
            Text(
                text = genreSection.totalCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = genreSection.items,
                key = { _, item -> "genre:${genreSection.genre}:${item.id}" },
                contentType = { _, item -> item.mediaType }
            ) { index, item ->
                val requester = remember { FocusRequester() }
                TvMediaCard(
                    item = item,
                    sectionId = if (item.mediaType == MediaType.SERIES) CatalogSectionId.SERIES else CatalogSectionId.MOVIES,
                    isWide = false,
                    postersOnlyMode = postersOnlyMode,
                    isAnchor = false,
                    focusRequester = requester,
                    onFocused = { onCardFocused(item, index) },
                    onClick = { onCardClick(item, index) }
                )
            }
        }
    }
}

private fun formatRuntimeLabel(minutes: Int): String {
    if (minutes <= 0) return ""
    val hours = minutes / 60
    val rem = minutes % 60
    return if (hours > 0 && rem > 0) "${hours}h ${rem}m"
    else if (hours > 0) "${hours}h"
    else "$minutes min"
}

@Composable
private fun TvTopNavButton(
    icon: ImageVector,
    label: String?,
    testTag: String,
    contentDescription: String? = label,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = if (label != null) 11.dp else 9.dp, vertical = 6.dp),
        border = OutlinedButtonDefaults.border(
            border = Border(BorderStroke(1.dp, CinemaOutline.copy(alpha = 0.85f))),
            focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
        ),
        colors = OutlinedButtonDefaults.colors(
            containerColor = ObsidianBase.copy(alpha = 0.78f),
            contentColor = TextPrimary,
            focusedContainerColor = CinemaCardSurface,
            focusedContentColor = LumeAmber
        ),
        modifier = Modifier.testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = if (label == null) contentDescription else null,
            modifier = Modifier.size(16.dp)
        )
        if (label != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvTopHeaderBar(
    isDemoSource: Boolean,
    activeProfileName: String,
    syncBanner: SyncBannerState,
    postersOnlyMode: Boolean,
    showCategoryToggle: Boolean,
    onToggleCategories: () -> Unit,
    onTogglePostersOnly: () -> Unit,
    onOpenCustomize: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenEpg: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenTmdbSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val compact = maxWidth < 1080.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CineLumeBrandMark(iconSize = 30.dp, showDemoBadge = isDemoSource, compact = compact)
                if (syncBanner is SyncBannerState.Syncing || syncBanner is SyncBannerState.PreservedCache) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBase.copy(alpha = 0.84f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("tv_sync_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = if (syncBanner is SyncBannerState.Syncing) LumeTeal else LumeAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when (syncBanner) {
                                SyncBannerState.Syncing -> stringResource(R.string.sync_refreshing)
                                is SyncBannerState.PreservedCache -> syncBanner.reason
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.widthIn(max = if (compact) 72.dp else 160.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvTopNavButton(
                    icon = Icons.Rounded.Search,
                    label = if (compact) null else stringResource(R.string.nav_search),
                    contentDescription = stringResource(R.string.nav_search),
                    testTag = "tv_nav_search_button",
                    onClick = onOpenSearch
                )
                if (showCategoryToggle) {
                    TvTopNavButton(
                        icon = Icons.Rounded.Category,
                        label = null,
                        contentDescription = stringResource(R.string.nav_categories),
                        testTag = "tv_nav_categories_button",
                        onClick = onToggleCategories
                    )
                }
                TvTopNavButton(
                    icon = Icons.Rounded.LiveTv,
                    label = if (compact) null else stringResource(R.string.nav_epg),
                    contentDescription = stringResource(R.string.nav_epg),
                    testTag = "tv_nav_epg_button",
                    onClick = onOpenEpg
                )
                TvTopNavButton(
                    icon = Icons.Rounded.History,
                    label = if (compact) null else stringResource(R.string.nav_history),
                    contentDescription = stringResource(R.string.nav_history),
                    testTag = "tv_nav_history_button",
                    onClick = onOpenHistory
                )
                TvTopNavButton(
                    icon = Icons.Rounded.Dns,
                    label = if (compact) null else stringResource(R.string.nav_sources),
                    contentDescription = stringResource(R.string.nav_sources),
                    testTag = "tv_nav_sources_button",
                    onClick = onOpenSources
                )
                TvTopNavButton(
                    icon = Icons.Rounded.AutoAwesome,
                    label = null,
                    contentDescription = stringResource(R.string.nav_tmdb_settings),
                    testTag = "tv_nav_tmdb_settings_button",
                    onClick = onOpenTmdbSettings
                )
                TvTopNavButton(
                    icon = Icons.Rounded.Person,
                    label = if (compact) null else activeProfileName,
                    contentDescription = stringResource(R.string.nav_profiles) + ": " + activeProfileName,
                    testTag = "tv_nav_profiles_button",
                    onClick = onOpenProfiles
                )
                TvTopNavButton(
                    icon = Icons.Rounded.GridView,
                    label = if (postersOnlyMode && !compact) stringResource(R.string.action_show_titles) else null,
                    contentDescription = stringResource(
                        if (postersOnlyMode) R.string.action_show_titles else R.string.action_posters_only
                    ),
                    testTag = "tv_toggle_posters_only_button",
                    onClick = onTogglePostersOnly
                )
                TvTopNavButton(
                    icon = Icons.Rounded.Tune,
                    label = null,
                    contentDescription = stringResource(R.string.action_customize_home),
                    testTag = "tv_customize_home_button",
                    onClick = onOpenCustomize
                )
            }
        }
    }
}

@Composable
private fun TvCategoryChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        border = OutlinedButtonDefaults.border(
            border = Border(
                BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) LumeTeal else CinemaOutline
                )
            ),
            focusedBorder = Border(BorderStroke(2.dp, LumeAmberBright))
        ),
        colors = OutlinedButtonDefaults.colors(
            containerColor = if (selected) LumeTeal.copy(alpha = 0.22f) else CinemaCardSurface,
            contentColor = if (selected) LumeTeal else TextSecondary,
            focusedContainerColor = CinemaCardSurface,
            focusedContentColor = LumeAmberBright
        ),
        modifier = Modifier.testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvEmptyCatalogCard(
    selectedCategory: String?,
    waitingForCatalog: Boolean,
    filtered: Boolean,
    onClearCategory: () -> Unit,
    onRetrySync: () -> Unit,
    onOpenSources: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(selectedCategory, waitingForCatalog) {
        if (!waitingForCatalog) runCatching { focusRequester.requestFocus() }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaCardSurface)
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .padding(24.dp)
            .testTag("home_empty_state"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(when {
                waitingForCatalog -> R.string.home_loading_cache
                selectedCategory != null || filtered -> R.string.home_empty_filter_title
                else -> R.string.home_empty_source_title
            }),
            style = MaterialTheme.typography.headlineSmall,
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (selectedCategory != null) {
                Button(
                    onClick = onClearCategory,
                    colors = ButtonDefaults.colors(
                        containerColor = LumeAmber,
                        contentColor = OnLumeAmber,
                        focusedContainerColor = LumeAmberBright,
                        focusedContentColor = OnLumeAmber
                    ),
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .testTag("home_empty_clear_category_button")
                ) {
                    Text(text = stringResource(R.string.action_clear_category))
                }
            } else {
                Button(
                    onClick = onRetrySync,
                    colors = ButtonDefaults.colors(
                        containerColor = LumeAmber,
                        contentColor = OnLumeAmber,
                        focusedContainerColor = LumeAmberBright,
                        focusedContentColor = OnLumeAmber
                    ),
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .testTag("home_empty_retry_button")
                ) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_refresh_now))
                }
                OutlinedButton(
                    onClick = onOpenSources,
                    border = OutlinedButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, CinemaOutline)),
                        focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                    ),
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ObsidianBase.copy(alpha = 0.72f),
                        contentColor = TextPrimary,
                        focusedContainerColor = CinemaCardSurface,
                        focusedContentColor = LumeAmber
                    ),
                    modifier = Modifier.testTag("home_empty_sources_button")
                ) {
                    Icon(imageVector = Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.nav_sources))
                }
            }
        }
    }
}

