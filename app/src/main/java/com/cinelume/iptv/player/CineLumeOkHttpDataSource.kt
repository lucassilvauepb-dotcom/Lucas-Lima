package com.cinelume.iptv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpUtil
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.remote.OkHttpIptvNetworkGateway
import okhttp3.Call
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Thread-safe, memory-bounded session cookie jar for HLS manifests, 302 redirects,
 * and segment requests during playback. Never persists or logs sensitive cookies.
 */
class PlaybackCookieJar : CookieJar {
    private val lock = Any()
    private val cookies = ArrayList<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        synchronized(lock) {
            val now = System.currentTimeMillis()
            this.cookies.removeAll { existing ->
                existing.expiresAt < now || cookies.any { incoming ->
                    incoming.name == existing.name &&
                        incoming.domain == existing.domain &&
                        incoming.path == existing.path
                }
            }
            cookies.forEach { cookie ->
                if (cookie.expiresAt >= now) {
                    this.cookies.add(cookie)
                }
            }
            if (this.cookies.size > MAX_COOKIES) {
                val excess = this.cookies.size - MAX_COOKIES
                repeat(excess) { this.cookies.removeAt(0) }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            cookies.removeAll { it.expiresAt < now }
            return cookies.filter { it.matches(url) }
        }
    }

    fun clear() {
        synchronized(lock) {
            cookies.clear()
        }
    }

    companion object {
        private const val MAX_COOKIES = 128
    }
}

/**
 * OkHttp-backed Media3 HttpDataSource matching the catalog HTTP client stack so ExoPlayer
 * shares HTTP/HTTPS redirect behavior, session cookies, custom M3U headers (User-Agent, Referer,
 * Origin, Cookie, Authorization), and exact HTTP status reporting (401/403/404/429).
 * Never logs raw URLs, credentials, cookies, or headers.
 */
@OptIn(UnstableApi::class)
class CineLumeOkHttpDataSource private constructor(
    private val callFactory: Call.Factory,
    private val userAgent: String,
    private val defaultRequestProperties: HttpDataSource.RequestProperties?,
    private val streamHeadersProvider: () -> Map<String, String>
) : BaseDataSource(/* isNetwork = */ true), HttpDataSource {

    private val requestProperties = HttpDataSource.RequestProperties()
    private var currentDataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseByteStream: InputStream? = null
    private var opened = false
    private var bytesToRead: Long = 0L
    private var bytesRead: Long = 0L

    class Factory(
        private val callFactory: Call.Factory,
        private val userAgent: String = OkHttpIptvNetworkGateway.DEFAULT_IPTV_USER_AGENT,
        private val streamHeadersProvider: () -> Map<String, String> = { emptyMap() }
    ) : HttpDataSource.Factory {

        private val defaultRequestProperties = HttpDataSource.RequestProperties()

        override fun setDefaultRequestProperties(
            defaultRequestProperties: Map<String, String>
        ): HttpDataSource.Factory {
            this.defaultRequestProperties.clearAndSet(defaultRequestProperties)
            return this
        }

        override fun createDataSource(): HttpDataSource {
            return CineLumeOkHttpDataSource(
                callFactory = callFactory,
                userAgent = userAgent,
                defaultRequestProperties = defaultRequestProperties,
                streamHeadersProvider = streamHeadersProvider
            )
        }
    }

    override fun setRequestProperty(name: String, value: String) {
        requestProperties.set(name, value)
    }

    override fun clearRequestProperty(name: String) {
        requestProperties.remove(name)
    }

    override fun clearAllRequestProperties() {
        requestProperties.clear()
    }

    override fun getResponseCode(): Int = response?.takeIf { it.code > 0 }?.code ?: -1

    override fun getResponseHeaders(): Map<String, List<String>> =
        response?.headers?.toMultimap() ?: emptyMap()

    override fun getUri(): Uri? =
        response?.request?.url?.toString()?.let { Uri.parse(it) } ?: currentDataSpec?.uri

    override fun open(dataSpec: DataSpec): Long {
        currentDataSpec = dataSpec
        bytesRead = 0L
        bytesToRead = 0L
        transferInitializing(dataSpec)

        val request = makeRequest(dataSpec)
        val activeResponse = try {
            callFactory.newCall(request).execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }
        response = activeResponse
        val body = activeResponse.body
        responseByteStream = body?.byteStream()

        val responseCode = activeResponse.code
        if (!activeResponse.isSuccessful) {
            if (responseCode == 416) {
                val documentSize = HttpUtil.getDocumentSize(activeResponse.header("Content-Range"))
                if (dataSpec.position == documentSize) {
                    opened = true
                    transferStarted(dataSpec)
                    return if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else 0L
                }
            }
            val errorBody = runCatching {
                responseByteStream?.let { stream ->
                    val buffer = ByteArray(4096)
                    val read = stream.read(buffer)
                    if (read > 0) buffer.copyOf(read) else Util.EMPTY_BYTE_ARRAY
                } ?: Util.EMPTY_BYTE_ARRAY
            }.getOrDefault(Util.EMPTY_BYTE_ARRAY)
            val headersMap = activeResponse.headers.toMultimap()
            val statusMessage = activeResponse.message
            closeConnectionQuietly()
            val cause = if (responseCode == 416) {
                DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            } else {
                null
            }
            throw HttpDataSource.InvalidResponseCodeException(
                responseCode,
                statusMessage,
                cause,
                headersMap,
                dataSpec,
                errorBody
            )
        }

        val bytesToSkip = if (responseCode == 200 && dataSpec.position != 0L) {
            dataSpec.position
        } else {
            0L
        }

        val contentLength = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else {
            val resolvedLength = HttpUtil.getContentLength(
                activeResponse.header("Content-Length"),
                activeResponse.header("Content-Range")
            )
            if (resolvedLength != C.LENGTH_UNSET.toLong()) {
                resolvedLength - bytesToSkip
            } else {
                C.LENGTH_UNSET.toLong()
            }
        }
        bytesToRead = contentLength

        opened = true
        transferStarted(dataSpec)

        try {
            skipFully(bytesToSkip, dataSpec)
        } catch (e: HttpDataSource.HttpDataSourceException) {
            closeConnectionQuietly()
            throw e
        }

        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val bytesRemaining = bytesToRead - bytesRead
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            val boundedLength = min(length.toLong(), bytesRemaining).toInt()
            return readInternal(buffer, offset, boundedLength)
        }
        return readInternal(buffer, offset, length)
    }

    private fun readInternal(buffer: ByteArray, offset: Int, length: Int): Int {
        val stream = responseByteStream ?: return C.RESULT_END_OF_INPUT
        val readCount = try {
            stream.read(buffer, offset, length)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                Util.castNonNull(currentDataSpec),
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }
        if (readCount == -1) return C.RESULT_END_OF_INPUT
        bytesRead += readCount
        bytesTransferred(readCount)
        return readCount
    }

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
            closeConnectionQuietly()
        } else {
            closeConnectionQuietly()
        }
        currentDataSpec = null
    }

    private fun closeConnectionQuietly() {
        response?.close()
        response = null
        responseByteStream = null
    }

    private fun skipFully(bytesToSkip: Long, dataSpec: DataSpec) {
        if (bytesToSkip == 0L) return
        val stream = responseByteStream ?: return
        var remaining = bytesToSkip
        val skipBuffer = ByteArray(4096)
        while (remaining > 0L) {
            if (Thread.currentThread().isInterrupted) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    InterruptedIOException(),
                    dataSpec,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN
                )
            }
            val toRead = min(remaining, skipBuffer.size.toLong()).toInt()
            val read = try {
                stream.read(skipBuffer, 0, toRead)
            } catch (e: IOException) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    dataSpec,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN
                )
            }
            if (read == -1) {
                throw HttpDataSource.HttpDataSourceException(
                    dataSpec,
                    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN
                )
            }
            remaining -= read
            bytesTransferred(read)
        }
    }

    private fun makeRequest(dataSpec: DataSpec): Request {
        val rawSpecUrl = dataSpec.uri.toString()
        val endpoint = CredentialRedactor.parseStreamEndpoint(rawSpecUrl)
        val parsedUrl = endpoint.url.toHttpUrlOrNull()
            ?: throw HttpDataSource.HttpDataSourceException(
                "Invalid stream URI",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )

        val headers = linkedMapOf<String, String>()
        defaultRequestProperties?.snapshot?.forEach { (k, v) ->
            CredentialRedactor.canonicalizeHeaderName(k)?.let { canon ->
                CredentialRedactor.sanitizeHeaderValue(v)?.let { headers[canon] = it }
            }
        }
        streamHeadersProvider().forEach { (k, v) ->
            CredentialRedactor.canonicalizeHeaderName(k)?.let { canon ->
                CredentialRedactor.sanitizeHeaderValue(v)?.let { headers[canon] = it }
            }
        }
        endpoint.headers.forEach { (k, v) ->
            CredentialRedactor.canonicalizeHeaderName(k)?.let { canon ->
                CredentialRedactor.sanitizeHeaderValue(v)?.let { headers[canon] = it }
            }
        }
        requestProperties.snapshot.forEach { (k, v) ->
            CredentialRedactor.canonicalizeHeaderName(k)?.let { canon ->
                CredentialRedactor.sanitizeHeaderValue(v)?.let { headers[canon] = it }
            }
        }
        dataSpec.httpRequestHeaders.forEach { (k, v) ->
            CredentialRedactor.canonicalizeHeaderName(k)?.let { canon ->
                CredentialRedactor.sanitizeHeaderValue(v)?.let { headers[canon] = it }
            }
        }

        if (!headers.containsKey("User-Agent")) {
            headers["User-Agent"] = userAgent
        }
        if (!headers.containsKey("Accept")) {
            headers["Accept"] = "*/*"
        }
        if (!headers.containsKey("Authorization") &&
            (parsedUrl.username.isNotEmpty() || parsedUrl.password.isNotEmpty())
        ) {
            headers["Authorization"] = Credentials.basic(
                username = parsedUrl.username,
                password = parsedUrl.password,
                charset = Charsets.UTF_8
            )
        }

        val cleanRequestUrl = if (parsedUrl.username.isNotEmpty() || parsedUrl.password.isNotEmpty()) {
            parsedUrl.newBuilder().username("").password("").build()
        } else {
            parsedUrl
        }

        val reqBuilder = Request.Builder().url(cleanRequestUrl)
        headers.forEach { (name, value) ->
            reqBuilder.header(name, value)
        }

        val rangeHeader = HttpUtil.buildRangeRequestHeader(dataSpec.position, dataSpec.length)
        if (rangeHeader != null) {
            reqBuilder.header("Range", rangeHeader)
        }
        if (!dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) {
            reqBuilder.header("Accept-Encoding", "identity")
        }

        val body = when {
            dataSpec.httpBody != null -> dataSpec.httpBody!!.toRequestBody(null)
            dataSpec.httpMethod == DataSpec.HTTP_METHOD_POST -> Util.EMPTY_BYTE_ARRAY.toRequestBody(null)
            else -> null
        }
        reqBuilder.method(dataSpec.httpMethodString, body)
        return reqBuilder.build()
    }

    companion object {
        private const val MAX_REDIRECTS = 15

        fun buildPlaybackOkHttpClient(cookieJar: CookieJar): OkHttpClient {
            // OkHttp's internal RetryAndFollowUpInterceptor strips Authorization across scheme changes
            // (HTTP -> HTTPS). By handling redirects in an application interceptor (which runs outside
            // BridgeInterceptor), BridgeInterceptor still saves/sends CookieJar cookies on every hop
            // while same-host HTTP -> HTTPS redirects retain Authorization and custom stream headers.
            val redirectInterceptor = Interceptor { chain ->
                val initialRequest = chain.request()
                val initialAuth = initialRequest.header("Authorization")
                val initialHost = initialRequest.url.host
                var currentRequest = initialRequest
                var response = chain.proceed(currentRequest)
                var hops = 0
                while (response.isRedirect && hops < MAX_REDIRECTS) {
                    val location = response.header("Location") ?: break
                    val targetUrl = currentRequest.url.resolve(location) ?: break
                    val statusCode = response.code
                    val previousUrl = currentRequest.url
                    response.close()

                    val reqBuilder = currentRequest.newBuilder().url(targetUrl)
                    // Per RFC 9110, 303 (and 301/302 for non-GET/HEAD) switch to GET without body
                    if (statusCode == 303 ||
                        ((statusCode == 301 || statusCode == 302) &&
                            currentRequest.method != "GET" &&
                            currentRequest.method != "HEAD")
                    ) {
                        reqBuilder.method("GET", null)
                        reqBuilder.removeHeader("Transfer-Encoding")
                        reqBuilder.removeHeader("Content-Length")
                        reqBuilder.removeHeader("Content-Type")
                    }

                    val sameHost = targetUrl.host.equals(initialHost, ignoreCase = true)
                    val samePortOrSchemeUpgrade = targetUrl.port == previousUrl.port ||
                        (previousUrl.scheme == "http" && targetUrl.scheme == "https")
                    if (initialAuth != null && sameHost && samePortOrSchemeUpgrade) {
                        reqBuilder.header("Authorization", initialAuth)
                    } else if (!targetUrl.host.equals(previousUrl.host, ignoreCase = true)) {
                        reqBuilder.removeHeader("Authorization")
                    }

                    // Remove explicit Host header if any so OkHttp recalculates it for the redirect target
                    reqBuilder.removeHeader("Host")
                    currentRequest = reqBuilder.build()
                    response = chain.proceed(currentRequest)
                    hops++
                }
                response
            }

            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(false)
                .followSslRedirects(false)
                .cookieJar(cookieJar)
                .addInterceptor(redirectInterceptor)
                .build()
        }
    }
}
