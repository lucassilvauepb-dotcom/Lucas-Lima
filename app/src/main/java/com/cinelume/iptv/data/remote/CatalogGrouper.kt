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
import kotlin.math.abs

data class RawCatalogEntry(
    val rawTitle: String,
    val groupTitle: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val epgChannelId: String? = null,
    val channelNumber: Int? = null,
    val explicitType: MediaType? = null,
    val year: Int? = null,
    val synopsis: String? = null
)

/**
 * Normalizes and groups equivalent versions of the same movie into a single poster
 * with selectable Quality/Audio variants, and groups series episodes into Seasons.
 */
object CatalogGrouper {

    private val episodePattern = Regex(
        pattern = "(?i)(?:\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b|\\bT(\\d{1,2})\\s*E(\\d{1,3})\\b|\\b(\\d{1,2})x(\\d{1,3})\\b)"
    )
    private val yearPattern = Regex("\\((19\\d{2}|20\\d{2})\\)|\\b(19\\d{2}|20\\d{2})\\b")
    private val tagStripRegex = Regex(
        pattern = "(?i)(?:\\[[^\\]]*\\]|\\((?:4K|UHD|FHD|HD|SD|DUB|DUBLADO|LEG|LEGENDADO|DUAL|PT-BR|HDR|H265|HEVC|1080P|2160P|720P)[^)]*\\)|\\b(?:4K|UHD|2160P|FULL\\s*HD|FHD|1080P|720P|HD|SD|HDR10|HDR|HEVC|H265|DUBLADO|DUB|LEGENDADO|LEG|SUB|DUAL\\s*AUDIO|DUAL|PT-BR|PORTUGUES)\\b)"
    )
    private val separatorCleanupRegex = Regex("[|\\-–—_/]+$")
    private val multiSpaceRegex = Regex("\\s+")

    private val palettePool = listOf(
        ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
        ArtPalette(Color(0xFF1D1A2B), Color(0xFF0A0D16), Color(0xFFFFB74D), 2),
        ArtPalette(Color(0xFF07293B), Color(0xFF04101A), Color(0xFF2DD4BF), 3),
        ArtPalette(Color(0xFF1A2A44), Color(0xFF09111E), Color(0xFF38BDF8), 4),
        ArtPalette(Color(0xFF2B1C3D), Color(0xFF0C0A16), Color(0xFFA78BFA), 5),
        ArtPalette(Color(0xFF0E2F34), Color(0xFF071317), Color(0xFFF5A623), 6)
    )

    fun groupEntries(sourceId: String, entries: List<RawCatalogEntry>): List<MediaItem> {
        if (entries.isEmpty()) return emptyList()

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
                    val formatTag = if (entry.streamUrl.contains(".m3u8", ignoreCase = true)) "HLS" else "STREAM"
                    val id = "${sourceId}_live_${slugify(entry.epgChannelId ?: entry.rawTitle)}_$chNum"
                    liveItems += MediaItem(
                        id = id,
                        title = cleanChannelTitle(entry.rawTitle),
                        tagline = entry.groupTitle.ifBlank { "TV ao Vivo" },
                        synopsis = entry.synopsis?.takeIf { it.isNotBlank() }
                            ?: "Transmissão ao vivo (${entry.groupTitle.ifBlank { "Canal IPTV" }}).",
                        year = entry.year ?: 2026,
                        durationMinutes = 60,
                        maturityRating = "L",
                        genres = listOf(entry.groupTitle.ifBlank { "TV ao Vivo" }),
                        mediaType = MediaType.LIVE_CHANNEL,
                        posterUrl = entry.logoUrl,
                        backdropUrl = entry.logoUrl,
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

        val movies = movieBuckets.entries.mapIndexed { idx, (key, grouped) ->
            val primary = grouped.first()
            val cleanTitle = extractMovieBaseTitle(primary.rawTitle)
            val id = "${sourceId}_movie_${key.take(40)}_$idx"
            val variants = grouped.mapIndexed { vIdx, entry ->
                val quality = detectQuality(entry.rawTitle)
                val isDubbed = detectIsDubbed(entry.rawTitle, entry.groupTitle)
                val audioLabel = if (isDubbed) "Dublado PT-BR" else "Legendado"
                MediaVariant(
                    id = "${id}_v$vIdx",
                    quality = quality,
                    audioLabel = audioLabel,
                    isDubbed = isDubbed,
                    streamUrl = entry.streamUrl,
                    formatTag = detectFormatTag(entry.streamUrl)
                )
            }.sortedBy { qualityRank(it.quality) }
                .distinctBy { "${it.quality.name}:${it.isDubbed}:${it.streamUrl}" }

            val detectedYear = grouped.firstNotNullOfOrNull { it.year ?: extractYear(it.rawTitle) } ?: 2025
            val logo = grouped.firstNotNullOfOrNull { it.logoUrl?.takeIf(String::isNotBlank) }
            val genre = primary.groupTitle.ifBlank { "Filmes" }

            MediaItem(
                id = id,
                title = cleanTitle,
                tagline = genre,
                synopsis = primary.synopsis?.takeIf { it.isNotBlank() }
                    ?: "$cleanTitle disponível em ${variants.joinToString(", ") { it.displayLabel }}.",
                year = detectedYear,
                durationMinutes = 110,
                maturityRating = "12+",
                genres = listOf(genre),
                mediaType = MediaType.MOVIE,
                posterUrl = logo,
                backdropUrl = logo,
                artPalette = paletteFor(cleanTitle),
                variants = variants,
                isRecentlyAdded = idx < 8
            )
        }

        val series = seriesBuckets.entries.mapIndexed { idx, (key, grouped) ->
            val primary = grouped.first().first
            val cleanTitle = extractSeriesBaseTitle(primary.rawTitle)
            val id = "${sourceId}_series_${key.take(40)}_$idx"
            val logo = grouped.firstNotNullOfOrNull { it.first.logoUrl?.takeIf(String::isNotBlank) }
            val genre = primary.groupTitle.ifBlank { "Séries" }

            val seasons = grouped
                .groupBy { it.second.first }
                .toSortedMap()
                .map { (seasonNumber, eps) ->
                    val episodes = eps
                        .sortedBy { it.second.second }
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
                year = primary.year ?: 2025,
                durationMinutes = 45,
                maturityRating = "14+",
                genres = listOf(genre),
                mediaType = MediaType.SERIES,
                posterUrl = logo,
                backdropUrl = logo,
                artPalette = paletteFor(cleanTitle),
                seasons = seasons,
                isRecentlyAdded = idx < 6
            )
        }

        return movies + series + liveItems
    }

    fun inferMediaType(entry: RawCatalogEntry): MediaType {
        val urlLower = entry.streamUrl.lowercase(Locale.ROOT)
        val groupLower = entry.groupTitle.lowercase(Locale.ROOT)
        if (episodePattern.containsMatchIn(entry.rawTitle) ||
            urlLower.contains("/series/") ||
            groupLower.contains("serie") ||
            groupLower.contains("série")
        ) {
            return MediaType.SERIES
        }
        if (urlLower.contains("/movie/") ||
            urlLower.endsWith(".mp4") ||
            urlLower.endsWith(".mkv") ||
            urlLower.endsWith(".avi") ||
            groupLower.contains("filme") ||
            groupLower.contains("movie") ||
            groupLower.contains("vod") ||
            groupLower.contains("cinema")
        ) {
            return MediaType.MOVIE
        }
        return MediaType.LIVE_CHANNEL
    }

    fun detectQuality(rawTitle: String): VideoQuality {
        val upper = rawTitle.uppercase(Locale.ROOT)
        return when {
            upper.contains("4K") || upper.contains("UHD") || upper.contains("2160") -> VideoQuality.UHD_4K
            upper.contains("FHD") || upper.contains("FULL HD") || upper.contains("1080") -> VideoQuality.FULL_HD
            else -> VideoQuality.HD
        }
    }

    fun detectIsDubbed(rawTitle: String, groupTitle: String = ""): Boolean {
        val combined = "$rawTitle $groupTitle".uppercase(Locale.ROOT)
        if (combined.contains("LEG") || combined.contains("LEGENDADO") || combined.contains("SUB")) {
            if (!combined.contains("DUB") && !combined.contains("DUAL")) {
                return false
            }
        }
        return true
    }

    fun extractMovieBaseTitle(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(tagStripRegex, " ")
            .replace(yearPattern, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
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

    private fun extractYear(rawTitle: String): Int? =
        yearPattern.find(rawTitle)?.let { match ->
            (match.groups[1]?.value ?: match.groups[2]?.value)?.toIntOrNull()
        }

    private fun qualityRank(quality: VideoQuality): Int = when (quality) {
        VideoQuality.UHD_4K -> 0
        VideoQuality.FULL_HD -> 1
        VideoQuality.HD -> 2
    }

    private fun detectFormatTag(url: String): String = when {
        url.contains(".m3u8", ignoreCase = true) -> "HLS"
        url.contains(".mkv", ignoreCase = true) -> "MKV"
        else -> "MP4"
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
        palettePool[abs(seedText.hashCode()) % palettePool.size]
}
