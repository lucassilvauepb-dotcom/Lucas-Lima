package com.cinelume.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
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

    fun defaultMedia3UserAgent(context: Context): String =
        Util.getUserAgent(context.applicationContext, "CineLumeIPTV")

    fun buildDataSourceFactory(
        context: Context,
        useBrowserFallbackUserAgent: Boolean = false
    ): DataSource.Factory {
        val appContext = context.applicationContext
        val userAgent = if (useBrowserFallbackUserAgent) {
            BROWSER_COMPAT_USER_AGENT
        } else {
            defaultMedia3UserAgent(appContext)
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(mapOf("Accept" to "*/*"))
        return DefaultDataSource.Factory(appContext, httpFactory)
    }

    fun extractHttpResponseCode(error: PlaybackException): Int? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
            depth++
        }
        return null
    }

    fun isHttpForbiddenOrUnauthorized(error: PlaybackException): Boolean {
        val code = extractHttpResponseCode(error)
        return code == 403 || code == 401
    }

    fun formatPlaybackErrorDetail(error: PlaybackException): String {
        val httpCode = extractHttpResponseCode(error)
        if (httpCode != null) {
            return when (httpCode) {
                401 -> "Autenticação recusada (HTTP 401)"
                403 -> "Acesso recusado pelo servidor (HTTP 403)"
                404 -> "Stream não encontrado (HTTP 404)"
                in 500..599 -> "Servidor de mídia indisponível (HTTP $httpCode)"
                else -> "Erro HTTP $httpCode"
            }
        }
        var current: Throwable? = error.cause
        var depth = 0
        while (current != null && depth < 6) {
            when (current) {
                is UnknownHostException -> return "Servidor inacessível ou sem internet"
                is SocketTimeoutException -> return "Tempo esgotado ao carregar o stream"
                is HttpDataSource.HttpDataSourceException -> return "Falha de conexão com o stream"
                is IOException -> break
            }
            current = current.cause
            depth++
        }
        return error.errorCodeName
            .replace('_', ' ')
            .lowercase(Locale.ROOT)
            .replaceFirstChar { it.uppercase() }
    }
}

/**
 * Pure state machine managing fallback attempts when a stream fails with HTTP 403/401
 * or source errors: first tries a browser-compatible User-Agent for the primary URL,
 * then advances through authorized fallback URLs before surfacing an error.
 */
internal class PlaybackAttemptPlanner(
    primaryUrl: String,
    fallbackUrls: List<String>
) {
    private val candidates: List<String> = (listOf(primaryUrl) + fallbackUrls)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    private var candidateIndex: Int = 0
    private var triedBrowserUaOnCurrent: Boolean = false

    val currentUrl: String
        get() = candidates.getOrElse(candidateIndex) { "" }

    val useBrowserUserAgent: Boolean
        get() = triedBrowserUaOnCurrent

    sealed interface NextAction {
        data class Retry(val url: String, val useBrowserUserAgent: Boolean) : NextAction
        data object Exhausted : NextAction
    }

    fun onFailure(isHttpAccessDenied: Boolean): NextAction {
        val current = candidates.getOrNull(candidateIndex) ?: return NextAction.Exhausted
        val isRemoteHttp = current.startsWith("http://", ignoreCase = true) ||
            current.startsWith("https://", ignoreCase = true)
        if (isHttpAccessDenied && isRemoteHttp && !triedBrowserUaOnCurrent) {
            triedBrowserUaOnCurrent = true
            return NextAction.Retry(url = current, useBrowserUserAgent = true)
        }
        val nextIndex = candidateIndex + 1
        return if (nextIndex < candidates.size) {
            candidateIndex = nextIndex
            triedBrowserUaOnCurrent = false
            NextAction.Retry(url = candidates[nextIndex], useBrowserUserAgent = false)
        } else {
            NextAction.Exhausted
        }
    }
}

/**
 * Lightweight preflight checker using Range GET so HTTP 403/404 streams switch to
 * a compatible User-Agent or fallback URL before ExoPlayer logs an internal error.
 */
internal object StreamUrlProber {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3_500, TimeUnit.MILLISECONDS)
            .readTimeout(3_500, TimeUnit.MILLISECONDS)
            .callTimeout(5_000, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build()
    }

    enum class ProbeOutcome {
        PLAYABLE,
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
                    // Network error (e.g. offline or socket block) — let ExoPlayer handle primary or error
                    return@withContext ProbeResolution.Ready(currentUrl, useBrowserUa)
                }
                ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED -> {
                    when (val next = planner.onFailure(isHttpAccessDenied = true)) {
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
                    when (val next = planner.onFailure(isHttpAccessDenied = false)) {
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
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .header("Range", "bytes=0-511")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val code = resp.code
                val outcome = when (code) {
                    in 200..299, 416 -> ProbeOutcome.PLAYABLE
                    401, 403 -> ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED
                    404, 410 -> ProbeOutcome.UNAVAILABLE
                    in 500..599 -> ProbeOutcome.UNAVAILABLE
                    else -> ProbeOutcome.PLAYABLE
                }
                ProbeResult(outcome = outcome, httpCode = code)
            }
        } catch (_: IOException) {
            ProbeResult(ProbeOutcome.NETWORK_ERROR)
        } catch (_: IllegalArgumentException) {
            ProbeResult(ProbeOutcome.UNAVAILABLE)
        }
    }
}
