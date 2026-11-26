package com.cinelume.iptv.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.ui.components.CineLumeArtworkSurface
import com.cinelume.iptv.ui.components.LiveBadge
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurfaceElevated
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeAmberBright
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.ScrimHeavy
import com.cinelume.iptv.ui.theme.ScrimMedium
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@Composable
fun TvDetailsScreen(
    item: MediaItem,
    onPlayMovieVariant: (MediaVariant) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onPlayLive: () -> Unit,
    onToggleMyList: () -> Unit,
    onBack: () -> Unit,
    isLoadingEpisodes: Boolean = false,
    episodesLoadError: String? = null,
    onRetryLoadEpisodes: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    var selectedVariantId by remember(item.id) {
        mutableStateOf(item.defaultVariant?.id)
    }
    var variantLanguageFilter by remember(item.id) {
        mutableStateOf<Boolean?>(null)
    }
    val hasBothLanguages = remember(item.variants) {
        item.variants.any { it.isDubbed } && item.variants.any { !it.isDubbed }
    }
    val visibleVariants = remember(item.variants, variantLanguageFilter) {
        item.variants.filter { variantLanguageFilter == null || it.isDubbed == variantLanguageFilter }
    }
    val selectedVariant = visibleVariants.find { it.id == selectedVariantId }
        ?: item.variants.find { it.id == selectedVariantId }
        ?: visibleVariants.firstOrNull()
        ?: item.defaultVariant

    var selectedSeasonNumber by remember(item.id) {
        mutableIntStateOf(item.activeEpisode?.seasonNumber ?: item.seasons.firstOrNull()?.number ?: 1)
    }
    LaunchedEffect(item.seasons) {
        if (item.seasons.isNotEmpty() && item.seasons.none { it.number == selectedSeasonNumber }) {
            selectedSeasonNumber = item.activeEpisode?.seasonNumber ?: item.seasons.first().number
        }
    }
    val activeSeason = item.seasons.find { it.number == selectedSeasonNumber } ?: item.seasons.firstOrNull()

    val primaryPlayFocusRequester = remember { FocusRequester() }
    LaunchedEffect(item.id) {
        runCatching { primaryPlayFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .testTag("details_screen")
    ) {
        // Atmospheric full-bleed backdrop
        CineLumeArtworkSurface(
            item = item,
            preferBackdrop = true,
            contentDescription = stringResource(R.string.cd_hero_backdrop, item.title),
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ScrimHeavy,
                        0.55f to ScrimMedium,
                        1.0f to ObsidianBase.copy(alpha = 0.72f)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBase.copy(alpha = 0.45f),
                        0.4f to Color.Transparent,
                        1.0f to ObsidianBase
                    )
                )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("tv_details_list"),
            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Proportional Poster Card (2:3) sized cleanly for 960x540dp TV viewport
                    Box(
                        modifier = Modifier
                            .width(136.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, CinemaOutline, RoundedCornerShape(14.dp))
                    ) {
                        CineLumeArtworkSurface(
                            item = item,
                            preferBackdrop = false,
                            contentDescription = stringResource(R.string.cd_poster_art, item.title),
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Primary Metadata & Actions
                    Column(
                        modifier = Modifier.weight(1f),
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
                                if (item.durationMinutes > 0) {
                                    QualityBadge(label = "${item.durationMinutes} min")
                                }
                                item.rating?.takeIf { it.isNotBlank() }?.let { rating ->
                                    QualityBadge(label = "★ $rating")
                                }
                            }
                        }

                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.displayMedium,
                            color = TextPrimary,
                            modifier = Modifier.testTag("details_title")
                        )

                        Text(
                            text = item.genres.joinToString("  •  "),
                            style = MaterialTheme.typography.titleSmall,
                            color = LumeTeal
                        )

                        Text(
                            text = item.synopsis,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                    when (item.mediaType) {
                                        MediaType.MOVIE -> selectedVariant?.let(onPlayMovieVariant)
                                        MediaType.SERIES -> item.activeEpisode?.let(onPlayEpisode)
                                        MediaType.LIVE_CHANNEL -> onPlayLive()
                                    }
                                },
                                colors = ButtonDefaults.colors(
                                    containerColor = LumeAmber,
                                    contentColor = OnLumeAmber,
                                    focusedContainerColor = LumeAmberBright,
                                    focusedContentColor = OnLumeAmber
                                ),
                                glow = ButtonDefaults.glow(
                                    focusedGlow = Glow(LumeAmber.copy(alpha = 0.45f), 14.dp)
                                ),
                                modifier = Modifier
                                    .focusRequester(primaryPlayFocusRequester)
                                    .testTag("details_play_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        item.mediaType == MediaType.LIVE_CHANNEL ->
                                            stringResource(R.string.action_watch_live)
                                        item.mediaType == MediaType.SERIES && item.activeEpisode != null -> {
                                            val ep = item.activeEpisode!!
                                            if (ep.hasProgress) {
                                                "${stringResource(R.string.action_resume)} T${ep.seasonNumber}E${ep.episodeNumber}"
                                            } else {
                                                "${stringResource(R.string.action_watch)} T${ep.seasonNumber}E${ep.episodeNumber}"
                                            }
                                        }
                                        item.hasContinueWatchingProgress -> stringResource(R.string.action_resume)
                                        else -> stringResource(R.string.action_watch)
                                    }
                                )
                            }

                            OutlinedButton(
                                onClick = onToggleMyList,
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, CinemaOutline)),
                                    focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                                ),
                                colors = OutlinedButtonDefaults.colors(
                                    containerColor = CinemaSurfaceElevated.copy(alpha = 0.8f),
                                    contentColor = TextPrimary,
                                    focusedContainerColor = CinemaCardSurface,
                                    focusedContentColor = LumeAmber
                                ),
                                modifier = Modifier.testTag("details_mylist_button")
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
                                    )
                                )
                            }

                            OutlinedButton(
                                onClick = onBack,
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, CinemaOutline)),
                                    focusedBorder = Border(BorderStroke(2.dp, LumeAmber))
                                ),
                                colors = OutlinedButtonDefaults.colors(
                                    containerColor = CinemaSurfaceElevated.copy(alpha = 0.8f),
                                    contentColor = TextPrimary,
                                    focusedContainerColor = CinemaCardSurface,
                                    focusedContentColor = TextPrimary
                                ),
                                modifier = Modifier.testTag("details_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.action_back))
                            }
                        }
                    }
                }
            }

            // Grouped Movie Quality & Audio Variants
            if (item.mediaType == MediaType.MOVIE && item.variants.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.details_versions_heading),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            selectedVariant?.let { current ->
                                Text(
                                    text = stringResource(R.string.details_selected_version, current.displayLabel),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LumeAmber
                                )
                            }
                        }

                        if (hasBothLanguages) {
                            val langOptions = listOf(
                                Triple(null, stringResource(R.string.details_language_all), "variant_lang_all"),
                                Triple(true, stringResource(R.string.details_language_dubbed), "variant_lang_dubbed"),
                                Triple(false, stringResource(R.string.details_language_subtitled), "variant_lang_subtitled")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                langOptions.forEach { (filterValue, label, tag) ->
                                    val isSelected = variantLanguageFilter == filterValue
                                    OutlinedButton(
                                        onClick = {
                                            variantLanguageFilter = filterValue
                                            val matching = item.variants.filter { filterValue == null || it.isDubbed == filterValue }
                                            if (matching.none { it.id == selectedVariantId }) {
                                                selectedVariantId = matching.firstOrNull()?.id
                                            }
                                        },
                                        border = OutlinedButtonDefaults.border(
                                            border = Border(
                                                BorderStroke(
                                                    width = if (isSelected) 2.dp else 1.dp,
                                                    color = if (isSelected) LumeTeal else CinemaOutline
                                                )
                                            ),
                                            focusedBorder = Border(BorderStroke(2.dp, LumeAmberBright))
                                        ),
                                        colors = OutlinedButtonDefaults.colors(
                                            containerColor = if (isSelected) LumeTeal.copy(alpha = 0.18f) else CinemaSurfaceElevated,
                                            contentColor = if (isSelected) LumeTeal else TextSecondary,
                                            focusedContainerColor = CinemaCardSurface,
                                            focusedContentColor = LumeAmberBright
                                        ),
                                        modifier = Modifier.testTag(tag)
                                    ) {
                                        Text(text = label, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            items(visibleVariants, key = { it.id }) { variant ->
                                val isSelected = variant.id == selectedVariant?.id
                                OutlinedButton(
                                    onClick = { selectedVariantId = variant.id },
                                    border = OutlinedButtonDefaults.border(
                                        border = Border(
                                            BorderStroke(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) LumeAmber else CinemaOutline
                                            )
                                        ),
                                        focusedBorder = Border(BorderStroke(2.5.dp, LumeAmberBright))
                                    ),
                                    colors = OutlinedButtonDefaults.colors(
                                        containerColor = if (isSelected) {
                                            LumeAmber.copy(alpha = 0.18f)
                                        } else {
                                            CinemaCardSurface
                                        },
                                        contentColor = if (isSelected) LumeAmber else TextPrimary,
                                        focusedContainerColor = CinemaCardSurface,
                                        focusedContentColor = LumeAmberBright
                                    ),
                                    modifier = Modifier.testTag("variant_chip_${variant.id}")
                                ) {
                                    Text(
                                        text = variant.displayLabel,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Series Seasons & Episodes Selector (with On-Demand Loading / Retry support)
            if (item.mediaType == MediaType.SERIES && item.seasons.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CinemaSurfaceElevated.copy(alpha = 0.85f))
                            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isLoadingEpisodes) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.testTag("details_episodes_loading")
                            ) {
                                CircularProgressIndicator(
                                    color = LumeAmber,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = stringResource(R.string.details_episodes_loading),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                        } else {
                            Text(
                                text = episodesLoadError
                                    ?: stringResource(R.string.details_episodes_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.testTag("details_episodes_error")
                            )
                            OutlinedButton(
                                onClick = onRetryLoadEpisodes,
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, LumeAmber)),
                                    focusedBorder = Border(BorderStroke(2.dp, LumeAmberBright))
                                ),
                                colors = OutlinedButtonDefaults.colors(
                                    containerColor = CinemaCardSurface,
                                    contentColor = LumeAmber,
                                    focusedContainerColor = LumeAmber,
                                    focusedContentColor = OnLumeAmber
                                ),
                                modifier = Modifier.testTag("details_episodes_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            } else if (item.mediaType == MediaType.SERIES && item.seasons.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(R.string.details_seasons_heading),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(item.seasons, key = { it.number }) { season ->
                                val isSelected = season.number == activeSeason?.number
                                OutlinedButton(
                                    onClick = { selectedSeasonNumber = season.number },
                                    border = OutlinedButtonDefaults.border(
                                        border = Border(
                                            BorderStroke(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) LumeAmber else CinemaOutline
                                            )
                                        ),
                                        focusedBorder = Border(BorderStroke(2.5.dp, LumeAmberBright))
                                    ),
                                    colors = OutlinedButtonDefaults.colors(
                                        containerColor = if (isSelected) LumeAmber.copy(alpha = 0.18f) else CinemaCardSurface,
                                        contentColor = if (isSelected) LumeAmber else TextPrimary,
                                        focusedContainerColor = CinemaCardSurface,
                                        focusedContentColor = LumeAmberBright
                                    ),
                                    modifier = Modifier.testTag("season_tab_${season.number}")
                                ) {
                                    Text(
                                        text = stringResource(R.string.details_season_label, season.number),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        activeSeason?.episodes?.let { episodes ->
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(vertical = 10.dp)
                            ) {
                                items(episodes, key = { it.id }) { episode ->
                                    TvEpisodeCard(
                                        episode = episode,
                                        onClick = { onPlayEpisode(episode) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Channel Schedule Info
            if (item.mediaType == MediaType.LIVE_CHANNEL) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CinemaSurfaceElevated.copy(alpha = 0.85f))
                            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_live_heading),
                            style = MaterialTheme.typography.titleMedium,
                            color = LumeAmber
                        )
                        item.currentProgram?.let { now ->
                            Text(
                                text = "${stringResource(R.string.details_now_playing)} $now",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary
                            )
                        }
                        item.nextProgram?.let { next ->
                            Text(
                                text = "${stringResource(R.string.details_up_next)} $next",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeCard(
    episode: Episode,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(BorderStroke(1.dp, CinemaOutline), shape = RoundedCornerShape(12.dp)),
            focusedBorder = Border(BorderStroke(2.5.dp, LumeAmber), shape = RoundedCornerShape(12.dp))
        ),
        colors = CardDefaults.colors(containerColor = CinemaCardSurface),
        modifier = Modifier
            .width(280.dp)
            .testTag("episode_card_${episode.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.details_episode_code, episode.seasonNumber, episode.episodeNumber),
                    style = MaterialTheme.typography.labelMedium,
                    color = LumeAmber
                )
                Text(
                    text = "${episode.durationMinutes} min",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = episode.synopsis,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (episode.progressFraction > 0f) {
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(TextPrimary.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(episode.progressFraction)
                            .height(4.dp)
                            .background(LumeAmber)
                    )
                }
            }
        }
    }
}
