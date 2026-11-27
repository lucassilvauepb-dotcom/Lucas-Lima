package com.cinelume.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.AdtsExtractor
import com.cinelume.iptv.data.remote.OkHttpIptvNetworkGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
internal object CineLumeMediaSourceConfig {

    const val BROWSER_COMPAT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun defaultMedia3UserAgent(@Suppress("UNUSED_PARAMETER") context: Context): String =
        OkHttpIptvNetworkGateway.DEFAULT_IPTV_USER_AGENT

    fun buildDataSourceFactory(
        context: Context,
        useBrowserFallbackUserAgent: Boolean = false,
        cookieJar: PlaybackCookieJar = PlaybackCookieJar(),
        streamHeadersProvider: () -> Map<String, String> = { emptyMap() }
    ): DataSource.Factory {
        val appContext = context.applicationContext
        val userAgent = if (useBrowserFallbackUserAgent) {
            BROWSER_COMPAT_USER_AGENT
        } else {
            defaultMedia3UserAgent(appContext)
        }
        val okHttpClient = CineLumeOkHttpDataSource.buildPlaybackOkHttpClient(cookieJar)
        val httpFactory = CineLumeOkHttpDataSource.Factory(
            callFactory = okHttpClient,
            userAgent = userAgent,
            streamHeadersProvider = streamHeadersProvider
        ).setDefaultRequestProperties(mapOf("Accept" to "*/*"))
        return DefaultDataSource.Factory(appContext, httpFactory)
    }

    fun buildMediaSourceFactory(dataSourceFactory: DataSource.Factory): DefaultMediaSourceFactory {
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setAdtsExtractorFlags(AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
        return DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
    }

    fun extractHttpResponseCode(error: PlaybackException): Int? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 10) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
            depth++
        }
        return null
    }

    fun isHttpUnauthorized(error: PlaybackException): Boolean =
        extractHttpResponseCode(error) == 401

    fun isHttpForbidden(error: PlaybackException): Boolean =
        extractHttpResponseCode(error) == 403

    fun isHttpForbiddenOrUnauthorized(error: PlaybackException): Boolean {
        val code = extractHttpResponseCode(error)
        return code == 403 || code == 401
    }

    fun isCodecOrFormatError(error: PlaybackException): Boolean {
        if (error.errorCode in setOf(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
            )
        ) {
            return true
        }
        var current: Throwable? = error.cause
        var depth = 0
        while (current != null && depth < 8) {
            if (current is MediaCodecRenderer.DecoderInitializationException ||
                current is UnrecognizedInputFormatException
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    fun formatPlaybackErrorDetail(error: PlaybackException): String {
        val httpCode = extractHttpResponseCode(error)
        if (httpCode != null) {
            return when (httpCode) {
                401 -> "Autenticação recusada (HTTP 401)"
                403 -> "Acesso recusado pelo servidor (HTTP 403)"
                404 -> "Stream não encontrado (HTTP 404)"
                410 -> "Link expirado ou removido (HTTP 410)"
                429 -> "Limite de conexões simultâneas atingido (HTTP 429)"
                in 500..599 -> "Servidor de mídia indisponível (HTTP $httpCode)"
                else -> "Erro HTTP $httpCode"
            }
        }
        if (error.errorCode in setOf(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
            )
        ) {
            return "Codec de vídeo ou áudio incompatível com este dispositivo"
        }
        if (error.errorCode in setOf(
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
            )
        ) {
            return "Formato ou container de vídeo incompatível"
        }

        var current: Throwable? = error.cause
        var depth = 0
        while (current != null && depth < 8) {
            when (current) {
                is MediaCodecRenderer.DecoderInitializationException ->
                    return "Codec de vídeo ou áudio incompatível com este dispositivo"
                is UnrecognizedInputFormatException ->
                    return "Formato ou container de vídeo incompatível"
                is UnknownHostException ->
                    return "Servidor inacessível ou sem internet"
                is SocketTimeoutException ->
                    return "Tempo esgotado ao carregar o stream"
                is HttpDataSource.HttpDataSourceException ->
                    return "Falha de conexão com o stream"
                is IOException -> break
            }
            current = current.cause
            depth++
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Tempo esgotado ao carregar o stream"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                "Servidor inacessível ou sem internet"
            else -> error.errorCodeName
                .replace('_', ' ')
                .lowercase(Locale.ROOT)
                .replaceFirstChar { it.uppercase() }
        }
    }
}

/**
 * Pure state machine managing bounded fallback attempts when a stream fails.
 * - HTTP 401 (Unauthorized): stops immediately to prevent credential lockouts or infinite retry loops.
 * - HTTP 403 (Forbidden): retries once with a browser-compatible User-Agent (if not already using an
 *   explicit custom stream User-Agent), then advances through distinct fallback URLs.
 * - HTTP 404/410/network/format errors: advances cleanly once per candidate URL.
 */
internal class PlaybackAttemptPlanner(
    primaryUrl: String,
    fallbackUrls: List<String>,
    private val headerMap: Map<String, Map<String, String>> = emptyMap()
) {
    private val candidates: List<String> = (listOf(primaryUrl) + fallbackUrls)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    private var candidateIndex: Int = 0
    private var triedBrowserUaOnCurrent: Boolean = false

    val currentUrl: String
        get() = candidates.getOrElse(candidateIndex) { "" }

    val currentHeaders: Map<String, String>
        get() = headerMap[currentUrl].orEmpty()

    val useBrowserUserAgent: Boolean
        get() = triedBrowserUaOnCurrent

    sealed interface NextAction {
        data class Retry(
            val url: String,
            val useBrowserUserAgent: Boolean,
            val headers: Map<String, String> = emptyMap()
        ) : NextAction
        data object Exhausted : NextAction
    }

    fun onFailure(
        isHttpAccessDenied: Boolean,
        isHttpUnauthorized: Boolean = false
    ): NextAction {
        if (isHttpUnauthorized) {
            // Never retry or loop on HTTP 401 authentication rejection
            return NextAction.Exhausted
        }
        val current = candidates.getOrNull(candidateIndex) ?: return NextAction.Exhausted
        val isRemoteHttp = current.startsWith("http://", ignoreCase = true) ||
            current.startsWith("https://", ignoreCase = true)
        val hasExplicitCustomUa = currentHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }
        if (isHttpAccessDenied && isRemoteHttp && !triedBrowserUaOnCurrent && !hasExplicitCustomUa) {
            triedBrowserUaOnCurrent = true
            return NextAction.Retry(
                url = current,
                useBrowserUserAgent = true,
                headers = currentHeaders
            )
        }
        val nextIndex = candidateIndex + 1
        return if (nextIndex < candidates.size) {
            candidateIndex = nextIndex
            triedBrowserUaOnCurrent = false
            val nextUrl = candidates[nextIndex]
            NextAction.Retry(
                url = nextUrl,
                useBrowserUserAgent = false,
                headers = headerMap[nextUrl].orEmpty()
            )
        } else {
            NextAction.Exhausted
        }
    }
}

/**
 * Optional utility for explicit stream diagnostics (NOT run before single-connection IPTV playback
 * to avoid double-connection HTTP 401 or tokenized redirect exhaustion).
 */
internal object StreamUrlProber {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3_500, TimeUnit.MILLISECONDS)
            .readTimeout(3_500, TimeUnit.MILLISECONDS)
            .callTimeout(5_000, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    enum class ProbeOutcome {
        PLAYABLE,
        UNAUTHORIZED,
        FORBIDDEN_OR_UNAUTHORIZED,
        UNAVAILABLE,
        NETWORK_ERROR
    }

    data class ProbeResult(
        val outcome: ProbeOutcome,
        val httpCode: Int? = null
    )

    sealed interface ProbeResolution {
        data class Ready(val url: String, val useBrowserUserAgent: Boolean) : ProbeResolution
        data class Failed(val httpCode: Int?) : ProbeResolution
    }

    suspend fun resolvePlayableAttempt(
        planner: PlaybackAttemptPlanner,
        defaultUserAgent: String,
        probeFn: suspend (url: String, userAgent: String) -> ProbeResult = { url, ua ->
            probeRemoteUrl(url, ua)
        }
    ): ProbeResolution = withContext(Dispatchers.IO) {
        var currentUrl = planner.currentUrl
        var useBrowserUa = planner.useBrowserUserAgent
        if (currentUrl.isBlank()) return@withContext ProbeResolution.Failed(null)
        if (!currentUrl.startsWith("http://", ignoreCase = true) &&
            !currentUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext ProbeResolution.Ready(currentUrl, false)
        }

        var lastHttpCode: Int? = null
        var steps = 0
        while (steps < 8) {
            steps++
            val ua = if (useBrowserUa) {
                CineLumeMediaSourceConfig.BROWSER_COMPAT_USER_AGENT
            } else {
                defaultUserAgent
            }
            val result = probeFn(currentUrl, ua)
            if (result.httpCode != null) {
                lastHttpCode = result.httpCode
            }
            when (result.outcome) {
                ProbeOutcome.PLAYABLE -> return@withContext ProbeResolution.Ready(currentUrl, useBrowserUa)
                ProbeOutcome.NETWORK_ERROR -> {
                    return@withContext ProbeResolution.Ready(currentUrl, useBrowserUa)
                }
                ProbeOutcome.UNAUTHORIZED -> {
                    return@withContext ProbeResolution.Failed(result.httpCode ?: 401)
                }
                ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED -> {
                    val isUnauth = result.httpCode == 401
                    when (val next = planner.onFailure(isHttpAccessDenied = !isUnauth, isHttpUnauthorized = isUnauth)) {
                        is PlaybackAttemptPlanner.NextAction.Retry -> {
                            currentUrl = next.url
                            useBrowserUa = next.useBrowserUserAgent
                        }
                        PlaybackAttemptPlanner.NextAction.Exhausted -> {
                            return@withContext ProbeResolution.Failed(lastHttpCode)
                        }
                    }
                }
                ProbeOutcome.UNAVAILABLE -> {
                    when (val next = planner.onFailure(isHttpAccessDenied = false, isHttpUnauthorized = false)) {
                        is PlaybackAttemptPlanner.NextAction.Retry -> {
                            currentUrl = next.url
                            useBrowserUa = next.useBrowserUserAgent
                        }
                        PlaybackAttemptPlanner.NextAction.Exhausted -> {
                            return@withContext ProbeResolution.Failed(lastHttpCode)
                        }
                    }
                }
            }
        }
        ProbeResolution.Ready(currentUrl, useBrowserUa)
    }

    private fun probeRemoteUrl(url: String, userAgent: String): ProbeResult {
        return try {
            val endpoint = com.cinelume.iptv.data.remote.CredentialRedactor.parseStreamEndpoint(url)
            val reqBuilder = Request.Builder()
                .url(endpoint.url)
                .header("Accept", "*/*")
                .header("Range", "bytes=0-511")
                .get()
            var hasUa = false
            endpoint.headers.forEach { (k, v) ->
                if (k.equals("User-Agent", ignoreCase = true)) {
                    hasUa = true
                }
                reqBuilder.header(k, v)
            }
            if (!hasUa) {
                reqBuilder.header("User-Agent", userAgent)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                val outcome = when (code) {
                    in 200..299, 416 -> ProbeOutcome.PLAYABLE
                    401 -> ProbeOutcome.UNAUTHORIZED
                    403 -> ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED
                    404, 410 -> ProbeOutcome.UNAVAILABLE
                    in 500..599 -> ProbeOutcome.UNAVAILABLE
                    else -> ProbeOutcome.PLAYABLE
                }
                ProbeResult(outcome = outcome, httpCode = code)
            }
        } catch (_: IOException) {
            ProbeResult(outcome = ProbeOutcome.NETWORK_ERROR, httpCode = null)
        } catch (_: IllegalArgumentException) {
            ProbeResult(outcome = ProbeOutcome.UNAVAILABLE, httpCode = null)
        }
    }
}
