package com.cinelume.iptv.data.remote

import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.domain.model.ArtPalette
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
    val languageHint: String? = null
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
    val seasons: List<Season> = emptyList()
)

/**
 * Normalizes categories, collapses equivalent movie versions (4K/FHD/HD, Dublado/Legendado)
 * into a single poster with selectable variants, and organizes series into Seasons & Episodes.
 */
object CatalogGrouper {

    private val episodePattern = Regex(
        pattern = "(?i)(?:\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b|\\bT(\\d{1,2})\\s*E(\\d{1,3})\\b|\\b(\\d{1,2})x(\\d{1,3})\\b)"
    )
    private val yearPattern = Regex("\\((19\\d{2}|20\\d{2})\\)|\\[(19\\d{2}|20\\d{2})\\]|\\b(19\\d{2}|20\\d{2})\\b")
    private val explicitYearPattern = Regex("""[\[(](19\d{2}|20\d{2})[\])]""")
    private val shortLanguageTag = Regex("""(?i)\(\s*[LD]\s*\)""")
    private val fullHdTitleTag = Regex("""(?i)\bFULL[ _-]*HD\b""")
    private val emptyParentheses = Regex("""\(\s*\)""")
    private val tagStripRegex = Regex(
        pattern = "(?i)(?:\\[[^\\]]*\\]|\\((?:4K|UHD|FHD|HD|SD|DUB|DUBLADO|LEG|LEGENDADO|DUAL|PT-BR|HDR|H265|H\\.265|HEVC|X265|X264|WEB-DL|BLURAY|1080P|2160P|720P|480P|NAC|NACIONAL|SUB)[^)]*\\)|\\b(?:4K|UHD|2160P|FULL\\s*HD|FHD|1080P|720P|480P|HD|SD|HDR10|HDR|DOLBY\\s*VISION|HEVC|H265|H\\.265|X265|X264|WEB-DL|BLURAY|DUBLADO|DUB|LEGENDADO|LEG|SUB|DUAL\\s*AUDIO|DUAL\\s*ÁUDIO|DUAL|PT-BR|PORTUGUES|PORTUGUÊS|NACIONAL|NAC)\\b)"
    )
    private val categoryPrefixRegex = Regex(
        pattern = "(?i)^(?:VOD|FILMES?|SERIES?|SÉRIES?|CANAIS?|LIVE|TV|BR|PT|EN|LAT|4K|FHD|HD|UHD)\\s*[|\\-–—:>•]+\\s*"
    )
    private val categoryQualitySuffixRegex = Regex(
        pattern = "(?i)\\s*(?:\\[[^\\]]*\\]|\\b(?:4K|UHD|FHD|FULL\\s*HD|HD|SD|HEVC|H265)\\b)\\s*$"
    )
    private val separatorCleanupRegex = Regex("[|\\-–—_/:]+$")
    private val leadingSeparatorCleanupRegex = Regex("^[|\\-–—_/:]+")
    private val multiSpaceRegex = Regex("\\s+")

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
        val movieBuckets = linkedMapOf<String, MutableList<RawCatalogEntry>>()
        val seriesBuckets = linkedMapOf<String, MutableList<Pair<RawCatalogEntry, Pair<Int, Int>>>>()

        var liveCounter = 1
        for (entry in entries) {
            val type = entry.explicitType ?: inferMediaType(entry)
            when (type) {
                MediaType.LIVE_CHANNEL -> {
                    val chNum = entry.channelNumber ?: liveCounter++
                    val quality = detectQuality(entry.rawTitle)
                    val formatTag = detectFormatTag(entry.streamUrl, defaultTag = "STREAM")
                    val normalizedCategory = normalizeCategory(entry.groupTitle, fallback = "TV ao Vivo")
                    val id = "${sourceId}_live_${slugify(entry.epgChannelId ?: entry.rawTitle)}_$chNum"
                    liveItems += MediaItem(
                        id = id,
                        title = cleanChannelTitle(entry.rawTitle),
                        tagline = normalizedCategory,
                        synopsis = entry.synopsis?.takeIf { it.isNotBlank() }
                            ?: "Transmissão ao vivo ($normalizedCategory).",
                        year = entry.year ?: 2026,
                        durationMinutes = 60,
                        maturityRating = inferMaturityRating(normalizedCategory),
                        genres = listOf(normalizedCategory),
                        mediaType = MediaType.LIVE_CHANNEL,
                        posterUrl = entry.logoUrl,
                        backdropUrl = entry.backdropUrl ?: entry.logoUrl,
                        artPalette = paletteFor(entry.rawTitle),
                        variants = listOf(
                            MediaVariant(
                                id = "${id}_default",
                                quality = quality,
                                audioLabel = "Ao Vivo • $formatTag",
                                isDubbed = true,
                                streamUrl = entry.streamUrl,
                                formatTag = formatTag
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
                    movieBuckets.getOrPut(key) { mutableListOf() }.add(entry)
                }
            }
        }

        val hasMovieAddedTimestamps = movieBuckets.values.any { group -> group.any { it.addedTimestampMs > 0L } }
        val sortedMovieBuckets = if (hasMovieAddedTimestamps) {
            movieBuckets.entries.sortedByDescending { (_, group) -> group.maxOfOrNull { it.addedTimestampMs } ?: 0L }
        } else {
            movieBuckets.entries.toList()
        }

        // Preserve the position/key of ordinary groups. Only split titles with conflicting
        // explicit release years, so remakes do not become alternate playback URLs.
        val extraYearBuckets = mutableListOf<Pair<String, List<RawCatalogEntry>>>()
        val primaryBuckets = sortedMovieBuckets.map { (key, entries) ->
            fun knownYear(entry: RawCatalogEntry): Int? = entry.year?.takeIf { it in 1900..2099 }
                ?: explicitYearPattern.find(entry.rawTitle)?.groupValues?.get(1)?.toIntOrNull()
            val years = entries.mapNotNull(::knownYear).distinct()
            if (years.size <= 1) key to entries
            else {
                val byYear = entries.groupBy(::knownYear).entries.toList()
                byYear.drop(1).forEach { (year, group) -> extraYearBuckets += "${key}_year_${year ?: "unknown"}" to group }
                key to byYear.first().value
            }
        }
        val movies = (primaryBuckets + extraYearBuckets).mapIndexed { idx, (key, grouped) ->
            val primary = grouped.first()
            val cleanTitle = extractMovieBaseTitle(primary.rawTitle)
            val id = "${sourceId}_movie_${key.take(40)}_$idx"
            val variants = grouped.mapIndexed { vIdx, entry ->
                val quality = qualityMarker(entry.rawTitle) ?: detectQuality(entry.groupTitle)
                val audioProfile = detectAudioProfile(entry.rawTitle, entry.groupTitle, entry.languageHint)
                MediaVariant(
                    id = "${id}_v$vIdx",
                    quality = quality,
                    audioLabel = audioProfile.label,
                    isDubbed = audioProfile.isDubbed,
                    streamUrl = entry.streamUrl,
                    formatTag = detectFormatTag(entry.streamUrl, defaultTag = "MP4")
                )
            }
                .sortedWith(compareBy<MediaVariant> { qualityRank(it.quality) }.thenBy { if (it.isDubbed) 0 else 1 })
                .distinctBy { "${it.quality.name}:${it.isDubbed}:${it.audioLabel}:${it.streamUrl}" }

            val detectedYear = grouped.firstNotNullOfOrNull { it.year ?: extractYear(it.rawTitle) } ?: 2025
            val logo = grouped.firstNotNullOfOrNull { it.logoUrl?.takeIf(String::isNotBlank) }
            val backdrop = grouped.firstNotNullOfOrNull { it.backdropUrl?.takeIf(String::isNotBlank) } ?: logo
            val categories = grouped
                .map { normalizeCategory(it.groupTitle, fallback = "Filmes") }
                .distinct()
                .ifEmpty { listOf("Filmes") }
            val primaryGenre = categories.first()
            val rating = grouped.firstNotNullOfOrNull { it.rating?.takeIf(String::isNotBlank) }

            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = primaryGenre,
                synopsis = grouped.firstNotNullOfOrNull { it.synopsis?.takeIf(String::isNotBlank) }
                    ?: "$cleanTitle disponível em ${variants.joinToString(", ") { it.displayLabel }}.",
                year = detectedYear,
                durationMinutes = 110,
                maturityRating = inferMaturityRating(primaryGenre),
                genres = categories,
                mediaType = MediaType.MOVIE,
                posterUrl = logo,
                backdropUrl = backdrop,
                artPalette = paletteFor(cleanTitle),
                variants = variants,
                isRecentlyAdded = idx < 10,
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
                            Episode(
                                id = "${id}_s${seasonNumber}e${epNum}_$eIdx",
                                seasonNumber = seasonNumber,
                                episodeNumber = epNum,
                                title = extractEpisodeTitle(entry.rawTitle, epNum),
                                synopsis = entry.synopsis?.takeIf { it.isNotBlank() }
                                    ?: "Temporada $seasonNumber, Episódio $epNum de $cleanTitle.",
                                durationMinutes = 45,
                                streamUrl = entry.streamUrl
                            )
                        }
                    Season(
                        number = seasonNumber,
                        title = "Temporada $seasonNumber",
                        episodes = episodes
                    )
                }

            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = "${seasons.size} Temporada(s)",
                synopsis = primary.synopsis?.takeIf { it.isNotBlank() }
                    ?: "$cleanTitle com ${seasons.size} temporada(s) organizadas por episódio.",
                year = primary.year ?: extractYear(primary.rawTitle) ?: 2025,
                durationMinutes = 45,
                maturityRating = inferMaturityRating(categories.first()),
                genres = categories,
                mediaType = MediaType.SERIES,
                posterUrl = logo,
                backdropUrl = backdrop,
                artPalette = paletteFor(cleanTitle),
                seasons = seasons,
                isRecentlyAdded = idx < 8,
                rating = primary.rating
            )
        }

        val sortedXtreamSeries = if (xtreamSeriesHeaders.any { it.addedTimestampMs > 0L }) {
            xtreamSeriesHeaders.sortedByDescending { it.addedTimestampMs }
        } else {
            xtreamSeriesHeaders
        }

        val xtreamSeries = sortedXtreamSeries.mapIndexed { idx, header ->
            val cleanTitle = extractMovieBaseTitle(header.title)
            val normalizedCat = normalizeCategory(header.categoryName, fallback = "Séries")
            val genres = (header.genres.map { normalizeCategory(it, fallback = normalizedCat) } + normalizedCat)
                .filter { it.isNotBlank() }
                .distinct()
                .ifEmpty { listOf("Séries") }
            val id = "${sourceId}_xseries_${slugify(header.seriesId)}_${slugify(cleanTitle).take(24)}"
            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = if (header.seasons.isNotEmpty()) "${header.seasons.size} Temporada(s)" else normalizedCat,
                synopsis = header.synopsis?.takeIf { it.isNotBlank() }
                    ?: "$cleanTitle • Série disponível na fonte Xtream.",
                year = header.year ?: extractYear(header.title) ?: 2025,
                durationMinutes = 45,
                maturityRating = inferMaturityRating(genres.first()),
                genres = genres,
                mediaType = MediaType.SERIES,
                posterUrl = header.posterUrl,
                backdropUrl = header.backdropUrl ?: header.posterUrl,
                artPalette = paletteFor(cleanTitle),
                seasons = header.seasons,
                isRecentlyAdded = idx < 8,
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

    private val uhdMarker = Regex("""(?i)(?<![\p{L}\p{N}])(?:4K|UHD|2160P?)(?![\p{L}\p{N}])""")
    private val fullHdMarker = Regex("""(?i)(?<![\p{L}\p{N}])(?:FHD|FULL[ _-]*HD|1080P?)(?![\p{L}\p{N}])""")
    private val hdMarker = Regex("""(?i)(?<![\p{L}\p{N}])(?:HD|720P?|SD|480P?)(?![\p{L}\p{N}])""")
    private fun qualityMarker(raw: String): VideoQuality? = when {
        uhdMarker.containsMatchIn(raw) -> VideoQuality.UHD_4K
        fullHdMarker.containsMatchIn(raw) -> VideoQuality.FULL_HD
        hdMarker.containsMatchIn(raw) -> VideoQuality.HD
        else -> null
    }
    fun detectQuality(rawTitle: String): VideoQuality = qualityMarker(rawTitle) ?: VideoQuality.HD

    private data class AudioProfile(val label: String, val isDubbed: Boolean)
    private val dualMarker = Regex("""(?i)\bDUAL(?:[ _-]*[AÁ]UDIO)?\b""")
    private val nationalMarker = Regex("""(?i)\b(?:NACIONAL|NAC)\b""")
    private val subtitledMarker = Regex("""(?i)\b(?:LEGENDADO|LEG|SUB|SUBTITLED)\b|\[\s*L\s*]|\(\s*L\s*\)""")
    private val dubbedMarker = Regex("""(?i)\b(?:DUBLADO|DUB|DUBBED)\b|\[\s*D\s*]|\(\s*D\s*\)""")
    private fun audioMarker(raw: String): AudioProfile? = when {
        dualMarker.containsMatchIn(raw) -> AudioProfile("Dual Áudio", true)
        nationalMarker.containsMatchIn(raw) -> AudioProfile("Nacional PT-BR", true)
        subtitledMarker.containsMatchIn(raw) && !dubbedMarker.containsMatchIn(raw) -> AudioProfile("Legendado", false)
        dubbedMarker.containsMatchIn(raw) -> AudioProfile("Dublado PT-BR", true)
        else -> null
    }
    private fun detectAudioProfile(rawTitle: String, groupTitle: String, languageHint: String?): AudioProfile =
        audioMarker(rawTitle) ?: audioMarker(languageHint.orEmpty()) ?: audioMarker(groupTitle)
        ?: AudioProfile("Dublado PT-BR", true)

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

    private fun inferMaturityRating(category: String): String {
        val lower = category.lowercase(Locale.ROOT)
        return when {
            lower.contains("infantil") || lower.contains("kids") || lower.contains("anima") -> "L"
            lower.contains("terror") || lower.contains("adult") || lower.contains("suspense") -> "16+"
            else -> "12+"
        }
    }

    private fun qualityRank(quality: VideoQuality): Int = when (quality) {
        VideoQuality.UHD_4K -> 0
        VideoQuality.FULL_HD -> 1
        VideoQuality.HD -> 2
    }

    private fun detectFormatTag(url: String, defaultTag: String = "MP4"): String {
        val cleanPath = url.substringBefore('?').lowercase(Locale.ROOT)
        return when {
            cleanPath.endsWith(".m3u8") || cleanPath.contains("/hls") -> "HLS"
            cleanPath.endsWith(".mpd") -> "DASH"
            cleanPath.endsWith(".ts") -> "MPEG-TS"
            cleanPath.endsWith(".mkv") -> "MKV"
            cleanPath.endsWith(".mp4") -> "MP4"
            else -> defaultTag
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
