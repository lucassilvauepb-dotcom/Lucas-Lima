package com.cinelume.iptv

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.local.CredentialVault
import com.cinelume.iptv.data.local.SourceEntity
import com.cinelume.iptv.data.local.toCachedEntity
import com.cinelume.iptv.data.local.toDomain
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.remote.IptvNetworkGateway
import com.cinelume.iptv.data.remote.M3uParser
import com.cinelume.iptv.data.remote.NetworkTextResponse
import com.cinelume.iptv.data.remote.OkHttpIptvNetworkGateway
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.player.CineLumeMediaSourceConfig
import com.cinelume.iptv.player.CineLumeOkHttpDataSource
import com.cinelume.iptv.player.PlaybackAttemptPlanner
import com.cinelume.iptv.player.PlaybackCookieJar
import com.cinelume.iptv.ui.state.CineLumeViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Http401PlaybackDiagnosticTest {

    @Test
    fun xtreamUrlsEncodePathSegmentsWithPercent20HandleNullExtensionAndFollowRedirectBase() = runBlocking {
        val capturedUrls = mutableListOf<String>()
        val fakeGateway = object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String =
                fetchWithMetadata(url, maxBytes).body

            override suspend fun fetchWithMetadata(
                url: String,
                maxBytes: Long,
                headers: Map<String, String>
            ): NetworkTextResponse {
                capturedUrls += url
                return when {
                    url.contains("action=get_live_streams") -> NetworkTextResponse(
                        body = """[{"stream_id":"501","name":"Canal Teste HD","num":1}]""",
                        finalUrl = url
                    )
                    url.contains("action=get_vod_streams") -> NetworkTextResponse(
                        body = """[{"stream_id":"601","name":"Filme Null Ext [4K] Dublado","container_extension":null}]""",
                        finalUrl = url
                    )
                    url.contains("action=get_series_info") -> NetworkTextResponse(
                        body = """{"episodes":{"1":[{"id":"701","episode_num":1,"title":"Ep 1","container_extension":"null"}]}}""",
                        finalUrl = url
                    )
                    url.contains("action=get_series") -> NetworkTextResponse(
                        body = """[{"series_id":"88","name":"Serie Teste"}]""",
                        finalUrl = url
                    )
                    url.contains("xmltv.php") -> NetworkTextResponse("<tv/>", url)
                    url.contains("player_api.php") -> NetworkTextResponse(
                        body = """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["m3u8","ts"]}}""",
                        finalUrl = "https://edge-panel.example.net:8443/xtream/player_api.php?username=user+one&password=p@ss%201"
                    )
                    else -> NetworkTextResponse("", url)
                }
            }
        }

        // User accidentally pasted /player_api.php with trailing slash and space in username/password
        val source = IptvSource(
            id = "src_xt_401_diag",
            name = "Teste",
            type = SourceType.XTREAM,
            serverUrl = "http://user+one:p@portal.example.net:8080/xtream/player_api.php?username=old",
            username = "user one",
            password = "p@ss 1"
        )

        val payload = RemoteCatalogFetcher(fakeGateway).fetchSource(source).getOrThrow()

        // Catalog API call normalized base to /xtream and encoded query cleanly
        assertTrue(capturedUrls.first().startsWith("http://portal.example.net:8080/xtream/player_api.php?"))
        // Stream requests switched to redirected HTTPS edge base
        assertTrue(capturedUrls.any { it.startsWith("https://edge-panel.example.net:8443/xtream/player_api.php?") && it.contains("action=get_vod_streams") })

        val live = payload.items.first { it.mediaType == MediaType.LIVE_CHANNEL }
        val movie = payload.items.first { it.mediaType == MediaType.MOVIE }
        val series = payload.items.first { it.mediaType == MediaType.SERIES }
        val liveUrl = live.variants.first().streamUrl
        val movieUrl = movie.variants.first().streamUrl
        val epUrl = series.seasons.first().episodes.first().streamUrl

        // Path segments MUST use %20 (never '+') and preserve '@' encoded as '%40'
        assertEquals(
            "https://edge-panel.example.net:8443/xtream/live/user%20one/p%40ss%201/501.m3u8",
            liveUrl
        )
        assertFalse("URL path must never encode space as '+'", liveUrl.substringBefore('?').contains("+"))

        // JSON null / "null" container_extension MUST fall back to .mp4 (never .null)
        assertEquals(
            "https://edge-panel.example.net:8443/xtream/movie/user%20one/p%40ss%201/601.mp4",
            movieUrl
        )
        assertEquals(
            "https://edge-panel.example.net:8443/xtream/series/user%20one/p%40ss%201/701.mp4",
            epUrl
        )
    }

    @Test
    fun legacyCachedNullExtensionUrlsAndPipeHeadersRepairCleanlyInRoom() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CineLumeDatabase.createInMemory(context)
        try {
            val brokenMovie = MediaItem(
                id = "legacy_null_1",
                title = "Filme Antigo",
                tagline = "",
                synopsis = "",
                year = 2024,
                durationMinutes = 90,
                maturityRating = "12+",
                genres = listOf("Ação"),
                mediaType = MediaType.MOVIE,
                artPalette = ArtPalette(Color.Black, Color.DarkGray, Color.White, 1),
                variants = listOf(
                    MediaVariant(
                        id = "v1",
                        quality = VideoQuality.FULL_HD,
                        audioLabel = "Dublado",
                        isDubbed = true,
                        streamUrl = "https://panel.example.com/movie/u/p/991.null"
                    ),
                    MediaVariant(
                        id = "v2",
                        quality = VideoQuality.HD,
                        audioLabel = "Legendado",
                        isDubbed = false,
                        streamUrl = "https://cdn.example.com/vod/token+abc/play.mp4|User-Agent=CustomPlayer%2F2.0&Referer=https%3A%2F%2Fportal.example.com%2F"
                    )
                ),
                seasons = listOf(
                    Season(
                        number = 1,
                        title = "Temporada 1",
                        episodes = listOf(
                            com.cinelume.iptv.domain.model.Episode(
                                id = "ep1",
                                seasonNumber = 1,
                                episodeNumber = 1,
                                title = "Ep 1",
                                durationMinutes = 40,
                                synopsis = "",
                                streamUrl = "https://panel.example.com/series/u/p/777.null",
                                httpHeaders = mapOf("Origin" to "https://portal.example.com")
                            )
                        )
                    )
                )
            )

            db.dao().replaceCatalogIfValid(
                "src_1",
                listOf(brokenMovie.toCachedEntity("src_1", 0))
            )

            val restored = db.dao().getCachedMediaPage("src_1", 50, 0).first().toDomain(
                isFavorite = false,
                progressEntries = emptyList(),
                epgProgramsForChannel = emptyList(),
                nowMs = 0L
            )
            assertEquals("https://panel.example.com/movie/u/p/991.mp4", restored.variants[0].streamUrl)
            assertEquals("https://cdn.example.com/vod/token+abc/play.mp4", restored.variants[1].streamUrl)
            assertEquals(
                mapOf(
                    "User-Agent" to "CustomPlayer/2.0",
                    "Referer" to "https://portal.example.com/"
                ),
                restored.variants[1].httpHeaders
            )
            assertEquals(
                "https://panel.example.com/series/u/p/777.mp4",
                restored.seasons.first().episodes.first().streamUrl
            )
            assertEquals(
                mapOf("Origin" to "https://portal.example.com"),
                restored.seasons.first().episodes.first().httpHeaders
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun encryptedKeystoreFailureIsFlaggedInsteadOfSendingEmptyPassword() {
        val corruptedEnc = "enc:v1:invalid_base64_payload_$$$"
        assertTrue(CredentialVault.isEncrypted(corruptedEnc))
        assertNull(CredentialVault.decryptOrNull(corruptedEnc))

        val entity = SourceEntity(
            id = "src_corrupt",
            name = "Xtream",
            type = SourceType.XTREAM.name,
            serverUrl = "https://panel.example.com/player_api.php",
            username = "joao",
            password = corruptedEnc,
            inlineM3u = "",
            epgUrl = "",
            lastSyncMs = 0L,
            lastSyncItemCount = 0,
            lastSyncStatus = ""
        )
        val domain = entity.toDomain()
        assertEquals("https://panel.example.com", domain.serverUrl)
        assertTrue(domain.hasCredentialDecryptionError)
        assertEquals("", domain.password)

        runBlocking {
            val result = RemoteCatalogFetcher(object : IptvNetworkGateway {
                override suspend fun fetchText(url: String, maxBytes: Long): String {
                    fail("Must not send blank credentials to server when decryption fails")
                    return ""
                }
            }).fetchSource(domain)
            assertTrue(result.isFailure)
        }
    }

    @Test
    fun m3uParserPreservesVlcKodiAndPipeHeadersThroughViewModelPlaybackRequest() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="Esportes" http-user-agent="M3UAgent/1.0" http-referrer="https://m3u.ref/",Canal Privado [FHD]
            #EXTVLCOPT:http-user-agent=VLC/3.0.20
            #EXTVLCOPT:http-origin=https://player.origin.test
            #KODIPROP:inputstream.adaptive.stream_headers=Cookie=auth_tok=sig%2B123%3D&Referer=https://kodi.ref/
            https://stream.cdn.test/live/playlist.m3u8?token=a+b|Authorization=Bearer+tok123&User-Agent=PipeUA/9.0
        """.trimIndent()

        val items = M3uParser.parse("src_m3u", m3u).items
        assertEquals(1, items.size)
        val variant = items.first().variants.first()
        // Query '+' inside token=a+b must NOT be altered, pipe suffix must be stripped into headers
        assertEquals("https://stream.cdn.test/live/playlist.m3u8?token=a+b", variant.streamUrl)
        assertEquals("PipeUA/9.0", variant.httpHeaders["User-Agent"])
        assertEquals("https://kodi.ref/", variant.httpHeaders["Referer"])
        assertEquals("https://player.origin.test", variant.httpHeaders["Origin"])
        assertEquals("auth_tok=sig+123=", variant.httpHeaders["Cookie"])
        assertEquals("Bearer+tok123", variant.httpHeaders["Authorization"])

        val req = CineLumeViewModel.buildPlaybackRequest(items.first(), selectedVariant = variant)!!
        assertEquals(variant.streamUrl, req.streamUrl)
        assertEquals("PipeUA/9.0", req.httpHeaders["User-Agent"])
        assertEquals("https://kodi.ref/", req.httpHeaders["Referer"])
    }

    @Test
    fun okHttpDataSourcePreservesCookiesCustomHeadersBasicAuthAcrossHttpToHttpsRedirectsAndPropagates401() {
        val recordedRequests = mutableListOf<okhttp3.Request>()
        val cookieJar = PlaybackCookieJar()

        // Local mock HTTP transport simulating:
        // 1) http://auth.stream.test/live/init.m3u8 -> 302 Location: https://auth.stream.test/cdn/live/playlist.m3u8 + Set-Cookie
        // 2) https://auth.stream.test/cdn/live/playlist.m3u8 -> validates Basic Auth, User-Agent, Referer, Origin, Cookie -> 200 OK
        // 3) https://auth.stream.test/cdn/live/seg1.ts -> validates Cookie from jar (no auth header leakage on cross-host if tested separately) -> 200 OK
        // 4) https://auth.stream.test/bad -> returns HTTP 401
        val baseClient = CineLumeOkHttpDataSource.buildPlaybackOkHttpClient(cookieJar)
        val transportClient = baseClient.newBuilder()
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                recordedRequests += req
                val url = req.url.toString()
                when {
                    url == "http://auth.stream.test/live/init.m3u8" -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "https://auth.stream.test/cdn/live/playlist.m3u8")
                            .header("Set-Cookie", "edge_sess=abc987; Path=/; HttpOnly")
                            .body(ByteArray(0).toResponseBody())
                            .build()
                    }
                    url == "https://auth.stream.test/cdn/live/playlist.m3u8" -> {
                        val okAuth = req.header("Authorization")?.startsWith("Basic ") == true
                        val okCookie = req.header("Cookie")?.contains("edge_sess=abc987") == true
                        val okUa = req.header("User-Agent") == OkHttpIptvNetworkGateway.DEFAULT_IPTV_USER_AGENT
                        val okRef = req.header("Referer") == "https://portal.test/"
                        val okRange = req.header("Range") == null // no forced Range: bytes=0-511 on open start
                        if (okAuth && okCookie && okUa && okRef && okRange) {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body("#EXTM3U\nseg1.ts\n".toResponseBody("application/vnd.apple.mpegurl".toMediaType()))
                                .build()
                        } else {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(401)
                                .message("Unauthorized")
                                .body(ByteArray(0).toResponseBody())
                                .build()
                        }
                    }
                    url == "https://auth.stream.test/cdn/live/seg1.ts" -> {
                        val hasSessionCookie = req.header("Cookie")?.contains("edge_sess=abc987") == true
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(if (hasSessionCookie) 200 else 401)
                            .message(if (hasSessionCookie) "OK" else "Unauthorized")
                            .body(byteArrayOf(0x47, 0x40, 0x00, 0x10).toResponseBody("video/mp2t".toMediaType()))
                            .build()
                    }
                    url == "https://auth.stream.test/bad" -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(401)
                            .message("Unauthorized")
                            .headers(Headers.headersOf("WWW-Authenticate", "Basic realm=\"IPTV\""))
                            .body("denied".toResponseBody())
                            .build()
                    }
                    else -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body(ByteArray(0).toResponseBody())
                            .build()
                    }
                }
            }
            .build()

        val dsFactory = CineLumeOkHttpDataSource.Factory(
            callFactory = transportClient,
            userAgent = OkHttpIptvNetworkGateway.DEFAULT_IPTV_USER_AGENT,
            streamHeadersProvider = { mapOf("Referer" to "https://portal.test/") }
        )

        // Step 1: Open HTTP manifest with userinfo + redirect to HTTPS + Set-Cookie
        val ds1 = dsFactory.createDataSource()
        val manifestSpec = DataSpec.Builder()
            .setUri(Uri.parse("http://user1:pass1@auth.stream.test/live/init.m3u8"))
            .build()
        val len1 = ds1.open(manifestSpec)
        assertTrue(len1 > 0)
        ds1.close()

        // Verify Authorization survived same-host HTTP->HTTPS redirect and cookies arrived on hop 2
        assertEquals(2, recordedRequests.size)
        assertNull("Userinfo must not stay in wire URL", recordedRequests[0].url.username.takeIf { it.isNotEmpty() })
        assertTrue(recordedRequests[1].header("Authorization")!!.startsWith("Basic "))
        assertTrue(recordedRequests[1].header("Cookie")!!.contains("edge_sess=abc987"))

        // Step 2: Subsequent HLS segment fetch automatically sends session cookie from PlaybackCookieJar
        val ds2 = dsFactory.createDataSource()
        ds2.open(DataSpec.Builder().setUri(Uri.parse("https://auth.stream.test/cdn/live/seg1.ts")).build())
        val buf = ByteArray(4)
        val bytes = ds2.read(buf, 0, 4)
        ds2.close()
        assertEquals(4, bytes)
        assertEquals(0x47.toByte(), buf[0])

        // Step 3: HTTP 401 propagates exact InvalidResponseCodeException(401) without retrying/looping
        val ds3 = dsFactory.createDataSource()
        try {
            ds3.open(DataSpec.Builder().setUri(Uri.parse("https://auth.stream.test/bad")).build())
            fail("Expected InvalidResponseCodeException for HTTP 401")
        } catch (ex: HttpDataSource.InvalidResponseCodeException) {
            assertEquals(401, ex.responseCode)
        } finally {
            ds3.close()
        }
    }

    @Test
    fun playbackPlannerStopsImmediatelyOnHttp401AndDifferentiatesHttpAndCodecErrors() {
        val planner = PlaybackAttemptPlanner(
            primaryUrl = "https://portal.example.com/live/u/p/101.m3u8",
            fallbackUrls = listOf("https://portal.example.com/live/u/p/102.m3u8")
        )
        // HTTP 401 must exhaust immediately — never loop or probe Chrome UA
        assertEquals(
            PlaybackAttemptPlanner.NextAction.Exhausted,
            planner.onFailure(isHttpAccessDenied = false, isHttpUnauthorized = true)
        )

        // Custom stream User-Agent skips browser-UA retry on 403 and advances directly to fallback
        val customUaUrl = "https://edge.example.com/a.m3u8"
        val customPlanner = PlaybackAttemptPlanner(
            primaryUrl = customUaUrl,
            fallbackUrls = listOf("https://edge.example.com/b.m3u8"),
            headerMap = mapOf(customUaUrl to mapOf("User-Agent" to "TiviMate/4.7"))
        )
        val next = customPlanner.onFailure(isHttpAccessDenied = true, isHttpUnauthorized = false)
        assertTrue(next is PlaybackAttemptPlanner.NextAction.Retry)
        assertEquals("https://edge.example.com/b.m3u8", (next as PlaybackAttemptPlanner.NextAction.Retry).url)
        assertFalse(next.useBrowserUserAgent)

        val spec = DataSpec.Builder().setUri(Uri.parse("https://cdn.example.com/a.mp4")).build()
        fun httpEx(code: Int) = PlaybackException(
            "HTTP $code",
            HttpDataSource.InvalidResponseCodeException(code, "", null, emptyMap(), spec, ByteArray(0)),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )

        assertTrue(CineLumeMediaSourceConfig.isHttpUnauthorized(httpEx(401)))
        assertFalse(CineLumeMediaSourceConfig.isHttpForbidden(httpEx(401)))
        assertEquals("Autenticação recusada (HTTP 401)", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(httpEx(401)))
        assertEquals("Acesso recusado pelo servidor (HTTP 403)", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(httpEx(403)))
        assertEquals("Stream não encontrado (HTTP 404)", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(httpEx(404)))
        assertEquals("Limite de conexões simultâneas atingido (HTTP 429)", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(httpEx(429)))

        val timeoutEx = PlaybackException("timeout", SocketTimeoutException("timed out"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        assertEquals("Tempo esgotado ao carregar o stream", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(timeoutEx))

        val dnsEx = PlaybackException("dns", UnknownHostException("no host"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertEquals("Servidor inacessível ou sem internet", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(dnsEx))

        val codecEx = PlaybackException("codec", null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        assertEquals("Codec de vídeo ou áudio incompatível com este dispositivo", CineLumeMediaSourceConfig.formatPlaybackErrorDetail(codecEx))
    }

    @Test
    fun credentialRedactorScrubsAuthHeadersCookiesAndPipeSpecs() {
        val raw = "Authorization: Bearer superToken99 Cookie: sid=secretCookie123 https://cdn.test/live/u1/p1/55.m3u8|User-Agent=UA&Cookie=tok=999"
        val redacted = CredentialRedactor.redact(raw)
        assertFalse(redacted.contains("superToken99"))
        assertFalse(redacted.contains("secretCookie123"))
        assertFalse(redacted.contains("u1"))
        assertFalse(redacted.contains("p1"))
        assertFalse(redacted.contains("tok=999"))
        assertTrue(redacted.contains("[REDACTED]"))
    }
}
