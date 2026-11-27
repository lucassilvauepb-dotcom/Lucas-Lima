package com.cinelume.iptv

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.remote.CatalogGrouper
import com.cinelume.iptv.data.remote.IptvNetworkGateway
import com.cinelume.iptv.data.remote.M3uParser
import com.cinelume.iptv.data.remote.RawCatalogEntry
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.domain.model.PlaybackVerifiedTelemetry
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import com.cinelume.iptv.domain.model.classifyVideoResolution
import com.cinelume.iptv.domain.model.formatResolutionShortTag
import com.cinelume.iptv.player.CineLumePlayerController
import com.cinelume.iptv.player.CineLumePlayerScreen
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.player.PlayerSnapshot
import com.cinelume.iptv.player.PlaybackStatus
import com.cinelume.iptv.player.TrackChoice
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.screens.HistoryScreen
import com.cinelume.iptv.ui.state.CineLumeViewModel
import com.cinelume.iptv.ui.theme.CineLumeTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.StringReader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QualityAndMetadataAccuracyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val noOpPreviewBackend = object : HeroPreviewBackend {
        override val exoPlayer = null
        override fun prepareAndPlay(
            streamUrl: String,
            generation: Long,
            onFirstFrameRendered: (Long) -> Unit,
            onPlaybackFailed: (Long) -> Unit
        ) = Unit
        override fun stopAndClear() = Unit
        override fun release() = Unit
    }

    @Test
    fun untaggedM3uEntriesHaveUnknownQualityAndNoGenericMetadataDefaults() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="Filmes",Hudson Hawk
            https://cdn.example.org/play/hudson
            #EXTINF:5400 group-title="Aventura",Erro 404
            https://cdn.example.org/vod/erro404
            #EXTINF:-1 group-title="Séries",Série Sem Tag S01E01
            https://cdn.example.org/series/sem_tag_e1
            #EXTINF:-1 group-title="TV Aberta",Canal Local
            https://cdn.example.org/live/canal1
        """.trimIndent()

        val parsed = M3uParser.parse("src_untagged", BufferedReader(StringReader(m3u)))
        assertEquals(4, parsed.items.size)

        val hudson = parsed.items.first { it.title == "Hudson Hawk" }
        val hudsonVariant = hudson.variants.single()
        assertEquals(VideoQuality.UNKNOWN, hudsonVariant.quality)
        assertEquals(VideoQuality.UNKNOWN, hudsonVariant.effectiveDeclaredQuality)
        assertFalse(hudsonVariant.isQualityDeclared)
        assertFalse(hudsonVariant.isQualityVerified)
        assertNull(hudson.highestQualityInfo)
        assertNull(hudson.highestQualityLabel)
        assertEquals("", hudsonVariant.audioLabel)
        assertNull(hudsonVariant.effectiveAudioLabel)
        assertNull(hudson.availableLanguagesSummary)
        assertEquals("", hudsonVariant.formatTag)
        assertNull(hudsonVariant.effectiveFormatTag)
        assertEquals("", hudson.maturityRating)
        assertNull(hudson.effectiveMaturityRating)
        assertEquals(0, hudson.year)
        assertNull(hudson.effectiveYear)
        assertEquals(0, hudson.durationMinutes)
        assertNull(hudson.effectiveDurationMinutes)

        // Ensure "Erro 404" does not match 4K, and #EXTINF:5400 parses to 90 min accurately
        val erro404 = parsed.items.first { it.title == "Erro 404" }
        assertNull(erro404.highestQualityInfo)
        assertEquals(90, erro404.durationMinutes)
        assertEquals(90, erro404.effectiveDurationMinutes)

        // Ensure series episode does not invent 45 min or HD
        val series = parsed.items.first { it.mediaType == MediaType.SERIES }
        val ep = series.seasons.single().episodes.single()
        assertEquals(VideoQuality.UNKNOWN, ep.declaredQuality)
        assertEquals(VideoQuality.UNKNOWN, ep.effectiveQuality)
        assertNull(ep.qualityBadgeInfo)
        assertEquals(0, ep.durationMinutes)
        assertNull(ep.effectiveDurationMinutes)

        // Ensure live channel does not invent HD or Dublado
        val live = parsed.items.first { it.mediaType == MediaType.LIVE_CHANNEL }
        assertNull(live.highestQualityInfo)
        assertEquals("", live.variants.single().audioLabel)
    }

    @Test
    fun xtreamClientDoesNotInventEpisodeDurationsOrGenericDefaultsAndReadsInfoVideoWhenPresent() = runBlocking {
        val gateway = object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String = when {
                url.contains("get_live_categories") -> """[{"category_id":"1","category_name":"Notícias"}]"""
                url.contains("get_vod_categories") -> """[{"category_id":"2","category_name":"Drama"}]"""
                url.contains("get_series_categories") -> """[{"category_id":"3","category_name":"Suspense"}]"""
                url.contains("get_live_streams") -> """[{"stream_id":"10","name":"Canal Neutro","category_id":"1","num":10}]"""
                url.contains("get_vod_streams") -> """[{"stream_id":"20","name":"Filme Sem Metadados","category_id":"2","container_extension":""}]"""
                url.contains("get_series_info") -> """
                    {
                      "episodes": {
                        "1": [
                          {
                            "id": "ep_plain",
                            "episode_num": 1,
                            "title": "Piloto Sem Dados",
                            "container_extension": ""
                          },
                          {
                            "id": "ep_4k",
                            "episode_num": 2,
                            "title": "Final 4K HDR10",
                            "container_extension": "mkv",
                            "info": {
                              "duration_secs": 3120,
                              "video": {
                                "width": 3840,
                                "height": 2160,
                                "color_transfer": "smpte2084"
                              }
                            }
                          }
                        ]
                      }
                    }
                """.trimIndent()
                url.contains("get_series") -> """[{"series_id":"30","name":"Série Sem Metadados","category_id":"3"}]"""
                url.contains("xmltv.php") -> "<tv></tv>"
                else -> """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }

        val source = com.cinelume.iptv.domain.model.IptvSource(
            id = "src_xt_nodefaults",
            name = "Xtream Real",
            type = com.cinelume.iptv.domain.model.SourceType.XTREAM,
            serverUrl = "https://portal.example.org:8080",
            username = "usr",
            password = "pwd"
        )
        val payload = RemoteCatalogFetcher(gateway).fetchSource(source).getOrThrow()

        val vod = payload.items.first { it.mediaType == MediaType.MOVIE }
        assertNull(vod.highestQualityInfo)
        assertNull(vod.effectiveYear)
        assertNull(vod.effectiveDurationMinutes)
        assertNull(vod.effectiveMaturityRating)
        assertEquals("", vod.variants.single().formatTag)

        val live = payload.items.first { it.mediaType == MediaType.LIVE_CHANNEL }
        assertNull(live.highestQualityInfo)

        val series = payload.items.first { it.mediaType == MediaType.SERIES }
        assertNull(series.effectiveYear)
        assertNull(series.effectiveDurationMinutes)
        assertNull(series.effectiveMaturityRating)

        val episodes = series.seasons.single().episodes
        val epPlain = episodes.first { it.id == "ep_plain" }
        assertEquals(0, epPlain.durationMinutes)
        assertNull(epPlain.effectiveDurationMinutes)
        assertNull(epPlain.qualityBadgeInfo)
        assertEquals("", epPlain.declaredFormatTag)

        val ep4k = episodes.first { it.id == "ep_4k" }
        assertEquals(52, ep4k.durationMinutes)
        assertEquals(VideoQuality.UHD_4K, ep4k.declaredQuality)
        assertEquals("HDR10", ep4k.hdrFormat)
        assertEquals("MKV", ep4k.declaredFormatTag)
    }

    @Test
    fun groupingCollapsesSameMovieVersionsAndSeparatesExplicitConflictingYears() {
        val entries = listOf(
            RawCatalogEntry("Duna (2021) [4K] Dual Áudio HDR10", "Ficção", "https://cdn.example.org/duna2021_4k.mkv"),
            RawCatalogEntry("Duna (2021) [1080p] Legendado", "Ficção", "https://cdn.example.org/duna2021_fhd.mp4"),
            RawCatalogEntry("Duna (2021)", "Ficção", "https://cdn.example.org/duna2021_raw"),
            RawCatalogEntry("Duna (1984) [720p] Dublado", "Ficção", "https://cdn.example.org/duna1984.mp4")
        )
        val grouped = CatalogGrouper.groupEntries("src_grp", entries)
        assertEquals(2, grouped.size)

        val duna2021 = grouped.first { it.year == 2021 }
        assertEquals(3, duna2021.variants.size)
        assertEquals(VideoQuality.UHD_4K, duna2021.highestQualityInfo?.quality)
        assertTrue(duna2021.highestQualityInfo?.isDeclared == true)
        assertFalse(duna2021.highestQualityInfo?.isVerified == true)
        assertEquals("HDR10", duna2021.highestHdrFormat)
        assertEquals(1984, grouped.first { it.year == 1984 }.year)
    }

    @Test
    fun resolutionClassificationHandlesAspectRatiosAndInvalidSizes() {
        assertEquals(VideoQuality.UHD_4K, classifyVideoResolution(3840, 1600))
        assertEquals("2160p", formatResolutionShortTag(3840, 1600))

        assertEquals(VideoQuality.FULL_HD, classifyVideoResolution(2560, 1440))
        assertEquals("1440p", formatResolutionShortTag(2560, 1440))

        assertEquals(VideoQuality.FULL_HD, classifyVideoResolution(1920, 800))
        assertEquals("1080p", formatResolutionShortTag(1920, 800))

        assertEquals(VideoQuality.HD, classifyVideoResolution(1280, 720))
        assertEquals("720p", formatResolutionShortTag(1280, 720))

        assertEquals(VideoQuality.SD, classifyVideoResolution(854, 480))
        assertEquals("480p", formatResolutionShortTag(854, 480))

        assertEquals(VideoQuality.UNKNOWN, classifyVideoResolution(0, 0))
        assertNull(formatResolutionShortTag(0, 0))
    }

    @Test
    fun roomCachePersistsVerifiedTelemetryPerVariantAndEpisodeAcrossResyncWithoutProbing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CineLumeDatabase.createInMemory(context)
        try {
            var fetchCalls = 0
            val m3uBody = """
                #EXTM3U
                #EXTINF:-1 group-title="Filmes",Filme Misterioso
                https://cdn.example.org/vod/misterioso
                #EXTINF:-1 group-title="Séries",Série Misteriosa S01E01
                https://cdn.example.org/ser/ep1
            """.trimIndent()
            val gateway = object : IptvNetworkGateway {
                override suspend fun fetchText(url: String, maxBytes: Long): String {
                    fetchCalls++
                    return m3uBody
                }
            }
            val repo = RoomCatalogRepository(db.dao(), RemoteCatalogFetcher(gateway))
            repo.ensureSeeded()
            val src = repo.addM3uSource("Lista Teste", "https://portal.example.org/list.m3u", "", "")

            repo.syncSource(src.id).getOrThrow()
            // Only the playlist URL is fetched — zero bulk probing on stream URLs
            assertEquals(1, fetchCalls)

            val initial = repo.observeCatalog(src.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val movie = initial.first { it.mediaType == MediaType.MOVIE }
            val series = initial.first { it.mediaType == MediaType.SERIES }
            val movieVariant = movie.variants.single()
            val episode = series.seasons.single().episodes.single()
            assertNull(movie.highestQualityInfo)
            assertNull(episode.qualityBadgeInfo)

            // Persist ExoPlayer-verified telemetry for movie variant and episode
            repo.updateVerifiedPlaybackTelemetry(
                sourceId = src.id,
                mediaId = movie.id,
                variantId = movieVariant.id,
                episodeId = null,
                telemetry = PlaybackVerifiedTelemetry(
                    verifiedQuality = VideoQuality.UHD_4K,
                    widthPx = 3840,
                    heightPx = 1600,
                    hdrFormat = "HDR10",
                    verifiedAudioLabel = "PT • 5.1 • E-AC3",
                    verifiedFormatTag = "MKV",
                    durationMs = 7_200_000L
                )
            )
            repo.updateVerifiedPlaybackTelemetry(
                sourceId = src.id,
                mediaId = series.id,
                variantId = null,
                episodeId = episode.id,
                telemetry = PlaybackVerifiedTelemetry(
                    verifiedQuality = VideoQuality.FULL_HD,
                    widthPx = 1920,
                    heightPx = 1080,
                    hdrFormat = null,
                    verifiedAudioLabel = "EN • 2.0 • AAC",
                    verifiedFormatTag = "HLS",
                    durationMs = 3_000_000L
                )
            )

            val verifiedCatalog = repo.observeCatalog(src.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val verifiedMovie = verifiedCatalog.first { it.id == movie.id }
            assertEquals(VideoQuality.UHD_4K, verifiedMovie.highestQualityInfo?.quality)
            assertTrue(verifiedMovie.highestQualityInfo?.isVerified == true)
            assertFalse(verifiedMovie.highestQualityInfo?.isDeclared == true)
            assertEquals("2160p", verifiedMovie.highestQualityInfo?.resolutionLabel)
            assertEquals("HDR10", verifiedMovie.highestHdrFormat)
            assertEquals(120, verifiedMovie.effectiveDurationMinutes)

            val verifiedEp = verifiedCatalog.first { it.id == series.id }.seasons.single().episodes.single()
            assertEquals(VideoQuality.FULL_HD, verifiedEp.effectiveQuality)
            assertTrue(verifiedEp.isQualityVerified)
            assertEquals(50, verifiedEp.effectiveDurationMinutes)

            // Resync playlist -> previously verified ExoPlayer telemetry stays cached!
            repo.syncSource(src.id).getOrThrow()
            assertEquals(2, fetchCalls)

            val afterResync = repo.observeCatalog(src.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val resyncedMovie = afterResync.first { it.id == movie.id }
            assertTrue(resyncedMovie.highestQualityInfo?.isVerified == true)
            assertEquals("4K UHD • 2160p", resyncedMovie.highestQualityInfo?.label)
            assertEquals(120, resyncedMovie.effectiveDurationMinutes)

            val resyncedEp = afterResync.first { it.id == series.id }.seasons.single().episodes.single()
            assertTrue(resyncedEp.isQualityVerified)
            assertEquals(50, resyncedEp.effectiveDurationMinutes)
        } finally {
            db.close()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun uiHidesUnknownBadgesEverywhereAndDistinguishesDeclaredVsVerified() {
        val unknownMovie = MediaItem(
            id = "movie_unknown_ui",
            title = "Filme Sem Metadados",
            tagline = "Filmes",
            synopsis = "Sinopse limpa sem inventar qualidade.",
            year = 0,
            durationMinutes = 0,
            maturityRating = "",
            genres = listOf("Filmes"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
            variants = listOf(
                MediaVariant(
                    id = "v_unknown",
                    quality = VideoQuality.UNKNOWN,
                    declaredQuality = VideoQuality.UNKNOWN,
                    audioLabel = "",
                    isDubbed = false,
                    streamUrl = "https://cdn.example.org/vod/raw",
                    formatTag = ""
                )
            ),
            isInMyList = true
        )
        val declaredVsVerifiedMovie = MediaItem(
            id = "movie_verified_ui",
            title = "Filme 4K Verificado",
            tagline = "Ação",
            synopsis = "Variante verificada pelo ExoPlayer.",
            year = 2024,
            durationMinutes = 115,
            maturityRating = "",
            genres = listOf("Ação"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(Color(0xFF1D1A2B), Color(0xFF0A0D16), Color(0xFF2DD4BF), 2),
            variants = listOf(
                MediaVariant(
                    id = "v_verified",
                    quality = VideoQuality.FULL_HD,
                    declaredQuality = VideoQuality.FULL_HD,
                    verifiedQuality = VideoQuality.UHD_4K,
                    verifiedWidth = 3840,
                    verifiedHeight = 2160,
                    hdrFormat = "HDR10",
                    isHdrVerified = true,
                    audioLabel = "Dual Áudio",
                    isDubbed = true,
                    streamUrl = "https://cdn.example.org/vod/4k.mkv",
                    formatTag = "MKV"
                ),
                MediaVariant(
                    id = "v_declared",
                    quality = VideoQuality.HD,
                    declaredQuality = VideoQuality.HD,
                    audioLabel = "Legendado",
                    isDubbed = false,
                    streamUrl = "https://cdn.example.org/vod/hd.mp4",
                    formatTag = "MP4"
                )
            )
        )

        val repo = InMemoryCatalogRepository(initialItems = listOf(unknownMovie, declaredVsVerifiedMovie))
        val vm = CineLumeViewModel(
            catalogRepository = repo,
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(
                DisplayPreferences(hasCompletedOnboarding = true, activeSourceId = DefaultIds.DEMO_SOURCE_ID)
            )
        )

        composeRule.setContent {
            CineLumeApp(
                viewModel = vm,
                isTv = false,
                heroPreviewBackend = noOpPreviewBackend
            )
        }
        composeRule.waitForIdle()

        // Home (Hero + My List + Movies): no fabricated Full HD / HD / 12+ / 16+ / Dublado on unknown item
        composeRule.onNodeWithTag("card_my_list_movie_unknown_ui").assertIsDisplayed()
        composeRule.onNodeWithText("12+").assertDoesNotExist()
        composeRule.onNodeWithText("16+").assertDoesNotExist()
        composeRule.onNodeWithText("110 min").assertDoesNotExist()
        composeRule.onNodeWithText("0").assertDoesNotExist()

        // Mobile search finds unknownMovie without showing Full HD or HD
        composeRule.onNodeWithTag("mobile_search_input").performTextInput("Sem Metadados")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_result_movie_unknown_ui").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("HD", substring = true).fetchSemanticsNodes().isEmpty())

        // Open unknown movie Details: shows fallback Fonte 1, no fake technical labels
        composeRule.onNodeWithTag("search_result_movie_unknown_ui").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Fonte 1", substring = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Dublado", substring = true).fetchSemanticsNodes().isEmpty())

        // Open verified movie Details: shows Verified 4K UHD • 2160p • Verificado, HDR10, and declared fallback chip
        vm.openDetails("movie_verified_ui")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("4K UHD • 2160p • Verificado", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("HDR10").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_chip_v_declared").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HD • Declarado", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun playerHudAndHistoryDoNotShowGenericQualityDefaults() {
        val fakeSnapshot = MutableStateFlow(
            PlayerSnapshot(
                status = PlaybackStatus.Ready,
                isPlaying = true,
                positionMs = 10_000L,
                durationMs = 0L,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                subtitlesDisabled = true,
                verifiedTelemetry = null
            )
        )
        val fakeController = object : CineLumePlayerController {
            override val snapshot: StateFlow<PlayerSnapshot> = fakeSnapshot
            override val exoPlayer = null
            override fun load(request: PlaybackRequest) = Unit
            override fun togglePlayPause() = Unit
            override fun pause() = Unit
            override fun seekBy(deltaMs: Long) = Unit
            override fun seekTo(positionMs: Long) = Unit
            override fun retry() = Unit
            override fun cycleAspectRatio() = Unit
            override fun selectAudioTrack(choice: TrackChoice) = Unit
            override fun selectSubtitleTrack(choice: TrackChoice?) = Unit
            override fun syncProgress() = Unit
            override fun release() = Unit
        }

        val untaggedRequest = PlaybackRequest(
            mediaItemId = "m1",
            title = "Filme Puro",
            subtitle = "",
            streamUrl = "https://cdn.example.org/live/unknown",
            mediaType = MediaType.MOVIE,
            declaredQualityLabel = null,
            declaredHdrFormat = null,
            declaredAudioLabel = null,
            formatTag = null
        )

        composeRule.setContent {
            CineLumeTheme(isTv = false) {
                CineLumePlayerScreen(
                    request = untaggedRequest,
                    isTv = false,
                    controllerFactory = { fakeController },
                    voiceSessionEnabled = false,
                    hasNextEpisode = false,
                    onProgressUpdate = { _, _, _, _ -> },
                    onNextEpisode = {},
                    onSwitchChannel = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // No quality badge is shown while unknown
        composeRule.onNodeWithTag("player_quality_badge").assertDoesNotExist()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())

        // Once ExoPlayer detects real 1080p resolution + audio, HUD shows Verified badge
        fakeSnapshot.value = fakeSnapshot.value.copy(
            verifiedTelemetry = PlaybackVerifiedTelemetry(
                verifiedQuality = VideoQuality.FULL_HD,
                widthPx = 1920,
                heightPx = 800,
                hdrFormat = null,
                verifiedAudioLabel = "PT • 5.1 • E-AC3",
                verifiedFormatTag = "HLS",
                durationMs = 6_000_000L
            )
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_quality_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Full HD • 1080p • Verificado").assertIsDisplayed()
        composeRule.onNodeWithText("PT • 5.1 • E-AC3").assertIsDisplayed()
        composeRule.onNodeWithText("HLS").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun historyScreenShowsCleanTypeWhenSubtitleBlank() {
        composeRule.setContent {
            CineLumeTheme(isTv = false) {
                HistoryScreen(
                    profileName = "Lucas",
                    entries = listOf(
                        WatchHistoryEntry(
                            id = 1L,
                            profileId = DefaultIds.DEFAULT_PROFILE_ID,
                            mediaId = "m_blank",
                            episodeId = null,
                            title = "Filme Sem Etiqueta",
                            subtitle = "",
                            mediaType = MediaType.MOVIE,
                            watchedAtMs = 1_700_000_000_000L
                        )
                    ),
                    isTv = false,
                    onOpenMedia = {},
                    onClearHistory = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filme Sem Etiqueta").assertIsDisplayed()
        composeRule.onNodeWithText("Filme").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-television")
    fun tvUiHidesUnknownBadgesAcrossHomeSearchAndDetails() {
        val unknownMovie = MediaItem(
            id = "tv_unknown_movie",
            title = "Obras Sem Tag",
            tagline = "Filmes",
            synopsis = "Sem resolução ou idioma declarados.",
            year = 0,
            durationMinutes = 0,
            maturityRating = "",
            genres = listOf("Filmes"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
            variants = listOf(
                MediaVariant(
                    id = "tv_v_unknown",
                    quality = VideoQuality.UNKNOWN,
                    declaredQuality = VideoQuality.UNKNOWN,
                    audioLabel = "",
                    isDubbed = false,
                    streamUrl = "https://cdn.example.org/vod/plain",
                    formatTag = ""
                )
            ),
            isInMyList = true
        )
        val declaredSeries = MediaItem(
            id = "tv_series_declared",
            title = "Série Com Episódio Verificado",
            tagline = "Drama",
            synopsis = "Episódio com resolução real em cache.",
            year = 2024,
            durationMinutes = 0,
            maturityRating = "",
            genres = listOf("Drama"),
            mediaType = MediaType.SERIES,
            artPalette = ArtPalette(Color(0xFF1D1A2B), Color(0xFF0A0D16), Color(0xFF2DD4BF), 2),
            seasons = listOf(
                Season(
                    number = 1,
                    title = "Temporada 1",
                    episodes = listOf(
                        Episode(
                            id = "ep_ver",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "Episódio 4K Real",
                            synopsis = "Resumo real.",
                            durationMinutes = 0,
                            streamUrl = "https://cdn.example.org/ser/ep1.mkv",
                            verifiedQuality = VideoQuality.UHD_4K,
                            verifiedWidth = 3840,
                            verifiedHeight = 2160,
                            hdrFormat = "Dolby Vision",
                            isHdrVerified = true
                        )
                    )
                )
            )
        )

        val vm = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(initialItems = listOf(unknownMovie, declaredSeries)),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(
                DisplayPreferences(hasCompletedOnboarding = true, activeSourceId = DefaultIds.DEMO_SOURCE_ID)
            )
        )

        composeRule.setContent {
            CineLumeApp(
                viewModel = vm,
                isTv = true,
                heroPreviewBackend = noOpPreviewBackend
            )
        }
        composeRule.waitForIdle()

        // TV Home & My List render unknownMovie without fabricated Full HD / HD / 12+ / 110 min
        composeRule.onNodeWithTag("card_my_list_tv_unknown_movie").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("12+").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("110 min").fetchSemanticsNodes().isEmpty())

        // TV Search screen
        composeRule.onNodeWithTag("tv_nav_search_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_search_input").performTextInput("Sem Tag")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_search_result_tv_unknown_movie").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())

        // TV Details for unknown movie
        composeRule.onNodeWithTag("tv_search_result_tv_unknown_movie").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Fonte 1", substring = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Full HD", substring = true).fetchSemanticsNodes().isEmpty())

        // TV Details for verified episode series
        vm.openDetails("tv_series_declared")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("4K UHD • 2160p • Verificado", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Dolby Vision").assertIsDisplayed()
    }
}
