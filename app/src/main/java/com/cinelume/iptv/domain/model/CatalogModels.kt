package com.cinelume.iptv.domain.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.R

enum class MediaType {
    MOVIE,
    SERIES,
    LIVE_CHANNEL
}

enum class VideoQuality(val shortLabel: String) {
    UHD_4K("4K UHD"),
    FULL_HD("Full HD"),
    HD("HD")
}

data class MediaVariant(
    val id: String,
    val quality: VideoQuality,
    val audioLabel: String,
    val isDubbed: Boolean,
    val streamUrl: String,
    val formatTag: String = "MP4",
    val httpHeaders: Map<String, String> = emptyMap()
) {
    val displayLabel: String
        get() = "${quality.shortLabel} • $audioLabel"
}

data class Episode(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val synopsis: String,
    val durationMinutes: Int,
    val streamUrl: String,
    val progressMs: Long = 0L,
    val totalDurationMs: Long = durationMinutes * 60_000L,
    val stillUrl: String? = null,
    val httpHeaders: Map<String, String> = emptyMap()
) {
    val progressFraction: Float
        get() = if (totalDurationMs > 0L) {
            (progressMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val hasProgress: Boolean
        get() = progressMs > 5_000L && progressFraction < 0.96f
}

data class Season(
    val number: Int,
    val title: String,
    val episodes: List<Episode>
)

data class ArtPalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val motifSeed: Int
)

data class MediaItem(
    val id: String,
    val title: String,
    val tagline: String,
    val synopsis: String,
    val year: Int,
    val durationMinutes: Int,
    val maturityRating: String,
    val genres: List<String>,
    val mediaType: MediaType,
    @DrawableRes val posterRes: Int? = null,
    @DrawableRes val backdropRes: Int? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val previewUrl: String? = null,
    val artPalette: ArtPalette,
    val variants: List<MediaVariant> = emptyList(),
    val seasons: List<Season> = emptyList(),
    val channelNumber: Int? = null,
    val epgChannelId: String? = null,
    val currentProgram: String? = null,
    val nextProgram: String? = null,
    val isInMyList: Boolean = false,
    val isRecentlyAdded: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val totalDurationMs: Long = durationMinutes * 60_000L,
    val lastWatchedEpisodeId: String? = null,
    val lastWatchedTimestampMs: Long = 0L,
    val xtreamSeriesId: String? = null,
    val rating: String? = null,
    val localizedTitle: String? = null,
    val originalTitle: String? = null,
    val logoUrl: String? = null,
    val tmdbId: Int? = null,
    val voteAverage: Double? = null,
    val popularityScore: Double = 0.0,
    val releaseDateIso: String? = null,
    val directors: List<String> = emptyList(),
    val cast: List<TmdbCastMember> = emptyList(),
    val trailers: List<TmdbTrailer> = emptyList(),
    val recommendedTmdbIds: List<Int> = emptyList(),
    val similarTmdbIds: List<Int> = emptyList(),
    val isTmdbEnriched: Boolean = false
) {
    val cinemaTitle: String
        get() = localizedTitle?.takeIf { it.isNotBlank() } ?: title

    val defaultVariant: MediaVariant?
        get() = variants.firstOrNull()

    val highestQualityLabel: String
        get() = variants.firstOrNull()?.quality?.shortLabel ?: "Full HD"

    val availableLanguagesSummary: String
        get() = variants.map { if (it.isDubbed) "Dublado" else "Legendado" }
            .distinct()
            .joinToString(" / ")
            .ifEmpty { "PT-BR" }

    val primaryTrailer: TmdbTrailer?
        get() = trailers.firstOrNull()

    val activeEpisode: Episode?
        get() {
            if (mediaType != MediaType.SERIES) return null
            val allEpisodes = seasons.flatMap { it.episodes }
            if (allEpisodes.isEmpty()) return null
            if (lastWatchedEpisodeId != null) {
                allEpisodes.find { it.id == lastWatchedEpisodeId }?.let { return it }
            }
            return allEpisodes.firstOrNull { it.hasProgress } ?: allEpisodes.first()
        }

    val nextEpisodeAfterActive: Episode?
        get() {
            if (mediaType != MediaType.SERIES) return null
            val allEpisodes = seasons.flatMap { it.episodes }
            val current = activeEpisode ?: return null
            val idx = allEpisodes.indexOfFirst { it.id == current.id }
            return if (idx >= 0 && idx + 1 < allEpisodes.size) allEpisodes[idx + 1] else null
        }

    val progressFraction: Float
        get() = when (mediaType) {
            MediaType.LIVE_CHANNEL -> 0f
            MediaType.SERIES -> activeEpisode?.progressFraction ?: 0f
            MediaType.MOVIE -> if (totalDurationMs > 0L) {
                (playbackPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
        }

    val hasContinueWatchingProgress: Boolean
        get() = when (mediaType) {
            MediaType.LIVE_CHANNEL -> false
            MediaType.MOVIE -> playbackPositionMs > 5_000L && progressFraction < 0.96f
            MediaType.SERIES -> seasons.flatMap { it.episodes }.any { it.hasProgress }
        }

    fun resolveResumePositionMs(episodeId: String? = null): Long = when (mediaType) {
        MediaType.LIVE_CHANNEL -> 0L
        MediaType.MOVIE -> if (progressFraction >= 0.96f) 0L else playbackPositionMs
        MediaType.SERIES -> {
            val ep = episodeId?.let { id -> seasons.flatMap { it.episodes }.find { it.id == id } }
                ?: activeEpisode
            if (ep == null || ep.progressFraction >= 0.96f) 0L else ep.progressMs
        }
    }
}

enum class CatalogSectionId(@StringRes val titleRes: Int, val isWideLayout: Boolean) {
    CONTINUE_WATCHING(R.string.section_continue_watching, isWideLayout = true),
    MY_LIST(R.string.section_my_list, isWideLayout = false),
    MOVIES(R.string.section_movies, isWideLayout = false),
    SERIES(R.string.section_series, isWideLayout = false),
    TRENDING_MOVIES(R.string.section_trending_movies, isWideLayout = false),
    FEATURED_SERIES(R.string.section_featured_series, isWideLayout = false),
    NEW_RELEASES(R.string.section_new_releases, isWideLayout = false),
    RECOMMENDED_FOR_YOU(R.string.section_recommended_for_you, isWideLayout = false),
    RECENTLY_ADDED(R.string.section_recently_added, isWideLayout = false),
    LIVE_TV(R.string.section_live_tv, isWideLayout = true);

    companion object {
        val defaultOrder: List<CatalogSectionId> = entries.toList()
    }
}

data class SectionPreference(
    val id: CatalogSectionId,
    val isVisible: Boolean = true
)

data class CatalogSection(
    val id: CatalogSectionId,
    @StringRes val titleRes: Int,
    val items: List<MediaItem>,
    val isWideLayout: Boolean,
    val totalCount: Int = items.size
) {
    val hasMore: Boolean
        get() = totalCount > items.size
}

data class FocusAnchor(
    val sectionId: CatalogSectionId,
    val itemId: String,
    val itemIndex: Int
) {
    val cardKey: String
        get() = "${sectionId.name}:$itemId"
}

data class PlaybackRequest(
    val mediaItemId: String,
    val title: String,
    val subtitle: String,
    val streamUrl: String,
    val mediaType: MediaType,
    val startPositionMs: Long = 0L,
    val variantId: String? = null,
    val episodeId: String? = null,
    val fallbackStreamUrls: List<String> = emptyList(),
    val httpHeaders: Map<String, String> = emptyMap(),
    val fallbackStreamHeaders: Map<String, Map<String, String>> = emptyMap()
)

enum class MobileCatalogFilter {
    ALL,
    MOVIES,
    SERIES,
    LIVE_TV
}

// --- Stage 2 Models: Profiles, Sources, EPG, Watch History & Background Sync ---

enum class SourceType {
    DEMO,
    M3U,
    XTREAM
}

data class IptvSource(
    val id: String,
    val name: String,
    val type: SourceType,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val inlineM3u: String = "",
    val epgUrl: String = "",
    val lastSyncMs: Long = 0L,
    val lastSyncItemCount: Int = 0,
    val lastSyncStatus: String = "",
    val autoSyncEnabled: Boolean = true,
    val syncIntervalHours: Int = 6,
    val hasCredentialDecryptionError: Boolean = false
)

data class UserProfile(
    val id: String,
    val name: String,
    val avatarColorArgb: Long,
    val isKids: Boolean = false
)

data class EpgProgram(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val category: String = ""
) {
    fun isLiveAt(nowMs: Long): Boolean = nowMs in startTimeMs until endTimeMs

    fun progressAt(nowMs: Long): Float {
        val span = (endTimeMs - startTimeMs).coerceAtLeast(1L)
        return ((nowMs - startTimeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }
}

data class ChannelEpgRow(
    val channel: MediaItem,
    val currentProgram: EpgProgram?,
    val upcomingPrograms: List<EpgProgram>
)

data class WatchHistoryEntry(
    val id: Long,
    val profileId: String,
    val mediaId: String,
    val episodeId: String?,
    val title: String,
    val subtitle: String,
    val mediaType: MediaType,
    val watchedAtMs: Long
)

sealed interface SyncBannerState {
    data object Idle : SyncBannerState
    data object Syncing : SyncBannerState
    data class PreservedCache(val reason: String) : SyncBannerState
    data class Updated(val itemCount: Int) : SyncBannerState
}
