package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class RemoteSyncPayload(
    val items: List<MediaItem>,
    val epgPrograms: List<EpgProgram>,
    val discoveredEpgUrl: String? = null
)

interface IptvNetworkGateway {
    suspend fun fetchText(url: String, maxBytes: Long = 12L * 1024L * 1024L): String
}

class OkHttpIptvNetworkGateway : IptvNetworkGateway {

    // No HttpLoggingInterceptor attached — IPTV URLs/credentials never enter logs.
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun fetchText(url: String, maxBytes: Long): String = withContext(Dispatchers.IO) {
        if (!CredentialRedactor.isValidHttpUrl(url)) {
            throw IOException("URL inválida (permitido apenas HTTP ou HTTPS).")
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "CineLumeIPTV/1.0 (Android)")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Servidor respondeu com HTTP ${response.code}.")
            }
            val body = response.body ?: throw IOException("Resposta vazia do servidor.")
            val source = body.source()
            source.request(maxBytes + 1)
            val bytes = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes))
            bytes.toString(Charsets.UTF_8)
        }
    }
}

/**
 * Fetches and parses M3U playlists, Xtream Codes Player API endpoints, and XMLTV EPG guides.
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
        // Strip any accidental credential leak from exception messages before returning
        val safeMessage = CredentialRedactor.redact(throwable.message)
            .ifBlank { "Falha ao sincronizar a fonte remota." }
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
                XmltvParser.parse(networkGateway.fetchText(epgUrl, maxBytes = 16L * 1024L * 1024L))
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

    private suspend fun fetchXtreamSource(source: IptvSource): RemoteSyncPayload {
        val base = CredentialRedactor.normalizeServerBaseUrl(source.serverUrl)
        if (!CredentialRedactor.isValidHttpUrl(base)) {
            throw IOException("Servidor Xtream inválido.")
        }
        val encUser = URLEncoder.encode(source.username, "UTF-8")
        val encPass = URLEncoder.encode(source.password, "UTF-8")
        val apiBase = "$base/player_api.php?username=$encUser&password=$encPass"

        // 1. Authenticate account
        val authJson = JSONObject(networkGateway.fetchText(apiBase))
        val userInfo = authJson.optJSONObject("user_info")
        val authFlag = userInfo?.optInt("auth", 0) ?: 0
        if (authFlag != 1) {
            throw IOException("Credenciais Xtream recusadas pelo servidor.")
        }

        val rawEntries = mutableListOf<RawCatalogEntry>()

        // 2. Fetch Live TV streams
        runCatching {
            val liveArray = JSONArray(networkGateway.fetchText("$apiBase&action=get_live_streams"))
            for (i in 0 until minOf(liveArray.length(), 400)) {
                val obj = liveArray.optJSONObject(i) ?: continue
                val streamId = obj.optString("stream_id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").trim().ifBlank { "Canal $streamId" }
                val epgId = obj.optString("epg_channel_id").takeIf { it.isNotBlank() }
                val icon = obj.optString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val chNum = obj.optInt("num", i + 1)
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = "TV ao Vivo",
                    streamUrl = "$base/live/$encUser/$encPass/$streamId.m3u8",
                    logoUrl = icon,
                    epgChannelId = epgId,
                    channelNumber = chNum,
                    explicitType = MediaType.LIVE_CHANNEL
                )
            }
        }

        // 3. Fetch VOD Movies (automatically grouped into single poster with quality/language variants)
        runCatching {
            val vodArray = JSONArray(networkGateway.fetchText("$apiBase&action=get_vod_streams"))
            for (i in 0 until minOf(vodArray.length(), 600)) {
                val obj = vodArray.optJSONObject(i) ?: continue
                val streamId = obj.optString("stream_id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").trim().ifBlank { continue }
                val ext = obj.optString("container_extension").ifBlank { "mp4" }
                val icon = obj.optString("stream_icon").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                rawEntries += RawCatalogEntry(
                    rawTitle = name,
                    groupTitle = "Filmes",
                    streamUrl = "$base/movie/$encUser/$encPass/$streamId.$ext",
                    logoUrl = icon,
                    explicitType = MediaType.MOVIE
                )
            }
        }

        // 4. Fetch Series + first batch of seasons/episodes
        runCatching {
            val seriesArray = JSONArray(networkGateway.fetchText("$apiBase&action=get_series"))
            for (i in 0 until minOf(seriesArray.length(), 25)) {
                val obj = seriesArray.optJSONObject(i) ?: continue
                val seriesId = obj.optString("series_id").takeIf { it.isNotBlank() } ?: continue
                val seriesName = obj.optString("name").trim().ifBlank { continue }
                val cover = obj.optString("cover").takeIf { CredentialRedactor.isValidHttpUrl(it) }
                val plot = obj.optString("plot").takeIf { it.isNotBlank() }

                runCatching {
                    val infoJson = JSONObject(
                        networkGateway.fetchText("$apiBase&action=get_series_info&series_id=$seriesId")
                    )
                    val episodesObj = infoJson.optJSONObject("episodes") ?: return@runCatching
                    val seasonKeys = episodesObj.keys()
                    while (seasonKeys.hasNext()) {
                        val seasonKey = seasonKeys.next()
                        val seasonNum = seasonKey.toIntOrNull() ?: 1
                        val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
                        for (eIdx in 0 until epArray.length()) {
                            val epObj = epArray.optJSONObject(eIdx) ?: continue
                            val epId = epObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                            val epNum = epObj.optInt("episode_num", eIdx + 1)
                            val epTitle = epObj.optString("title").trim()
                            val ext = epObj.optString("container_extension").ifBlank { "mp4" }
                            val epTag = "S${seasonNum.toString().padStart(2, '0')}E${epNum.toString().padStart(2, '0')}"
                            rawEntries += RawCatalogEntry(
                                rawTitle = "$seriesName $epTag - ${epTitle.ifBlank { "Episódio $epNum" }}",
                                groupTitle = "Séries",
                                streamUrl = "$base/series/$encUser/$encPass/$epId.$ext",
                                logoUrl = cover,
                                synopsis = plot,
                                explicitType = MediaType.SERIES
                            )
                        }
                    }
                }
            }
        }

        val groupedItems = CatalogGrouper.groupEntries(source.id, rawEntries)
        if (groupedItems.isEmpty()) {
            throw IOException("A conta Xtream retornou um catálogo vazio ou incompleto.")
        }

        // 5. Fetch XMLTV EPG (custom URL or Xtream built-in xmltv.php)
        val epgUrl = source.epgUrl.takeIf { CredentialRedactor.isValidHttpUrl(it) }
            ?: "$base/xmltv.php?username=$encUser&password=$encPass"
        val epgPrograms = runCatching {
            XmltvParser.parse(networkGateway.fetchText(epgUrl, maxBytes = 16L * 1024L * 1024L))
        }.getOrDefault(emptyList())

        return RemoteSyncPayload(
            items = groupedItems,
            epgPrograms = epgPrograms,
            discoveredEpgUrl = source.epgUrl.ifBlank { null }
        )
    }
}
