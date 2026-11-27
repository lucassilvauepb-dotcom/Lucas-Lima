package com.cinelume.iptv.data.remote

import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.AudioType
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.VideoQuality
import java.text.Normalizer
import java.util.Locale

data class RawCatalogEntry(
    val rawTitle: String,
    val groupTitle: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val backdropUrl: String? = null,
    val epgChannelId: String? = null,
    val channelNumber: Int? = null,
    val explicitType: MediaType? = null,
    val year: Int? = null,
    val synopsis: String? = null,
    val rating: String? = null,
    val addedTimestampMs: Long = 0L,
    val languageHint: String? = null,
    val httpHeaders: Map<String, String> = emptyMap(),
    val durationMinutes: Int? = null,
    val maturityRating: String? = null,
    val explicitFormatTag: String? = null
)

data class RawSeriesHeader(
    val seriesId: String,
    val title: String,
    val categoryName: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val synopsis: String? = null,
    val year: Int? = null,
    val rating: String? = null,
    val genres: List<String> = emptyList(),
    val addedTimestampMs: Long = 0L,
    val seasons: List<Season> = emptyList(),
    val durationMinutes: Int? = null,
    val maturityRating: String? = null
)

/**
 * Normalizes categories, collapses equivalent movie versions (4K/FHD/HD/SD, Dublado/Legendado)
 * into a single poster with selectable variants, and organizes series into Seasons & Episodes
 * without inventing quality, audio, duration, year, or maturity ratings when absent.
 */
object CatalogGrouper {

    private val episodePattern = Regex(
        pattern = "(?i)(?:\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b|\\bT(\\d{1,2})\\s*E(\\d{1,3})\\b|\\b(\\d{1,2})x(\\d{1,3})\\b)"
    )
    private val yearPattern = Regex("\\((19\\d{2}|20\\d{2})\\)|\\[(19\\d{2}|20\\d{2})\\]|\\b(19\\d{2}|20\\d{2})\\b")
    private val shortLanguageTag = Regex("""(?i)\(\s*[LD]\s*\)""")
    private val fullHdTitleTag = Regex("""(?i)\bFULL[ _-]*HD\b""")
    private val emptyParentheses = Regex("""\(\s*\)""")
    private val tagStripRegex = Regex(
        pattern = "(?i)(?:\\[[^\\]]*\\]|\\((?:4K|UHD|FHD|QHD|HD|SD|DUB|DUBLADO|LEG|LEGENDADO|DUAL|PT-BR|HDR10\\+?|HDR|DOLBY\\s*VISION|HLG|H265|H\\.265|HEVC|X265|X264|WEB-DL|BLURAY|2160P|1440P|1080P|720P|576P|480P|360P|NAC|NACIONAL|SUB)[^)]*\\)|\\b(?:4K|UHD|2160P|FULL\\s*HD|FHD|QHD|1440P|1080P|720P|576P|480P|360P|HDTV|HD|SD|HDR10\\+|HDR10|HDR|DOLBY\\s*VISION|HLG|HEVC|H265|H\\.265|X265|X264|WEB-DL|BLURAY|DVDRIP|DUBLADO|DUB|LEGENDADO|LEG|SUBTITLED|SUB|DUAL\\s*AUDIO|DUAL\\s*ÁUDIO|DUAL|PT-BR|PORTUGUES|PORTUGUÊS|NACIONAL|NAC)\\b)"
    )
    private val categoryPrefixRegex = Regex(
        pattern = "(?i)^(?:VOD|FILMES?|SERIES?|SÉRIES?|CANAIS?|LIVE|TV|BR|PT|EN|LAT|4K|FHD|QHD|HD|SD|UHD)\\s*[|\\-–—:>•]+\\s*"
    )
    private val categoryQualitySuffixRegex = Regex(
        pattern = "(?i)\\s*(?:\\[[^\\]]*\\]|\\b(?:4K|UHD|FHD|FULL\\s*HD|QHD|HD|SD|HEVC|H265)\\b)\\s*$"
    )
    private val separatorCleanupRegex = Regex("[|\\-–—_/:]+$")
    private val leadingSeparatorCleanupRegex = Regex("^[|\\-–—_/:]+")
    private val multiSpaceRegex = Regex("\\s+")

    private val uhd4kRegex = Regex("(?i)(?:^|[^A-Z0-9])(?:4K|UHD|2160P?)(?:[^A-Z0-9]|$)")
    private val fullHdRegex = Regex("(?i)(?:^|[^A-Z0-9])(?:FHD|FULL[ _-]*HD|1080[PI]?)(?:[^A-Z0-9]|$)")
    private val hdRegex = Regex("(?i)(?:^|[^A-Z0-9])(?:HD|HDTV|720P?)(?:[^A-Z0-9]|$)")
    private val sdRegex = Regex("(?i)(?:^|[^A-Z0-9])(?:SD|480P?|576P?|360P?|DVDRIP)(?:[^A-Z0-9]|$)")

    private val dolbyVisionRegex = Regex("(?i)(?:DOLBY\\s*VISION|\\[(?:DV|DOVI)\\]|(?:^|[^A-Z0-9])DOVI(?:[^A-Z0-9]|$))")
    private val hdr10PlusRegex = Regex("(?i)HDR10\\+")
    private val hdr10Regex = Regex("(?i)(?:^|[^A-Z0-9])HDR10(?:[^A-Z0-9]|$)")
    private val hlgRegex = Regex("(?i)(?:^|[^A-Z0-9])HLG(?:[^A-Z0-9]|$)")
    private val hdrRegex = Regex("(?i)(?:^|[^A-Z0-9])HDR(?:[^A-Z0-9]|$)")

    private val dualAudioRegex = Regex("(?i)\\bDUAL(?:\\s*[ÁA]UDIO)?\\b")
    private val nacionalAudioRegex = Regex("(?i)\\b(?:NACIONAL|NAC)\\b")
    private val subtitledAudioRegex = Regex("""(?i)\[\s*L\s*]|\(\s*L\s*\)|\b(?:LEG|LEGENDADO|SUB|SUBTITLED)\b""")
    private val dubbedAudioRegex = Regex("""(?i)\[\s*D\s*]|\(\s*D\s*\)|\b(?:DUB|DUBLADO|DUBBED|PT-?BR|PORTUGU[EÊ]S)\b""")

    private val palettePool = listOf(
        ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
        ArtPalette(Color(0xFF1D1A2B), Color(0xFF0A0D16), Color(0xFFFFB74D), 2),
        ArtPalette(Color(0xFF07293B), Color(0xFF04101A), Color(0xFF2DD4BF), 3),
        ArtPalette(Color(0xFF1A2A44), Color(0xFF09111E), Color(0xFF38BDF8), 4),
        ArtPalette(Color(0xFF2B1C3D), Color(0xFF0C0A16), Color(0xFFA78BFA), 5),
        ArtPalette(Color(0xFF0E2F34), Color(0xFF071317), Color(0xFFF5A623), 6)
    )

    fun groupEntries(
        sourceId: String,
        entries: List<RawCatalogEntry>,
        xtreamSeriesHeaders: List<RawSeriesHeader> = emptyList()
    ): List<MediaItem> {
        if (entries.isEmpty() && xtreamSeriesHeaders.isEmpty()) return emptyList()

        val liveItems = mutableListOf<MediaItem>()
        val rawMovieBuckets = linkedMapOf<String, MutableList<RawCatalogEntry>>()
        val seriesBuckets = linkedMapOf<String, MutableList<Pair<RawCatalogEntry, Pair<Int, Int>>>>()

        var liveCounter = 1
        for (entry in entries) {
            val type = entry.explicitType ?: inferMediaType(entry)
            when (type) {
                MediaType.LIVE_CHANNEL -> {
                    val chNum = entry.channelNumber ?: liveCounter++
                    val quality = detectQuality(entry.rawTitle, entry.groupTitle)
                    val hdrFormat = detectHdrFormat(entry.rawTitle, entry.groupTitle)
                    val audioProfile = detectAudioProfile(entry.rawTitle, "", entry.languageHint)
                    val formatTag = detectFormatTag(entry.streamUrl, entry.explicitFormatTag)
                    val normalizedCategory = normalizeCategory(entry.groupTitle, fallback = "TV ao Vivo")
                    val id = "${sourceId}_live_${slugify(entry.epgChannelId ?: entry.rawTitle)}_$chNum"
                    liveItems += MediaItem(
                        id = id,
                        title = cleanChannelTitle(entry.rawTitle),
                        tagline = normalizedCategory,
                        synopsis = entry.synopsis?.takeIf { it.isNotBlank() }
                            ?: "Transmissão ao vivo ($normalizedCategory).",
                        year = entry.year?.takeIf { it in 1901..2100 }
                            ?: extractYear(entry.rawTitle)
                            ?: 0,
                        durationMinutes = entry.durationMinutes?.takeIf { it > 0 } ?: 0,
                        maturityRating = entry.maturityRating?.trim().orEmpty(),
                        genres = listOf(normalizedCategory),
                        mediaType = MediaType.LIVE_CHANNEL,
                        posterUrl = entry.logoUrl,
                        backdropUrl = entry.backdropUrl ?: entry.logoUrl,
                        artPalette = paletteFor(entry.rawTitle),
                        variants = listOf(
                            MediaVariant(
                                id = "${id}_default",
                                quality = quality,
                                declaredQuality = quality,
                                audioLabel = audioProfile.label,
                                isDubbed = audioProfile.isDubbed,
                                audioType = audioProfile.type,
                                streamUrl = entry.streamUrl,
                                formatTag = formatTag,
                                hdrFormat = hdrFormat,
                                httpHeaders = entry.httpHeaders
                            )
                        ),
                        channelNumber = chNum,
                        epgChannelId = entry.epgChannelId?.takeIf { it.isNotBlank() } ?: slugify(entry.rawTitle),
                        currentProgram = "Transmissão ao vivo",
                        isRecentlyAdded = false
                    )
                }

                MediaType.SERIES -> {
                    val match = episodePattern.find(entry.rawTitle)
                    val seasonNum = (match?.groups?.get(1)?.value
                        ?: match?.groups?.get(3)?.value
                        ?: match?.groups?.get(5)?.value)?.toIntOrNull() ?: 1
                    val epNum = (match?.groups?.get(2)?.value
                        ?: match?.groups?.get(4)?.value
                        ?: match?.groups?.get(6)?.value)?.toIntOrNull() ?: 1
                    val baseTitle = extractSeriesBaseTitle(entry.rawTitle)
                    val key = normalizeKey(baseTitle)
                    seriesBuckets.getOrPut(key) { mutableListOf() }
                        .add(entry to (seasonNum to epNum))
                }

                MediaType.MOVIE -> {
                    val baseTitle = extractMovieBaseTitle(entry.rawTitle)
                    val key = normalizeKey(baseTitle)
                    rawMovieBuckets.getOrPut(key) { mutableListOf() }.add(entry)
                }
            }
        }

        // Preserve single-cover movie grouping while keeping distinct release years separated
        val movieBuckets = linkedMapOf<String, MutableList<RawCatalogEntry>>()
        for ((baseKey, entriesInBucket) in rawMovieBuckets) {
            val explicitYears = entriesInBucket
                .mapNotNull { it.year?.takeIf { y -> y in 1901..2100 } ?: extractYear(it.rawTitle) }
                .distinct()
            if (explicitYears.size <= 1) {
                movieBuckets[baseKey] = entriesInBucket
            } else {
                val primaryYear = explicitYears.first()
                for (entry in entriesInBucket) {
                    val entryYear = entry.year?.takeIf { it in 1901..2100 }
                        ?: extractYear(entry.rawTitle)
                        ?: primaryYear
                    movieBuckets.getOrPut("${baseKey}_$entryYear") { mutableListOf() }.add(entry)
                }
            }
        }

        val hasMovieAddedTimestamps = movieBuckets.values.any { group -> group.any { it.addedTimestampMs > 0L } }
        val sortedMovieBuckets = if (hasMovieAddedTimestamps) {
            movieBuckets.entries.sortedByDescending { (_, group) -> group.maxOfOrNull { it.addedTimestampMs } ?: 0L }
        } else {
            movieBuckets.entries.toList()
        }

        val movies = sortedMovieBuckets.mapIndexed { idx, (key, grouped) ->
            val primary = grouped.first()
            val cleanTitle = extractMovieBaseTitle(primary.rawTitle)
            val id = "${sourceId}_movie_${key.take(40)}_$idx"
            val variants = grouped.mapIndexed { vIdx, entry ->
                val quality = detectQuality(entry.rawTitle, entry.groupTitle)
                val hdrFormat = detectHdrFormat(entry.rawTitle, entry.groupTitle)
                val audioProfile = detectAudioProfile(entry.rawTitle, entry.groupTitle, entry.languageHint)
                val formatTag = detectFormatTag(entry.streamUrl, entry.explicitFormatTag)
                MediaVariant(
                    id = "${id}_v$vIdx",
                    quality = quality,
                    declaredQuality = quality,
                    audioLabel = audioProfile.label,
                    isDubbed = audioProfile.isDubbed,
                    audioType = audioProfile.type,
                    streamUrl = entry.streamUrl,
                    formatTag = formatTag,
                    hdrFormat = hdrFormat,
                    httpHeaders = entry.httpHeaders
                )
            }
                .sortedWith(
                    compareBy<MediaVariant> { qualityRank(it.effectiveQuality) }
                        .thenBy { audioOrderRank(it.effectiveAudioType) }
                )
                .distinctBy {
                    "${it.effectiveQuality.name}:${it.effectiveAudioType.name}:${it.audioLabel}:${it.hdrFormat.orEmpty()}:${it.streamUrl}"
                }

            val detectedYear = grouped.firstNotNullOfOrNull {
                it.year?.takeIf { y -> y in 1901..2100 } ?: extractYear(it.rawTitle)
            } ?: 0
            val detectedDuration = grouped.firstNotNullOfOrNull { it.durationMinutes?.takeIf { d -> d > 0 } } ?: 0
            val detectedMaturity = grouped.firstNotNullOfOrNull { it.maturityRating?.trim()?.takeIf(String::isNotBlank) }.orEmpty()
            val logo = grouped.firstNotNullOfOrNull { it.logoUrl?.takeIf(String::isNotBlank) }
            val backdrop = grouped.firstNotNullOfOrNull { it.backdropUrl?.takeIf(String::isNotBlank) } ?: logo
            val categories = grouped
                .map { normalizeCategory(it.groupTitle, fallback = "Filmes") }
                .distinct()
                .ifEmpty { listOf("Filmes") }
            val primaryGenre = categories.first()
            val rating = grouped.firstNotNullOfOrNull { it.rating?.takeIf(String::isNotBlank) }
            val versionLabels = variants.map { it.displayLabel }.filter { it.isNotBlank() }.distinct()
            val fallbackSynopsis = if (versionLabels.isNotEmpty()) {
                "$cleanTitle disponível em ${versionLabels.joinToString(", ")}."
            } else {
                "$cleanTitle • $primaryGenre."
            }

            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = primaryGenre,
                synopsis = grouped.firstNotNullOfOrNull { it.synopsis?.takeIf(String::isNotBlank) }
                    ?: fallbackSynopsis,
                year = detectedYear,
                durationMinutes = detectedDuration,
                maturityRating = detectedMaturity,
                genres = categories,
                mediaType = MediaType.MOVIE,
                posterUrl = logo,
                backdropUrl = backdrop,
                artPalette = paletteFor(cleanTitle),
                variants = variants,
                isRecentlyAdded = hasMovieAddedTimestamps && grouped.any { it.addedTimestampMs > 0L } && idx < 10,
                rating = rating
            )
        }

        val entrySeries = seriesBuckets.entries.mapIndexed { idx, (key, grouped) ->
            val primary = grouped.first().first
            val cleanTitle = extractSeriesBaseTitle(primary.rawTitle)
            val id = "${sourceId}_series_${key.take(40)}_$idx"
            val logo = grouped.firstNotNullOfOrNull { it.first.logoUrl?.takeIf(String::isNotBlank) }
            val backdrop = grouped.firstNotNullOfOrNull { it.first.backdropUrl?.takeIf(String::isNotBlank) } ?: logo
            val categories = grouped
                .map { normalizeCategory(it.first.groupTitle, fallback = "Séries") }
                .distinct()
                .ifEmpty { listOf("Séries") }

            val seasons = grouped
                .groupBy { it.second.first }
                .toSortedMap()
                .map { (seasonNumber, eps) ->
                    val episodes = eps
                        .sortedBy { it.second.second }
                        .distinctBy { it.second.second to it.first.streamUrl }
                        .mapIndexed { eIdx, (entry, pair) ->
                            val epNum = pair.second
                            val epQuality = detectQuality(entry.rawTitle, entry.groupTitle)
                            val epHdr = detectHdrFormat(entry.rawTitle, entry.groupTitle)
                            val epFormat = detectFormatTag(entry.streamUrl, entry.explicitFormatTag)
                            val epDuration = entry.durationMinutes?.takeIf { it > 0 } ?: 0
                            Episode(
                                id = "${id}_s${seasonNumber}e${epNum}_$eIdx",
                                seasonNumber = seasonNumber,
                                episodeNumber = epNum,
                                title = extractEpisodeTitle(entry.rawTitle, epNum),
                                synopsis = entry.synopsis?.takeIf { it.isNotBlank() }
                                    ?: "Temporada $seasonNumber, Episódio $epNum de $cleanTitle.",
                                durationMinutes = epDuration,
                                streamUrl = entry.streamUrl,
                                httpHeaders = entry.httpHeaders,
                                declaredQuality = epQuality,
                                hdrFormat = epHdr,
                                declaredFormatTag = epFormat
                            )
                        }
                    Season(
                        number = seasonNumber,
                        title = "Temporada $seasonNumber",
                        episodes = episodes
                    )
                }

            val seriesYear = grouped.firstNotNullOfOrNull {
                it.first.year?.takeIf { y -> y in 1901..2100 } ?: extractYear(it.first.rawTitle)
            } ?: 0
            val seriesDuration = seasons.asSequence()
                .flatMap { it.episodes.asSequence() }
                .mapNotNull { it.durationMinutes.takeIf { d -> d > 0 } }
                .firstOrNull() ?: 0
            val seriesMaturity = grouped.firstNotNullOfOrNull {
                it.first.maturityRating?.trim()?.takeIf(String::isNotBlank)
            }.orEmpty()

            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = "${seasons.size} Temporada(s)",
                synopsis = primary.synopsis?.takeIf { it.isNotBlank() }
                    ?: "$cleanTitle com ${seasons.size} temporada(s) organizadas por episódio.",
                year = seriesYear,
                durationMinutes = seriesDuration,
                maturityRating = seriesMaturity,
                genres = categories,
                mediaType = MediaType.SERIES,
                posterUrl = logo,
                backdropUrl = backdrop,
                artPalette = paletteFor(cleanTitle),
                seasons = seasons,
                isRecentlyAdded = false,
                rating = primary.rating
            )
        }

        val sortedXtreamSeries = if (xtreamSeriesHeaders.any { it.addedTimestampMs > 0L }) {
            xtreamSeriesHeaders.sortedByDescending { it.addedTimestampMs }
        } else {
            xtreamSeriesHeaders
        }

        val xtreamSeries = sortedXtreamSeries.map { header ->
            val cleanTitle = extractMovieBaseTitle(header.title)
            val normalizedCat = normalizeCategory(header.categoryName, fallback = "Séries")
            val genres = (header.genres.map { normalizeCategory(it, fallback = normalizedCat) } + normalizedCat)
                .filter { it.isNotBlank() }
                .distinct()
                .ifEmpty { listOf("Séries") }
            val id = "${sourceId}_xseries_${slugify(header.seriesId)}_${slugify(cleanTitle).take(24)}"
            val seriesYear = header.year?.takeIf { it in 1901..2100 }
                ?: extractYear(header.title)
                ?: 0
            val seriesDuration = header.durationMinutes?.takeIf { it > 0 }
                ?: header.seasons.asSequence()
                    .flatMap { it.episodes.asSequence() }
                    .mapNotNull { it.durationMinutes.takeIf { d -> d > 0 } }
                    .firstOrNull()
                ?: 0
            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = if (header.seasons.isNotEmpty()) "${header.seasons.size} Temporada(s)" else normalizedCat,
                synopsis = header.synopsis?.takeIf { it.isNotBlank() }
                    ?: "$cleanTitle • Série disponível na fonte Xtream.",
                year = seriesYear,
                durationMinutes = seriesDuration,
                maturityRating = header.maturityRating?.trim().orEmpty(),
                genres = genres,
                providerCategories = listOf(normalizedCat),
                mediaType = MediaType.SERIES,
                posterUrl = header.posterUrl,
                backdropUrl = header.backdropUrl ?: header.posterUrl,
                artPalette = paletteFor(cleanTitle),
                seasons = header.seasons,
                isRecentlyAdded = false,
                xtreamSeriesId = header.seriesId,
                rating = header.rating
            )
        }

        return movies + entrySeries + xtreamSeries + liveItems
    }

    fun inferMediaType(entry: RawCatalogEntry): MediaType {
        val urlLower = entry.streamUrl.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        // Explicit stream routes are stronger evidence than a provider's category label.
        when {
            urlLower.contains("/movie/") -> return MediaType.MOVIE
            urlLower.contains("/series/") -> return MediaType.SERIES
            urlLower.contains("/live/") -> return MediaType.LIVE_CHANNEL
        }
        val groupLower = entry.groupTitle.lowercase(Locale.ROOT)
        if (episodePattern.containsMatchIn(entry.rawTitle) ||
            groupLower.contains("serie") ||
            groupLower.contains("série")
        ) {
            return MediaType.SERIES
        }
        if (groupLower.contains("ao vivo") ||
            groupLower.contains("canais") ||
            groupLower.contains("canal") ||
            groupLower.contains("esportes") ||
            groupLower.contains("notícias") ||
            groupLower.contains("noticias") ||
            entry.epgChannelId != null
        ) {
            return MediaType.LIVE_CHANNEL
        }
        if (urlLower.contains(".mp4") ||
            urlLower.contains(".mkv") ||
            urlLower.contains(".avi") ||
            groupLower.contains("filme") ||
            groupLower.contains("movie") ||
            groupLower.contains("vod") ||
            groupLower.contains("cinema") ||
            groupLower.contains("lançamento") ||
            groupLower.contains("lancamento")
        ) {
            return MediaType.MOVIE
        }
        return MediaType.LIVE_CHANNEL
    }

    fun normalizeCategory(rawGroup: String, fallback: String): String {
        var cleaned = rawGroup.trim()
        if (cleaned.isEmpty()) return fallback
        // Strip repeated noisy prefixes like "VOD | FILMES | Ação"
        repeat(2) {
            cleaned = cleaned.replace(categoryPrefixRegex, "").trim()
        }
        cleaned = cleaned
            .replace(categoryQualitySuffixRegex, "")
            .replace(multiSpaceRegex, " ")
            .trim()
            .replace(leadingSeparatorCleanupRegex, "")
            .replace(separatorCleanupRegex, "")
            .trim()
        return com.cinelume.iptv.domain.model.CatalogLabels.category(cleaned.ifBlank { fallback })
    }

    fun detectQuality(rawTitle: String, groupTitle: String = ""): VideoQuality {
        detectQualityFromText(rawTitle).takeIf { it != VideoQuality.UNKNOWN }?.let { return it }
        if (groupTitle.isNotBlank()) {
            detectQualityFromText(groupTitle).takeIf { it != VideoQuality.UNKNOWN }?.let { return it }
        }
        return VideoQuality.UNKNOWN
    }

    private fun detectQualityFromText(text: String): VideoQuality = when {
        uhd4kRegex.containsMatchIn(text) -> VideoQuality.UHD_4K
        fullHdRegex.containsMatchIn(text) -> VideoQuality.FULL_HD
        hdRegex.containsMatchIn(text) -> VideoQuality.HD
        sdRegex.containsMatchIn(text) -> VideoQuality.SD
        else -> VideoQuality.UNKNOWN
    }

    fun detectHdrFormat(rawTitle: String, groupTitle: String = ""): String? {
        val combined = if (groupTitle.isBlank()) rawTitle else "$rawTitle $groupTitle"
        return when {
            dolbyVisionRegex.containsMatchIn(combined) -> "Dolby Vision"
            hdr10PlusRegex.containsMatchIn(combined) -> "HDR10+"
            hdr10Regex.containsMatchIn(combined) -> "HDR10"
            hlgRegex.containsMatchIn(combined) -> "HLG"
            hdrRegex.containsMatchIn(combined) -> "HDR"
            else -> null
        }
    }

    private data class AudioProfile(
        val label: String,
        val isDubbed: Boolean,
        val type: AudioType
    )

    private fun detectAudioProfile(
        rawTitle: String,
        groupTitle: String,
        languageHint: String?
    ): AudioProfile {
        fun marker(text: String): AudioProfile? = when {
            dualAudioRegex.containsMatchIn(text) -> AudioProfile("Dual Áudio", true, AudioType.DUAL)
            nacionalAudioRegex.containsMatchIn(text) -> AudioProfile("Nacional PT-BR", true, AudioType.DUBBED)
            subtitledAudioRegex.containsMatchIn(text) && !dubbedAudioRegex.containsMatchIn(text) ->
                AudioProfile("Legendado", false, AudioType.SUBTITLED)
            dubbedAudioRegex.containsMatchIn(text) -> AudioProfile("Dublado PT-BR", true, AudioType.DUBBED)
            else -> null
        }
        marker(rawTitle)?.let { return it }
        marker(languageHint.orEmpty())?.let { return it }
        if (!languageHint.isNullOrBlank()) {
            val hint = languageHint.trim()
            val isPt = hint.lowercase(Locale.ROOT) in setOf("pt", "pt-br", "por")
            return AudioProfile(hint.uppercase(Locale.ROOT), isPt, AudioType.ORIGINAL)
        }
        return marker(groupTitle) ?: AudioProfile("", false, AudioType.UNKNOWN)
    }

    fun detectIsDubbed(rawTitle: String, groupTitle: String = ""): Boolean =
        detectAudioProfile(rawTitle, groupTitle, null).isDubbed

    fun extractMovieBaseTitle(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(shortLanguageTag, " ")
            .replace(fullHdTitleTag, " ")
            .replace(tagStripRegex, " ")
            .replace(emptyParentheses, " ")
            .replace(yearPattern, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
            .replace(leadingSeparatorCleanupRegex, "")
            .replace(separatorCleanupRegex, "")
            .trim()
        return cleaned.ifBlank { rawTitle.trim() }
    }

    fun extractSeriesBaseTitle(rawTitle: String): String {
        val match = episodePattern.find(rawTitle)
        val beforeEpisode = if (match != null && match.range.first > 0) {
            rawTitle.substring(0, match.range.first)
        } else {
            rawTitle
        }
        return extractMovieBaseTitle(beforeEpisode).ifBlank { rawTitle.trim() }
    }

    private fun extractEpisodeTitle(rawTitle: String, epNum: Int): String {
        val match = episodePattern.find(rawTitle)
        if (match != null && match.range.last + 1 < rawTitle.length) {
            val tail = rawTitle.substring(match.range.last + 1)
                .trim(' ', '-', '–', ':', '|')
            if (tail.isNotBlank()) return tail
        }
        return "Episódio $epNum"
    }

    private fun cleanChannelTitle(rawTitle: String): String =
        rawTitle.replace(multiSpaceRegex, " ").trim()

    fun extractYear(rawTitle: String): Int? =
        yearPattern.find(rawTitle)?.let { match ->
            (match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value)?.toIntOrNull()
        }

    private fun qualityRank(quality: VideoQuality): Int = when (quality) {
        VideoQuality.UHD_4K -> 0
        VideoQuality.FULL_HD -> 1
        VideoQuality.HD -> 2
        VideoQuality.SD -> 3
        VideoQuality.UNKNOWN -> 4
    }

    private fun audioOrderRank(type: AudioType): Int = when (type) {
        AudioType.DUAL -> 0
        AudioType.DUBBED -> 1
        AudioType.SUBTITLED -> 2
        AudioType.ORIGINAL -> 3
        AudioType.UNKNOWN -> 4
    }

    internal fun detectFormatTag(url: String, explicitFormatTag: String? = null): String {
        explicitFormatTag?.trim()?.takeIf { it.isNotBlank() }?.let { return it.uppercase(Locale.ROOT) }
        val cleanPath = url.substringBefore('|').substringBefore('?').lowercase(Locale.ROOT)
        return when {
            cleanPath.endsWith(".m3u8") || cleanPath.contains("/hls") -> "HLS"
            cleanPath.endsWith(".mpd") -> "DASH"
            cleanPath.endsWith(".ts") -> "MPEG-TS"
            cleanPath.endsWith(".mkv") -> "MKV"
            cleanPath.endsWith(".mp4") -> "MP4"
            cleanPath.endsWith(".avi") -> "AVI"
            else -> ""
        }
    }

    fun normalizeKey(title: String): String {
        val normalized = Normalizer.normalize(title, Normalizer.Form.NFD)
        return normalized
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .lowercase(Locale.ROOT)
            .replace("[^a-z0-9]+".toRegex(), "_")
            .trim('_')
            .ifBlank { "item" }
    }

    private fun slugify(value: String): String = normalizeKey(value).take(32)

    private fun paletteFor(seedText: String): ArtPalette =
        palettePool[Math.floorMod(seedText.hashCode(), palettePool.size)]
}
