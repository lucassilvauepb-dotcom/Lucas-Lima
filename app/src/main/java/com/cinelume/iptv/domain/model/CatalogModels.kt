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
    HD("HD"),
    SD("SD"),
    UNKNOWN("")
}

enum class AudioType {
    UNKNOWN,
    DUBBED,
    SUBTITLED,
    DUAL,
    ORIGINAL
}

data class QualityBadgeInfo(
    val label: String,
    val compactLabel: String,
    val isVerified: Boolean,
    val isDeclared: Boolean,
    val quality: VideoQuality,
    val resolutionLabel: String? = null,
    val hdrFormat: String? = null,
    val isHdrVerified: Boolean = false
)

data class PlaybackVerifiedTelemetry(
    val verifiedQuality: VideoQuality,
    val widthPx: Int,
    val heightPx: Int,
    val hdrFormat: String? = null,
    val verifiedAudioLabel: String? = null,
    val verifiedFormatTag: String? = null,
    val durationMs: Long = 0L,
    val verifiedAtMs: Long = System.currentTimeMillis()
)

fun classifyVideoResolution(widthPx: Int, heightPx: Int): VideoQuality {
    if (widthPx <= 0 || heightPx <= 0) return VideoQuality.UNKNOWN
    return when {
        widthPx >= 3600 || heightPx >= 2000 -> VideoQuality.UHD_4K
        widthPx >= 1800 || heightPx >= 1000 -> VideoQuality.FULL_HD
        widthPx >= 1200 || heightPx >= 700 -> VideoQuality.HD
        else -> VideoQuality.SD
    }
}

fun formatResolutionShortTag(widthPx: Int, heightPx: Int): String? {
    if (widthPx <= 0 || heightPx <= 0) return null
    return when {
        widthPx >= 3600 || heightPx >= 2000 -> "2160p"
        widthPx >= 2500 || heightPx >= 1400 -> "1440p"
        widthPx >= 1800 || heightPx >= 1000 -> "1080p"
        widthPx >= 1200 || heightPx >= 700 -> "720p"
        else -> "${heightPx}p"
    }
}

private fun qualityPriorityRank(quality: VideoQuality): Int = when (quality) {
    VideoQuality.UHD_4K -> 0
    VideoQuality.FULL_HD -> 1
    VideoQuality.HD -> 2
    VideoQuality.SD -> 3
    VideoQuality.UNKNOWN -> 4
}

private fun buildQualityBadgeInfo(
    declaredQuality: VideoQuality,
    verifiedQuality: VideoQuality,
    verifiedWidth: Int,
    verifiedHeight: Int,
    hdrFormat: String?,
    isHdrVerified: Boolean
): QualityBadgeInfo? {
    val isVerified = verifiedQuality != VideoQuality.UNKNOWN
    val effective = if (isVerified) verifiedQuality else declaredQuality
    if (effective == VideoQuality.UNKNOWN) return null
    val resolutionTag = if (isVerified) formatResolutionShortTag(verifiedWidth, verifiedHeight) else null
    val baseLabel = if (isVerified && resolutionTag != null && resolutionTag == "1440p") {
        "QHD"
    } else {
        effective.shortLabel
    }
    val detailedLabel = if (isVerified && resolutionTag != null) {
        "$baseLabel • $resolutionTag"
    } else {
        baseLabel
    }
    val compact = if (isVerified && resolutionTag == "1440p") "QHD" else effective.shortLabel
    return QualityBadgeInfo(
        label = detailedLabel,
        compactLabel = compact,
        isVerified = isVerified,
        isDeclared = !isVerified && declaredQuality != VideoQuality.UNKNOWN,
        quality = effective,
        resolutionLabel = resolutionTag,
        hdrFormat = hdrFormat?.takeIf { it.isNotBlank() },
        isHdrVerified = isHdrVerified && !hdrFormat.isNullOrBlank()
    )
}

data class MediaVariant(
    val id: String,
    val quality: VideoQuality = VideoQuality.UNKNOWN,
    val audioLabel: String = "",
    val isDubbed: Boolean = false,
    val streamUrl: String,
    val formatTag: String = "",
    val httpHeaders: Map<String, String> = emptyMap(),
    val declaredQuality: VideoQuality = quality,
    val verifiedQuality: VideoQuality = VideoQuality.UNKNOWN,
    val verifiedWidth: Int = 0,
    val verifiedHeight: Int = 0,
    val hdrFormat: String? = null,
    val isHdrVerified: Boolean = false,
    val verifiedAudioLabel: String? = null,
    val verifiedFormatTag: String? = null,
    val verifiedAtMs: Long = 0L,
    val audioType: AudioType = AudioType.UNKNOWN
) {
    val effectiveDeclaredQuality: VideoQuality
        get() = if (declaredQuality != VideoQuality.UNKNOWN) declaredQuality else quality

    val isQualityVerified: Boolean
        get() = verifiedQuality != VideoQuality.UNKNOWN

    val effectiveQuality: VideoQuality
        get() = if (isQualityVerified) verifiedQuality else effectiveDeclaredQuality

    val isQualityDeclared: Boolean
        get() = !isQualityVerified && effectiveDeclaredQuality != VideoQuality.UNKNOWN

    val resolutionLabel: String?
        get() = if (isQualityVerified) formatResolutionShortTag(verifiedWidth, verifiedHeight) else null

    val effectiveAudioLabel: String?
        get() = verifiedAudioLabel?.takeIf { it.isNotBlank() }
            ?: audioLabel.takeIf { it.isNotBlank() }

    val effectiveAudioType: AudioType
        get() {
            if (audioType != AudioType.UNKNOWN) return audioType
            val label = audioLabel.trim()
            if (label.isEmpty()) return AudioType.UNKNOWN
            val lower = label.lowercase()
            return when {
                lower.contains("dual") -> AudioType.DUAL
                lower.contains("leg") || lower.contains("sub") -> AudioType.SUBTITLED
                lower.contains("dub") || lower.contains("nacional") -> AudioType.DUBBED
                isDubbed -> AudioType.DUBBED
                else -> AudioType.ORIGINAL
            }
        }

    val effectiveFormatTag: String?
        get() = verifiedFormatTag?.takeIf { it.isNotBlank() }
            ?: formatTag.takeIf { it.isNotBlank() }

    val qualityBadgeInfo: QualityBadgeInfo?
        get() = buildQualityBadgeInfo(
            declaredQuality = effectiveDeclaredQuality,
            verifiedQuality = verifiedQuality,
            verifiedWidth = verifiedWidth,
            verifiedHeight = verifiedHeight,
            hdrFormat = hdrFormat,
            isHdrVerified = isHdrVerified
        )

    val displayLabel: String
        get() = buildList {
            qualityBadgeInfo?.label?.let { add(it) }
            hdrFormat?.takeIf { it.isNotBlank() }?.let { add(it) }
            effectiveAudioLabel?.let { add(it) }
        }.joinToString(" • ")

    fun selectorLabel(index: Int): String {
        val parts = buildList {
            qualityBadgeInfo?.label?.let { add(it) }
            hdrFormat?.takeIf { it.isNotBlank() }?.let { add(it) }
            effectiveAudioLabel?.let { add(it) }
            effectiveFormatTag?.let { add(it) }
        }.distinct()
        return if (parts.isNotEmpty()) parts.joinToString(" • ") else "Fonte ${index + 1}"
    }
}

data class Episode(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val synopsis: String,
    val durationMinutes: Int = 0,
    val streamUrl: String,
    val progressMs: Long = 0L,
    val totalDurationMs: Long = if (durationMinutes > 0) durationMinutes * 60_000L else 0L,
    val stillUrl: String? = null,
    val httpHeaders: Map<String, String> = emptyMap(),
    val declaredQuality: VideoQuality = VideoQuality.UNKNOWN,
    val verifiedQuality: VideoQuality = VideoQuality.UNKNOWN,
    val verifiedWidth: Int = 0,
    val verifiedHeight: Int = 0,
    val hdrFormat: String? = null,
    val isHdrVerified: Boolean = false,
    val verifiedAudioLabel: String? = null,
    val verifiedFormatTag: String? = null,
    val verifiedAtMs: Long = 0L,
    val declaredFormatTag: String = ""
) {
    val isQualityVerified: Boolean
        get() = verifiedQuality != VideoQuality.UNKNOWN

    val effectiveQuality: VideoQuality
        get() = if (isQualityVerified) verifiedQuality else declaredQuality

    val qualityBadgeInfo: QualityBadgeInfo?
        get() = buildQualityBadgeInfo(
            declaredQuality = declaredQuality,
            verifiedQuality = verifiedQuality,
            verifiedWidth = verifiedWidth,
            verifiedHeight = verifiedHeight,
            hdrFormat = hdrFormat,
            isHdrVerified = isHdrVerified
        )

    val effectiveDurationMinutes: Int?
        get() = durationMinutes.takeIf { it > 0 }
            ?: (totalDurationMs / 60_000L).toInt().takeIf { it > 0 }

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
    val totalDurationMs: Long = if (durationMinutes > 0) durationMinutes * 60_000L else 0L,
    val lastWatchedEpisodeId: String? = null,
    val lastWatchedVariantId: String? = null,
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
    val isTmdbEnriched: Boolean = false,
    // Source taxonomy is independent of cinematic metadata.
    val providerCategories: List<String> = genres
) {
    val cinemaTitle: String
        get() = CatalogLabels.displayTitle(localizedTitle?.takeIf { it.isNotBlank() } ?: title)

    val defaultVariant: MediaVariant?
        get() = variants.firstOrNull()

    val highestQualityInfo: QualityBadgeInfo?
        get() {
            val candidates = when (mediaType) {
                MediaType.SERIES -> {
                    val epInfos = seasons.asSequence().flatMap { it.episodes.asSequence() }.mapNotNull { it.qualityBadgeInfo }.toList()
                    val varInfos = variants.mapNotNull { it.qualityBadgeInfo }
                    epInfos + varInfos
                }
                else -> variants.mapNotNull { it.qualityBadgeInfo }
            }
            if (candidates.isEmpty()) return null
            return candidates.minWithOrNull(
                compareBy<QualityBadgeInfo> { qualityPriorityRank(it.quality) }
                    .thenByDescending { it.isVerified }
                    .thenByDescending { it.hdrFormat != null }
            )
        }

    val highestQualityLabel: String?
        get() = highestQualityInfo?.compactLabel

    val highestHdrFormat: String?
        get() {
            val fromVariants = variants.firstNotNullOfOrNull { it.hdrFormat?.takeIf(String::isNotBlank) }
            if (fromVariants != null) return fromVariants
            return seasons.asSequence()
                .flatMap { it.episodes.asSequence() }
                .firstNotNullOfOrNull { it.hdrFormat?.takeIf(String::isNotBlank) }
        }

    val availableLanguagesSummary: String?
        get() = variants
            .mapNotNull { v ->
                when (v.effectiveAudioType) {
                    AudioType.DUAL -> "Dual Áudio"
                    AudioType.DUBBED -> v.effectiveAudioLabel?.takeIf { it.contains("Nacional", ignoreCase = true) } ?: "Dublado"
                    AudioType.SUBTITLED -> "Legendado"
                    AudioType.ORIGINAL -> v.effectiveAudioLabel
                    AudioType.UNKNOWN -> v.effectiveAudioLabel
                }
            }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" / ")

    val effectiveDurationMinutes: Int?
        get() = durationMinutes.takeIf { it > 0 }
            ?: (totalDurationMs / 60_000L).toInt().takeIf { it > 0 }

    val effectiveYear: Int?
        get() = year.takeIf { it in 1901..2100 }

    val effectiveMaturityRating: String?
        get() = maturityRating.trim().takeIf { it.isNotBlank() }

    val primaryTrailer: TmdbTrailer?
        get() = trailers.firstOrNull()

    private val flattenedEpisodes: List<Episode> by lazy(LazyThreadSafetyMode.NONE) {
        if (seasons.isEmpty()) emptyList() else seasons.flatMap { it.episodes }
    }

    val activeEpisode: Episode?
        get() {
            if (mediaType != MediaType.SERIES) return null
            if (flattenedEpisodes.isEmpty()) return null
            if (lastWatchedEpisodeId != null) {
                flattenedEpisodes.find { it.id == lastWatchedEpisodeId }?.let { return it }
            }
            return flattenedEpisodes.firstOrNull { it.hasProgress } ?: flattenedEpisodes.first()
        }

    val nextEpisodeAfterActive: Episode?
        get() {
            if (mediaType != MediaType.SERIES) return null
            val current = activeEpisode ?: return null
            val idx = flattenedEpisodes.indexOfFirst { it.id == current.id }
            return if (idx >= 0 && idx + 1 < flattenedEpisodes.size) flattenedEpisodes[idx + 1] else null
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
            MediaType.SERIES -> flattenedEpisodes.any { it.hasProgress }
        }

    fun resolveResumePositionMs(episodeId: String? = null): Long = when (mediaType) {
        MediaType.LIVE_CHANNEL -> 0L
        MediaType.MOVIE -> if (progressFraction >= 0.96f) 0L else playbackPositionMs
        MediaType.SERIES -> {
            val ep = episodeId?.let { id -> flattenedEpisodes.find { it.id == id } }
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
    val fallbackStreamHeaders: Map<String, Map<String, String>> = emptyMap(),
    val declaredQualityLabel: String? = null,
    val declaredHdrFormat: String? = null,
    val declaredAudioLabel: String? = null,
    val formatTag: String? = null,
    val externalSubtitles: List<ExternalSubtitleTrack> = emptyList()
) {
    override fun toString(): String =
        "PlaybackRequest(mediaItemId='$mediaItemId', title='$title', mediaType=$mediaType, variantId=$variantId, episodeId=$episodeId)"
}

data class ExternalSubtitleTrack(
    val uri: String,
    val label: String,
    val language: String = "pt",
    val mimeType: String? = null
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
) {
    override fun toString(): String =
        "IptvSource(id='$id', name='$name', type=$type, lastSyncItemCount=$lastSyncItemCount, hasCredentialDecryptionError=$hasCredentialDecryptionError)"
}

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
