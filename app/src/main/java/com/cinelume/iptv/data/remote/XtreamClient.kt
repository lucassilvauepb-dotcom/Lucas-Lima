package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class RemoteSyncPayload(
    val items: List<MediaItem>,
    val epgPrograms: List<EpgProgram>,
    val discoveredEpgUrl: String? = null
)

interface IptvNetworkGateway {
    suspend fun fetchText(url: String, maxBytes: Long = 24L * 1024L * 1024L): String
}

private class NonRetryableHttpException(val code: Int, message: String) : IOException(message)

class OkHttpIptvNetworkGateway : IptvNetworkGateway {

    // No HttpLoggingInterceptor attached — IPTV URLs/credentials never enter logs.
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun fetchText(url: String, maxBytes: Long): String = withContext(Dispatchers.IO) {
        if (!CredentialRedactor.isValidHttpUrl(url)) {
            throw IOException("URL inválida (permitido apenas HTTP ou HTTPS).")
        }
        var lastError: Throwable? = null
        val maxAttempts = 2
        for (attempt in 1..maxAttempts) {
            try {
                return@withContext executeOnce(url, maxBytes)
            } catch (e: NonRetryableHttpException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                val isTransient = e is SocketTimeoutException ||
                    e is InterruptedIOException ||
                    e is ConnectException ||
                    e.message?.contains("HTTP 50", ignoreCase = true) == true
                if (!isTransient || attempt == maxAttempts) {
                    throw translateNetworkError(e)
                }
                delay(700L)
            }
        }
        throw translateNetworkError(lastError as? IOException ?: IOException("Falha de rede."))
    }

    private suspend fun executeOnce(url: String, maxBytes: Long): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "CineLumeIPTV/1.0 (Android)")
            .get()
            .build()

        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        val message = when (res.code) {
                            401, 403 -> "Acesso negado pelo servidor (HTTP ${res.code})."
                            404 -> "Lista ou endpoint não encontrado (HTTP 404)."
                            in 500..599 -> "Servidor temporariamente indisponível (HTTP ${res.code})."
                            else -> "Servidor respondeu com HTTP ${res.code}."
                        }
                        val err = if (res.code in 400..499) {
                            NonRetryableHttpException(res.code, message)
                        } else {
                            IOException(message)
                        }
                        if (cont.isActive) cont.resumeWithException(err)
                        return
                    }
                    val body = res.body
                    if (body == null) {
                        if (cont.isActive) cont.resumeWithException(IOException("Resposta vazia do servidor."))
                        return
                    }
                    try {
                        val source = body.source()
                        source.request(maxBytes + 1)
                        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes))
                        if (cont.isActive) cont.resume(bytes.toString(Charsets.UTF_8))
                    } catch (e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
            }
        })
    }

    private fun translateNetworkError(e: IOException): IOException = when (e) {
        is UnknownHostException -> IOException("Servidor inacessível. Verifique o endereço e a conexão.")
        is SocketTimeoutException -> IOException("Tempo esgotado ao aguardar resposta do servidor.")
        is ConnectException -> IOException("Não foi possível conectar ao servidor IPTV.")
        else -> e
    }
}

/**
 * Fetches and parses M3U/M3U8 playlists, full Xtream Codes Player API endpoints
 * (categories, live, VOD, series + on-demand series info), and XMLTV EPG guides.
 * Never logs raw URLs, usernames, or passwords.
 */
class RemoteCatalogFetcher(
    private val networkGateway: IptvNetworkGateway = OkHttpIptvNetworkGateway()
) {

    suspend fun fetchSource(source: IptvSource): Result<RemoteSyncPayload> = runCatching {
        when (source.type) {
            SourceType.DEMO -> {
                throw IllegalStateException("Fonte de demonstração usa catálogo local.")
            }

            SourceType.M3U -> fetchM3uSource(source)

            SourceType.XTREAM -> fetchXtreamSource(source)
        }
    }.recoverCatching { throwable ->
        val safeMessage = CredentialRedactor.redact(
            raw = throwable.message,
            sensitiveValues = listOfNotNull(
                source.username.takeIf { it.isNotBlank() },
                source.password.takeIf { it.isNotBlank() },
                source.serverUrl.takeIf { it.isNotBlank() && source.type == SourceType.M3U }
            )
        ).ifBlank { "Falha ao sincronizar a fonte remota." }
        throw IOException(safeMessage)
    }

    suspend fun fetchXtreamSeriesSeasons(
        source: IptvSource,
        seriesId: String,
        seriesTitle: String,
        fallbackSynopsis: String? = null
    ): Result<List<Season>> = runCatching {
        if (source.type != SourceType.XTREAM) {
            return@runCatching emptyList()
        }
        val base = CredentialRedactor.normalizeServerBaseUrl(source.serverUrl)
        if (!CredentialRedactor.isValidHttpUrl(base)) {
            throw IOException("Servidor Xtream inválido.")
        }
        val encUser = URLEncoder.encode(source.username, "UTF-8")
        val encPass = URLEncoder.encode(source.password, "UTF-8")
        val apiBase = "$base/player_api.php?username=$encUser&password=$encPass"
        val infoText = networkGateway.fetchText("$apiBase&action=get_series_info&series_id=${URLEncoder.encode(seriesId, "UTF-8")}")
        parseXtreamSeriesInfoSeasons(
            infoText = infoText,
            base = base,
            encUser = encUser,
            encPass = encPass,
            seriesId = seriesId,
            seriesTitle = seriesTitle,
            fallbackSynopsis = fallbackSynopsis
        )
    }.recoverCatching { throwable ->
        val safeMessage = CredentialRedactor.redact(
            raw = throwable.message,
            sensitiveValues = listOfNotNull(
                source.username.takeIf { it.isNotBlank() },
                source.password.takeIf { it.isNotBlank() }
            )
        ).ifBlank { "Falha ao carregar episódios da série." }
        throw IOException(safeMessage)
    }

    private suspend fun fetchM3uSource(source: IptvSource): RemoteSyncPayload {
        val m3uText = if (source.inlineM3u.isNotBlank()) {
            source.inlineM3u
        } else {
            networkGateway.fetchText(source.serverUrl)
        }

        val parsed = M3uParser.parse(source.id, m3uText)
        if (parsed.items.isEmpty()) {
            throw IOException("A lista M3U retornou vazia ou sem streams válidos.")
        }

        val epgUrl = source.epgUrl.takeIf { CredentialRedactor.isValidHttpUrl(it) }
            ?: parsed.discoveredEpgUrl
        val epgPrograms = if (!epgUrl.isNullOrBlank()) {
            runCatching {
                XmltvParser.parse(networkGateway.fetchText(epgUrl, maxBytes = 20L * 1024L * 1024L))
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return RemoteSyncPayload(
            items = parsed.items,
            epgPrograms = epgPrograms,
            discoveredEpgUrl = epgUrl
        )
    }

    private suspend fun fetchXtreamSource(source: IptvSource): RemoteSyncPayload = coroutineScope {
        val base = CredentialRedactor.normalizeServerBaseUrl(source.serverUrl)
        if (!CredentialRedactor.isValidHttpUrl(base)) {
            throw IOException("Servidor Xtream inválido.")
        }
        val encUser = URLEncoder.encode(source.username, "UTF-8")
        val encPass = URLEncoder.encode(source.password, "UTF-8")
        val apiBase = "$base/player_api.php?username=$encUser&password=$encPass"

        // 1. Authenticate & validate account status
        val authJson = JSONObject(networkGateway.fetchText(apiBase))
        val userInfo = authJson.optJSONObject("user_info")
        val authFlag = userInfo?.optInt("auth", 0) ?: 0
        if (authFlag != 1) {
            throw IOException("Credenciais Xtream recusadas pelo servidor.")
        }
        val status = userInfo?.optString("status").orEmpty().trim()
        if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
            throw IOException("Conta Xtream com status \"$status\".")
        }
        val liveExt = resolvePreferredLiveFormat(userInfo?.optJSONArray("allowed_output_formats"))

        // 2. Fetch categories & stream indexes concurrently
        val liveCategoriesDeferred = async { fetchCategoryMap("$apiBase&action=get_live_categories") }
        val vodCategoriesDeferred = async { fetchCategoryMap("$apiBase&action=get_vod_categories") }
        val seriesCategoriesDeferred = async { fetchCategoryMap("$apiBase&action=get_series_categories") }

        val liveStreamsDeferred = async {
            runCatching { JSONArray(networkGateway.fetchText("$apiBase&action=get_live_streams")) }.getOrNull()
        }
        val vodStreamsDeferred = async {
            runCatching { JSONArray(networkGateway.fetchText("$apiBase&action=get_vod_streams")) }.getOrNull()
        }
        val seriesListDeferred = async {
            runCatching { JSONArray(networkGateway.fetchText("$apiBase&action=get_series")) }.getOrNull()
        }

        val liveCategories = liveCategoriesDeferred.await()
        val vodCategories = vodCategoriesDeferred.await()
        val seriesCategories = seriesCategoriesDeferred.await()
        val liveArray = liveStreamsDeferred.await()
        val vodArray = vodStreamsDeferred.await()
        val seriesArray = seriesListDeferred.await()

        val rawEntries = mutableListOf<RawCatalogEntry>()

        // 3. Parse Live TV streams (full catalog up to safe 15,000 memory cap)
        if (liveArray != null) {
            val count = minOf(liveArray.length(), MAX_XTREAM_STREAMS)
            for (i in 0 until count) {
                val obj = liveArray.optJSONObject(i) ?: continue
                val streamId = obj.optString("stream_id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").trim().ifBlank { "Canal $streamId" }
                val categoryId = obj.optString("category_id")
                val categoryName = liveCategories[categoryId] ?: "TV ao Vivo"
                val epgId = obj.optString("epg_channel_id").takeIf { it.isNotBlank() }
                val icon = obj.optString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val directSource = obj.optString("direct_source").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val chNum = obj.optInt("num", i + 1)
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = categoryName,
                    streamUrl = directSource ?: "$base/live/$encUser/$encPass/$streamId.$liveExt",
                    logoUrl = icon,
                    epgChannelId = epgId,
                    channelNumber = chNum,
                    explicitType = MediaType.LIVE_CHANNEL
                )
            }
        }

        // 4. Parse VOD Movies (full catalog up to safe 15,000 memory cap)
        if (vodArray != null) {
            val count = minOf(vodArray.length(), MAX_XTREAM_STREAMS)
            for (i in 0 until count) {
                val obj = vodArray.optJSONObject(i) ?: continue
                val streamId = obj.optString("stream_id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").trim().ifBlank { continue }
                val categoryId = obj.optString("category_id")
                val categoryName = vodCategories[categoryId] ?: "Filmes"
                val ext = obj.optString("container_extension").ifBlank { "mp4" }
                val icon = obj.optString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val directSource = obj.optString("direct_source").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val rating = obj.optString("rating").takeIf { it.isNotBlank() && it != "0" }
                val addedMs = parseAddedTimestampMs(obj.optString("added"))
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = categoryName,
                    streamUrl = directSource ?: "$base/movie/$encUser/$encPass/$streamId.$ext",
                    logoUrl = icon,
                    explicitType = MediaType.MOVIE,
                    rating = rating,
                    addedTimestampMs = addedMs
                )
            }
        }

        // 5. Parse all Series + bounded-concurrency prefetch for initial batch of episodes
        val seriesHeaders = mutableListOf<RawSeriesHeader>()
        if (seriesArray != null) {
            val seriesCount = minOf(seriesArray.length(), MAX_XTREAM_SERIES)
            val parsedMetadata = (0 until seriesCount).mapNotNull { i ->
                val obj = seriesArray.optJSONObject(i) ?: return@mapNotNull null
                val seriesId = obj.optString("series_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val seriesName = obj.optString("name").trim().ifBlank { return@mapNotNull null }
                val categoryId = obj.optString("category_id")
                val categoryName = seriesCategories[categoryId] ?: "Séries"
                val cover = obj.optString("cover").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val backdrop = extractBackdropUrl(obj)
                val plot = obj.optString("plot").takeIf { it.isNotBlank() }
                val genreRaw = obj.optString("genre").takeIf { it.isNotBlank() }
                val genres = genreRaw
                    ?.split(',', '/', ';')
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val year = CatalogGrouper.extractYear(obj.optString("releaseDate"))
                    ?: CatalogGrouper.extractYear(seriesName)
                val rating = obj.optString("rating").takeIf { it.isNotBlank() && it != "0" }
                val addedMs = parseAddedTimestampMs(obj.optString("last_modified"))

                RawSeriesHeader(
                    seriesId = seriesId,
                    title = seriesName,
                    categoryName = categoryName,
                    posterUrl = cover,
                    backdropUrl = backdrop ?: cover,
                    synopsis = plot,
                    year = year,
                    rating = rating,
                    genres = genres,
                    addedTimestampMs = addedMs
                )
            }

            // Prefetch episodes for the first batch using bounded concurrency (remaining load on-demand)
            val prefetchLimit = minOf(parsedMetadata.size, PREFETCH_SERIES_INFO_COUNT)
            val semaphore = Semaphore(4)
            val prefetched = parsedMetadata.take(prefetchLimit).map { header ->
                async {
                    semaphore.withPermit {
                        val seasons = runCatching {
                            val infoText = networkGateway.fetchText(
                                "$apiBase&action=get_series_info&series_id=${URLEncoder.encode(header.seriesId, "UTF-8")}"
                            )
                            parseXtreamSeriesInfoSeasons(
                                infoText = infoText,
                                base = base,
                                encUser = encUser,
                                encPass = encPass,
                                seriesId = header.seriesId,
                                seriesTitle = header.title,
                                fallbackSynopsis = header.synopsis
                            )
                        }.getOrDefault(emptyList())
                        header.copy(seasons = seasons)
                    }
                }
            }.awaitAll()

            seriesHeaders += prefetched
            if (parsedMetadata.size > prefetchLimit) {
                seriesHeaders += parsedMetadata.drop(prefetchLimit)
            }
        }

        val groupedItems = CatalogGrouper.groupEntries(
            sourceId = source.id,
            entries = rawEntries,
            xtreamSeriesHeaders = seriesHeaders
        )
        if (groupedItems.isEmpty()) {
            throw IOException("A conta Xtream retornou um catálogo vazio ou incompleto.")
        }

        // 6. Fetch XMLTV EPG (custom URL or Xtream built-in xmltv.php)
        val epgUrl = source.epgUrl.takeIf { CredentialRedactor.isValidHttpUrl(it) }
            ?: "$base/xmltv.php?username=$encUser&password=$encPass"
        val epgPrograms = runCatching {
            XmltvParser.parse(networkGateway.fetchText(epgUrl, maxBytes = 20L * 1024L * 1024L))
        }.getOrDefault(emptyList())

        RemoteSyncPayload(
            items = groupedItems,
            epgPrograms = epgPrograms,
            discoveredEpgUrl = source.epgUrl.ifBlank { null }
        )
    }

    private suspend fun fetchCategoryMap(url: String): Map<String, String> = runCatching {
        val text = networkGateway.fetchText(url, maxBytes = 4L * 1024L * 1024L)
        val arr = JSONArray(text)
        buildMap {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("category_id").trim()
                val name = obj.optString("category_name").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    put(id, name)
                }
            }
        }
    }.getOrDefault(emptyMap())

    private fun resolvePreferredLiveFormat(allowedFormats: JSONArray?): String {
        if (allowedFormats == null || allowedFormats.length() == 0) return "m3u8"
        val list = List(allowedFormats.length()) { idx ->
            allowedFormats.optString(idx).lowercase(Locale.ROOT).trim()
        }.filter { it.isNotEmpty() }
        return when {
            "m3u8" in list -> "m3u8"
            "ts" in list -> "ts"
            else -> list.firstOrNull() ?: "m3u8"
        }
    }

    private fun extractBackdropUrl(obj: JSONObject): String? {
        val arr = obj.optJSONArray("backdrop_path")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val candidate = arr.optString(i)
                if (CredentialRedactor.isValidHttpUrl(candidate)) return candidate
            }
        }
        val single = obj.optString("backdrop_path")
        return single.takeIf { CredentialRedactor.isValidHttpUrl(it) }
    }

    private fun parseAddedTimestampMs(raw: String?): Long {
        val num = raw?.trim()?.toLongOrNull() ?: return 0L
        return if (num in 1L..9_999_999_999L) num * 1000L else num
    }

    private fun parseXtreamSeriesInfoSeasons(
        infoText: String,
        base: String,
        encUser: String,
        encPass: String,
        seriesId: String,
        seriesTitle: String,
        fallbackSynopsis: String?
    ): List<Season> {
        val infoJson = JSONObject(infoText)
        val episodesObj = infoJson.optJSONObject("episodes") ?: return emptyList()
        val seasons = mutableListOf<Season>()
        val seasonKeys = episodesObj.keys()
        while (seasonKeys.hasNext()) {
            val seasonKey = seasonKeys.next()
            val seasonNum = seasonKey.toIntOrNull() ?: 1
            val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
            val episodes = mutableListOf<Episode>()
            for (eIdx in 0 until epArray.length()) {
                val epObj = epArray.optJSONObject(eIdx) ?: continue
                val epId = epObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val epNum = epObj.optInt("episode_num", eIdx + 1)
                val epTitle = epObj.optString("title").trim().ifBlank { "Episódio $epNum" }
                val infoObj = epObj.optJSONObject("info")
                val epPlot = infoObj?.optString("plot")?.takeIf { it.isNotBlank() }
                    ?: fallbackSynopsis?.takeIf { it.isNotBlank() }
                    ?: "Temporada $seasonNum, Episódio $epNum de $seriesTitle."
                val durationMin = (infoObj?.optInt("duration_secs", 0)?.div(60) ?: 0).takeIf { it > 0 } ?: 45
                val ext = epObj.optString("container_extension").ifBlank { "mp4" }
                val directSource = epObj.optString("direct_source").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                episodes += Episode(
                    id = "xt_${seriesId}_s${seasonNum}e${epNum}_$epId",
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = epTitle,
                    synopsis = epPlot,
                    durationMinutes = durationMin,
                    streamUrl = directSource ?: "$base/series/$encUser/$encPass/$epId.$ext"
                )
            }
            if (episodes.isNotEmpty()) {
                seasons += Season(
                    number = seasonNum,
                    title = "Temporada $seasonNum",
                    episodes = episodes.sortedBy { it.episodeNumber }
                )
            }
        }
        return seasons.sortedBy { it.number }
    }

    companion object {
        private const val MAX_XTREAM_STREAMS = 15_000
        private const val MAX_XTREAM_SERIES = 8_000
        private const val PREFETCH_SERIES_INFO_COUNT = 16
    }
}
