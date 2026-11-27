package com.cinelume.iptv.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.AudioType
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.TmdbCastMember
import com.cinelume.iptv.domain.model.TmdbTrailer
import com.cinelume.iptv.ui.components.CineLumeArtworkSurface
import com.cinelume.iptv.ui.components.CineLumeCastAvatar
import com.cinelume.iptv.ui.components.CineLumeEpisodeStill
import com.cinelume.iptv.ui.components.CineLumeTitleLogoOrText
import com.cinelume.iptv.ui.components.HdrBadge
import com.cinelume.iptv.ui.components.LiveBadge
import com.cinelume.iptv.ui.components.MediaQualityBadge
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
import com.cinelume.iptv.ui.theme.TextMuted
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MobileDetailsScreen(
    item: MediaItem,
    onPlayMovieVariant: (MediaVariant) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onPlayLive: () -> Unit,
    onToggleMyList: () -> Unit,
    onBack: () -> Unit,
    isLoadingEpisodes: Boolean = false,
    episodesLoadError: String? = null,
    onRetryLoadEpisodes: () -> Unit = {},
    logosEnabled: Boolean = true,
    trailersEnabled: Boolean = true,
    castEnabled: Boolean = true,
    similarItems: List<MediaItem> = emptyList(),
    recommendedItems: List<MediaItem> = emptyList(),
    onWatchTrailer: (TmdbTrailer) -> Unit = {},
    onOpenRelatedItem: (MediaItem) -> Unit = {},
    onSeasonSelected: (Int) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    var selectedVariantId by remember(item.id) {
        mutableStateOf(item.defaultVariant?.id)
    }
    var variantLanguageFilter by remember(item.id) {
        mutableStateOf<Boolean?>(null)
    }
    val hasBothLanguages = remember(item.variants) {
        item.variants.any { it.effectiveAudioType in setOf(AudioType.DUBBED, AudioType.DUAL) } && item.variants.any { it.effectiveAudioType == AudioType.SUBTITLED }
    }
    val visibleVariants = remember(item.variants, variantLanguageFilter) {
        item.variants.filter { when (variantLanguageFilter) { null -> true; true -> it.effectiveAudioType in setOf(AudioType.DUBBED, AudioType.DUAL); false -> it.effectiveAudioType == AudioType.SUBTITLED } }
    }
    val selectedVariant = visibleVariants.find { it.id == selectedVariantId }
        ?: visibleVariants.firstOrNull()

    var selectedSeasonNumber by remember(item.id) {
        mutableIntStateOf(item.activeEpisode?.seasonNumber ?: item.seasons.firstOrNull()?.number ?: 1)
    }
    LaunchedEffect(item.seasons) {
        if (item.seasons.isNotEmpty() && item.seasons.none { it.number == selectedSeasonNumber }) {
            selectedSeasonNumber = item.activeEpisode?.seasonNumber ?: item.seasons.first().number
        }
    }
    LaunchedEffect(item.id, selectedSeasonNumber) {
        if (item.mediaType == MediaType.SERIES && item.seasons.isNotEmpty()) {
            onSeasonSelected(selectedSeasonNumber)
        }
    }
    val activeSeason = item.seasons.find { it.number == selectedSeasonNumber } ?: item.seasons.firstOrNull()
    val nextEpisodeId = remember(item.id, item.lastWatchedEpisodeId, item.seasons) {
        item.nextEpisodeAfterActive?.id
    }
    val officialTrailer = remember(item.trailers, trailersEnabled) {
        if (trailersEnabled) item.primaryTrailer else null
    }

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
                        contentDescription = stringResource(R.string.cd_hero_backdrop, item.cinemaTitle),
                        targetWidthDp = 640.dp,
                        targetHeightDp = 400.dp,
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.mediaType == MediaType.LIVE_CHANNEL) {
                            LiveBadge()
                            item.channelNumber?.let { ch ->
                                QualityBadge(label = "CH ${ch.toString().padStart(2, '0')}", highlighted = true)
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
                            item.effectiveMaturityRating?.let { rating ->
                                QualityBadge(label = rating)
                            }
                            item.effectiveDurationMinutes?.let { minutes ->
                                QualityBadge(label = "$minutes min")
                            }
                            item.rating?.takeIf { it.isNotBlank() }?.let { rating ->
                                QualityBadge(label = "★ $rating", highlighted = true)
                            }
                        }
                    }

                    CineLumeTitleLogoOrText(
                        item = item,
                        logosEnabled = logosEnabled,
                        textStyle = MaterialTheme.typography.headlineLarge.copy(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.65f),
                                offset = Offset(0f, 2f),
                                blurRadius = 6f
                            )
                        ),
                        maxLogoWidth = 260.dp,
                        maxLogoHeight = 68.dp,
                        maxTextLines = 2,
                        modifier = Modifier.testTag("details_title")
                    )

                    val originalTitle = item.originalTitle?.takeIf {
                        it.isNotBlank() && !it.equals(item.cinemaTitle, ignoreCase = true)
                    }
                    if (originalTitle != null) {
                        Text(
                            text = stringResource(R.string.details_original_title_label, originalTitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("details_original_title")
                        )
                    }

                    if (item.genres.isNotEmpty()) {
                        Text(
                            text = item.genres.joinToString("  •  "),
                            style = MaterialTheme.typography.titleSmall,
                            color = LumeTeal
                        )
                    }

                    if (castEnabled && item.directors.isNotEmpty()) {
                        val labelRes = if (item.mediaType == MediaType.SERIES) {
                            R.string.details_creators_label
                        } else {
                            R.string.details_directors_label
                        }
                        Text(
                            text = stringResource(labelRes, item.directors.joinToString(", ")),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            modifier = Modifier.testTag("details_directors")
                        )
                    }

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

                    if (officialTrailer != null) {
                        OutlinedButton(
                            onClick = { onWatchTrailer(officialTrailer) },
                            border = BorderStroke(1.dp, LumeTeal.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("details_trailer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = LumeTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_watch_trailer),
                                color = LumeTeal
                            )
                        }
                    }

                    if (item.mediaType != MediaType.LIVE_CHANNEL) {
                        MobileTechnicalInfoCard(item = item, selectedVariant = selectedVariant)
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
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.details_versions_heading),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            selectedVariant?.let { current ->
                                val selectedIdx = visibleVariants.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
                                val labelText = current.displayLabel.ifBlank {
                                    stringResource(R.string.details_version_fallback, selectedIdx + 1)
                                }
                                Text(
                                    text = stringResource(R.string.details_selected_version, labelText),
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
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(langOptions, key = { it.third }) { (filterValue, label, tag) ->
                                    val selected = variantLanguageFilter == filterValue
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            variantLanguageFilter = filterValue
                                            val matching = item.variants.filter { when (filterValue) { null -> true; true -> it.effectiveAudioType in setOf(AudioType.DUBBED, AudioType.DUAL); false -> it.effectiveAudioType == AudioType.SUBTITLED } }
                                            if (matching.none { it.id == selectedVariantId }) {
                                                selectedVariantId = matching.firstOrNull()?.id
                                            }
                                        },
                                        label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = LumeTeal.copy(alpha = 0.22f),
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
                                            .testTag(tag)
                                    )
                                }
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(visibleVariants, key = { _, v -> v.id }) { index, variant ->
                                val selected = variant.id == selectedVariant?.id
                                val chipLabel = variant.displayLabel.ifBlank {
                                    stringResource(R.string.details_version_fallback, index + 1)
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedVariantId = variant.id },
                                    leadingIcon = if (variant.isQualityVerified) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Verified,
                                                contentDescription = stringResource(R.string.quality_verified_tag),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    label = { Text(text = chipLabel) },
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

            // Series Seasons & Episodes (with On-Demand Loading / Retry support & TMDB Stills)
            if (item.mediaType == MediaType.SERIES && item.seasons.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 18.dp, vertical = 20.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CinemaSurface)
                            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                            .padding(16.dp),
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
                                    modifier = Modifier.size(20.dp)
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
                                border = BorderStroke(1.dp, LumeAmber),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("details_episodes_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = LumeAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.action_retry), color = LumeAmber)
                            }
                        }
                    }
                }
            } else if (item.mediaType == MediaType.SERIES && item.seasons.isNotEmpty()) {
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
                                    onClick = {
                                        selectedSeasonNumber = season.number
                                        onSeasonSelected(season.number)
                                    },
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
                            fallbackItem = item,
                            isNextEpisode = episode.id == nextEpisodeId,
                            onClick = { onPlayEpisode(episode) },
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Cast Row with Photos
            if (castEnabled && item.cast.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_cast_heading),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("details_cast_row")
                        ) {
                            items(item.cast, key = { it.id }) { member ->
                                MobileCastCard(member = member)
                            }
                        }
                    }
                }
            }

            // Similar Playable Content
            if (similarItems.isNotEmpty()) {
                item {
                    MobileRelatedContentRail(
                        title = stringResource(R.string.details_similar_heading),
                        items = similarItems,
                        rowTag = "details_similar_row",
                        onOpenItem = onOpenRelatedItem
                    )
                }
            }

            // Recommended Playable Content
            if (recommendedItems.isNotEmpty()) {
                item {
                    MobileRelatedContentRail(
                        title = stringResource(R.string.details_recommendations_heading),
                        items = recommendedItems,
                        rowTag = "details_recommendations_row",
                        onOpenItem = onOpenRelatedItem
                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MobileTechnicalInfoCard(
    item: MediaItem,
    selectedVariant: MediaVariant?
) {
    val qualityInfo = if (selectedVariant != null) selectedVariant.qualityBadgeInfo else item.highestQualityInfo
    val hdrFormat = if (selectedVariant != null) selectedVariant.hdrFormat?.takeIf { it.isNotBlank() } else item.highestHdrFormat
    val isHdrVerified = selectedVariant?.isHdrVerified ?: (qualityInfo?.isHdrVerified == true)
    val badges = buildList {
        selectedVariant?.effectiveFormatTag?.let { add(it) }
        val audio = if (selectedVariant != null) selectedVariant.effectiveAudioLabel else item.availableLanguagesSummary
        audio?.takeIf { it.isNotBlank() }?.let { add(it) }
        item.releaseDateIso?.takeIf { it.isNotBlank() }?.let { add(it) }
            ?: item.effectiveYear?.let { add(it.toString()) }
        item.effectiveDurationMinutes?.let { add("$it min") }
        item.effectiveMaturityRating?.let { add(it) }
        item.voteAverage?.takeIf { it > 0.0 }?.let { score ->
            add("TMDB ★ ${"%.1f".format(score)}")
        }
    }.distinct()

    if (qualityInfo == null && hdrFormat == null && badges.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaSurfaceElevated.copy(alpha = 0.85f))
            .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.details_technical_heading),
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            qualityInfo?.let { info ->
                MediaQualityBadge(info = info, showOriginHint = true)
            }
            hdrFormat?.let { hdr ->
                HdrBadge(hdrFormat = hdr, isVerified = isHdrVerified)
            }
            badges.forEach { label ->
                QualityBadge(label = label, highlighted = false)
            }
        }
    }
}

@Composable
private fun MobileEpisodeRow(
    episode: Episode,
    fallbackItem: MediaItem,
    isNextEpisode: Boolean,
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
            .padding(12.dp)
            .testTag("episode_card_${episode.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, CinemaOutline.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            ) {
                CineLumeEpisodeStill(
                    stillUrl = episode.stillUrl,
                    fallbackItem = fallbackItem,
                    contentDescription = episode.title,
                    modifier = Modifier.fillMaxSize()
                )
                if (isNextEpisode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(LumeTeal)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_next_episode_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = ObsidianBase
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.details_episode_code, episode.seasonNumber, episode.episodeNumber),
                            style = MaterialTheme.typography.labelMedium,
                            color = LumeAmber
                        )
                        episode.qualityBadgeInfo?.let { info ->
                            MediaQualityBadge(info = info, compact = true)
                        }
                    }
                    episode.effectiveDurationMinutes?.let { minutes ->
                        Text(
                            text = "$minutes min",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = episode.synopsis,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 3,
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

@Composable
private fun MobileCastCard(member: TmdbCastMember) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaCardSurface)
            .border(1.dp, CinemaOutline.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CineLumeCastAvatar(
            name = member.name,
            profileUrl = member.profileUrl,
            size = 56.dp
        )
        Text(
            text = member.name,
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (member.character.isNotBlank()) {
            Text(
                text = member.character,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MobileRelatedContentRail(
    title: String,
    items: List<MediaItem>,
    rowTag: String,
    onOpenItem: (MediaItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.testTag(rowTag)
        ) {
            items(items, key = { it.id }) { related ->
                Column(
                    modifier = Modifier
                        .width(122.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CinemaCardSurface)
                        .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
                        .clickable { onOpenItem(related) }
                        .testTag("${rowTag}_card_${related.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                    ) {
                        CineLumeArtworkSurface(
                            item = related,
                            preferBackdrop = false,
                            contentDescription = stringResource(R.string.cd_poster_art, related.cinemaTitle),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = related.cinemaTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val relatedMeta = listOfNotNull(
                            related.effectiveYear?.toString(),
                            related.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" }
                        ).joinToString(" • ")
                        if (relatedMeta.isNotBlank()) {
                            Text(
                                text = relatedMeta,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

