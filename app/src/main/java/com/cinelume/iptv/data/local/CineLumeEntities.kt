package com.cinelume.iptv.data.local

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.AudioType
import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.TmdbCastMember
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbEpisodeMetadata
import com.cinelume.iptv.domain.model.TmdbTrailer
import com.cinelume.iptv.domain.model.UserProfile
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarColorArgb: Long,
    val isKids: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val serverUrl: String,
    val username: String,
    val password: String,
    val inlineM3u: String,
    val epgUrl: String,
    val lastSyncMs: Long,
    val lastSyncItemCount: Int,
    val lastSyncStatus: String,
    val autoSyncEnabled: Boolean = true,
    val syncIntervalHours: Int = 6
)

@Entity(
    tableName = "cached_media",
    indices = [
        Index(value = ["sourceId", "sortOrder"]),
        Index(value = ["sourceId", "mediaType", "sortOrder"])
    ]
)
data class CachedMediaEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val sortOrder: Int,
    val title: String,
    val tagline: String,
    val synopsis: String,
    val year: Int,
    val durationMinutes: Int,
    val maturityRating: String,
    val genresJson: String,
    val mediaType: String,
    val posterRes: Int?,
    val backdropRes: Int?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val previewUrl: String? = null,
    val palettePrimary: Int,
    val paletteSecondary: Int,
    val paletteAccent: Int,
    val motifSeed: Int,
    val channelNumber: Int?,
    val epgChannelId: String?,
    val currentProgram: String?,
    val nextProgram: String?,
    val isRecentlyAdded: Boolean,
    val variantsJson: String,
    val seasonsJson: String,
    val xtreamSeriesId: String? = null,
    val rating: String? = null,
    val providerCategoriesJson: String? = null
)

@Entity(
    tableName = "favorites",
    primaryKeys = ["profileId", "mediaId"],
    indices = [Index(value = ["profileId"])]
)
data class FavoriteEntity(
    val profileId: String,
    val mediaId: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["profileId", "mediaId", "episodeKey"],
    indices = [Index(value = ["profileId"])]
)
data class WatchProgressEntity(
    val profileId: String,
    val mediaId: String,
    val episodeKey: String, // "" for movies, episodeId for series
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "watch_history",
    indices = [Index(value = ["profileId", "watchedAtMs"])]
)
data class WatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: String,
    val mediaId: String,
    val episodeId: String?,
    val title: String,
    val subtitle: String,
    val mediaType: String,
    val watchedAtMs: Long
)

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["sourceId", "channelId", "startTimeMs"]),
        Index(value = ["sourceId", "endTimeMs"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val category: String
)

// --- Entity <-> Domain Mappers ---

fun ProfileEntity.toDomain(): UserProfile = UserProfile(
    id = id,
    name = name,
    avatarColorArgb = avatarColorArgb,
    isKids = isKids
)

fun UserProfile.toEntity(): ProfileEntity = ProfileEntity(
    id = id,
    name = name,
    avatarColorArgb = avatarColorArgb,
    isKids = isKids
)

fun SourceEntity.toDomain(): IptvSource {
    val isEncryptedPass = CredentialVault.isEncrypted(password)
    val decryptedPass = if (isEncryptedPass) CredentialVault.decryptOrNull(password) else password
    val normalizedUrl = if (type == SourceType.XTREAM.name) {
        com.cinelume.iptv.data.remote.CredentialRedactor.normalizeServerBaseUrl(serverUrl)
            .ifBlank { serverUrl }
    } else {
        serverUrl
    }
    return IptvSource(
        id = id,
        name = name,
        type = SourceType.entries.find { it.name == type } ?: SourceType.M3U,
        serverUrl = normalizedUrl,
        username = username,
        password = decryptedPass.orEmpty(),
        inlineM3u = inlineM3u,
        epgUrl = epgUrl,
        lastSyncMs = lastSyncMs,
        lastSyncItemCount = lastSyncItemCount,
        lastSyncStatus = lastSyncStatus,
        autoSyncEnabled = autoSyncEnabled,
        syncIntervalHours = syncIntervalHours,
        hasCredentialDecryptionError = isEncryptedPass && decryptedPass == null
    )
}

fun IptvSource.toEntity(): SourceEntity = SourceEntity(
    id = id,
    name = name,
    type = type.name,
    serverUrl = serverUrl,
    username = username,
    password = CredentialVault.encrypt(password),
    inlineM3u = inlineM3u,
    epgUrl = epgUrl,
    lastSyncMs = lastSyncMs,
    lastSyncItemCount = lastSyncItemCount,
    lastSyncStatus = lastSyncStatus,
    autoSyncEnabled = autoSyncEnabled,
    syncIntervalHours = syncIntervalHours
)

fun EpgProgramEntity.toDomain(): EpgProgram = EpgProgram(
    id = id,
    channelId = channelId,
    title = title,
    description = description,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    category = category
)

fun EpgProgram.toEntity(sourceId: String): EpgProgramEntity = EpgProgramEntity(
    id = "${sourceId}_$id",
    sourceId = sourceId,
    channelId = channelId,
    title = title,
    description = description,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    category = category
)

fun WatchHistoryEntity.toDomain(): WatchHistoryEntry = WatchHistoryEntry(
    id = id,
    profileId = profileId,
    mediaId = mediaId,
    episodeId = episodeId,
    title = title,
    subtitle = subtitle,
    mediaType = MediaType.entries.find { it.name == mediaType } ?: MediaType.MOVIE,
    watchedAtMs = watchedAtMs
)

fun MediaItem.toCachedEntity(sourceId: String, sortOrder: Int): CachedMediaEntity = CachedMediaEntity(
    id = id,
    sourceId = sourceId,
    sortOrder = sortOrder,
    title = title,
    tagline = tagline,
    synopsis = synopsis,
    year = year,
    durationMinutes = durationMinutes,
    maturityRating = maturityRating,
    genresJson = JSONArray(genres).toString(),
    mediaType = mediaType.name,
    posterRes = posterRes,
    backdropRes = backdropRes,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    previewUrl = previewUrl,
    palettePrimary = artPalette.primary.toArgb(),
    paletteSecondary = artPalette.secondary.toArgb(),
    paletteAccent = artPalette.accent.toArgb(),
    motifSeed = artPalette.motifSeed,
    channelNumber = channelNumber,
    epgChannelId = epgChannelId,
    currentProgram = currentProgram,
    nextProgram = nextProgram,
    isRecentlyAdded = isRecentlyAdded,
    variantsJson = encodeVariants(variants),
    seasonsJson = encodeSeasons(seasons),
    xtreamSeriesId = xtreamSeriesId,
    rating = rating,
    providerCategoriesJson = JSONArray(providerCategories).toString()
)

fun CachedMediaEntity.toDomain(
    isFavorite: Boolean,
    progressEntries: List<WatchProgressEntity>,
    epgProgramsForChannel: List<EpgProgram>,
    nowMs: Long
): MediaItem {
    val type = MediaType.entries.find { it.name == mediaType } ?: MediaType.MOVIE
    val progressByKey = progressEntries.associateBy { it.episodeKey }

    val decodedSeasons = decodeSeasons(seasonsJson).map { season ->
        season.copy(
            episodes = season.episodes.map { ep ->
                val epProgress = progressByKey[ep.id]
                if (epProgress != null) {
                    ep.copy(
                        progressMs = epProgress.positionMs,
                        totalDurationMs = if (epProgress.durationMs > 0L) epProgress.durationMs else ep.totalDurationMs
                    )
                } else ep
            }
        )
    }

    val movieProgress = progressByKey[""]
    val latestProgress = progressEntries.maxByOrNull { it.updatedAtMs }
    val latestEpisodeId = if (type == MediaType.SERIES) {
        latestProgress?.episodeKey?.takeIf { it.isNotBlank() }
    } else null

    val liveNow = epgProgramsForChannel.firstOrNull { it.isLiveAt(nowMs) }
    val liveNext = epgProgramsForChannel.firstOrNull { it.startTimeMs >= (liveNow?.endTimeMs ?: nowMs) }

    return MediaItem(
        id = id,
        title = title,
        tagline = tagline,
        synopsis = synopsis,
        year = year,
        durationMinutes = durationMinutes,
        maturityRating = maturityRating,
        genres = decodeStrings(genresJson),
        providerCategories = providerCategoriesJson?.let(::decodeStrings) ?: decodeStrings(genresJson),
        mediaType = type,
        posterRes = posterRes,
        backdropRes = backdropRes,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        previewUrl = previewUrl,
        artPalette = ArtPalette(
            primary = Color(palettePrimary),
            secondary = Color(paletteSecondary),
            accent = Color(paletteAccent),
            motifSeed = motifSeed
        ),
        variants = decodeVariants(variantsJson),
        seasons = decodedSeasons,
        channelNumber = channelNumber,
        epgChannelId = epgChannelId,
        currentProgram = liveNow?.title ?: currentProgram,
        nextProgram = liveNext?.title ?: nextProgram,
        isInMyList = isFavorite,
        isRecentlyAdded = isRecentlyAdded,
        playbackPositionMs = movieProgress?.positionMs ?: 0L,
        totalDurationMs = movieProgress?.durationMs?.takeIf { it > 0L } ?: (durationMinutes * 60_000L),
        lastWatchedEpisodeId = latestEpisodeId,
        lastWatchedTimestampMs = latestProgress?.updatedAtMs ?: 0L,
        xtreamSeriesId = xtreamSeriesId,
        rating = rating
    )
}

private fun repairLegacyCachedStreamUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return trimmed
    // Repair legacy Xtream URLs where container_extension=null produced "$id.null"
    val pipeIdx = trimmed.indexOf('|')
    val urlOnly = if (pipeIdx >= 0) trimmed.substring(0, pipeIdx) else trimmed
    val suffix = if (pipeIdx >= 0) trimmed.substring(pipeIdx) else ""
    val queryIdx = urlOnly.indexOf('?')
    val basePath = if (queryIdx >= 0) urlOnly.substring(0, queryIdx) else urlOnly
    val query = if (queryIdx >= 0) urlOnly.substring(queryIdx) else ""
    val fixedPath = if (basePath.endsWith(".null", ignoreCase = true) &&
        (basePath.contains("/movie/") || basePath.contains("/series/"))
    ) {
        basePath.dropLast(5) + ".mp4"
    } else if (basePath.endsWith(".null", ignoreCase = true) && basePath.contains("/live/")) {
        basePath.dropLast(5) + ".m3u8"
    } else {
        basePath
    }
    return fixedPath + query + suffix
}

private fun encodeHeadersJson(headers: Map<String, String>): JSONObject? {
    if (headers.isEmpty()) return null
    return JSONObject().apply {
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                put(k, v)
            }
        }
    }
}

private fun decodeHeadersJson(obj: JSONObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    val result = linkedMapOf<String, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val value = obj.optString(key, "").trim()
        if (key.isNotBlank() && value.isNotEmpty() && !value.equals("null", ignoreCase = true)) {
            result[key] = value
        }
    }
    return result
}

internal fun encodeVariants(variants: List<MediaVariant>): String {
    val array = JSONArray()
    variants.forEach { v ->
        array.put(
            JSONObject().apply {
                put("id", v.id)
                put("quality", v.effectiveQuality.name)
                put("declaredQuality", v.effectiveDeclaredQuality.name)
                put("audioLabel", v.audioLabel)
                put("audioType", v.effectiveAudioType.name)
                put("isDubbed", v.isDubbed)
                put("streamUrl", v.streamUrl)
                put("formatTag", v.formatTag)
                put("verifiedQuality", v.verifiedQuality.name)
                put("verifiedWidth", v.verifiedWidth)
                put("verifiedHeight", v.verifiedHeight)
                v.hdrFormat?.takeIf { it.isNotBlank() }?.let { put("hdrFormat", it) }
                put("isHdrVerified", v.isHdrVerified)
                v.verifiedAudioLabel?.takeIf { it.isNotBlank() }?.let { put("verifiedAudioLabel", it) }
                v.verifiedFormatTag?.takeIf { it.isNotBlank() }?.let { put("verifiedFormatTag", it) }
                put("verifiedAtMs", v.verifiedAtMs)
                encodeHeadersJson(v.httpHeaders)?.let { put("httpHeaders", it) }
            }
        )
    }
    return array.toString()
}

internal fun decodeVariants(json: String): List<MediaVariant> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx ->
        val obj = arr.getJSONObject(idx)
        val rawUrl = repairLegacyCachedStreamUrl(obj.optString("streamUrl"))
        val endpoint = com.cinelume.iptv.data.remote.CredentialRedactor.parseStreamEndpoint(rawUrl)
        val storedHeaders = decodeHeadersJson(obj.optJSONObject("httpHeaders"))
        val mergedHeaders = com.cinelume.iptv.data.remote.CredentialRedactor.mergeHeaders(
            base = endpoint.headers,
            override = storedHeaders
        )
        val parsedQuality = VideoQuality.entries.find { it.name == obj.optString("quality") }
            ?: VideoQuality.UNKNOWN
        val declaredQuality = VideoQuality.entries.find { it.name == obj.optString("declaredQuality") }
            ?: parsedQuality
        val verifiedQuality = VideoQuality.entries.find { it.name == obj.optString("verifiedQuality") }
            ?: VideoQuality.UNKNOWN
        val audioType = AudioType.entries.find { it.name == obj.optString("audioType") }
            ?: AudioType.UNKNOWN
        MediaVariant(
            id = obj.optString("id"),
            quality = declaredQuality,
            audioLabel = obj.optString("audioLabel", ""),
            isDubbed = obj.optBoolean("isDubbed", false),
            streamUrl = endpoint.url,
            formatTag = obj.optString("formatTag", ""),
            httpHeaders = mergedHeaders,
            declaredQuality = declaredQuality,
            verifiedQuality = verifiedQuality,
            verifiedWidth = obj.optInt("verifiedWidth", 0),
            verifiedHeight = obj.optInt("verifiedHeight", 0),
            hdrFormat = obj.optString("hdrFormat", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
            isHdrVerified = obj.optBoolean("isHdrVerified", false),
            verifiedAudioLabel = obj.optString("verifiedAudioLabel", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
            verifiedFormatTag = obj.optString("verifiedFormatTag", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
            verifiedAtMs = obj.optLong("verifiedAtMs", 0L),
            audioType = audioType
        )
    }
}.getOrDefault(emptyList())

internal fun encodeSeasons(seasons: List<Season>): String {
    val sArray = JSONArray()
    seasons.forEach { season ->
        val epArray = JSONArray()
        season.episodes.forEach { ep ->
            epArray.put(
                JSONObject().apply {
                    put("id", ep.id)
                    put("seasonNumber", ep.seasonNumber)
                    put("episodeNumber", ep.episodeNumber)
                    put("title", ep.title)
                    put("synopsis", ep.synopsis)
                    put("durationMinutes", ep.durationMinutes)
                    put("streamUrl", ep.streamUrl)
                    put("totalDurationMs", ep.totalDurationMs)
                    ep.stillUrl?.takeIf { it.isNotBlank() }?.let { put("stillUrl", it) }
                    put("declaredQuality", ep.declaredQuality.name)
                    put("verifiedQuality", ep.verifiedQuality.name)
                    put("verifiedWidth", ep.verifiedWidth)
                    put("verifiedHeight", ep.verifiedHeight)
                    ep.hdrFormat?.takeIf { it.isNotBlank() }?.let { put("hdrFormat", it) }
                    put("isHdrVerified", ep.isHdrVerified)
                    ep.verifiedAudioLabel?.takeIf { it.isNotBlank() }?.let { put("verifiedAudioLabel", it) }
                    ep.verifiedFormatTag?.takeIf { it.isNotBlank() }?.let { put("verifiedFormatTag", it) }
                    put("verifiedAtMs", ep.verifiedAtMs)
                    if (ep.declaredFormatTag.isNotBlank()) put("declaredFormatTag", ep.declaredFormatTag)
                    encodeHeadersJson(ep.httpHeaders)?.let { put("httpHeaders", it) }
                }
            )
        }
        sArray.put(
            JSONObject().apply {
                put("number", season.number)
                put("title", season.title)
                put("episodes", epArray)
            }
        )
    }
    return sArray.toString()
}

internal fun decodeSeasons(json: String): List<Season> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { sIdx ->
        val sObj = arr.getJSONObject(sIdx)
        val epsArr = sObj.optJSONArray("episodes") ?: JSONArray()
        val episodes = List(epsArr.length()) { eIdx ->
            val eObj = epsArr.getJSONObject(eIdx)
            val durationMin = eObj.optInt("durationMinutes", 0).coerceAtLeast(0)
            val rawUrl = repairLegacyCachedStreamUrl(eObj.optString("streamUrl"))
            val endpoint = com.cinelume.iptv.data.remote.CredentialRedactor.parseStreamEndpoint(rawUrl)
            val storedHeaders = decodeHeadersJson(eObj.optJSONObject("httpHeaders"))
            val mergedHeaders = com.cinelume.iptv.data.remote.CredentialRedactor.mergeHeaders(
                base = endpoint.headers,
                override = storedHeaders
            )
            val defaultDurationMs = if (durationMin > 0) durationMin * 60_000L else 0L
            Episode(
                id = eObj.optString("id"),
                seasonNumber = eObj.optInt("seasonNumber", 1),
                episodeNumber = eObj.optInt("episodeNumber", eIdx + 1),
                title = eObj.optString("title"),
                synopsis = eObj.optString("synopsis"),
                durationMinutes = durationMin,
                streamUrl = endpoint.url,
                totalDurationMs = eObj.optLong("totalDurationMs", defaultDurationMs),
                stillUrl = eObj.optString("stillUrl", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
                httpHeaders = mergedHeaders,
                declaredQuality = VideoQuality.entries.find { it.name == eObj.optString("declaredQuality") }
                    ?: VideoQuality.UNKNOWN,
                verifiedQuality = VideoQuality.entries.find { it.name == eObj.optString("verifiedQuality") }
                    ?: VideoQuality.UNKNOWN,
                verifiedWidth = eObj.optInt("verifiedWidth", 0),
                verifiedHeight = eObj.optInt("verifiedHeight", 0),
                hdrFormat = eObj.optString("hdrFormat", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
                isHdrVerified = eObj.optBoolean("isHdrVerified", false),
                verifiedAudioLabel = eObj.optString("verifiedAudioLabel", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
                verifiedFormatTag = eObj.optString("verifiedFormatTag", "").takeIf { it.isNotBlank() && !it.equals("null", true) },
                verifiedAtMs = eObj.optLong("verifiedAtMs", 0L),
                declaredFormatTag = eObj.optString("declaredFormatTag", "")
            )
        }
        Season(
            number = sObj.optInt("number", sIdx + 1),
            title = sObj.optString("title", "Temporada ${sIdx + 1}"),
            episodes = episodes
        )
    }
}.getOrDefault(emptyList())

private fun decodeStrings(json: String): List<String> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
}.getOrDefault(emptyList())

// --- Stage 6: Persistent TMDB Cache Entities ---

@Entity(
    tableName = "tmdb_metadata",
    indices = [
        Index(value = ["tmdbId"]),
        Index(value = ["fetchedAtMs"])
    ]
)
data class TmdbMetadataEntity(
    @PrimaryKey val cacheKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val localizedTitle: String?,
    val originalTitle: String?,
    val tagline: String?,
    val synopsis: String?,
    val year: Int?,
    val runtimeMinutes: Int?,
    val maturityRating: String?,
    val voteAverage: Double?,
    val popularity: Double,
    val posterUrl: String?,
    val backdropUrl: String?,
    val logoUrl: String?,
    val genresJson: String,
    val castJson: String,
    val directorsJson: String,
    val trailersJson: String,
    val recommendedIdsJson: String,
    val similarIdsJson: String,
    val releaseDateIso: String?,
    val languageTag: String,
    val fetchedAtMs: Long,
    val isMiss: Boolean
)

@Entity(
    tableName = "tmdb_season_episodes",
    indices = [
        Index(value = ["tmdbId", "seasonNumber"])
    ]
)
data class TmdbSeasonEpisodesEntity(
    @PrimaryKey val seasonCacheKey: String,
    val tmdbId: Int,
    val seasonNumber: Int,
    val languageTag: String,
    val episodesJson: String,
    val fetchedAtMs: Long
)

fun TmdbMetadataEntity.toDomain(): TmdbEnrichment = TmdbEnrichment(
    cacheKey = cacheKey,
    tmdbId = tmdbId,
    mediaType = MediaType.entries.find { it.name == mediaType } ?: MediaType.MOVIE,
    localizedTitle = localizedTitle,
    originalTitle = originalTitle,
    tagline = tagline,
    synopsis = synopsis,
    year = year,
    runtimeMinutes = runtimeMinutes,
    maturityRating = maturityRating,
    voteAverage = voteAverage,
    popularity = popularity,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    logoUrl = logoUrl,
    genres = decodeStrings(genresJson),
    cast = decodeCast(castJson),
    directors = decodeStrings(directorsJson),
    trailers = decodeTrailers(trailersJson),
    recommendedTmdbIds = decodeInts(recommendedIdsJson),
    similarTmdbIds = decodeInts(similarIdsJson),
    releaseDateIso = releaseDateIso,
    fetchedAtMs = fetchedAtMs,
    isMiss = isMiss
)

fun TmdbEnrichment.toEntity(languageTag: String): TmdbMetadataEntity = TmdbMetadataEntity(
    cacheKey = cacheKey,
    tmdbId = tmdbId,
    mediaType = mediaType.name,
    localizedTitle = localizedTitle,
    originalTitle = originalTitle,
    tagline = tagline,
    synopsis = synopsis,
    year = year,
    runtimeMinutes = runtimeMinutes,
    maturityRating = maturityRating,
    voteAverage = voteAverage,
    popularity = popularity,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    logoUrl = logoUrl,
    genresJson = JSONArray(genres).toString(),
    castJson = encodeCast(cast),
    directorsJson = JSONArray(directors).toString(),
    trailersJson = encodeTrailers(trailers),
    recommendedIdsJson = JSONArray(recommendedTmdbIds).toString(),
    similarIdsJson = JSONArray(similarTmdbIds).toString(),
    releaseDateIso = releaseDateIso,
    languageTag = languageTag,
    fetchedAtMs = fetchedAtMs,
    isMiss = isMiss
)

fun encodeTmdbEpisodes(episodes: List<TmdbEpisodeMetadata>): String {
    val arr = JSONArray()
    episodes.forEach { ep ->
        arr.put(
            JSONObject().apply {
                put("seasonNumber", ep.seasonNumber)
                put("episodeNumber", ep.episodeNumber)
                put("title", ep.title ?: "")
                put("synopsis", ep.synopsis ?: "")
                put("stillUrl", ep.stillUrl ?: "")
                put("runtimeMinutes", ep.runtimeMinutes ?: 0)
                put("voteAverage", ep.voteAverage ?: 0.0)
            }
        )
    }
    return arr.toString()
}

fun decodeTmdbEpisodes(json: String): List<TmdbEpisodeMetadata> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx ->
        val obj = arr.getJSONObject(idx)
        val runtime = obj.optInt("runtimeMinutes", 0).takeIf { it > 0 }
        val vote = obj.optDouble("voteAverage", 0.0).takeIf { !it.isNaN() && it > 0.0 }
        TmdbEpisodeMetadata(
            seasonNumber = obj.optInt("seasonNumber", 1),
            episodeNumber = obj.optInt("episodeNumber", idx + 1),
            title = obj.optString("title").takeIf { it.isNotBlank() },
            synopsis = obj.optString("synopsis").takeIf { it.isNotBlank() },
            stillUrl = obj.optString("stillUrl").takeIf { it.isNotBlank() },
            runtimeMinutes = runtime,
            voteAverage = vote
        )
    }
}.getOrDefault(emptyList())

private fun encodeCast(cast: List<TmdbCastMember>): String {
    val arr = JSONArray()
    cast.forEach { member ->
        arr.put(
            JSONObject().apply {
                put("id", member.id)
                put("name", member.name)
                put("character", member.character)
                put("profileUrl", member.profileUrl ?: "")
            }
        )
    }
    return arr.toString()
}

private fun decodeCast(json: String): List<TmdbCastMember> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx ->
        val obj = arr.getJSONObject(idx)
        TmdbCastMember(
            id = obj.optInt("id", idx),
            name = obj.optString("name"),
            character = obj.optString("character"),
            profileUrl = obj.optString("profileUrl").takeIf { it.isNotBlank() }
        )
    }.filter { it.name.isNotBlank() }
}.getOrDefault(emptyList())

private fun encodeTrailers(trailers: List<TmdbTrailer>): String {
    val arr = JSONArray()
    trailers.forEach { t ->
        arr.put(
            JSONObject().apply {
                put("id", t.id)
                put("key", t.key)
                put("name", t.name)
                put("site", t.site)
                put("type", t.type)
                put("language", t.language)
                put("isOfficial", t.isOfficial)
                put("externalUrl", t.externalUrl)
                put("directPreviewUrl", t.directPreviewUrl ?: "")
            }
        )
    }
    return arr.toString()
}

private fun decodeTrailers(json: String): List<TmdbTrailer> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx ->
        val obj = arr.getJSONObject(idx)
        TmdbTrailer(
            id = obj.optString("id"),
            key = obj.optString("key"),
            name = obj.optString("name"),
            site = obj.optString("site"),
            type = obj.optString("type"),
            language = obj.optString("language"),
            isOfficial = obj.optBoolean("isOfficial", false),
            externalUrl = obj.optString("externalUrl"),
            directPreviewUrl = obj.optString("directPreviewUrl").takeIf { it.isNotBlank() }
        )
    }.filter { it.externalUrl.isNotBlank() }
}.getOrDefault(emptyList())

private fun decodeInts(json: String): List<Int> = runCatching {
    val arr = JSONArray(json)
    List(arr.length()) { idx -> arr.optInt(idx, -1) }.filter { it > 0 }
}.getOrDefault(emptyList())

