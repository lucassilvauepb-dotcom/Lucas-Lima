package com.cinelume.iptv.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
import com.cinelume.iptv.ui.components.CineLumeArtworkSurface
import com.cinelume.iptv.ui.components.CineLumeBrandMark
import com.cinelume.iptv.ui.components.LiveBadge
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.state.CineLumeUiState
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeAmberBright
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.ScrimHeavy
import com.cinelume.iptv.ui.theme.ScrimMedium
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
    onOpenSearch: () -> Unit = {},
    onOpenEpg: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onOpenProfiles: () -> Unit = {}
) {
    val cardFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }

    // Deterministic focus & scroll restoration on initial load and whenever returning to Home
    LaunchedEffect(uiState.focusRestoreToken, uiState.sections.size) {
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
        scrollMemory.verticalListState.scrollToItem(targetSectionIndex)
        scrollMemory.rowStateFor(targetSection.id).scrollToItem(targetItemIndex)

        // Wait one composition/layout frame so the FocusRequester node is attached
        withFrameNanos { }
        val key = "${targetSection.id.name}:${targetItem.id}"
        runCatching {
            cardFocusRequesters[key]?.requestFocus()
        }
    }

    val isDemoSource = uiState.activeSource == null || uiState.activeSource.type == SourceType.DEMO

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .testTag("tv_home_screen")
    ) {
        val heroHeight = (maxHeight * 0.48f).coerceIn(250.dp, 360.dp)

        Column(modifier = Modifier.fillMaxSize()) {
            // Wide Cinematic Hero Spotlight (keeps first row immediately visible below)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                uiState.heroItem?.let { hero ->
                    TvHeroSpotlight(
                        item = hero,
                        isDemoSource = isDemoSource,
                        activeProfileName = uiState.activeProfile.name,
                        syncBanner = uiState.syncBanner,
                        postersOnlyMode = uiState.postersOnlyMode,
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
                        onOpenProfiles = onOpenProfiles
                    )
                }
            }

            // Catalog Rails (first row visible without scrolling)
            LazyColumn(
                state = scrollMemory.verticalListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("tv_catalog_rails"),
                contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(
                    items = uiState.sections,
                    key = { _, section -> section.id.name }
                ) { _, section ->
                    TvCatalogRail(
                        section = section,
                        rowListState = scrollMemory.rowStateFor(section.id),
                        postersOnlyMode = uiState.postersOnlyMode,
                        focusedCardKey = uiState.lastFocusAnchor?.cardKey,
                        focusRequesterFor = { key ->
                            cardFocusRequesters.getOrPut(key) { FocusRequester() }
                        },
                        onCardFocused = { item, index ->
                            onCardFocused(section.id, item, index)
                        },
                        onCardClick = { item, index ->
                            onOpenDetails(item, section.id, index)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHeroSpotlight(
    item: MediaItem,
    isDemoSource: Boolean,
    activeProfileName: String,
    syncBanner: SyncBannerState,
    postersOnlyMode: Boolean,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onToggleMyList: () -> Unit,
    onTogglePostersOnly: () -> Unit,
    onOpenCustomize: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenEpg: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenProfiles: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tv_hero_spotlight")
    ) {
        // Crossfade atmospheric backdrop without black flash
        Crossfade(
            targetState = item,
            animationSpec = tween(durationMillis = 360),
            label = "tv_hero_backdrop_crossfade"
        ) { currentHero ->
            CineLumeArtworkSurface(
                item = currentHero,
                preferBackdrop = true,
                contentDescription = stringResource(R.string.cd_hero_backdrop, currentHero.title),
                modifier = Modifier.fillMaxSize()
            )
        }

        // Left reading scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ScrimHeavy,
                        0.45f to ScrimMedium,
                        0.78f to Color.Transparent
                    )
                )
        )
        // Bottom blend into catalog rails
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBase.copy(alpha = 0.56f),
                        0.45f to Color.Transparent,
                        1.0f to ObsidianBase
                    )
                )
        )

        // Top Bar: Brand + Sync Indicator + Quick TV D-Pad Navigation
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 44.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CineLumeBrandMark(iconSize = 32.dp, showDemoBadge = isDemoSource)
                if (syncBanner is SyncBannerState.Syncing || syncBanner is SyncBannerState.PreservedCache) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianBase.copy(alpha = 0.78f))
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
                                is SyncBannerState.PreservedCache -> stringResource(R.string.sync_preserved_cache)
                                else -> ""
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvTopNavButton(
                    icon = Icons.Rounded.Search,
                    label = stringResource(R.string.nav_search),
                    testTag = "tv_nav_search_button",
                    onClick = onOpenSearch
                )
                TvTopNavButton(
                    icon = Icons.Rounded.LiveTv,
                    label = stringResource(R.string.nav_epg),
                    testTag = "tv_nav_epg_button",
                    onClick = onOpenEpg
                )
                TvTopNavButton(
                    icon = Icons.Rounded.History,
                    label = stringResource(R.string.nav_history),
                    testTag = "tv_nav_history_button",
                    onClick = onOpenHistory
                )
                TvTopNavButton(
                    icon = Icons.Rounded.Dns,
                    label = stringResource(R.string.nav_sources),
                    testTag = "tv_nav_sources_button",
                    onClick = onOpenSources
                )
                TvTopNavButton(
                    icon = Icons.Rounded.Person,
                    label = activeProfileName,
                    testTag = "tv_nav_profiles_button",
                    onClick = onOpenProfiles
                )
                TvTopNavButton(
                    icon = Icons.Rounded.GridView,
                    label = if (postersOnlyMode) stringResource(R.string.action_show_titles) else null,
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

        // Hero Content (10-foot legible hierarchy)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.64f)
                .padding(start = 48.dp, end = 24.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                } else {
                    QualityBadge(label = item.highestQualityLabel, highlighted = true)
                    QualityBadge(label = item.year.toString())
                    QualityBadge(label = item.maturityRating)
                    if (item.mediaType == MediaType.MOVIE) {
                        QualityBadge(label = item.availableLanguagesSummary)
                    } else if (item.mediaType == MediaType.SERIES) {
                        QualityBadge(label = "${item.seasons.size} Temp.")
                    }
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.displayMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("tv_hero_title")
            )

            Text(
                text = if (item.mediaType == MediaType.LIVE_CHANNEL) {
                    item.currentProgram ?: item.synopsis
                } else {
                    item.synopsis
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                        border = Border(BorderStroke(1.dp, TextPrimary.copy(alpha = 0.35f))),
                        focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                    ),
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ObsidianBase.copy(alpha = 0.55f),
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
                        border = Border(BorderStroke(1.dp, TextPrimary.copy(alpha = 0.35f))),
                        focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                    ),
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ObsidianBase.copy(alpha = 0.55f),
                        contentColor = TextPrimary,
                        focusedContainerColor = CinemaCardSurface,
                        focusedContentColor = LumeAmber
                    ),
                    modifier = Modifier.testTag("tv_hero_mylist_button")
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (item.isInMyList) R.string.action_my_list_added
                            else R.string.action_my_list_add
                        ),
                        style = MaterialTheme.typography.labelLarge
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
    focusRequesterFor: (String) -> FocusRequester,
    onCardFocused: (MediaItem, Int) -> Unit,
    onCardClick: (MediaItem, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rail_${section.id.name.lowercase()}")
    ) {
        Text(
            text = stringResource(section.titleRes),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, bottom = 2.dp)
        )

        // Generous vertical & horizontal contentPadding prevents any clipping or row shifting on 1.055x focus scale
        LazyRow(
            state = rowListState,
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = section.items,
                key = { _, item -> "${section.id.name}:${item.id}" }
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
    val cardWidth = if (isWide) 244.dp else 146.dp
    val cardHeight = if (isWide) 138.dp else 219.dp

    Card(
        onClick = onClick,
        shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.055f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isAnchor) LumeAmber.copy(alpha = 0.45f) else CinemaOutline.copy(alpha = 0.5f)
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
                modifier = Modifier.fillMaxSize()
            )

            // Top badges (always compact inside card bounds)
            if (!postersOnlyMode) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.mediaType == MediaType.LIVE_CHANNEL) {
                        LiveBadge()
                    } else {
                        QualityBadge(label = item.highestQualityLabel)
                    }
                }
            }

            // Bottom gradient + bounded text inside card (hidden when postersOnlyMode = true)
            if (!postersOnlyMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ObsidianBase.copy(alpha = 0.92f))
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
                            item.mediaType == MediaType.SERIES -> "${item.seasons.size} Temp. • ${item.genres.firstOrNull().orEmpty()}"
                            else -> "${item.year} • ${item.genres.firstOrNull().orEmpty()}"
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
                        if (sectionId == CatalogSectionId.CONTINUE_WATCHING && item.progressFraction > 0f) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(TextPrimary.copy(alpha = 0.22f))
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
            } else if (sectionId == CatalogSectionId.CONTINUE_WATCHING && item.progressFraction > 0f) {
                // Keep minimal progress indicator bar at bottom edge even in posters-only mode
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(ObsidianBase.copy(alpha = 0.65f))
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
        contentPadding = PaddingValues(horizontal = if (label != null) 12.dp else 10.dp, vertical = 6.dp),
        border = OutlinedButtonDefaults.border(
            border = Border(BorderStroke(1.dp, CinemaOutline)),
            focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
        ),
        colors = OutlinedButtonDefaults.colors(
            containerColor = ObsidianBase.copy(alpha = 0.68f),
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
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

