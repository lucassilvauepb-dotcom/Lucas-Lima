package com.cinelume.iptv.data.tmdb

import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.TmdbCastMember
import com.cinelume.iptv.domain.model.TmdbConnectionDiagnostic
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbEpisodeMetadata
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbTrailer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface TmdbApiOutcome<out T> {
    data class Success<T>(val data: T) : TmdbApiOutcome<T>
    data class RateLimited(val retryAfterSeconds: Long) : TmdbApiOutcome<Nothing>
    data class AuthError(val statusCode: Int, val message: String) : TmdbApiOutcome<Nothing>
    data class NetworkFailure(val message: String) : TmdbApiOutcome<Nothing>
    data object NotFound : TmdbApiOutcome<Nothing>
}

interface TmdbNetworkGateway {
    suspend fun getConfiguration(credential: String): TmdbApiOutcome<Boolean>
    suspend fun searchCatalog(
        credential: String,
        query: String,
        mediaType: MediaType,
        year: Int?,
        language: String
    ): TmdbApiOutcome<List<TmdbSearchCandidate>>

    suspend fun findByImdbId(
        credential: String,
        imdbId: String,
        mediaType: MediaType,
        language: String
    ): TmdbApiOutcome<Int?>

    suspend fun fetchDetails(
        credential: String,
        tmdbId: Int,
        mediaType: MediaType,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality,
        cacheKey: String
    ): TmdbApiOutcome<TmdbEnrichment>

    suspend fun fetchSeasonEpisodes(
        credential: String,
        tmdbId: Int,
        seasonNumber: Int,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality
    ): TmdbApiOutcome<List<TmdbEpisodeMetadata>>
}

class OkHttpTmdbNetworkGateway(
    private val baseUrl: String = TMDB_BASE_URL,
    private val client: OkHttpClient = defaultHttpClient()
) : TmdbNetworkGateway {

    override suspend fun getConfiguration(credential: String): TmdbApiOutcome<Boolean> {
        val url = "$baseUrl/configuration".toHttpUrl().newBuilder().build()
        return when (val resp = executeJsonGet(url, credential)) {
            is TmdbApiOutcome.Success -> {
                val valid = resp.data.has("images")
                if (valid) TmdbApiOutcome.Success(true) else TmdbApiOutcome.NotFound
            }
            is TmdbApiOutcome.AuthError -> resp
            is TmdbApiOutcome.RateLimited -> resp
            is TmdbApiOutcome.NetworkFailure -> resp
            TmdbApiOutcome.NotFound -> TmdbApiOutcome.NotFound
        }
    }

    override suspend fun searchCatalog(
        credential: String,
        query: String,
        mediaType: MediaType,
        year: Int?,
        language: String
    ): TmdbApiOutcome<List<TmdbSearchCandidate>> {
        if (mediaType == MediaType.LIVE_CHANNEL || query.isBlank()) {
            return TmdbApiOutcome.Success(emptyList())
        }
        val endpoint = if (mediaType == MediaType.SERIES) "search/tv" else "search/movie"
        val builder = "$baseUrl/$endpoint".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("language", language)
            .addQueryParameter("include_adult", "false")
            .addQueryParameter("page", "1")

        if (year != null) {
            val yearParam = if (mediaType == MediaType.SERIES) "first_air_date_year" else "primary_release_year"
            builder.addQueryParameter(yearParam, year.toString())
        }

        return when (val resp = executeJsonGet(builder.build(), credential)) {
            is TmdbApiOutcome.Success -> {
                val results = resp.data.optJSONArray("results") ?: JSONArray()
                val candidates = buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val id = obj.optInt("id", -1)
                        if (id <= 0) continue
                        val title = if (mediaType == MediaType.SERIES) {
                            obj.optString("name")
                        } else {
                            obj.optString("title")
                        }
                        val origTitle = if (mediaType == MediaType.SERIES) {
                            obj.optString("original_name")
                        } else {
                            obj.optString("original_title")
                        }
                        val dateStr = if (mediaType == MediaType.SERIES) {
                            obj.optString("first_air_date")
                        } else {
                            obj.optString("release_date")
                        }
                        add(
                            TmdbSearchCandidate(
                                tmdbId = id,
                                mediaType = mediaType,
                                title = title,
                                originalTitle = origTitle,
                                year = dateStr.take(4).toIntOrNull(),
                                popularity = obj.optDouble("popularity", 0.0),
                                voteCount = obj.optInt("vote_count", 0),
                                overview = obj.optString("overview")
                            )
                        )
                    }
                }
                TmdbApiOutcome.Success(candidates)
            }
            is TmdbApiOutcome.AuthError -> resp
            is TmdbApiOutcome.RateLimited -> resp
            is TmdbApiOutcome.NetworkFailure -> resp
            TmdbApiOutcome.NotFound -> TmdbApiOutcome.Success(emptyList())
        }
    }

    override suspend fun findByImdbId(
        credential: String,
        imdbId: String,
        mediaType: MediaType,
        language: String
    ): TmdbApiOutcome<Int?> {
        if (imdbId.isBlank() || mediaType == MediaType.LIVE_CHANNEL) {
            return TmdbApiOutcome.Success(null)
        }
        val url = "$baseUrl/find/$imdbId".toHttpUrl().newBuilder()
            .addQueryParameter("external_source", "imdb_id")
            .addQueryParameter("language", language)
            .build()
        return when (val resp = executeJsonGet(url, credential)) {
            is TmdbApiOutcome.Success -> {
                val key = if (mediaType == MediaType.SERIES) "tv_results" else "movie_results"
                val id = resp.data.optJSONArray(key)?.optJSONObject(0)?.optInt("id", -1)?.takeIf { it > 0 }
                TmdbApiOutcome.Success(id)
            }
            is TmdbApiOutcome.AuthError -> resp
            is TmdbApiOutcome.RateLimited -> resp
            is TmdbApiOutcome.NetworkFailure -> resp
            TmdbApiOutcome.NotFound -> TmdbApiOutcome.Success(null)
        }
    }

    override suspend fun fetchDetails(
        credential: String,
        tmdbId: Int,
        mediaType: MediaType,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality,
        cacheKey: String
    ): TmdbApiOutcome<TmdbEnrichment> {
        val isSeries = mediaType == MediaType.SERIES
        val typeSegment = if (isSeries) "tv" else "movie"
        val appendExtras = if (isSeries) {
            "credits,images,videos,recommendations,similar,content_ratings"
        } else {
            "credits,images,videos,recommendations,similar,release_dates"
        }
        val langShort = preferredLanguage.substringBefore('-').lowercase(Locale.ROOT)
        val imageLangs = listOf(langShort, "pt", "en", "null").distinct().joinToString(",")
        val videoLangs = listOf(langShort, "pt", "en", "null").distinct().joinToString(",")

        val primaryUrl = "$baseUrl/$typeSegment/$tmdbId".toHttpUrl().newBuilder()
            .addQueryParameter("language", preferredLanguage)
            .addQueryParameter("append_to_response", appendExtras)
            .addQueryParameter("include_image_language", imageLangs)
            .addQueryParameter("include_video_language", videoLangs)
            .build()

        val primaryOutcome = executeJsonGet(primaryUrl, credential)
        val primaryJson = when (primaryOutcome) {
            is TmdbApiOutcome.Success -> primaryOutcome.data
            is TmdbApiOutcome.AuthError -> return primaryOutcome
            is TmdbApiOutcome.RateLimited -> return primaryOutcome
            is TmdbApiOutcome.NetworkFailure -> return primaryOutcome
            TmdbApiOutcome.NotFound -> return TmdbApiOutcome.NotFound
        }

        // Fallback to en-US when synopsis or localized title is missing in preferred language
        val needsEnglishFallback = !preferredLanguage.equals("en-US", ignoreCase = true) &&
            primaryJson.optString("overview").isBlank()
        val englishJson = if (needsEnglishFallback) {
            val enUrl = "$baseUrl/$typeSegment/$tmdbId".toHttpUrl().newBuilder()
                .addQueryParameter("language", "en-US")
                .build()
            (executeJsonGet(enUrl, credential) as? TmdbApiOutcome.Success)?.data
        } else {
            null
        }

        val parsed = TmdbJsonParser.parseDetails(
            primary = primaryJson,
            englishFallback = englishJson,
            tmdbId = tmdbId,
            mediaType = mediaType,
            preferredLanguage = preferredLanguage,
            imageQuality = imageQuality,
            cacheKey = cacheKey
        )
        return TmdbApiOutcome.Success(parsed)
    }

    override suspend fun fetchSeasonEpisodes(
        credential: String,
        tmdbId: Int,
        seasonNumber: Int,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality
    ): TmdbApiOutcome<List<TmdbEpisodeMetadata>> {
        val url = "$baseUrl/tv/$tmdbId/season/$seasonNumber".toHttpUrl().newBuilder()
            .addQueryParameter("language", preferredLanguage)
            .build()
        val primaryOutcome = executeJsonGet(url, credential)
        val primaryJson = when (primaryOutcome) {
            is TmdbApiOutcome.Success -> primaryOutcome.data
            is TmdbApiOutcome.AuthError -> return primaryOutcome
            is TmdbApiOutcome.RateLimited -> return primaryOutcome
            is TmdbApiOutcome.NetworkFailure -> return primaryOutcome
            TmdbApiOutcome.NotFound -> return TmdbApiOutcome.Success(emptyList())
        }

        val primaryEpisodes = TmdbJsonParser.parseSeasonEpisodes(primaryJson, seasonNumber, imageQuality)
        val hasMissingSynopses = primaryEpisodes.any { it.synopsis.isNullOrBlank() }
        val englishMap = if (hasMissingSynopses && !preferredLanguage.equals("en-US", ignoreCase = true)) {
            val enUrl = "$baseUrl/tv/$tmdbId/season/$seasonNumber".toHttpUrl().newBuilder()
                .addQueryParameter("language", "en-US")
                .build()
            val enResp = executeJsonGet(enUrl, credential)
            if (enResp is TmdbApiOutcome.Success) {
                TmdbJsonParser.parseSeasonEpisodes(enResp.data, seasonNumber, imageQuality)
                    .associateBy { it.episodeNumber }
            } else emptyMap()
        } else emptyMap()

        val merged = primaryEpisodes.map { ep ->
            val en = englishMap[ep.episodeNumber]
            ep.copy(
                title = ep.title?.takeIf { it.isNotBlank() } ?: en?.title,
                synopsis = ep.synopsis?.takeIf { it.isNotBlank() } ?: en?.synopsis,
                stillUrl = ep.stillUrl ?: en?.stillUrl,
                runtimeMinutes = ep.runtimeMinutes ?: en?.runtimeMinutes
            )
        }
        return TmdbApiOutcome.Success(merged)
    }

    private suspend fun executeJsonGet(
        url: okhttp3.HttpUrl,
        credential: String
    ): TmdbApiOutcome<JSONObject> = withContext(Dispatchers.IO) {
        val trimmedCred = credential.trim()
        if (trimmedCred.isEmpty()) {
            return@withContext TmdbApiOutcome.AuthError(401, "Credencial TMDB não configurada")
        }

        val isBearerToken = trimmedCred.length > 40 || trimmedCred.contains('.')
        val finalUrl = if (isBearerToken) {
            url
        } else {
            url.newBuilder().addQueryParameter("api_key", trimmedCred).build()
        }

        val requestBuilder = Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/json")
            .get()
        if (isBearerToken) {
            requestBuilder.header("Authorization", "Bearer $trimmedCred")
        }

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                when {
                    response.code == 401 || response.code == 403 -> {
                        TmdbApiOutcome.AuthError(
                            statusCode = response.code,
                            message = "Credencial TMDB inválida ou sem permissão (HTTP ${response.code})"
                        )
                    }
                    response.code == 404 -> TmdbApiOutcome.NotFound
                    response.code == 429 -> {
                        val retryAfter = response.header("Retry-After")?.toLongOrNull()?.coerceIn(2L, 120L) ?: 10L
                        TmdbApiOutcome.RateLimited(retryAfter)
                    }
                    !response.isSuccessful -> {
                        TmdbApiOutcome.NetworkFailure("Erro TMDB HTTP ${response.code}")
                    }
                    bodyString.isBlank() -> {
                        TmdbApiOutcome.NetworkFailure("Resposta vazia recebida do TMDB")
                    }
                    else -> {
                        val json = runCatching { JSONObject(bodyString) }.getOrNull()
                            ?: return@use TmdbApiOutcome.NetworkFailure("JSON inválido recebido do TMDB")
                        TmdbApiOutcome.Success(json)
                    }
                }
            }
        } catch (io: IOException) {
            val safeMsg = CredentialRedactor.redact(io.message, listOf(trimmedCred))
            TmdbApiOutcome.NetworkFailure(safeMsg.ifBlank { "Falha de rede ao consultar o TMDB" })
        } catch (t: Throwable) {
            val safeMsg = CredentialRedactor.redact(t.message, listOf(trimmedCred))
            TmdbApiOutcome.NetworkFailure(safeMsg.ifBlank { "Erro inesperado ao consultar o TMDB" })
        }
    }

    companion object {
        const val TMDB_BASE_URL = "https://api.themoviedb.org/3"
        const val TMDB_IMAGE_BASE_URL = "https://image.tmdb.org/t/p/"

        fun buildDiagnosticFromOutcome(
            isConfigured: Boolean,
            outcome: TmdbApiOutcome<Boolean>,
            nowMs: Long = System.currentTimeMillis()
        ): TmdbConnectionDiagnostic = when (outcome) {
            is TmdbApiOutcome.Success -> TmdbConnectionDiagnostic(
                isConfigured = isConfigured,
                isSuccess = true,
                statusCode = 200,
                message = "Conexão autenticada com a API oficial do TMDB",
                checkedAtMs = nowMs
            )
            is TmdbApiOutcome.AuthError -> TmdbConnectionDiagnostic(
                isConfigured = isConfigured,
                isSuccess = false,
                statusCode = outcome.statusCode,
                message = outcome.message,
                checkedAtMs = nowMs
            )
            is TmdbApiOutcome.RateLimited -> TmdbConnectionDiagnostic(
                isConfigured = isConfigured,
                isSuccess = false,
                statusCode = 429,
                message = "Limite de requisições do TMDB atingido. Aguarde ${outcome.retryAfterSeconds}s.",
                checkedAtMs = nowMs
            )
            is TmdbApiOutcome.NetworkFailure -> TmdbConnectionDiagnostic(
                isConfigured = isConfigured,
                isSuccess = false,
                statusCode = null,
                message = outcome.message,
                checkedAtMs = nowMs
            )
            TmdbApiOutcome.NotFound -> TmdbConnectionDiagnostic(
                isConfigured = isConfigured,
                isSuccess = false,
                statusCode = 404,
                message = "Endpoint de configuração do TMDB indisponível",
                checkedAtMs = nowMs
            )
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

object TmdbJsonParser {

    fun imageUrl(path: String?, size: String): String? {
        val clean = path?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        val normalizedPath = if (clean.startsWith("/")) clean else "/$clean"
        return "${OkHttpTmdbNetworkGateway.TMDB_IMAGE_BASE_URL}$size$normalizedPath"
    }

    fun parseDetails(
        primary: JSONObject,
        englishFallback: JSONObject?,
        tmdbId: Int,
        mediaType: MediaType,
        preferredLanguage: String,
        imageQuality: TmdbImageQuality,
        cacheKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): TmdbEnrichment {
        val isSeries = mediaType == MediaType.SERIES
        val localizedTitle = if (isSeries) {
            primary.optString("name").ifBlank { englishFallback?.optString("name").orEmpty() }
        } else {
            primary.optString("title").ifBlank { englishFallback?.optString("title").orEmpty() }
        }.takeIf { it.isNotBlank() }

        val originalTitle = if (isSeries) {
            primary.optString("original_name")
        } else {
            primary.optString("original_title")
        }.takeIf { it.isNotBlank() }

        val synopsis = primary.optString("overview")
            .ifBlank { englishFallback?.optString("overview").orEmpty() }
            .takeIf { it.isNotBlank() }

        val tagline = primary.optString("tagline")
            .ifBlank { englishFallback?.optString("tagline").orEmpty() }
            .takeIf { it.isNotBlank() }

        val releaseDate = if (isSeries) {
            primary.optString("first_air_date")
        } else {
            primary.optString("release_date")
        }.takeIf { it.isNotBlank() }

        val year = releaseDate?.take(4)?.toIntOrNull()

        val runtime = if (isSeries) {
            val runtimes = primary.optJSONArray("episode_run_time")
            val firstRuntime = if (runtimes != null && runtimes.length() > 0) runtimes.optInt(0, 0) else 0
            firstRuntime.takeIf { it > 0 }
                ?: primary.optJSONObject("last_episode_to_air")?.optInt("runtime", 0)?.takeIf { it > 0 }
        } else {
            primary.optInt("runtime", 0).takeIf { it > 0 }
        }

        val voteAverage = primary.optDouble("vote_average", 0.0).takeIf { !it.isNaN() && it > 0.0 }
        val popularity = primary.optDouble("popularity", 0.0).let { if (it.isNaN()) 0.0 else it }

        val posterUrl = imageUrl(primary.optString("poster_path"), imageQuality.posterSize)
        val backdropUrl = imageUrl(primary.optString("backdrop_path"), imageQuality.backdropSize)
        val logoUrl = extractBestLogoUrl(primary.optJSONObject("images"), preferredLanguage, imageQuality.logoSize)

        val genres = buildList {
            val arr = primary.optJSONArray("genres") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotBlank()) add(name)
            }
        }

        val maturity = if (isSeries) {
            extractSeriesRating(primary.optJSONObject("content_ratings"))
        } else {
            extractMovieCertification(primary.optJSONObject("release_dates"))
        }

        val creditsObj = primary.optJSONObject("credits")
        val cast = parseCast(creditsObj?.optJSONArray("cast"), imageQuality.profileSize)
        val directors = if (isSeries) {
            parseSeriesCreators(primary.optJSONArray("created_by")).ifEmpty {
                parseDirectors(creditsObj?.optJSONArray("crew"))
            }
        } else {
            parseDirectors(creditsObj?.optJSONArray("crew"))
        }

        val trailers = parseOfficialTrailers(primary.optJSONObject("videos"), preferredLanguage)
        val recommendations = parseIdList(primary.optJSONObject("recommendations")?.optJSONArray("results"))
        val similar = parseIdList(primary.optJSONObject("similar")?.optJSONArray("results"))

        return TmdbEnrichment(
            cacheKey = cacheKey,
            tmdbId = tmdbId,
            mediaType = mediaType,
            localizedTitle = localizedTitle,
            originalTitle = originalTitle,
            tagline = tagline,
            synopsis = synopsis,
            year = year,
            runtimeMinutes = runtime,
            maturityRating = maturity,
            voteAverage = voteAverage,
            popularity = popularity,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            logoUrl = logoUrl,
            genres = genres,
            cast = cast,
            directors = directors,
            trailers = trailers,
            recommendedTmdbIds = recommendations,
            similarTmdbIds = similar,
            releaseDateIso = releaseDate,
            fetchedAtMs = nowMs,
            isMiss = false
        )
    }

    fun parseSeasonEpisodes(
        seasonJson: JSONObject,
        seasonNumber: Int,
        imageQuality: TmdbImageQuality
    ): List<TmdbEpisodeMetadata> {
        val arr = seasonJson.optJSONArray("episodes") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val epNum = obj.optInt("episode_number", -1)
                if (epNum <= 0) continue
                add(
                    TmdbEpisodeMetadata(
                        seasonNumber = obj.optInt("season_number", seasonNumber),
                        episodeNumber = epNum,
                        title = obj.optString("name").takeIf { it.isNotBlank() },
                        synopsis = obj.optString("overview").takeIf { it.isNotBlank() },
                        stillUrl = imageUrl(obj.optString("still_path"), imageQuality.stillSize),
                        runtimeMinutes = obj.optInt("runtime", 0).takeIf { it > 0 },
                        voteAverage = obj.optDouble("vote_average", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                    )
                )
            }
        }
    }

    internal fun extractBestLogoUrl(
        imagesObj: JSONObject?,
        preferredLanguage: String,
        logoSize: String
    ): String? {
        val logos = imagesObj?.optJSONArray("logos") ?: return null
        val prefShort = preferredLanguage.substringBefore('-').lowercase(Locale.ROOT)
        val candidates = buildList {
            for (i in 0 until logos.length()) {
                val obj = logos.optJSONObject(i) ?: continue
                val path = obj.optString("file_path")
                if (path.isBlank() || path.endsWith(".svg", ignoreCase = true)) continue
                val lang = obj.optString("iso_639_1").lowercase(Locale.ROOT)
                val votes = obj.optDouble("vote_average", 0.0)
                val langRank = when {
                    lang == prefShort -> 0
                    lang == "pt" -> 1
                    lang == "en" -> 2
                    lang.isBlank() || lang == "null" -> 3
                    else -> 4
                }
                add(Triple(path, langRank, votes))
            }
        }
        val best = candidates.minWithOrNull(
            compareBy<Triple<String, Int, Double>> { it.second }.thenByDescending { it.third }
        ) ?: return null
        return imageUrl(best.first, logoSize)
    }

    internal fun parseOfficialTrailers(
        videosObj: JSONObject?,
        preferredLanguage: String
    ): List<TmdbTrailer> {
        val results = videosObj?.optJSONArray("results") ?: return emptyList()
        val prefShort = preferredLanguage.substringBefore('-').lowercase(Locale.ROOT)
        val prefCountry = preferredLanguage.substringAfter('-', "").uppercase(Locale.ROOT)

        val trailers = buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val site = obj.optString("site")
                val key = obj.optString("key").trim()
                if (key.isBlank()) continue
                val type = obj.optString("type")
                if (!type.equals("Trailer", ignoreCase = true) &&
                    !type.equals("Teaser", ignoreCase = true)
                ) {
                    continue
                }
                val externalUrl = when {
                    site.equals("YouTube", ignoreCase = true) -> "https://www.youtube.com/watch?v=$key"
                    site.equals("Vimeo", ignoreCase = true) -> "https://vimeo.com/$key"
                    else -> continue
                }
                val isoLang = obj.optString("iso_639_1").lowercase(Locale.ROOT)
                val isoCountry = obj.optString("iso_3166_1").uppercase(Locale.ROOT)
                val official = obj.optBoolean("official", false)
                add(
                    TmdbTrailer(
                        id = obj.optString("id").ifBlank { key },
                        key = key,
                        name = obj.optString("name").ifBlank { "Trailer oficial" },
                        site = site,
                        type = type,
                        language = if (isoCountry.isNotBlank()) "$isoLang-$isoCountry" else isoLang,
                        isOfficial = official,
                        externalUrl = externalUrl,
                        // Never treat YouTube watch links as direct Media3 playback URLs
                        directPreviewUrl = null
                    )
                )
            }
        }

        return trailers.sortedWith(
            compareByDescending<TmdbTrailer> { it.isOfficial }
                .thenByDescending { it.type.equals("Trailer", ignoreCase = true) }
                .thenByDescending {
                    val lang = it.language.lowercase(Locale.ROOT)
                    when {
                        prefCountry.isNotBlank() && lang == "$prefShort-$prefCountry".lowercase(Locale.ROOT) -> 4
                        lang.startsWith(prefShort) || lang.startsWith("pt") -> 3
                        lang.startsWith("en") -> 2
                        else -> 1
                    }
                }
        )
    }

    private fun parseCast(castArray: JSONArray?, profileSize: String): List<TmdbCastMember> {
        if (castArray == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(castArray.length(), 15)) {
                val obj = castArray.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                add(
                    TmdbCastMember(
                        id = obj.optInt("id", i),
                        name = name,
                        character = obj.optString("character").trim(),
                        profileUrl = imageUrl(obj.optString("profile_path"), profileSize)
                    )
                )
            }
        }
    }

    private fun parseDirectors(crewArray: JSONArray?): List<String> {
        if (crewArray == null) return emptyList()
        return buildList {
            for (i in 0 until crewArray.length()) {
                val obj = crewArray.optJSONObject(i) ?: continue
                val job = obj.optString("job")
                if (job.equals("Director", ignoreCase = true)) {
                    val name = obj.optString("name").trim()
                    if (name.isNotBlank() && name !in this) add(name)
                }
            }
        }.take(4)
    }

    private fun parseSeriesCreators(createdBy: JSONArray?): List<String> {
        if (createdBy == null) return emptyList()
        return buildList {
            for (i in 0 until createdBy.length()) {
                val name = createdBy.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotBlank() && name !in this) add(name)
            }
        }.take(4)
    }

    private fun extractMovieCertification(releaseDatesObj: JSONObject?): String? {
        val results = releaseDatesObj?.optJSONArray("results") ?: return null
        var brCert: String? = null
        var usCert: String? = null
        for (i in 0 until results.length()) {
            val countryObj = results.optJSONObject(i) ?: continue
            val iso = countryObj.optString("iso_3166_1").uppercase(Locale.ROOT)
            val dates = countryObj.optJSONArray("release_dates") ?: continue
            val cert = (0 until dates.length())
                .asSequence()
                .mapNotNull { dates.optJSONObject(it)?.optString("certification")?.trim() }
                .firstOrNull { it.isNotBlank() }
            if (cert != null) {
                if (iso == "BR") brCert = normalizeRatingBadge(cert)
                else if (iso == "US" && usCert == null) usCert = normalizeRatingBadge(cert)
            }
        }
        return brCert ?: usCert
    }

    private fun extractSeriesRating(contentRatingsObj: JSONObject?): String? {
        val results = contentRatingsObj?.optJSONArray("results") ?: return null
        var brRating: String? = null
        var usRating: String? = null
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val iso = obj.optString("iso_3166_1").uppercase(Locale.ROOT)
            val rating = obj.optString("rating").trim()
            if (rating.isNotBlank()) {
                if (iso == "BR") brRating = normalizeRatingBadge(rating)
                else if (iso == "US" && usRating == null) usRating = normalizeRatingBadge(rating)
            }
        }
        return brRating ?: usRating
    }

    internal fun normalizeRatingBadge(raw: String): String {
        val upper = raw.trim().uppercase(Locale.ROOT)
        return when (upper) {
            "L", "LIVRE", "G", "TV-G", "TV-Y", "TV-Y7" -> "L"
            "10", "10+", "PG" -> "10+"
            "12", "12+", "PG-13", "TV-PG" -> "12+"
            "14", "14+", "TV-14" -> "14+"
            "16", "16+", "R" -> "16+"
            "18", "18+", "NC-17", "TV-MA" -> "18+"
            else -> raw.trim()
        }
    }

    private fun parseIdList(results: JSONArray?): List<Int> {
        if (results == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(results.length(), 18)) {
                val id = results.optJSONObject(i)?.optInt("id", -1) ?: -1
                if (id > 0) add(id)
            }
        }
    }
}
