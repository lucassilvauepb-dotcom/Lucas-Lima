package com.cinelume.iptv.data.tmdb

import com.cinelume.iptv.domain.model.MediaType
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class NormalizedMediaQuery(
    val originalTitle: String,
    val cleanTitle: String,
    val fallbackAsciiTitle: String,
    val year: Int?,
    val mediaType: MediaType,
    val embeddedTmdbId: Int? = null,
    val embeddedImdbId: String? = null,
    val cacheKey: String
)

data class TmdbSearchCandidate(
    val tmdbId: Int,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String,
    val year: Int?,
    val popularity: Double,
    val voteCount: Int,
    val overview: String
)

/**
 * Normalizes noisy IPTV playlist titles (4K, UHD, FHD, HD, SD, Dublado, Legendado, [L],
 * HDR, Dolby Vision, country prefixes, special characters, duplicate fragments) into clean
 * TMDB search queries and disambiguates candidates without altering the original IPTV title.
 */
object TitleNormalizer {

    private val embeddedTmdbRegex = Regex("""(?i)(?:\[|\(|\b)tmdb[:\-_\s]*(\d{2,9})(?:\]|\)|\b)""")
    private val embeddedImdbRegex = Regex("""(?i)\b(tt\d{6,9})\b""")

    private val countryPrefixRegex = Regex(
        """^(?:\[\s*[A-Z]{2,3}\s*\]|\(\s*[A-Z]{2,3}\s*\)|(?:BR|PT|US|UK|ES|FR|IT|DE|JP|KR|LAT|VOD|FILMES?|SERIES?|SÉRIES?|4K|UHD|FHD|HD)\s*[|:\-–—/]\s*)+""",
        RegexOption.IGNORE_CASE
    )

    private val parentheticalYearRegex = Regex("""[\[(]\s*(19\d{2}|20[0-3]\d)\s*[\])]""")
    private val trailingYearRegex = Regex("""(?:^|\s)(19\d{2}|20[0-3]\d)\s*$""")

    private val bracketTagRegex = Regex(
        """[\[(]\s*(?:L|D|LEG|DUB|4K|UHD|FHD|HD|SD|HDR\d*\+?|DV|DOLBY\s*VISION|HEVC|H\.?265|H\.?264|X\.?265|X\.?264|10BIT|DUAL|MULTI|NACIONAL|DUBLADO|LEGENDADO|CAM|TS|WEB-?DL|WEBRIP|BLURAY|BDRIP|BRRIP)\s*[\])]""",
        RegexOption.IGNORE_CASE
    )

    private val noiseTokenRegex = Regex(
        """(?i)(?:^|[\s\-–—|/._])(?:4K|UHD|2160P|FHD|1080P|HD|720P|SD|480P|DUBLADO|LEGENDADO|DUAL\s*[ÁA]UDIO|DUAL|MULTI[\-\s]?[ÁA]UDIO|NACIONAL|HDR10\+?|HDR|DOLBY\s*VISION|DOVI|HEVC|H\.?265|H\.?264|X\.?265|X\.?264|10BIT|WEB[\-\s]?DL|WEBRIP|BLURAY|BDRIP|BRRIP|IMAX|REMASTERED|EXTENDED|DIRECTORS?\s*CUT|\[L\]|\(L\)|\[D\]|\(D\)|DUB|LEG)(?=$|[\s\-–—|/._])"""
    )

    private val seasonEpisodeMarkerRegex = Regex(
        """(?i)(?:^|\s)(?:S\d{1,2}(?:\s*E\d{1,3})?|T\d{1,2}(?:\s*E\d{1,3})?|\d{1,2}[ªa]?\s*(?:TEMPORADA|SEASON)|TEMP\.?\s*\d{1,2}|EP\.?\s*\d{1,3})(?:\s|$)"""
    )

    private val multiSeparatorRegex = Regex("""[\s•|_~]+""")
    private val edgePunctuationRegex = Regex("""^[\s\-–—:;/|.,•]+|[\s\-–—:;/|.,•]+$""")
    private val repeatedSpaceRegex = Regex("""\s{2,}""")

    fun normalize(
        rawTitle: String,
        mediaType: MediaType,
        fallbackYear: Int? = null
    ): NormalizedMediaQuery {
        var working = rawTitle.trim()

        val tmdbId = embeddedTmdbRegex.find(working)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val imdbId = embeddedImdbRegex.find(working)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)

        working = working
            .replace(embeddedTmdbRegex, " ")
            .replace(embeddedImdbRegex, " ")

        // Strip leading country/bucket prefixes such as "BR | ", "PT - ", "[BR]"
        working = working.replace(countryPrefixRegex, "")

        // Extract year before removing tokens
        var extractedYear: Int? = null
        val parenYearMatches = parentheticalYearRegex.findAll(working).toList()
        if (parenYearMatches.isNotEmpty()) {
            extractedYear = parenYearMatches.last().groupValues[1].toIntOrNull()
            working = working.replace(parentheticalYearRegex, " ")
        }

        // Remove explicit [L], (L), [4K], [Dublado], etc.
        working = working.replace(bracketTagRegex, " ")

        // For series, remove S01 / S01E02 / Temporada X tags from series lookup query
        if (mediaType == MediaType.SERIES) {
            working = working.replace(seasonEpisodeMarkerRegex, " ")
        }

        // Remove noise quality/audio/codec tokens iteratively until clean
        var prev: String
        do {
            prev = working
            working = working.replace(noiseTokenRegex, " ")
        } while (working != prev)

        // Check trailing bare year if none found inside brackets/parens (only when title has words before it)
        if (extractedYear == null) {
            val trimmedBeforeYear = working.trim()
            val trailingMatch = trailingYearRegex.find(trimmedBeforeYear)
            if (trailingMatch != null) {
                val prefix = trimmedBeforeYear.substring(0, trailingMatch.range.first).trim()
                if (prefix.length >= 2 && prefix.any { it.isLetter() }) {
                    extractedYear = trailingMatch.groupValues[1].toIntOrNull()
                    working = prefix
                }
            }
        }

        // Handle duplicated mirrored halves like "Duna / Duna" or "Matrix | Matrix"
        working = deduplicateHalves(working)

        // Normalize separators while keeping meaningful punctuation like ":" and "'"
        working = working
            .replace(multiSeparatorRegex, " ")
            .replace(Regex("""\s*[-–—]{2,}\s*"""), " ")
            .replace(edgePunctuationRegex, "")
            .replace(repeatedSpaceRegex, " ")
            .trim()

        // Collapse adjacent duplicate words (e.g. "Matrix Matrix")
        working = deduplicateAdjacentTokens(working)

        // Last-resort fallback if an aggressive title consisted mostly of noise tags
        val finalClean = working.ifBlank {
            rawTitle
                .replace(countryPrefixRegex, "")
                .replace(Regex("""[\[\]()]"""), " ")
                .replace(repeatedSpaceRegex, " ")
                .trim()
        }

        val resolvedYear = extractedYear ?: fallbackYear?.takeIf { it in 1900..2035 }
        val asciiFallback = stripAccents(finalClean)
            .replace(Regex("""[^\p{Alnum}\s]"""), " ")
            .replace(repeatedSpaceRegex, " ")
            .trim()

        val keyBase = asciiFallback.lowercase(Locale.ROOT).ifBlank { finalClean.lowercase(Locale.ROOT) }
        val cacheKey = buildString {
            append(mediaType.name)
            append(':')
            if (tmdbId != null) {
                append("tmdb_").append(tmdbId)
            } else if (imdbId != null) {
                append("imdb_").append(imdbId)
            } else {
                append(keyBase)
                if (resolvedYear != null) {
                    append(':').append(resolvedYear)
                }
            }
        }

        return NormalizedMediaQuery(
            originalTitle = rawTitle,
            cleanTitle = finalClean,
            fallbackAsciiTitle = asciiFallback,
            year = resolvedYear,
            mediaType = mediaType,
            embeddedTmdbId = tmdbId,
            embeddedImdbId = imdbId,
            cacheKey = cacheKey
        )
    }

    fun selectBestCandidate(
        query: NormalizedMediaQuery,
        candidates: List<TmdbSearchCandidate>
    ): TmdbSearchCandidate? {
        if (candidates.isEmpty()) return null
        val scored = candidates
            .map { candidate -> candidate to scoreCandidate(query, candidate) }
            .sortedByDescending { it.second }

        val best = scored.firstOrNull() ?: return null
        // Require solid title alignment so homonyms/unrelated noise never bind erroneously
        return if (best.second >= MIN_MATCH_SCORE) best.first else null
    }

    fun scoreCandidate(
        query: NormalizedMediaQuery,
        candidate: TmdbSearchCandidate
    ): Double {
        if (query.mediaType != MediaType.LIVE_CHANNEL && candidate.mediaType != query.mediaType) {
            return -100.0
        }
        val queryNorm = canonicalComparable(query.cleanTitle)
        if (queryNorm.isBlank()) return -100.0

        val titleSim = similarity(queryNorm, canonicalComparable(candidate.title))
        val origSim = similarity(queryNorm, canonicalComparable(candidate.originalTitle))
        val bestSim = max(titleSim, origSim)

        // Reject weak string similarity outright before applying year/popularity boosts
        if (bestSim < 0.48) return bestSim * 10.0

        var score = bestSim * 100.0

        // Exact normalized title match bonus
        if (queryNorm == canonicalComparable(candidate.title) ||
            queryNorm == canonicalComparable(candidate.originalTitle)
        ) {
            score += 25.0
        }

        // Year disambiguation
        val qYear = query.year
        val cYear = candidate.year
        if (qYear != null && cYear != null) {
            val diff = kotlin.math.abs(qYear - cYear)
            score += when {
                diff == 0 -> 30.0
                diff == 1 -> 14.0
                diff == 2 -> 0.0
                else -> -38.0
            }
        }

        // Mild popularity tie-breaker for identical remakes when year isn't specified
        score += min(candidate.popularity, 100.0) * 0.08
        if (candidate.voteCount > 50) score += 2.0

        return score
    }

    internal fun canonicalComparable(input: String): String {
        val noAccents = stripAccents(input)
        return noAccents
            .lowercase(Locale.ROOT)
            .replace("&", " e ")
            .replace(Regex("""[^\p{Alnum}\s]"""), " ")
            .replace(repeatedSpaceRegex, " ")
            .trim()
    }

    internal fun stripAccents(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
    }

    private fun deduplicateHalves(input: String): String {
        for (sep in listOf(" / ", " | ", " - ", " – ")) {
            val parts = input.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size == 2 && canonicalComparable(parts[0]) == canonicalComparable(parts[1])) {
                return parts[0]
            }
        }
        return input
    }

    private fun deduplicateAdjacentTokens(input: String): String {
        val tokens = input.split(' ').filter { it.isNotBlank() }
        if (tokens.size <= 1) return input
        // Handle exact full-phrase repeat: e.g., "Cidade de Deus Cidade de Deus"
        if (tokens.size % 2 == 0) {
            val half = tokens.size / 2
            val left = tokens.subList(0, half).joinToString(" ")
            val right = tokens.subList(half, tokens.size).joinToString(" ")
            if (canonicalComparable(left) == canonicalComparable(right)) {
                return left
            }
        }
        val result = ArrayList<String>(tokens.size)
        for (token in tokens) {
            val prev = result.lastOrNull()
            if (prev == null || canonicalComparable(prev) != canonicalComparable(token)) {
                result.add(token)
            }
        }
        return result.joinToString(" ")
    }

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0

        val dist = levenshtein(a, b)
        val maxLen = max(a.length, b.length).coerceAtLeast(1)
        val editSim = 1.0 - (dist.toDouble() / maxLen.toDouble())

        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size.coerceAtLeast(1)
        val jaccard = intersection.toDouble() / union.toDouble()

        return (editSim * 0.55) + (jaccard * 0.45)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    private const val MIN_MATCH_SCORE = 62.0
}
