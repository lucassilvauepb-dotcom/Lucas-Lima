package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import kotlinx.coroutines.CancellationException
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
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

data class NetworkTextResponse(
    val body: String,
    val finalUrl: String
)

interface IptvNetworkGateway {
    suspend fun fetchText(url: String, maxBytes: Long = 24L * 1024L * 1024L): String

    suspend fun fetchWithMetadata(
        url: String,
        maxBytes: Long = 24L * 1024L * 1024L,
        headers: Map<String, String> = emptyMap()
    ): NetworkTextResponse = NetworkTextResponse(
        body = fetchText(url, maxBytes),
        finalUrl = url
    )
}

internal class NonRetryableHttpException(val code: Int, message: String) : IOException(message)

class OkHttpIptvNetworkGateway : IptvNetworkGateway {

    // No HttpLoggingInterceptor attached — IPTV URLs/credentials never enter logs.
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun fetchText(url: String, maxBytes: Long): String =
        fetchWithMetadata(url, maxBytes).body

    override suspend fun fetchWithMetadata(
        url: String,
        maxBytes: Long,
        headers: Map<String, String>
    ): NetworkTextResponse = withContext(Dispatchers.IO) {
        val endpoint = CredentialRedactor.parseStreamEndpoint(url)
        val cleanUrl = endpoint.url
        if (!CredentialRedactor.isValidHttpUrl(cleanUrl)) {
            throw IOException("URL inválida (permitido apenas HTTP ou HTTPS).")
        }
        val mergedHeaders = CredentialRedactor.mergeHeaders(endpoint.headers, headers)
        var lastError: Throwable? = null
        val maxAttempts = 2
        for (attempt in 1..maxAttempts) {
            try {
                return@withContext executeOnce(cleanUrl, maxBytes, mergedHeaders)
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

    private suspend fun executeOnce(
        url: String,
        maxBytes: Long,
        headers: Map<String, String>
    ): NetworkTextResponse = suspendCancellableCoroutine { cont ->
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", headers["User-Agent"] ?: DEFAULT_IPTV_USER_AGENT)
            .header("Accept", headers["Accept"] ?: "*/*")
            .get()
        headers.forEach { (name, value) ->
            if (!name.equals("User-Agent", ignoreCase = true) &&
                !name.equals("Accept", ignoreCase = true)
            ) {
                reqBuilder.header(name, value)
            }
        }

        val call = client.newCall(reqBuilder.build())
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
                            401 -> "Autenticação recusada pelo servidor (HTTP 401). Verifique usuário e senha."
                            403 -> "Acesso recusado pelo servidor (HTTP 403)."
                            404, 410 -> "Lista ou endpoint não encontrado (HTTP ${res.code})."
                            429 -> "Muitas solicitações ao servidor (HTTP 429). Tente novamente em instantes."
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
                        val finalUrl = res.request.url.toString()
                        if (cont.isActive) {
                            cont.resume(
                                NetworkTextResponse(
                                    body = bytes.toString(Charsets.UTF_8),
                                    finalUrl = finalUrl
                                )
                            )
                        }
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

    companion object {
        const val DEFAULT_IPTV_USER_AGENT = "CineLumeIPTV/1.0 (Android)"
    }
}

/**
 * Fetches and parses M3U/M3U8 playlists, full Xtream Codes Player API endpoints
 * (categories, live, VOD, series + on-demand series info), and XMLTV EPG guides.
 * Uses RFC 3986 path-segment encoding for stream credentials, strips JSON literal "null"
 * extensions, honors redirect target bases, and never logs raw URLs, usernames, or passwords.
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
        if (throwable is CancellationException) throw throwable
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
        if (source.hasCredentialDecryptionError) {
            throw IOException("Credencial salva indisponível no aparelho. Edite ou adicione a fonte novamente.")
        }
        val extracted = CredentialRedactor.extractUserInfo(source.serverUrl)
        val username = source.username.ifBlank { extracted?.first.orEmpty() }
        val password = source.password.ifBlank { extracted?.second.orEmpty() }
        val base = CredentialRedactor.normalizeServerBaseUrl(source.serverUrl)
        if (!CredentialRedactor.isValidHttpUrl(base)) {
            throw IOException("Servidor Xtream inválido.")
        }
        val infoUrl = buildXtreamApiUrl(
            baseUrl = base,
            username = username,
            password = password,
            action = "get_series_info",
            extraParams = mapOf("series_id" to seriesId)
        )
        val infoResp = networkGateway.fetchWithMetadata(infoUrl)
        val resolvedBase = resolveRedirectBase(infoResp.finalUrl, fallbackBase = base)
        parseXtreamSeriesInfoSeasons(
            infoText = infoResp.body,
            base = resolvedBase,
            username = username,
            password = password,
            seriesId = seriesId,
            seriesTitle = seriesTitle,
            fallbackSynopsis = fallbackSynopsis
        )
    }.recoverCatching { throwable ->
        val extracted = CredentialRedactor.extractUserInfo(source.serverUrl)
        val safeMessage = CredentialRedactor.redact(
            raw = throwable.message,
            sensitiveValues = listOfNotNull(
                source.username.takeIf { it.isNotBlank() },
                source.password.takeIf { it.isNotBlank() },
                extracted?.first?.takeIf { it.isNotBlank() },
                extracted?.second?.takeIf { it.isNotBlank() },
                source.serverUrl.takeIf { it.isNotBlank() }
            )
        ).ifBlank { "Falha ao carregar episódios da série." }
        throw IOException(safeMessage)
    }

    private suspend fun fetchM3uSource(source: IptvSource): RemoteSyncPayload {
        val m3uText = if (source.inlineM3u.isNotBlank()) {
            source.inlineM3u
        } else {
            val endpoint = CredentialRedactor.parseStreamEndpoint(source.serverUrl)
            networkGateway.fetchWithMetadata(endpoint.url, headers = endpoint.headers).body
        }

        val parsed = M3uParser.parse(source.id, m3uText)
        if (parsed.items.isEmpty()) {
            throw IOException("A lista M3U retornou vazia ou sem streams válidos.")
        }

        val epgEndpoint = source.epgUrl
            .takeIf { it.isNotBlank() }
            ?.let { CredentialRedactor.parseStreamEndpoint(it) }
            ?.takeIf { CredentialRedactor.isValidHttpUrl(it.url) }
        val epgUrl = epgEndpoint?.url ?: parsed.discoveredEpgUrl
        val epgPrograms = if (!epgUrl.isNullOrBlank()) {
            runCatching {
                XmltvParser.parse(
                    networkGateway.fetchWithMetadata(
                        url = epgUrl,
                        maxBytes = 20L * 1024L * 1024L,
                        headers = epgEndpoint?.headers.orEmpty()
                    ).body
                )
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
        if (source.hasCredentialDecryptionError) {
            throw IOException("Credencial protegida indisponível neste dispositivo. Reinsira usuário e senha em Fontes.")
        }
        val inputBase = CredentialRedactor.normalizeServerBaseUrl(source.serverUrl)
        if (!CredentialRedactor.isValidHttpUrl(inputBase)) {
            throw IOException("Servidor Xtream inválido.")
        }
        val fallbackCreds = CredentialRedactor.extractUserInfo(source.serverUrl)
        val username = source.username.ifBlank { fallbackCreds?.first.orEmpty() }
        val password = source.password.ifBlank { fallbackCreds?.second.orEmpty() }

        val authUrl = buildXtreamApiUrl(
            baseUrl = inputBase,
            username = username,
            password = password
        )

        // 1. Authenticate, validate account status, and track HTTP/HTTPS redirect target
        val authResponse = networkGateway.fetchWithMetadata(authUrl)
        val streamBase = resolveRedirectBase(authResponse.finalUrl, fallbackBase = inputBase)

        val authJson = JSONObject(authResponse.body)
        val userInfo = authJson.optJSONObject("user_info")
        val authFlag = userInfo?.optInt("auth", 0) ?: 0
        if (authFlag != 1) {
            throw IOException("Credenciais Xtream recusadas pelo servidor.")
        }
        val status = userInfo?.optCleanString("status").orEmpty()
        if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
            throw IOException("Conta Xtream com status \"$status\".")
        }
        val liveExt = resolvePreferredLiveFormat(userInfo?.optJSONArray("allowed_output_formats"))

        // 2. Fetch categories & stream indexes concurrently against the resolved base
        val liveCategoriesDeferred = async {
            fetchCategoryMap(buildXtreamApiUrl(streamBase, username, password, "get_live_categories"))
        }
        val vodCategoriesDeferred = async {
            fetchCategoryMap(buildXtreamApiUrl(streamBase, username, password, "get_vod_categories"))
        }
        val seriesCategoriesDeferred = async {
            fetchCategoryMap(buildXtreamApiUrl(streamBase, username, password, "get_series_categories"))
        }

        val liveStreamsDeferred = async {
            fetchStreamIndexArray(buildXtreamApiUrl(streamBase, username, password, "get_live_streams"))
        }
        val vodStreamsDeferred = async {
            fetchStreamIndexArray(buildXtreamApiUrl(streamBase, username, password, "get_vod_streams"))
        }
        val seriesListDeferred = async {
            fetchStreamIndexArray(buildXtreamApiUrl(streamBase, username, password, "get_series"))
        }

        val liveCategories = liveCategoriesDeferred.await()
        val vodCategories = vodCategoriesDeferred.await()
        val seriesCategories = seriesCategoriesDeferred.await()
        val liveArray = liveStreamsDeferred.await()
        val vodArray = vodStreamsDeferred.await()
        val seriesArray = seriesListDeferred.await()

        val rawEntries = mutableListOf<RawCatalogEntry>()

        // 3. Parse Live TV streams
        if (liveArray != null) {
            val count = minOf(liveArray.length(), MAX_XTREAM_STREAMS)
            for (i in 0 until count) {
                val obj = liveArray.optJSONObject(i) ?: continue
                val streamId = obj.optCleanString("stream_id").takeIf { it.isNotEmpty() } ?: continue
                val name = obj.optCleanString("name").ifBlank { "Canal $streamId" }
                val categoryId = obj.optCleanString("category_id")
                val categoryName = liveCategories[categoryId] ?: "TV ao Vivo"
                val epgId = obj.optCleanString("epg_channel_id").takeIf { it.isNotEmpty() }
                val icon = obj.optCleanString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val directEndpoint = obj.optCleanString("direct_source")
                    .takeIf { it.isNotEmpty() }
                    ?.let { CredentialRedactor.parseStreamEndpoint(it) }
                    ?.takeIf { CredentialRedactor.isValidHttpUrl(it.url) }
                val chNum = obj.optInt("num", i + 1)
                val streamUrl = directEndpoint?.url ?: buildXtreamStreamUrl(
                    baseUrl = streamBase,
                    streamKind = "live",
                    username = username,
                    password = password,
                    streamId = streamId,
                    extension = liveExt
                )
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = categoryName,
                    streamUrl = streamUrl,
                    logoUrl = icon,
                    epgChannelId = epgId,
                    channelNumber = chNum,
                    explicitType = MediaType.LIVE_CHANNEL,
                    httpHeaders = directEndpoint?.headers.orEmpty()
                )
            }
        }

        // 4. Parse VOD Movies
        if (vodArray != null) {
            val count = minOf(vodArray.length(), MAX_XTREAM_STREAMS)
            for (i in 0 until count) {
                val obj = vodArray.optJSONObject(i) ?: continue
                val streamId = obj.optCleanString("stream_id").takeIf { it.isNotEmpty() } ?: continue
                val name = obj.optCleanString("name").ifBlank { continue }
                val categoryId = obj.optCleanString("category_id")
                val categoryName = vodCategories[categoryId] ?: "Filmes"
                val rawExt = obj.optCleanString("container_extension")
                val declaredExt = sanitizeContainerExtension(rawExt, defaultExt = "")
                val ext = declaredExt.ifEmpty { "mp4" }
                val icon = obj.optCleanString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val directEndpoint = obj.optCleanString("direct_source")
                    .takeIf { it.isNotEmpty() }
                    ?.let { CredentialRedactor.parseStreamEndpoint(it) }
                    ?.takeIf { CredentialRedactor.isValidHttpUrl(it.url) }
                val rating = obj.optCleanString("rating").takeIf { it.isNotEmpty() && it != "0" }
                val addedMs = parseAddedTimestampMs(obj.optCleanString("added"))
                val durationMin = parseOptionalDurationMinutes(obj)
                val maturity = extractOptionalMaturity(obj)
                val streamUrl = directEndpoint?.url ?: buildXtreamStreamUrl(
                    baseUrl = streamBase,
                    streamKind = "movie",
                    username = username,
                    password = password,
                    streamId = streamId,
                    extension = ext
                )
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = categoryName,
                    streamUrl = streamUrl,
                    logoUrl = icon,
                    explicitType = MediaType.MOVIE,
                    rating = rating,
                    addedTimestampMs = addedMs,
                    httpHeaders = directEndpoint?.headers.orEmpty(),
                    durationMinutes = durationMin,
                    maturityRating = maturity,
                    explicitFormatTag = if (directEndpoint == null) {
                        formatTagFromExtension(declaredExt)
                    } else {
                        null
                    }
                )
            }
        }

        // 5. Parse all Series + bounded-concurrency prefetch for initial batch of episodes
        val seriesHeaders = mutableListOf<RawSeriesHeader>()
        if (seriesArray != null) {
            val seriesCount = minOf(seriesArray.length(), MAX_XTREAM_SERIES)
            val parsedMetadata = (0 until seriesCount).mapNotNull { i ->
                val obj = seriesArray.optJSONObject(i) ?: return@mapNotNull null
                val seriesId = obj.optCleanString("series_id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val seriesName = obj.optCleanString("name").ifBlank { return@mapNotNull null }
                val categoryId = obj.optCleanString("category_id")
                val categoryName = seriesCategories[categoryId] ?: "Séries"
                val cover = obj.optCleanString("cover").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val backdrop = extractBackdropUrl(obj)
                val plot = obj.optCleanString("plot").takeIf { it.isNotEmpty() }
                val genreRaw = obj.optCleanString("genre").takeIf { it.isNotEmpty() }
                val genres = genreRaw
                    ?.split(',', '/', ';')
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val year = CatalogGrouper.extractYear(obj.optCleanString("releaseDate"))
                    ?: CatalogGrouper.extractYear(seriesName)
                val rating = obj.optCleanString("rating").takeIf { it.isNotEmpty() && it != "0" }
                val addedMs = parseAddedTimestampMs(obj.optCleanString("last_modified"))
                val durationMin = obj.optInt("episode_run_time", 0).takeIf { it > 0 }
                val maturity = extractOptionalMaturity(obj)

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
                    addedTimestampMs = addedMs,
                    durationMinutes = durationMin,
                    maturityRating = maturity
                )
            }

            val orderedForPrefetch = parsedMetadata.sortedByDescending { it.addedTimestampMs }
            val prefetchLimit = minOf(orderedForPrefetch.size, PREFETCH_SERIES_INFO_COUNT)
            val semaphore = Semaphore(4)
            val prefetched = orderedForPrefetch.take(prefetchLimit).map { header ->
                async {
                    semaphore.withPermit {
                        val seasons = runCatching {
                            val infoUrl = buildXtreamApiUrl(
                                baseUrl = streamBase,
                                username = username,
                                password = password,
                                action = "get_series_info",
                                extraParams = mapOf("series_id" to header.seriesId)
                            )
                            val infoText = networkGateway.fetchText(infoUrl)
                            parseXtreamSeriesInfoSeasons(
                                infoText = infoText,
                                base = streamBase,
                                username = username,
                                password = password,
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
            if (orderedForPrefetch.size > prefetchLimit) {
                seriesHeaders += orderedForPrefetch.drop(prefetchLimit)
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
        val customEpgEndpoint = source.epgUrl
            .takeIf { it.isNotBlank() }
            ?.let { CredentialRedactor.parseStreamEndpoint(it) }
            ?.takeIf { CredentialRedactor.isValidHttpUrl(it.url) }
        val epgUrl = customEpgEndpoint?.url ?: buildXtreamXmltvUrl(streamBase, username, password)
        val epgPrograms = runCatching {
            XmltvParser.parse(
                networkGateway.fetchWithMetadata(
                    url = epgUrl,
                    maxBytes = 20L * 1024L * 1024L,
                    headers = customEpgEndpoint?.headers.orEmpty()
                ).body
            )
        }.getOrDefault(emptyList())

        RemoteSyncPayload(
            items = groupedItems,
            epgPrograms = epgPrograms,
            discoveredEpgUrl = customEpgEndpoint?.url
        )
    }

    private suspend fun fetchStreamIndexArray(url: String): JSONArray? {
        return try {
            val text = networkGateway.fetchText(url).trim()
            if (text.isEmpty()) return null
            JSONArray(text)
        } catch (e: NonRetryableHttpException) {
            if (e.code == 401 || e.code == 403) throw e
            null
        } catch (e: org.json.JSONException) {
            throw IOException("Resposta JSON incompleta ou inválida do servidor Xtream.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchCategoryMap(url: String): Map<String, String> = runCatching {
        val text = networkGateway.fetchText(url, maxBytes = 4L * 1024L * 1024L)
        val arr = JSONArray(text)
        buildMap {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optCleanString("category_id")
                val name = obj.optCleanString("category_name")
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    put(id, name)
                }
            }
        }
    }.getOrDefault(emptyMap())

    private fun resolvePreferredLiveFormat(allowedFormats: JSONArray?): String {
        if (allowedFormats == null || allowedFormats.length() == 0) return "m3u8"
        val list = List(allowedFormats.length()) { idx ->
            val raw = allowedFormats.optString(idx, "").trim().lowercase(Locale.ROOT)
            when {
                raw == "null" || raw.isEmpty() -> ""
                raw == "mpegts" || raw == "mpeg-ts" -> "ts"
                else -> raw
            }
        }.filter { it == "m3u8" || it == "ts" }
        return when {
            "m3u8" in list -> "m3u8"
            "ts" in list -> "ts"
            else -> "m3u8"
        }
    }

    private fun extractBackdropUrl(obj: JSONObject): String? {
        val arr = obj.optJSONArray("backdrop_path")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val candidate = arr.optString(i, "").trim()
                if (!candidate.equals("null", ignoreCase = true) &&
                    CredentialRedactor.isValidHttpUrl(candidate)
                ) {
                    return candidate
                }
            }
        }
        val single = obj.optCleanString("backdrop_path")
        return single.takeIf { CredentialRedactor.isValidHttpUrl(it) }
    }

    private fun parseAddedTimestampMs(raw: String?): Long {
        val num = raw?.trim()?.toLongOrNull() ?: return 0L
        return if (num in 1L..9_999_999_999L) num * 1000L else num
    }

    private fun parseXtreamSeriesInfoSeasons(
        infoText: String,
        base: String,
        username: String,
        password: String,
        seriesId: String,
        seriesTitle: String,
        fallbackSynopsis: String?
    ): List<Season> {
        val infoJson = JSONObject(infoText)
        val episodesObj = infoJson.optJSONObject("episodes") ?: return emptyList()
        val episodesBySeason = linkedMapOf<Int, MutableList<Episode>>()
        val seasonKeys = episodesObj.keys()
        while (seasonKeys.hasNext()) {
            val seasonKey = seasonKeys.next()
            val seasonNum = seasonKey.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
            val episodes = episodesBySeason.getOrPut(seasonNum) { mutableListOf() }
            for (eIdx in 0 until epArray.length()) {
                val epObj = epArray.optJSONObject(eIdx) ?: continue
                val epId = epObj.optCleanString("id").takeIf { it.isNotEmpty() } ?: continue
                val epNum = epObj.optInt("episode_num", eIdx + 1)
                val epTitle = epObj.optCleanString("title").ifBlank { "Episódio $epNum" }
                val infoObj = epObj.optJSONObject("info")
                val epPlot = infoObj?.optCleanString("plot")?.takeIf { it.isNotEmpty() }
                    ?: fallbackSynopsis?.takeIf { it.isNotBlank() }
                    ?: "Temporada $seasonNum, Episódio $epNum de $seriesTitle."
                val durationMin = infoObj?.let { parseOptionalDurationMinutes(it) } ?: 0
                val rawExt = epObj.optCleanString("container_extension")
                val declaredExt = sanitizeContainerExtension(rawExt, defaultExt = "")
                val ext = declaredExt.ifEmpty { "mp4" }
                val directEndpoint = epObj.optCleanString("direct_source")
                    .takeIf { it.isNotEmpty() }
                    ?.let { CredentialRedactor.parseStreamEndpoint(it) }
                    ?.takeIf { CredentialRedactor.isValidHttpUrl(it.url) }
                val streamUrl = directEndpoint?.url ?: buildXtreamStreamUrl(
                    baseUrl = base,
                    streamKind = "series",
                    username = username,
                    password = password,
                    streamId = epId,
                    extension = ext
                )
                val videoInfo = infoObj?.optJSONObject("video")
                val infoWidth = videoInfo?.optInt("width", 0) ?: 0
                val infoHeight = videoInfo?.optInt("height", 0) ?: 0
                val declaredFromVideoInfo = com.cinelume.iptv.domain.model.classifyVideoResolution(infoWidth, infoHeight)
                val declaredFromTitle = CatalogGrouper.detectQuality(epTitle)
                val epDeclaredQuality = if (declaredFromVideoInfo != com.cinelume.iptv.domain.model.VideoQuality.UNKNOWN) {
                    declaredFromVideoInfo
                } else {
                    declaredFromTitle
                }
                val epHdr = CatalogGrouper.detectHdrFormat(
                    rawTitle = "$epTitle ${videoInfo?.optCleanString("color_transfer").orEmpty()}"
                )
                val epFormatTag = if (directEndpoint == null) {
                    formatTagFromExtension(declaredExt).orEmpty()
                } else {
                    CatalogGrouper.detectFormatTag(directEndpoint.url)
                }
                episodes += Episode(
                    id = "xt_${seriesId}_s${seasonNum}e${epNum}_$epId",
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = epTitle,
                    synopsis = epPlot,
                    durationMinutes = durationMin,
                    streamUrl = streamUrl,
                    httpHeaders = directEndpoint?.headers.orEmpty(),
                    declaredQuality = epDeclaredQuality,
                    hdrFormat = epHdr,
                    declaredFormatTag = epFormatTag
                )
            }
        }
        return episodesBySeason.entries
            .filter { it.value.isNotEmpty() }
            .map { (seasonNum, eps) ->
                Season(
                    number = seasonNum,
                    title = "Temporada $seasonNum",
                    episodes = eps.distinctBy { it.id }.sortedBy { it.episodeNumber }
                )
            }
            .sortedBy { it.number }
    }

    private fun parseOptionalDurationMinutes(obj: JSONObject): Int? {
        val secs = obj.optInt("duration_secs", 0)
        if (secs >= 60) return secs / 60
        val rawDuration = obj.optCleanString("duration")
        if (rawDuration.isNotBlank()) {
            val parts = rawDuration.split(':').mapNotNull { it.trim().toIntOrNull() }
            if (parts.size == 3) {
                val mins = (parts[0] * 60) + parts[1]
                if (mins > 0) return mins
            } else if (parts.size == 2 && parts[0] > 0) {
                return parts[0]
            } else {
                rawDuration.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
            }
        }
        val runTime = obj.optInt("episode_run_time", 0)
        return runTime.takeIf { it > 0 }
    }

    private fun extractOptionalMaturity(obj: JSONObject): String? {
        val candidate = obj.optCleanString("mpaa_rating")
            .ifBlank { obj.optCleanString("age") }
            .ifBlank { obj.optCleanString("rating_age") }
        return candidate.takeIf { it.isNotBlank() && it != "0" }
    }

    private fun formatTagFromExtension(ext: String): String? = when (ext.lowercase(Locale.ROOT)) {
        "m3u8" -> "HLS"
        "mpd" -> "DASH"
        "ts" -> "MPEG-TS"
        "mkv" -> "MKV"
        "mp4" -> "MP4"
        "avi" -> "AVI"
        else -> null
    }

    companion object {
        private const val MAX_XTREAM_STREAMS = 15_000
        private const val MAX_XTREAM_SERIES = 8_000
        private const val PREFETCH_SERIES_INFO_COUNT = 16
        private val validExtensionRegex = Regex("^[a-z0-9]{1,8}$")

        internal fun JSONObject.optCleanString(key: String): String {
            if (!has(key) || isNull(key)) return ""
            val value = optString(key, "").trim()
            return if (value.equals("null", ignoreCase = true)) "" else value
        }

        internal fun sanitizeContainerExtension(rawExt: String?, defaultExt: String): String {
            val cleaned = rawExt
                ?.trim()
                ?.trimStart('.')
                ?.substringBefore('?')
                ?.substringBefore('&')
                ?.lowercase(Locale.ROOT)
                .orEmpty()
            return if (cleaned.isEmpty() ||
                cleaned == "null" ||
                cleaned == "none" ||
                !validExtensionRegex.matches(cleaned)
            ) {
                defaultExt
            } else {
                cleaned
            }
        }

        internal fun resolveRedirectBase(finalUrl: String, fallbackBase: String): String {
            val candidate = CredentialRedactor.normalizeServerBaseUrl(finalUrl)
            return if (CredentialRedactor.isValidHttpUrl(candidate)) candidate else fallbackBase
        }

        internal fun buildXtreamApiUrl(
            baseUrl: String,
            username: String,
            password: String,
            action: String? = null,
            extraParams: Map<String, String> = emptyMap()
        ): String {
            val cleanBase = CredentialRedactor.normalizeServerBaseUrl(baseUrl)
            val parsed = cleanBase.toHttpUrlOrNull()
                ?: throw IOException("Servidor Xtream inválido.")
            return parsed.newBuilder()
                .addPathSegment("player_api.php")
                .addQueryParameter("username", username)
                .addQueryParameter("password", password)
                .apply {
                    if (!action.isNullOrBlank()) {
                        addQueryParameter("action", action)
                    }
                    extraParams.forEach { (k, v) ->
                        addQueryParameter(k, v)
                    }
                }
                .build()
                .toString()
        }

        internal fun buildXtreamXmltvUrl(
            baseUrl: String,
            username: String,
            password: String
        ): String {
            val cleanBase = CredentialRedactor.normalizeServerBaseUrl(baseUrl)
            val parsed = cleanBase.toHttpUrlOrNull()
                ?: throw IOException("Servidor Xtream inválido.")
            return parsed.newBuilder()
                .addPathSegment("xmltv.php")
                .addQueryParameter("username", username)
                .addQueryParameter("password", password)
                .build()
                .toString()
        }

        /**
         * Uses OkHttp's RFC 3986 path segment encoder so spaces become `%20` (never `+`) and
         * special characters in credentials cannot corrupt Xtream stream path routing.
         */
        internal fun buildXtreamStreamUrl(
            baseUrl: String,
            streamKind: String,
            username: String,
            password: String,
            streamId: String,
            extension: String
        ): String {
            val cleanBase = CredentialRedactor.normalizeServerBaseUrl(baseUrl)
            val parsed = cleanBase.toHttpUrlOrNull()
                ?: throw IOException("Servidor Xtream inválido.")
            return parsed.newBuilder()
                .addPathSegment(streamKind)
                .addPathSegment(username)
                .addPathSegment(password)
                .addPathSegment("$streamId.$extension")
                .build()
                .toString()
        }
    }
}
