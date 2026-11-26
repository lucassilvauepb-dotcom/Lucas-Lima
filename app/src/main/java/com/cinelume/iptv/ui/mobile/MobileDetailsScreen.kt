package com.cinelume.iptv.ui.mobile

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.CinemaSurfaceElevated
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.ScrimHeavy
import com.cinelume.iptv.ui.theme.ScrimMedium
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@Composable
fun MobileDetailsScreen(
    item: MediaItem,
    onPlayMovieVariant: (MediaVariant) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onPlayLive: () -> Unit,
    onToggleMyList: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedVariantId by remember(item.id) {
        mutableStateOf(item.defaultVariant?.id)
    }
    val selectedVariant = item.variants.find { it.id == selectedVariantId } ?: item.defaultVariant

    var selectedSeasonNumber by remember(item.id) {
        mutableIntStateOf(item.activeEpisode?.seasonNumber ?: item.seasons.firstOrNull()?.number ?: 1)
    }
    val activeSeason = item.seasons.find { it.number == selectedSeasonNumber } ?: item.seasons.firstOrNull()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .navigationBarsPadding()
            .testTag("details_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Backdrop Hero Header
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                ) {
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
                                Brush.verticalGradient(
                                    0.0f to ObsidianBase.copy(alpha = 0.5f),
                                    0.45f to ScrimMedium.copy(alpha = 0.35f),
                                    1.0f to ObsidianBase
                                )
                            )
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(12.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(ScrimHeavy.copy(alpha = 0.72f))
                            .testTag("details_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = TextPrimary
                        )
                    }
                }
            }

            // Metadata & Primary Actions
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.mediaType == MediaType.LIVE_CHANNEL) {
                            LiveBadge()
                            item.channelNumber?.let { ch ->
                                QualityBadge(label = "CH ${ch.toString().padStart(2, '0')}", highlighted = true)
                            }
                        } else {
                            QualityBadge(label = item.highestQualityLabel, highlighted = true)
                            QualityBadge(label = item.year.toString())
                            QualityBadge(label = item.maturityRating)
                            QualityBadge(label = "${item.durationMinutes} min")
                        }
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineLarge,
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                when (item.mediaType) {
                                    MediaType.MOVIE -> selectedVariant?.let(onPlayMovieVariant)
                                    MediaType.SERIES -> item.activeEpisode?.let(onPlayEpisode)
                                    MediaType.LIVE_CHANNEL -> onPlayLive()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LumeAmber,
                                contentColor = OnLumeAmber
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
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
                            border = BorderStroke(1.dp, if (item.isInMyList) LumeAmber else CinemaOutline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("details_mylist_button")
                        ) {
                            Icon(
                                imageVector = if (item.isInMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (item.isInMyList) LumeAmber else TextPrimary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    if (item.isInMyList) R.string.action_my_list_added
                                    else R.string.action_my_list_add
                                ),
                                color = if (item.isInMyList) LumeAmber else TextPrimary
                            )
                        }
                    }
                }
            }

            // Grouped Movie Quality & Language Variants
            if (item.mediaType == MediaType.MOVIE && item.variants.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_versions_heading),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(item.variants, key = { it.id }) { variant ->
                                val selected = variant.id == selectedVariant?.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedVariantId = variant.id },
                                    label = { Text(text = variant.displayLabel) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LumeAmber.copy(alpha = 0.22f),
                                        selectedLabelColor = LumeAmber,
                                        containerColor = CinemaSurfaceElevated,
                                        labelColor = TextPrimary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = CinemaOutline,
                                        selectedBorderColor = LumeAmber
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("variant_chip_${variant.id}")
                                )
                            }
                        }
                    }
                }
            }

            // Series Seasons & Episodes
            if (item.mediaType == MediaType.SERIES && item.seasons.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_seasons_heading),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(item.seasons, key = { it.number }) { season ->
                                val selected = season.number == activeSeason?.number
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedSeasonNumber = season.number },
                                    label = {
                                        Text(text = stringResource(R.string.details_season_label, season.number))
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LumeAmber,
                                        selectedLabelColor = OnLumeAmber,
                                        containerColor = CinemaSurfaceElevated,
                                        labelColor = TextPrimary
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("season_tab_${season.number}")
                                )
                            }
                        }
                    }
                }

                activeSeason?.episodes?.let { episodes ->
                    items(episodes, key = { it.id }) { episode ->
                        MobileEpisodeRow(
                            episode = episode,
                            onClick = { onPlayEpisode(episode) },
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Live Channel Info
            if (item.mediaType == MediaType.LIVE_CHANNEL) {
                item {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 18.dp, vertical = 20.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CinemaSurface)
                            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                            .padding(16.dp),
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
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                        }
                        item.nextProgram?.let { next ->
                            Text(
                                text = "${stringResource(R.string.details_up_next)} $next",
                                style = MaterialTheme.typography.bodySmall,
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
private fun MobileEpisodeRow(
    episode: Episode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaCardSurface)
            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("episode_card_${episode.id}"),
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.2f))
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
