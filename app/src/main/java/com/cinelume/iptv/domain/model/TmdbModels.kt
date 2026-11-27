package com.cinelume.iptv.domain.model

enum class TmdbImageQuality(
    val posterSize: String,
    val backdropSize: String,
    val logoSize: String,
    val profileSize: String,
    val stillSize: String
) {
    ECONOMY(
        posterSize = "w342",
        backdropSize = "w780",
        logoSize = "w300",
        profileSize = "w185",
        stillSize = "w300"
    ),
    BALANCED(
        posterSize = "w500",
        backdropSize = "w1280",
        logoSize = "w500",
        profileSize = "w185",
        stillSize = "w300"
    ),
    HIGH(
        posterSize = "w780",
        backdropSize = "original",
        logoSize = "original",
        profileSize = "h632",
        stillSize = "original"
    )
}

data class TmdbSettings(
    val tmdbEnabled: Boolean = true,
    val hasCredential: Boolean = false,
    val credentialMaskedPreview: String = "",
    val preferredLanguage: String = "pt-BR",
    val imageQuality: TmdbImageQuality = TmdbImageQuality.BALANCED,
    val logosEnabled: Boolean = true,
    val trailersEnabled: Boolean = true,
    val castEnabled: Boolean = true,
    val hasBuiltInCredential: Boolean = false,
    val hasPersonalCredential: Boolean = false
)

data class TmdbCastMember(
    val id: Int,
    val name: String,
    val character: String,
    val profileUrl: String?
)

data class TmdbTrailer(
    val id: String,
    val key: String,
    val name: String,
    val site: String,
    val type: String,
    val language: String,
    val isOfficial: Boolean,
    val externalUrl: String,
    val directPreviewUrl: String? = null
)

data class TmdbEpisodeMetadata(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String?,
    val synopsis: String?,
    val stillUrl: String?,
    val runtimeMinutes: Int?,
    val voteAverage: Double?
)

data class TmdbEnrichment(
    val cacheKey: String,
    val tmdbId: Int,
    val mediaType: MediaType,
    val localizedTitle: String? = null,
    val originalTitle: String? = null,
    val tagline: String? = null,
    val synopsis: String? = null,
    val year: Int? = null,
    val runtimeMinutes: Int? = null,
    val maturityRating: String? = null,
    val voteAverage: Double? = null,
    val popularity: Double = 0.0,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val genres: List<String> = emptyList(),
    val cast: List<TmdbCastMember> = emptyList(),
    val directors: List<String> = emptyList(),
    val trailers: List<TmdbTrailer> = emptyList(),
    val recommendedTmdbIds: List<Int> = emptyList(),
    val similarTmdbIds: List<Int> = emptyList(),
    val releaseDateIso: String? = null,
    val fetchedAtMs: Long = 0L,
    val isMiss: Boolean = false
)

data class TmdbConnectionDiagnostic(
    val isConfigured: Boolean = false,
    val isSuccess: Boolean = false,
    val statusCode: Int? = null,
    val message: String = "",
    val checkedAtMs: Long = 0L
)

data class TmdbCacheStats(
    val totalCachedEntries: Int = 0,
    val enrichedEntries: Int = 0,
    val cachedSeasonEpisodes: Int = 0,
    val rateLimitedUntilMs: Long = 0L
)

data class GenreCatalogSection(
    val genre: String,
    val items: List<MediaItem>,
    val totalCount: Int = items.size
)
