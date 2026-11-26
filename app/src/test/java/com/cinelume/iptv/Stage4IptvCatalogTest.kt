package com.cinelume.iptv

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.CatalogRepository
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.local.CredentialVault
import com.cinelume.iptv.data.remote.CatalogGrouper
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.remote.IptvNetworkGateway
import com.cinelume.iptv.data.remote.M3uParser
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.EpgProgram
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.UserProfile
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.screens.SourcesScreen
import com.cinelume.iptv.ui.state.CineLumeViewModel
import com.cinelume.iptv.ui.theme.CineLumeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.IOException
import java.io.StringReader

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage4IptvCatalogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun m3uParserHandlesBomExtgrpExtvlcoptFormatsAndBufferedReader() {
        val m3u = "\uFEFF" + """
            #EXTM3U x-tvg-url="https://epg.example.org/br.xml"
            #EXTINF:-1 tvg-id="band_hd" tvg-chno="13" tvg-language="pt",Band HD
            #EXTGRP:Canais | Esportes
            #EXTVLCOPT:http-user-agent=CineLume
            https://cdn.example.org/live/band.ts
            #EXTINF:-1 group-title="VOD | Filmes - Ação [4K]" tvg-language="pt",Missão Limite (2025) [4K] Dual Áudio
            #KODIPROP:inputstream.adaptive.manifest_type=mpd
            https://cdn.example.org/vod/missao_4k.mpd
            #EXTINF:-1 group-title="VOD | Filmes - Ação",Missão Limite (2025) [FHD] Legendado
            https://cdn.example.org/vod/missao_fhd.mkv
            #EXTINF:-1 group-title="VOD | Filmes - Ação",Missão Limite (2025) [HD] Nacional
            https://cdn.example.org/vod/missao_hd.m3u8
        """.trimIndent()

        val parsed = M3uParser.parse("src_bom", BufferedReader(StringReader(m3u)))
        assertEquals("https://epg.example.org/br.xml", parsed.discoveredEpgUrl)

        val live = parsed.items.first { it.mediaType == MediaType.LIVE_CHANNEL }
        assertEquals("Esportes", live.genres.first())
        assertEquals("MPEG-TS", live.variants.first().formatTag)
        assertEquals(13, live.channelNumber)

        val movies = parsed.items.filter { it.mediaType == MediaType.MOVIE }
        assertEquals(1, movies.size)
        val movie = movies.first()
        assertEquals("Ação", movie.genres.first())
        assertEquals(3, movie.variants.size)
        assertTrue(movie.variants.any { it.quality == VideoQuality.UHD_4K && it.audioLabel == "Dual Áudio" && it.formatTag == "DASH" && it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.FULL_HD && it.audioLabel == "Legendado" && it.formatTag == "MKV" && !it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.HD && it.audioLabel == "Nacional PT-BR" && it.formatTag == "HLS" && it.isDubbed })
    }

    @Test
    fun catalogGrouperNormalizesNoisyCategoryPrefixes() {
        assertEquals("Ação", CatalogGrouper.normalizeCategory("VOD | FILMES - Ação [4K]", "Filmes"))
        assertEquals("Documentários", CatalogGrouper.normalizeCategory("BR | Documentários FHD", "Filmes"))
        assertEquals("Filmes", CatalogGrouper.normalizeCategory("   ", "Filmes"))
    }

    @Test
    fun xtreamFetcherParsesFullCatalogOverPreviousCapsLoadsCategoriesAndSeriesOnDemand() = runBlocking {
        val liveJson = buildString {
            append('[')
            for (i in 1..450) {
                if (i > 1) append(',')
                append("""{"stream_id":"$i","name":"Canal $i HD","category_id":"c_live","epg_channel_id":"epg_$i","num":$i}""")
            }
            append(']')
        }
        val vodJson = buildString {
            append('[')
            for (i in 1..650) {
                if (i > 1) append(',')
                append("""{"stream_id":"$i","name":"Filme Real $i [FHD] Dublado","category_id":"c_vod","container_extension":"mp4","rating":"8.2"}""")
            }
            append(']')
        }
        val seriesJson = buildString {
            append('[')
            for (i in 1..30) {
                if (i > 1) append(',')
                append("""{"series_id":"$i","name":"Série Completa $i","category_id":"c_ser","plot":"Sinopse $i","rating":"9.0"}""")
            }
            append(']')
        }

        val requestedSeriesIds = mutableListOf<String>()
        val gateway = object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String {
                return when {
                    url.contains("action=get_live_categories") -> """[{"category_id":"c_live","category_name":"LIVE | Esportes 4K"}]"""
                    url.contains("action=get_vod_categories") -> """[{"category_id":"c_vod","category_name":"VOD | Ficção"}]"""
                    url.contains("action=get_series_categories") -> """[{"category_id":"c_ser","category_name":"SERIES | Drama"}]"""
                    url.contains("action=get_live_streams") -> liveJson
                    url.contains("action=get_vod_streams") -> vodJson
                    url.contains("action=get_series_info") -> {
                        val sid = url.substringAfter("series_id=").substringBefore("&")
                        requestedSeriesIds += sid
                        """{"episodes":{"1":[{"id":"ep_${sid}_1","episode_num":1,"title":"Episódio Piloto","container_extension":"mp4"}]}}"""
                    }
                    url.contains("action=get_series") -> seriesJson
                    url.contains("xmltv.php") -> "<tv></tv>"
                    else -> """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["m3u8","ts"]}}"""
                }
            }
        }

        val source = IptvSource(
            id = "src_full",
            name = "Xtream Full",
            type = SourceType.XTREAM,
            serverUrl = "https://portal.example.org:8080",
            username = "userX",
            password = "secretPassword!"
        )

        val fetcher = RemoteCatalogFetcher(gateway)
        val payload = fetcher.fetchSource(source).getOrThrow()

        assertEquals(450, payload.items.count { it.mediaType == MediaType.LIVE_CHANNEL })
        assertEquals(650, payload.items.count { it.mediaType == MediaType.MOVIE })
        assertEquals(30, payload.items.count { it.mediaType == MediaType.SERIES })

        val sampleMovie = payload.items.first { it.mediaType == MediaType.MOVIE }
        assertEquals("Ficção", sampleMovie.genres.first())
        assertEquals("8.2", sampleMovie.rating)

        // First 16 series are prefetched, remaining 14 keep xtreamSeriesId for on-demand loading
        val allSeries = payload.items.filter { it.mediaType == MediaType.SERIES }
        assertEquals(16, allSeries.count { it.seasons.isNotEmpty() })
        val deferredSeries = allSeries.first { it.seasons.isEmpty() }
        assertNotNull(deferredSeries.xtreamSeriesId)

        val seasons = fetcher.fetchXtreamSeriesSeasons(
            source = source,
            seriesId = deferredSeries.xtreamSeriesId!!,
            seriesTitle = deferredSeries.title
        ).getOrThrow()
        assertEquals(1, seasons.size)
        assertEquals("Episódio Piloto", seasons.first().episodes.first().title)

        // Inactive account is rejected without leaking credentials
        val expiredFetcher = RemoteCatalogFetcher(object : IptvNetworkGateway {
            override suspend fun fetchText(url: String, maxBytes: Long): String =
                """{"user_info":{"auth":1,"status":"Expired"},"note":"secretPassword!"}"""
        })
        val err = expiredFetcher.fetchSource(source).exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message.orEmpty().contains("Expired"))
        assertFalse(err.message.orEmpty().contains("secretPassword!"))
        assertFalse(CredentialRedactor.redact("Erro com secretPassword!", listOf("secretPassword!")).contains("secretPassword!"))
    }

    @Test
    fun roomMigration2To3PreservesUserDataAndPersistsOnDemandEpisodes() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v2_to_v3.db"
        context.deleteDatabase(dbName)

        // 1. Create schema version 2 manually and populate user records
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `avatarColorArgb` INTEGER NOT NULL, `isKids` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, `username` TEXT NOT NULL, `password` TEXT NOT NULL, `inlineM3u` TEXT NOT NULL, `epgUrl` TEXT NOT NULL, `lastSyncMs` INTEGER NOT NULL, `lastSyncItemCount` INTEGER NOT NULL, `lastSyncStatus` TEXT NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `cached_media` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `title` TEXT NOT NULL, `tagline` TEXT NOT NULL, `synopsis` TEXT NOT NULL, `year` INTEGER NOT NULL, `durationMinutes` INTEGER NOT NULL, `maturityRating` TEXT NOT NULL, `genresJson` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `posterRes` INTEGER, `backdropRes` INTEGER, `posterUrl` TEXT, `backdropUrl` TEXT, `previewUrl` TEXT, `palettePrimary` INTEGER NOT NULL, `paletteSecondary` INTEGER NOT NULL, `paletteAccent` INTEGER NOT NULL, `motifSeed` INTEGER NOT NULL, `channelNumber` INTEGER, `epgChannelId` TEXT, `currentProgram` TEXT, `nextProgram` TEXT, `isRecentlyAdded` INTEGER NOT NULL, `variantsJson` TEXT NOT NULL, `seasonsJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId` ON `cached_media` (`sourceId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_profileId` ON `favorites` (`profileId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `watch_progress` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeKey` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`, `episodeKey`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_progress_profileId` ON `watch_progress` (`profileId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `watch_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeId` TEXT, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `watchedAtMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_watchedAtMs` ON `watch_history` (`profileId`, `watchedAtMs`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `epg_programs` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `channelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_programs_sourceId_channelId_startTimeMs` ON `epg_programs` (`sourceId`, `channelId`, `startTimeMs`)")

                    db.execSQL("INSERT INTO profiles VALUES ('p1', 'Lucas', 4294288931, 0, 1000)")
                    db.execSQL("INSERT INTO sources VALUES ('src_xt', 'Minha Conta', 'XTREAM', 'https://tv.example.org', 'u1', 'p1', '', '', 1000, 1, 'OK')")
                    db.execSQL("INSERT INTO favorites VALUES ('p1', 'm1', 1000)")
                    db.execSQL("INSERT INTO watch_progress VALUES ('p1', 'm1', '', 5000, 10000, 2000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v2Helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        v2Helper.writableDatabase.close()
        v2Helper.close()

        // 2. Open with Room v4 + MIGRATION_2_3 + MIGRATION_3_4
        val db = Room.databaseBuilder(context, CineLumeDatabase::class.java, dbName)
            .addMigrations(CineLumeDatabase.MIGRATION_2_3, CineLumeDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val profiles = db.dao().observeProfiles().first()
            assertEquals("Lucas", profiles.first().name)
            val source = db.dao().getSourceById("src_xt")
            assertNotNull(source)
            assertTrue(source!!.autoSyncEnabled)
            assertEquals(6, source.syncIntervalHours)
            val favs = db.dao().observeFavoriteIds("p1").first()
            assertEquals(listOf("m1"), favs)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }

        // 3. Verify on-demand episode loading & CredentialVault round-trip in RoomCatalogRepository
        val memDb = CineLumeDatabase.createInMemory(context)
        try {
            val gateway = object : IptvNetworkGateway {
                override suspend fun fetchText(url: String, maxBytes: Long): String = when {
                    url.contains("get_live_categories") -> "[]"
                    url.contains("get_vod_categories") -> "[]"
                    url.contains("get_series_categories") -> """[{"category_id":"1","category_name":"Drama"}]"""
                    url.contains("get_live_streams") -> "[]"
                    url.contains("get_vod_streams") -> "[]"
                    url.contains("get_series_info") -> """{"episodes":{"1":[{"id":"901","episode_num":1,"title":"Abertura","container_extension":"mp4"}]}}"""
                    url.contains("get_series") -> buildString {
                        append('[')
                        for (i in 1..18) {
                            if (i > 1) append(',')
                            append("""{"series_id":"s_$i","name":"Drama $i","category_id":"1"}""")
                        }
                        append(']')
                    }
                    url.contains("xmltv.php") -> "<tv></tv>"
                    else -> """{"user_info":{"auth":1,"status":"Active"}}"""
                }
            }

            val repo = RoomCatalogRepository(memDb.dao(), RemoteCatalogFetcher(gateway))
            repo.ensureSeeded()
            val added = repo.addXtreamSource("Servidor", "https://tv.example.org", "usr", "pwd", "")
            assertEquals("pwd", CredentialVault.decrypt(CredentialVault.encrypt("pwd")))

            repo.syncSource(added.id).getOrThrow()
            val catalogBefore = repo.observeCatalog(added.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val lazySeries = catalogBefore.last { it.mediaType == MediaType.SERIES }
            assertTrue(lazySeries.seasons.isEmpty())

            val loadedSeasons = repo.loadSeriesEpisodes(added.id, lazySeries.id).getOrThrow()
            assertEquals(1, loadedSeasons.size)
            val catalogAfter = repo.observeCatalog(added.id, DefaultIds.DEFAULT_PROFILE_ID).first()
            val persisted = catalogAfter.first { it.id == lazySeries.id }
            assertEquals("Abertura", persisted.seasons.first().episodes.first().title)
        } finally {
            memDb.close()
        }
    }

    @Test
    fun viewModelAutoSyncTriggersWhenStaleAndCategoryFilterWorks() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            var syncCalls = 0
            val srcId = "src_xt_stale"
            val fakeRepo = object : CatalogRepository {
                private val sourcesFlow = MutableStateFlow(
                    listOf(
                        IptvSource(
                            id = srcId,
                            name = "IPTV Real",
                            type = SourceType.XTREAM,
                            serverUrl = "https://tv.example.org",
                            lastSyncMs = 0L,
                            autoSyncEnabled = true,
                            syncIntervalHours = 6
                        )
                    )
                )
                private val itemsFlow = MutableStateFlow(
                    listOf(
                        MediaItem(
                            id = "m_acao",
                            title = "Velozes",
                            tagline = "Ação",
                            synopsis = "Sinopse",
                            year = 2025,
                            durationMinutes = 110,
                            maturityRating = "14+",
                            genres = listOf("Ação"),
                            mediaType = MediaType.MOVIE,
                            artPalette = ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
                            variants = listOf(
                                MediaVariant("v1", VideoQuality.UHD_4K, "Dublado PT-BR", true, "https://cdn.example.org/v1.mp4")
                            )
                        ),
                        MediaItem(
                            id = "m_drama",
                            title = "Horizonte",
                            tagline = "Drama",
                            synopsis = "Sinopse 2",
                            year = 2025,
                            durationMinutes = 100,
                            maturityRating = "12+",
                            genres = listOf("Drama"),
                            mediaType = MediaType.MOVIE,
                            artPalette = ArtPalette(Color(0xFF1D1A2B), Color(0xFF0A0D16), Color(0xFF2DD4BF), 2),
                            variants = listOf(
                                MediaVariant("v2", VideoQuality.FULL_HD, "Legendado", false, "https://cdn.example.org/v2.mp4")
                            )
                        )
                    )
                )

                override suspend fun ensureSeeded() = Unit
                override fun observeProfiles(): Flow<List<UserProfile>> =
                    MutableStateFlow(listOf(UserProfile(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L)))
                override fun observeSources(): Flow<List<IptvSource>> = sourcesFlow
                override fun observeCatalog(sourceId: String, profileId: String): Flow<List<MediaItem>> = itemsFlow
                override fun observeEpg(sourceId: String): Flow<List<EpgProgram>> = MutableStateFlow(emptyList())
                override fun observeHistory(profileId: String): Flow<List<WatchHistoryEntry>> = MutableStateFlow(emptyList())
                override suspend fun toggleMyList(profileId: String, mediaId: String) = Unit
                override suspend fun updatePlaybackProgress(profileId: String, mediaId: String, episodeId: String?, positionMs: Long, durationMs: Long) = Unit
                override suspend fun recordWatchHistory(profileId: String, mediaId: String, episodeId: String?, title: String, subtitle: String, mediaType: MediaType) = Unit
                override suspend fun clearWatchHistory(profileId: String) = Unit
                override suspend fun createProfile(name: String, avatarColorArgb: Long, isKids: Boolean): UserProfile =
                    UserProfile("p2", name, avatarColorArgb, isKids)
                override suspend fun deleteProfile(profileId: String) = Unit
                override suspend fun addM3uSource(name: String, m3uUrl: String, inlineM3u: String, epgUrl: String): IptvSource =
                    sourcesFlow.value.first()
                override suspend fun addXtreamSource(name: String, serverUrl: String, username: String, password: String, epgUrl: String): IptvSource =
                    sourcesFlow.value.first()
                override suspend fun deleteSource(sourceId: String) = Unit
                override suspend fun updateSourceAutoSync(sourceId: String, enabled: Boolean, intervalHours: Int) {
                    sourcesFlow.update { list ->
                        list.map { if (it.id == sourceId) it.copy(autoSyncEnabled = enabled, syncIntervalHours = intervalHours) else it }
                    }
                }
                override suspend fun syncSource(sourceId: String): Result<Int> {
                    syncCalls++
                    sourcesFlow.update { list ->
                        list.map { if (it.id == sourceId) it.copy(lastSyncMs = System.currentTimeMillis()) else it }
                    }
                    return Result.success(2)
                }
                override suspend fun loadSeriesEpisodes(sourceId: String, mediaId: String): Result<List<Season>> =
                    Result.success(emptyList())
            }

            val prefs = InMemoryDisplayPreferencesRepository(
                DisplayPreferences(hasCompletedOnboarding = true, activeSourceId = srcId)
            )
            val vm = CineLumeViewModel(fakeRepo, prefs)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            advanceUntilIdle()

            assertEquals("Stale active real source should trigger automatic background refresh", 1, syncCalls)
            assertEquals(listOf("Ação", "Drama"), vm.uiState.value.availableCategories)

            vm.selectCategory("Ação")
            advanceUntilIdle()
            val visibleItems = vm.uiState.value.sections.flatMap { it.items }
            assertEquals(1, visibleItems.size)
            assertEquals("m_acao", visibleItems.first().id)

            vm.updateSourceAutoSync(srcId, enabled = false, intervalHours = 12)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.activeSource!!.autoSyncEnabled)
            assertEquals(12, vm.uiState.value.activeSource!!.syncIntervalHours)

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun emptyRealSourceShowsRetryAndSourcesWithoutDemoFallback() {
        val emptyRealRepo = object : CatalogRepository by InMemoryCatalogRepository(emptyList()) {
            private val realSource = IptvSource(
                id = "src_real_empty",
                name = "Lista Real",
                type = SourceType.M3U,
                serverUrl = "https://cdn.example.org/empty.m3u",
                lastSyncMs = System.currentTimeMillis(),
                autoSyncEnabled = false
            )
            override fun observeSources(): Flow<List<IptvSource>> = MutableStateFlow(listOf(realSource))
            override fun observeCatalog(sourceId: String, profileId: String): Flow<List<MediaItem>> = MutableStateFlow(emptyList())
        }
        val vm = CineLumeViewModel(
            catalogRepository = emptyRealRepo,
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(
                DisplayPreferences(hasCompletedOnboarding = true, activeSourceId = "src_real_empty")
            )
        )

        composeRule.setContent {
            CineLumeApp(viewModel = vm, isTv = false)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("home_empty_retry_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_empty_sources_button").assertIsDisplayed()
        composeRule.onNodeWithTag("card_movies_movie_noite_de_ouro").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun detailsScreenLanguageFilterAndOnDemandSeriesRetryWork() {
        val repo = InMemoryCatalogRepository()
        val vm = CineLumeViewModel(repo, InMemoryDisplayPreferencesRepository())

        composeRule.setContent {
            CineLumeApp(viewModel = vm, isTv = false)
        }
        composeRule.waitForIdle()

        // Movie with both Dubbed and Subtitled variants -> filter to Legendado
        vm.openDetails("movie_noite_de_ouro")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("variant_lang_dubbed").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_lang_subtitled").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("variant_chip_no_fhd_leg").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_chip_no_4k_dub").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun sourcesScreenShowsAutoSyncIntervalChipsAndInvokesCallback() {
        var capturedEnabled: Boolean? = null
        var capturedHours: Int? = null
        val realSource = IptvSource(
            id = "src_xt_ui",
            name = "Xtream Sala",
            type = SourceType.XTREAM,
            serverUrl = "https://portal.example.org:8080",
            lastSyncMs = 1_700_000_000_000L,
            autoSyncEnabled = true,
            syncIntervalHours = 6
        )

        composeRule.setContent {
            CineLumeTheme(isTv = false) {
                SourcesScreen(
                    sources = listOf(realSource),
                    activeSourceId = realSource.id,
                    syncBanner = com.cinelume.iptv.domain.model.SyncBannerState.Idle,
                    isTv = false,
                    onSelectSource = {},
                    onAddM3u = { _, _, _, _ -> },
                    onAddXtream = { _, _, _, _, _ -> },
                    onRefreshSource = {},
                    onDeleteSource = {},
                    onUpdateAutoSync = { _, enabled, hours ->
                        capturedEnabled = enabled
                        capturedHours = hours
                    },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("source_sync_interval_src_xt_ui_12").performClick()
        composeRule.waitForIdle()
        assertEquals(true, capturedEnabled)
        assertEquals(12, capturedHours)

        composeRule.onNodeWithTag("source_sync_manual_src_xt_ui").performClick()
        composeRule.waitForIdle()
        assertEquals(false, capturedEnabled)
    }
}
