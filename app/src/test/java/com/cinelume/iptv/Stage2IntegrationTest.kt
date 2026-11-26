package com.cinelume.iptv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.remote.IptvNetworkGateway
import com.cinelume.iptv.data.remote.M3uParser
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.data.remote.XmltvParser
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.VideoQuality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage2IntegrationTest {

    @Test
    fun m3uParserGroupsMovieVersionsIntoSinglePosterAndSeriesIntoSeasons() {
        val m3u = """
            #EXTM3U url-tvg="https://epg.example.org/guide.xml"
            #EXTINF:-1 tvg-id="canal1" tvg-chno="10" group-title="Canais Ao Vivo",CineLume News HD
            https://stream.example.org/live/news.m3u8
            #EXTINF:-1 group-title="Filmes 4K",Horizonte Estelar (2024) [4K] Dublado
            https://stream.example.org/vod/horizonte_4k_dub.mp4
            #EXTINF:-1 group-title="Filmes Full HD",Horizonte Estelar (2024) [FHD] Legendado
            https://stream.example.org/vod/horizonte_fhd_leg.mp4
            #EXTINF:-1 group-title="Filmes HD",Horizonte Estelar (2024) [HD] Dublado
            https://stream.example.org/vod/horizonte_hd_dub.mp4
            #EXTINF:-1 group-title="Séries",Crônicas da Neblina S01E01 - O Despertar
            https://stream.example.org/series/neblina_s01e01.mp4
            #EXTINF:-1 group-title="Séries",Crônicas da Neblina S01E02 - A Travessia
            https://stream.example.org/series/neblina_s01e02.mp4
            #EXTINF:-1 group-title="Séries",Crônicas da Neblina S02E01 - Retorno
            https://stream.example.org/series/neblina_s02e01.mp4
        """.trimIndent()

        val result = M3uParser.parse("src_test", m3u)
        assertEquals("https://epg.example.org/guide.xml", result.discoveredEpgUrl)

        val movies = result.items.filter { it.mediaType == MediaType.MOVIE }
        assertEquals("Equivalent movie versions must collapse into one poster", 1, movies.size)
        val movie = movies.first()
        assertEquals(3, movie.variants.size)
        assertTrue(movie.variants.any { it.quality == VideoQuality.UHD_4K && it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.FULL_HD && !it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.HD && it.isDubbed })

        val series = result.items.filter { it.mediaType == MediaType.SERIES }
        assertEquals(1, series.size)
        assertEquals(2, series.first().seasons.size)
        assertEquals(2, series.first().seasons[0].episodes.size)
        assertEquals(1, series.first().seasons[1].episodes.size)

        val live = result.items.filter { it.mediaType == MediaType.LIVE_CHANNEL }
        assertEquals(1, live.size)
        assertEquals("canal1", live.first().epgChannelId)
        assertEquals(10, live.first().channelNumber)
    }

    @Test
    fun xmltvParserExtractsProgramsSafely() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20260501180000 +0000" stop="20260501193000 +0000" channel="canal1">
                <title lang="pt">Jornal da Noite</title>
                <desc lang="pt">Resumo das principais notícias em alta definição.</desc>
                <category>Notícias</category>
              </programme>
              <programme start="20260501193000 +0000" stop="20260501210000 +0000" channel="canal1">
                <title lang="pt">Sessão CineLume</title>
                <desc lang="pt">Clássico restaurado.</desc>
              </programme>
            </tv>
        """.trimIndent()

        val programs = XmltvParser.parse(xml)
        assertEquals(2, programs.size)
        assertEquals("canal1", programs[0].channelId)
        assertEquals("Jornal da Noite", programs[0].title)
        assertTrue(programs[0].endTimeMs > programs[0].startTimeMs)
    }

    @Test
    fun credentialRedactorMasksAllSensitiveTokensAndUrls() {
        val leaked = "Falha em https://admin:superSecret99@iptv.host:8080/player_api.php?username=joao&password=Pass123!&token=abcXYZ " +
            "e stream https://iptv.host:8080/live/joao/Pass123!/4501.m3u8"
        val redacted = CredentialRedactor.redact(leaked)

        assertFalse(redacted.contains("admin"))
        assertFalse(redacted.contains("superSecret99"))
        assertFalse(redacted.contains("joao"))
        assertFalse(redacted.contains("Pass123!"))
        assertFalse(redacted.contains("abcXYZ"))
        assertTrue(redacted.contains("[REDACTED]"))

        assertEquals(
            "https://iptv.host:8080",
            CredentialRedactor.safeHostDisplay("https://user:pass@iptv.host:8080/get.php?username=u&password=p")
        )
        assertFalse(CredentialRedactor.isValidHttpUrl("file:///etc/passwd"))
        assertFalse(CredentialRedactor.isValidHttpUrl("javascript:alert(1)"))
        assertTrue(CredentialRedactor.isValidHttpUrl("https://portal.example.org:8080"))
    }

    @Test
    fun xtreamFetcherAuthenticatesParsesCatalogAndRedactsNetworkErrors() = runBlocking {
        val fakeGateway = object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String {
                return when {
                    url.contains("action=get_live_streams") ->
                        """[{"stream_id":"101","name":"Canal Esporte 4K","epg_channel_id":"esp_4k","num":1}]"""
                    url.contains("action=get_vod_streams") ->
                        """[
                            {"stream_id":"201","name":"Obra Prima [4K] Dublado","container_extension":"mp4"},
                            {"stream_id":"202","name":"Obra Prima [HD] Legendado","container_extension":"mp4"}
                        ]"""
                    url.contains("action=get_series_info") ->
                        """{"episodes":{"1":[{"id":"301","episode_num":1,"title":"Piloto","container_extension":"mp4"}]}}"""
                    url.contains("action=get_series") ->
                        """[{"series_id":"99","name":"Série Solar","plot":"Aventura orbital"}]"""
                    url.contains("xmltv.php") ->
                        """<tv><programme start="20260501120000 +0000" stop="20260501140000 +0000" channel="esp_4k"><title>Final Ao Vivo</title></programme></tv>"""
                    url.contains("player_api.php") ->
                        """{"user_info":{"auth":1,"status":"Active"}}"""
                    else -> throw IOException("Unexpected URL: $url")
                }
            }
        }

        val fetcher = RemoteCatalogFetcher(fakeGateway)
        val source = IptvSource(
            id = "src_xt_1",
            name = "Meu Xtream",
            type = SourceType.XTREAM,
            serverUrl = "https://portal.example.org:8080",
            username = "usuarioSecreto",
            password = "senhaUltraSecreta"
        )

        val result = fetcher.fetchSource(source)
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertEquals(3, payload.items.size) // 1 live + 1 grouped movie (2 variants) + 1 series
        val movie = payload.items.first { it.mediaType == MediaType.MOVIE }
        assertEquals(2, movie.variants.size)
        assertEquals(1, payload.epgPrograms.size)

        // Verify error path never leaks username or password
        val failingFetcher = RemoteCatalogFetcher(object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String {
                throw IOException("Connection failed for $url")
            }
        })
        val err = failingFetcher.fetchSource(source).exceptionOrNull()
        assertNotNull(err)
        assertFalse(err!!.message.orEmpty().contains("usuarioSecreto"))
        assertFalse(err.message.orEmpty().contains("senhaUltraSecreta"))
    }

    @Test
    fun roomCachePreservesLastValidCatalogOnFailureAndIsolatesProfiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CineLumeDatabase.createInMemory(context)
        try {
            var gatewayMode = "VALID"
            val fakeGateway = object : IptvNetworkGateway {
                override suspend fun fetchText(url: String, maxBytes: Long): String {
                    return when (gatewayMode) {
                        "VALID" -> """
                            #EXTM3U
                            #EXTINF:-1 group-title="Filmes",Filme Persistido [4K] Dublado
                            https://cdn.example.org/filme_4k.mp4
                            #EXTINF:-1 group-title="Filmes",Filme Persistido [HD] Legendado
                            https://cdn.example.org/filme_hd.mp4
                        """.trimIndent()
                        "EMPTY" -> "#EXTM3U\n"
                        else -> throw IOException("Timeout contacting https://user:secretPass@cdn.example.org/list.m3u")
                    }
                }
            }

            val repo = RoomCatalogRepository(db.dao(), RemoteCatalogFetcher(fakeGateway))
            repo.ensureSeeded()

            // 1. Add remote M3U source and perform initial valid sync
            val source = repo.addM3uSource(
                name = "Minha Lista",
                m3uUrl = "https://cdn.example.org/list.m3u",
                inlineM3u = "",
                epgUrl = ""
            )
            val sync1 = repo.syncSource(source.id)
            assertTrue(sync1.isSuccess)
            assertEquals(1, sync1.getOrNull())

            val cachedAfterValid = repo.observeCatalog(source.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            assertEquals(1, cachedAfterValid.size)
            assertEquals(2, cachedAfterValid.first().variants.size)
            val cachedItemId = cachedAfterValid.first().id

            // 2. Empty remote response MUST preserve previous valid cache
            gatewayMode = "EMPTY"
            val syncEmpty = repo.syncSource(source.id)
            assertTrue(syncEmpty.isFailure)
            val cachedAfterEmpty = repo.observeCatalog(source.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            assertEquals("Last valid catalog must remain intact on empty response", 1, cachedAfterEmpty.size)

            // 3. Network failure MUST preserve previous valid cache AND redact credentials in status
            gatewayMode = "ERROR"
            val syncErr = repo.syncSource(source.id)
            assertTrue(syncErr.isFailure)
            assertFalse(syncErr.exceptionOrNull()?.message.orEmpty().contains("secretPass"))
            val cachedAfterErr = repo.observeCatalog(source.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            assertEquals("Last valid catalog must remain intact on network failure", 1, cachedAfterErr.size)

            // 4. Per-profile isolation for Favorites, Progress, and Watch History
            val secondProfile = repo.createProfile("Convidado", 0xFF2DD4BFL, isKids = false)

            repo.toggleMyList(DefaultIds.DEFAULT_PROFILE_ID, cachedItemId)
            repo.updatePlaybackProgress(DefaultIds.DEFAULT_PROFILE_ID, cachedItemId, null, 45_000L, 120_000L)
            repo.recordWatchHistory(
                DefaultIds.DEFAULT_PROFILE_ID,
                cachedItemId,
                null,
                "Filme Persistido",
                "4K UHD • Dublado",
                MediaType.MOVIE
            )

            val principalCatalog = repo.observeCatalog(source.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val guestCatalog = repo.observeCatalog(source.id, secondProfile.id).first()
            val principalHistory = repo.observeHistory(DefaultIds.DEFAULT_PROFILE_ID).first()
            val guestHistory = repo.observeHistory(secondProfile.id).first()

            assertTrue(principalCatalog.first().isInMyList)
            assertEquals(45_000L, principalCatalog.first().playbackPositionMs)
            assertEquals(1, principalHistory.size)

            assertFalse("Guest profile must have isolated Favorites", guestCatalog.first().isInMyList)
            assertEquals("Guest profile must have isolated Progress", 0L, guestCatalog.first().playbackPositionMs)
            assertEquals("Guest profile must have isolated History", 0, guestHistory.size)
        } finally {
            db.close()
        }
    }
}
