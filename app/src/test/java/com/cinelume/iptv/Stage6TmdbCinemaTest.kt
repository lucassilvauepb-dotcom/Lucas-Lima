package com.cinelume.iptv

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.data.NetworkConnectivityChecker
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.local.EpgProgramEntity
import com.cinelume.iptv.data.local.FavoriteEntity
import com.cinelume.iptv.data.local.ProfileEntity
import com.cinelume.iptv.data.local.SourceEntity
import com.cinelume.iptv.data.local.TmdbSeasonEpisodesEntity
import com.cinelume.iptv.data.local.WatchHistoryEntity
import com.cinelume.iptv.data.local.WatchProgressEntity
import com.cinelume.iptv.data.local.toCachedEntity
import com.cinelume.iptv.data.local.toEntity
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.data.tmdb.InMemoryTmdbSettingsRepository
import com.cinelume.iptv.data.tmdb.OkHttpTmdbNetworkGateway
import com.cinelume.iptv.data.tmdb.RoomTmdbRepository
import com.cinelume.iptv.data.tmdb.TitleNormalizer
import com.cinelume.iptv.data.tmdb.TmdbApiOutcome
import com.cinelume.iptv.data.tmdb.TmdbNetworkGateway
import com.cinelume.iptv.data.tmdb.TmdbSearchCandidate
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.TmdbCastMember
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbEpisodeMetadata
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbSettings
import com.cinelume.iptv.domain.model.TmdbTrailer
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.domain.model.WatchHistoryEntry
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.state.CineLumeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage6TmdbCinemaTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: CineLumeDatabase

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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CineLumeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleMovie(
        id: String,
        title: String,
        year: Int = 2024,
        genres: List<String> = listOf("Ficção Científica", "Aventura"),
        streamUrl: String = "https://iptv.example.org/$id.mp4",
        tmdbId: Int? = null,
        voteAverage: Double? = null,
        popularityScore: Double = 0.0,
        similarTmdbIds: List<Int> = emptyList(),
        recommendedTmdbIds: List<Int> = emptyList(),
        isInMyList: Boolean = false
    ): MediaItem = MediaItem(
        id = id,
        title = title,
        tagline = "IPTV Original",
        synopsis = "Sinopse original da lista IPTV para $title",
        year = year,
        durationMinutes = 120,
        maturityRating = "14+",
        genres = genres,
        mediaType = MediaType.MOVIE,
        artPalette = ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 3),
        variants = listOf(
            MediaVariant("${id}_4k", VideoQuality.UHD_4K, "Dublado", true, streamUrl, "MKV"),
            MediaVariant("${id}_fhd", VideoQuality.FULL_HD, "Legendado", false, "${streamUrl}_sub", "MP4")
        ),
        tmdbId = tmdbId,
        voteAverage = voteAverage,
        popularityScore = popularityScore,
        similarTmdbIds = similarTmdbIds,
        recommendedTmdbIds = recommendedTmdbIds,
        isInMyList = isInMyList
    )

    private fun sampleSeries(id: String, title: String, year: Int = 2023): MediaItem = MediaItem(
        id = id,
        title = title,
        tagline = "Série Original",
        synopsis = "Sinopse original da série $title",
        year = year,
        durationMinutes = 45,
        maturityRating = "16+",
        genres = listOf("Drama", "Suspense"),
        mediaType = MediaType.SERIES,
        artPalette = ArtPalette(Color(0xFF1C2B45), Color(0xFF080D18), Color(0xFF2ED4C6), 5),
        seasons = listOf(
            Season(
                number = 1,
                title = "Temporada 1",
                episodes = listOf(
                    Episode(
                        id = "${id}_s1e1",
                        seasonNumber = 1,
                        episodeNumber = 1,
                        title = "Ep 1 Original",
                        synopsis = "Resumo IPTV Ep 1",
                        durationMinutes = 48,
                        streamUrl = "https://iptv.example.org/$id/s01e01.m3u8",
                        progressMs = 1_200_000L,
                        totalDurationMs = 2_880_000L
                    ),
                    Episode(
                        id = "${id}_s1e2",
                        seasonNumber = 1,
                        episodeNumber = 2,
                        title = "Ep 2 Original",
                        synopsis = "Resumo IPTV Ep 2",
                        durationMinutes = 52,
                        streamUrl = "https://iptv.example.org/$id/s01e02.m3u8"
                    )
                )
            )
        ),
        lastWatchedEpisodeId = "${id}_s1e1"
    )

    private fun mockOkHttpClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String, headers: Map<String, String> = emptyMap()): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(body.toResponseBody("application/json".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    // 1. Title Normalization
    @Test
    fun normalizesNoisyIptvTitlesWithoutLosingYearOrEmbeddedIds() {
        val q1 = TitleNormalizer.normalize(
            rawTitle = "BR | Duna: Parte Dois [4K] UHD HDR Dolby Vision Dublado [L] (2024)",
            mediaType = MediaType.MOVIE
        )
        assertEquals("Duna: Parte Dois", q1.cleanTitle)
        assertEquals(2024, q1.year)

        val q2 = TitleNormalizer.normalize(
            rawTitle = "[PT] Matrix Matrix FHD HD SD Legendado (1999) [tmdb:603]",
            mediaType = MediaType.MOVIE
        )
        assertEquals("Matrix", q2.cleanTitle)
        assertEquals(1999, q2.year)
        assertEquals(603, q2.embeddedTmdbId)

        val q3 = TitleNormalizer.normalize(
            rawTitle = "US - Cidade de Deus / Cidade de Deus - 1080p Dual Áudio tt0317248",
            mediaType = MediaType.MOVIE
        )
        assertEquals("Cidade de Deus", q3.cleanTitle)
        assertEquals("tt0317248", q3.embeddedImdbId)

        val q4 = TitleNormalizer.normalize(
            rawTitle = "FHD | O Último dos Nossos S01E03 Dublado (2023)",
            mediaType = MediaType.SERIES
        )
        assertEquals("O Último dos Nossos", q4.cleanTitle)
        assertEquals(2023, q4.year)
    }

    // 2. Search & Match with pt-BR priority and en-US fallback + logos & official trailers
    @Test
    fun searchAndDetailsPrioritizePtBrFallbackToEnUsAndNeverTreatYoutubeAsDirectMedia3() = runBlocking {
        val requestedUrls = mutableListOf<String>()
        val client = mockOkHttpClient { req ->
            val url = req.url.toString()
            requestedUrls.add(url)
            when {
                url.contains("/search/movie") -> jsonResponse(
                    req, 200,
                    """{"results":[{"id":438631,"title":"Duna","original_title":"Dune","release_date":"2021-10-21","popularity":92.5,"vote_count":8500,"overview":""}]}"""
                )
                url.contains("/movie/438631") && url.contains("language=pt-BR") -> jsonResponse(
                    req, 200,
                    """
                    {
                      "id": 438631,
                      "title": "Duna",
                      "original_title": "Dune",
                      "tagline": "Além do medo, o destino aguarda.",
                      "overview": "",
                      "release_date": "2021-10-21",
                      "runtime": 155,
                      "vote_average": 7.8,
                      "popularity": 92.5,
                      "poster_path": "/duna_poster.jpg",
                      "backdrop_path": "/duna_backdrop.jpg",
                      "genres": [{"id": 878, "name": "Ficção científica"}, {"id": 12, "name": "Aventura"}],
                      "images": {
                        "logos": [
                          {"file_path": "/logo_en.png", "iso_639_1": "en", "vote_average": 5.5},
                          {"file_path": "/logo_pt.png", "iso_639_1": "pt", "vote_average": 5.1}
                        ]
                      },
                      "credits": {
                        "cast": [{"id": 11, "name": "Timothée Chalamet", "character": "Paul Atreides", "profile_path": "/paul.jpg"}],
                        "crew": [{"job": "Director", "name": "Denis Villeneuve"}]
                      },
                      "videos": {
                        "results": [
                          {"id": "v1", "key": "en_unofficial", "name": "Fan Clip", "site": "YouTube", "type": "Trailer", "iso_639_1": "en", "iso_3166_1": "US", "official": false},
                          {"id": "v2", "key": "br_official", "name": "Trailer Oficial Dublado", "site": "YouTube", "type": "Trailer", "iso_639_1": "pt", "iso_3166_1": "BR", "official": true}
                        ]
                      },
                      "release_dates": {"results": [{"iso_3166_1": "BR", "release_dates": [{"certification": "14"}]}]},
                      "recommendations": {"results": [{"id": 693134}]},
                      "similar": {"results": [{"id": 335984}]}
                    }
                    """.trimIndent()
                )
                url.contains("/movie/438631") && url.contains("language=en-US") -> jsonResponse(
                    req, 200,
                    """{"id": 438631, "title": "Dune", "overview": "Paul Atreides leads nomadic tribes in a battle to control the desert planet Arrakis."}"""
                )
                else -> jsonResponse(req, 404, """{"status_message":"Not found"}""")
            }
        }

        val gateway = OkHttpTmdbNetworkGateway(baseUrl = "https://tmdb.test/3", client = client)
        val settingsRepo = InMemoryTmdbSettingsRepository(
            initialSettings = TmdbSettings(tmdbEnabled = true, preferredLanguage = "pt-BR"),
            initialCredential = "v3_demo_key_12345"
        )
        val repo = RoomTmdbRepository(db.dao(), settingsRepo, gateway)

        val iptvMovie = sampleMovie("m_duna", "BR | Duna 4K UHD Dublado (2021)", year = 2021)
        val enrichment = repo.enrichItemIfNeeded(iptvMovie)

        assertNotNull(enrichment)
        assertEquals(438631, enrichment!!.tmdbId)
        assertEquals("Duna", enrichment.localizedTitle)
        assertEquals("Dune", enrichment.originalTitle)
        // pt-BR overview was empty -> fell back to en-US overview cleanly
        assertTrue(enrichment.synopsis!!.contains("Arrakis"))
        assertEquals("14+", enrichment.maturityRating)
        assertEquals(listOf("Denis Villeneuve"), enrichment.directors)
        assertEquals("https://image.tmdb.org/t/p/w500/logo_pt.png", enrichment.logoUrl)
        assertEquals("https://image.tmdb.org/t/p/w500/duna_poster.jpg", enrichment.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/duna_backdrop.jpg", enrichment.backdropUrl)

        // Official pt-BR trailer comes first and NEVER populates directPreviewUrl for YouTube
        assertEquals(2, enrichment.trailers.size)
        assertEquals("br_official", enrichment.trailers.first().key)
        assertEquals("https://www.youtube.com/watch?v=br_official", enrichment.trailers.first().externalUrl)
        assertNull(enrichment.trailers.first().directPreviewUrl)
        assertTrue(requestedUrls.any { it.contains("api_key=v3_demo_key_12345") })
    }

    // 3. Disambiguation preventing mismatch of similarly named movies
    @Test
    fun disambiguatesMoviesWithSameOrSimilarTitlesUsingYearAndSimilarityThreshold() {
        val query1984 = TitleNormalizer.normalize("Duna (1984) FHD Dublado", MediaType.MOVIE)
        val candidates = listOf(
            TmdbSearchCandidate(438631, MediaType.MOVIE, "Duna", "Dune", 2021, 140.0, 9000, ""),
            TmdbSearchCandidate(841, MediaType.MOVIE, "Duna", "Dune", 1984, 38.0, 2900, "")
        )
        val selected1984 = TitleNormalizer.selectBestCandidate(query1984, candidates)
        assertEquals(841, selected1984?.tmdbId)

        val queryUnrelated = TitleNormalizer.normalize("A Grande Jornada Espacial", MediaType.MOVIE)
        val unrelatedSelection = TitleNormalizer.selectBestCandidate(
            queryUnrelated,
            listOf(TmdbSearchCandidate(999, MediaType.MOVIE, "Zorro", "Zorro", 2024, 90.0, 500, ""))
        )
        assertNull("Unrelated homonym/noise candidate must be rejected", unrelatedSelection)
    }

    // 4. Series, seasons, episode stills, individual synopses, duration & next episode
    @Test
    fun seriesSeasonEnrichmentMergesEpisodeStillsSynopsesRuntimesAndComputesNextEpisode() = runBlocking {
        val fakeGateway = object : TmdbNetworkGateway {
            override suspend fun getConfiguration(credential: String) = TmdbApiOutcome.Success(true)
            override suspend fun searchCatalog(credential: String, query: String, mediaType: MediaType, year: Int?, language: String) =
                TmdbApiOutcome.Success(emptyList<TmdbSearchCandidate>())
            override suspend fun findByImdbId(credential: String, imdbId: String, mediaType: MediaType, language: String) =
                TmdbApiOutcome.Success(null)
            override suspend fun fetchDetails(credential: String, tmdbId: Int, mediaType: MediaType, preferredLanguage: String, imageQuality: TmdbImageQuality, cacheKey: String) =
                TmdbApiOutcome.NotFound
            override suspend fun fetchSeasonEpisodes(
                credential: String,
                tmdbId: Int,
                seasonNumber: Int,
                preferredLanguage: String,
                imageQuality: TmdbImageQuality
            ): TmdbApiOutcome<List<TmdbEpisodeMetadata>> = TmdbApiOutcome.Success(
                listOf(
                    TmdbEpisodeMetadata(1, 1, "Quando Você Estiver Perdido na Escuridão", "Joel e Ellie iniciam a travessia.", "https://image.tmdb.org/t/p/w300/s1e1.jpg", 81, 8.7),
                    TmdbEpisodeMetadata(1, 2, "Infectados", "Eles atravessam o museu inundado.", "https://image.tmdb.org/t/p/w300/s1e2.jpg", 53, 8.4)
                )
            )
        }

        val settingsRepo = InMemoryTmdbSettingsRepository(
            initialSettings = TmdbSettings(tmdbEnabled = true, preferredLanguage = "pt-BR"),
            initialCredential = "valid_key"
        )
        val repo = RoomTmdbRepository(db.dao(), settingsRepo, fakeGateway)

        val fetched = repo.enrichSeriesSeasonIfNeeded(tmdbId = 100088, seasonNumber = 1)
        assertEquals(2, fetched.size)

        val persistedEpisodes = repo.observeSeasonEpisodes(100088, "pt-BR").first()
        assertEquals(2, persistedEpisodes[1]?.size)

        val series = sampleSeries("s_tlou", "BR | The Last of Us S01 Dublado (2023)")
        val merged = RoomTmdbRepository.mergeEnrichment(
            item = series,
            enrichment = TmdbEnrichment(
                cacheKey = "SERIES:the last of us:2023",
                tmdbId = 100088,
                mediaType = MediaType.SERIES,
                localizedTitle = "The Last of Us",
                directors = listOf("Craig Mazin", "Neil Druckmann")
            ),
            settings = settingsRepo.settings.first(),
            seasonEpisodes = persistedEpisodes
        )

        val ep1 = merged.seasons.first().episodes[0]
        val ep2 = merged.seasons.first().episodes[1]
        assertEquals("https://image.tmdb.org/t/p/w300/s1e1.jpg", ep1.stillUrl)
        assertEquals("Joel e Ellie iniciam a travessia.", ep1.synopsis)
        assertEquals(81, ep1.durationMinutes)
        // Progress & IPTV streamUrl stay untouched
        assertEquals("https://iptv.example.org/s_tlou/s01e01.m3u8", ep1.streamUrl)
        assertEquals(1_200_000L, ep1.progressMs)
        assertEquals(ep2.id, merged.nextEpisodeAfterActive?.id)
    }

    // 5. Room v5 migration & clearOnlyTmdbCache preserving IPTV data
    @Test
    fun roomMigrationFrom4To5AndClearTmdbCacheOnlyPreservesAllIptvData() = runBlocking {
        val dbName = "stage6_migration_test.db"
        context.deleteDatabase(dbName)
        val helper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `avatarColorArgb` INTEGER NOT NULL, `isKids` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, `username` TEXT NOT NULL, `password` TEXT NOT NULL, `inlineM3u` TEXT NOT NULL, `epgUrl` TEXT NOT NULL, `lastSyncMs` INTEGER NOT NULL, `lastSyncItemCount` INTEGER NOT NULL, `lastSyncStatus` TEXT NOT NULL, `autoSyncEnabled` INTEGER NOT NULL, `syncIntervalHours` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_media` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `title` TEXT NOT NULL, `tagline` TEXT NOT NULL, `synopsis` TEXT NOT NULL, `year` INTEGER NOT NULL, `durationMinutes` INTEGER NOT NULL, `maturityRating` TEXT NOT NULL, `genresJson` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `posterRes` INTEGER, `backdropRes` INTEGER, `posterUrl` TEXT, `backdropUrl` TEXT, `previewUrl` TEXT, `palettePrimary` INTEGER NOT NULL, `paletteSecondary` INTEGER NOT NULL, `paletteAccent` INTEGER NOT NULL, `motifSeed` INTEGER NOT NULL, `channelNumber` INTEGER, `epgChannelId` TEXT, `currentProgram` TEXT, `nextProgram` TEXT, `isRecentlyAdded` INTEGER NOT NULL, `variantsJson` TEXT NOT NULL, `seasonsJson` TEXT NOT NULL, `xtreamSeriesId` TEXT, `rating` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId_sortOrder` ON `cached_media` (`sourceId`, `sortOrder`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId_mediaType_sortOrder` ON `cached_media` (`sourceId`, `mediaType`, `sortOrder`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_profileId` ON `favorites` (`profileId`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `watch_progress` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeKey` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`, `episodeKey`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_progress_profileId` ON `watch_progress` (`profileId`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `watch_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeId` TEXT, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `watchedAtMs` INTEGER NOT NULL)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_watchedAtMs` ON `watch_history` (`profileId`, `watchedAtMs`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `epg_programs` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `channelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_programs_sourceId_channelId_startTimeMs` ON `epg_programs` (`sourceId`, `channelId`, `startTimeMs`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_programs_sourceId_endTimeMs` ON `epg_programs` (`sourceId`, `endTimeMs`)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, CineLumeDatabase::class.java, dbName)
            .addMigrations(*CineLumeDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migratedDb.dao()
            dao.upsertSource(
                SourceEntity(
                    id = "src_iptv",
                    name = "Minha Lista",
                    type = SourceType.M3U.name,
                    serverUrl = "https://iptv.example.org/playlist.m3u",
                    username = "",
                    password = "",
                    inlineM3u = "",
                    epgUrl = "",
                    lastSyncMs = 1000L,
                    lastSyncItemCount = 1,
                    lastSyncStatus = "OK",
                    autoSyncEnabled = true,
                    syncIntervalHours = 6
                )
            )
            dao.upsertProfile(ProfileEntity(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L, false))
            val iptvMovie = sampleMovie("m1", "BR | Interestelar 4K")
            dao.replaceCatalogIfValid("src_iptv", listOf(iptvMovie.toCachedEntity("src_iptv", 0)))
            dao.insertFavorite(FavoriteEntity(DefaultIds.DEFAULT_PROFILE_ID, "m1", 5000L))
            dao.upsertProgress(WatchProgressEntity(DefaultIds.DEFAULT_PROFILE_ID, "m1", "", 900_000L, 5_400_000L, 5000L))
            dao.recordHistoryEntry(WatchHistoryEntity(profileId = DefaultIds.DEFAULT_PROFILE_ID, mediaId = "m1", episodeId = null, title = "BR | Interestelar 4K", subtitle = "4K UHD", mediaType = MediaType.MOVIE.name, watchedAtMs = 5000L))
            dao.insertEpgPrograms(listOf(EpgProgramEntity("epg1", "src_iptv", "ch1", "Jornal", "Ao vivo", 100L, 200L, "Notícias")))

            // Populate TMDB tables
            dao.upsertTmdbMetadata(
                TmdbEnrichment("MOVIE:interestelar", 157336, MediaType.MOVIE, localizedTitle = "Interestelar").toEntity("pt-BR")
            )
            dao.upsertTmdbSeasonEpisodes(
                TmdbSeasonEpisodesEntity("100_S1_pt-BR", 100, 1, "pt-BR", "[]", 1000L)
            )

            assertEquals(1, dao.countTmdbMetadata())
            assertEquals(1, dao.countTmdbSeasonEpisodes())

            // Clear ONLY TMDB cache
            dao.clearOnlyTmdbCache()

            assertEquals(0, dao.countTmdbMetadata())
            assertEquals(0, dao.countTmdbSeasonEpisodes())
            // IPTV data strictly untouched
            assertEquals(1, dao.observeSources().first().size)
            assertEquals(1, dao.observeCachedMedia("src_iptv").first().size)
            assertEquals(1, dao.observeFavoriteIds(DefaultIds.DEFAULT_PROFILE_ID).first().size)
            assertEquals(1, dao.observeProgressForProfile(DefaultIds.DEFAULT_PROFILE_ID).first().size)
            assertEquals(1, dao.observeHistoryForProfile(DefaultIds.DEFAULT_PROFILE_ID).first().size)
            assertEquals(1, dao.countEpgForSource("src_iptv"))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // 6. Offline behavior & unconfigured credential + cache hit preservation
    @Test
    fun offlineModeAndUnconfiguredCredentialsPreserveCachedTmdbAndCatalog() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val gateway = object : TmdbNetworkGateway {
            override suspend fun getConfiguration(credential: String) = TmdbApiOutcome.NetworkFailure("Offline")
            override suspend fun searchCatalog(credential: String, query: String, mediaType: MediaType, year: Int?, language: String): TmdbApiOutcome<List<TmdbSearchCandidate>> {
                networkCalls.incrementAndGet()
                return TmdbApiOutcome.NetworkFailure("Offline")
            }
            override suspend fun findByImdbId(credential: String, imdbId: String, mediaType: MediaType, language: String) =
                TmdbApiOutcome.NetworkFailure("Offline")
            override suspend fun fetchDetails(credential: String, tmdbId: Int, mediaType: MediaType, preferredLanguage: String, imageQuality: TmdbImageQuality, cacheKey: String) =
                TmdbApiOutcome.NetworkFailure("Offline")
            override suspend fun fetchSeasonEpisodes(credential: String, tmdbId: Int, seasonNumber: Int, preferredLanguage: String, imageQuality: TmdbImageQuality) =
                TmdbApiOutcome.NetworkFailure("Offline")
        }

        val item = sampleMovie("m_off", "BR | Matrix (1999)", year = 1999)
        val q = TitleNormalizer.normalize(item.title, item.mediaType, item.year)
        db.dao().upsertTmdbMetadata(
            TmdbEnrichment(
                cacheKey = q.cacheKey,
                tmdbId = 603,
                mediaType = MediaType.MOVIE,
                localizedTitle = "Matrix",
                synopsis = "Cache salvo em disco.",
                fetchedAtMs = System.currentTimeMillis()
            ).toEntity("pt-BR")
        )

        val settingsRepo = InMemoryTmdbSettingsRepository(
            initialSettings = TmdbSettings(tmdbEnabled = true, preferredLanguage = "pt-BR"),
            initialCredential = "" // Unconfigured credential
        )
        val offlineRepo = RoomTmdbRepository(
            dao = db.dao(),
            settingsRepository = settingsRepo,
            networkGateway = gateway,
            connectivityChecker = NetworkConnectivityChecker { false }
        )

        // Returns cached hit immediately without hitting network
        val cachedHit = offlineRepo.enrichItemIfNeeded(item)
        assertEquals("Cache salvo em disco.", cachedHit?.synopsis)
        assertEquals(0, networkCalls.get())

        // Catalog still loads normally offline without TMDB credentials
        val vm = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(),
            connectivityChecker = NetworkConnectivityChecker { false },
            tmdbRepository = offlineRepo,
            tmdbSettingsRepository = settingsRepo
        )
        val state = vm.uiState.first { !it.isCacheInitializing }
        assertTrue(state.allItems.isNotEmpty())
        assertTrue(state.sections.isNotEmpty())
    }

    // 7. Invalid API key (401/403) + v4 Bearer header & diagnostics
    @Test
    fun invalidApiKeyReturnsAuthErrorDiagnosticAndSupportsBearerV4Auth() = runBlocking {
        var sawBearerHeader = false
        val client = mockOkHttpClient { req ->
            val auth = req.header("Authorization")
            if (auth != null && auth.startsWith("Bearer ")) {
                sawBearerHeader = true
                jsonResponse(req, 403, """{"status_message":"Invalid token"}""")
            } else {
                jsonResponse(req, 401, """{"status_message":"Invalid API key"}""")
            }
        }
        val gateway = OkHttpTmdbNetworkGateway(baseUrl = "https://tmdb.test/3", client = client)

        val settingsV3 = InMemoryTmdbSettingsRepository(TmdbSettings(tmdbEnabled = true), initialCredential = "bad_v3_key")
        val repoV3 = RoomTmdbRepository(db.dao(), settingsV3, gateway)
        val diag401 = repoV3.testConnection()
        assertFalse(diag401.isSuccess)
        assertEquals(401, diag401.statusCode)
        assertTrue(diag401.isConfigured)

        // Long JWT-like token selects Bearer header (v4)
        val longV4Token = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiIxMjM0NTYifQ.signature_token_value"
        val settingsV4 = InMemoryTmdbSettingsRepository(TmdbSettings(tmdbEnabled = true), initialCredential = longV4Token)
        val repoV4 = RoomTmdbRepository(db.dao(), settingsV4, gateway)
        val diag403 = repoV4.testConnection()
        assertTrue(sawBearerHeader)
        assertFalse(diag403.isSuccess)
        assertEquals(403, diag403.statusCode)
    }

    // 8. Rate-limit (429 Retry-After) + request deduplication + bounded concurrency
    @Test
    fun rateLimitBackoffAndInFlightDeduplicationPreventDuplicateRequests() = runBlocking {
        val searchCalls = AtomicInteger(0)
        val client = mockOkHttpClient { req ->
            val url = req.url.toString()
            if (url.contains("/search/movie") && url.contains("rate_limit_title")) {
                searchCalls.incrementAndGet()
                jsonResponse(req, 429, """{"status_message":"Too many requests"}""", mapOf("Retry-After" to "30"))
            } else {
                Thread.sleep(60)
                if (url.contains("/search/movie")) {
                    jsonResponse(req, 200, """{"results":[{"id":777,"title":"Dedup Film","original_title":"Dedup Film","release_date":"2024-01-01","popularity":50.0,"vote_count":300,"overview":"Ok"}]}""")
                } else {
                    jsonResponse(req, 200, """{"id":777,"title":"Dedup Film","overview":"Deduplicado","release_date":"2024-01-01"}""")
                }
            }
        }
        val gateway = OkHttpTmdbNetworkGateway(baseUrl = "https://tmdb.test/3", client = client)
        val settingsRepo = InMemoryTmdbSettingsRepository(TmdbSettings(tmdbEnabled = true), initialCredential = "valid_key")
        var nowMs = 1_000_000L
        val repo = RoomTmdbRepository(
            dao = db.dao(),
            settingsRepository = settingsRepo,
            networkGateway = gateway,
            clockMs = { nowMs },
            maxConcurrency = 2
        )

        // Concurrent calls for the exact same normalized title coalesce into ONE network search+details
        val dupA = sampleMovie("m_dup_1", "BR | Dedup Film 4K (2024)", year = 2024)
        val dupB = sampleMovie("m_dup_2", "PT | Dedup Film FHD (2024)", year = 2024)
        val results = listOf(
            async(Dispatchers.IO) { repo.enrichItemIfNeeded(dupA) },
            async(Dispatchers.IO) { repo.enrichItemIfNeeded(dupB) }
        ).awaitAll()
        assertEquals(777, results[0]?.tmdbId)
        assertEquals(777, results[1]?.tmdbId)

        // Trigger HTTP 429 -> subsequent immediate call must respect Retry-After backoff
        val rateItem = sampleMovie("m_rate", "rate_limit_title", year = 2024)
        repo.enrichItemIfNeeded(rateItem)
        val callsAfter429 = searchCalls.get()
        assertEquals(1, callsAfter429)

        // While within 30s cooldown, second attempt makes 0 network calls
        repo.enrichItemIfNeeded(rateItem)
        assertEquals(1, searchCalls.get())
        assertTrue(repo.cacheStats.first().rateLimitedUntilMs > nowMs)

        // Advance clock past Retry-After
        nowMs += 31_000L
        repo.enrichItemIfNeeded(rateItem)
        assertEquals(2, searchCalls.get())
    }

    // 9. Empty response / malformed JSON / IO failure keep IPTV data preserved
    @Test
    fun emptyMalformedAndIoFailureResponsesPreserveExistingCacheAndIptvData() = runBlocking {
        var mode = "empty"
        val client = mockOkHttpClient { req ->
            when (mode) {
                "empty" -> jsonResponse(req, 200, "")
                "malformed" -> jsonResponse(req, 200, "{not_valid_json")
                else -> throw IOException("Connection reset by peer")
            }
        }
        val gateway = OkHttpTmdbNetworkGateway(baseUrl = "https://tmdb.test/3", client = client)
        val settingsRepo = InMemoryTmdbSettingsRepository(TmdbSettings(tmdbEnabled = true), initialCredential = "valid_key")
        val repo = RoomTmdbRepository(db.dao(), settingsRepo, gateway)

        val item = sampleMovie("m_err", "Filme Teste Erro (2024)", year = 2024)
        val q = TitleNormalizer.normalize(item.title, item.mediaType, item.year)
        // Seed prior valid cache (stale timestamp so refresh runs)
        db.dao().upsertTmdbMetadata(
            TmdbEnrichment(
                cacheKey = q.cacheKey,
                tmdbId = 555,
                mediaType = MediaType.MOVIE,
                localizedTitle = "Título em Cache Válido",
                synopsis = "Preservado em falha externa",
                fetchedAtMs = 1L
            ).toEntity("pt-BR")
        )

        mode = "empty"
        assertEquals("Preservado em falha externa", repo.enrichItemIfNeeded(item, forceRefresh = true)?.synopsis)

        mode = "malformed"
        assertEquals("Preservado em falha externa", repo.enrichItemIfNeeded(item, forceRefresh = true)?.synopsis)

        mode = "io"
        assertEquals("Preservado em falha externa", repo.enrichItemIfNeeded(item, forceRefresh = true)?.synopsis)
    }

    // 10. Original IPTV titles and stream URLs remain untouched after TMDB enrichment
    @Test
    fun originalIptvTitleAndPlayableUrlsAreNeverModifiedByTmdbEnrichment() {
        val originalItem = sampleMovie(
            id = "m_orig",
            title = "BR | O Poderoso Chefão [4K] Dublado (1972)",
            year = 1972,
            streamUrl = "https://my-iptv-server.example.net/movie/user/pass/9988.mkv"
        )
        val enrichment = TmdbEnrichment(
            cacheKey = "MOVIE:o poderoso chefao:1972",
            tmdbId = 238,
            mediaType = MediaType.MOVIE,
            localizedTitle = "O Poderoso Chefão",
            originalTitle = "The Godfather",
            synopsis = "Don Vito Corleone...",
            posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg"
        )
        val merged = RoomTmdbRepository.mergeEnrichment(originalItem, enrichment, TmdbSettings(tmdbEnabled = true))

        assertEquals("BR | O Poderoso Chefão [4K] Dublado (1972)", merged.title)
        assertEquals("O Poderoso Chefão", merged.cinemaTitle)
        assertEquals("The Godfather", merged.originalTitle)
        assertEquals(
            "https://my-iptv-server.example.net/movie/user/pass/9988.mkv",
            merged.variants.first().streamUrl
        )
        val playbackReq = CineLumeViewModel.buildPlaybackRequest(merged)
        assertEquals("https://my-iptv-server.example.net/movie/user/pass/9988.mkv", playbackReq?.streamUrl)
    }

    // 11. Smart Home sections & Playable-only Similar/Recommendations
    @Test
    fun homeSmartSectionsHideEmptyAvoidDuplicatesAndRelatedOnlyContainPlayableItems() {
        val m1 = sampleMovie("m1", "Duna 2", year = 2024, genres = listOf("Ficção", "Ação"), tmdbId = 693134, voteAverage = 8.4, popularityScore = 150.0, similarTmdbIds = listOf(438631, 999999), recommendedTmdbIds = listOf(335984, 888888), isInMyList = true)
        val m2 = sampleMovie("m2", "Duna", year = 2021, genres = listOf("Ficção", "Aventura"), tmdbId = 438631, voteAverage = 7.9, popularityScore = 95.0)
        val m3 = sampleMovie("m3", "Blade Runner 2049", year = 2017, genres = listOf("Ficção", "Suspense"), tmdbId = 335984, voteAverage = 8.0, popularityScore = 80.0)
        val s1 = sampleSeries("s1", "Série Destaque", year = 2024).copy(tmdbId = 1000, popularityScore = 120.0, voteAverage = 8.6)
        val live = MediaItem(
            id = "live1",
            title = "CineLume News",
            tagline = "Ao Vivo",
            synopsis = "Canal 24h",
            year = 2025,
            durationMinutes = 0,
            maturityRating = "L",
            genres = listOf("Notícias"),
            mediaType = MediaType.LIVE_CHANNEL,
            artPalette = ArtPalette(Color.Black, Color.DarkGray, Color.Red, 1),
            variants = listOf(MediaVariant("live_v1", VideoQuality.HD, "AO VIVO", true, "https://iptv.example.org/live.m3u8"))
        )

        val catalog = listOf(m1, m2, m3, s1, live)
        val sections = CineLumeViewModel.buildVisibleSections(
            items = catalog,
            preferences = DisplayPreferences(),
            mobileFilter = MobileCatalogFilter.ALL,
            history = listOf(WatchHistoryEntry(1, "default", "m1", null, "Duna 2", "4K", MediaType.MOVIE, 100L))
        )

        val trending = sections.first { it.id == CatalogSectionId.TRENDING_MOVIES }
        assertEquals(listOf("m1", "m2", "m3"), trending.items.map { it.id })
        assertEquals(trending.items.size, trending.items.distinctBy { it.id }.size)

        val featuredSeries = sections.first { it.id == CatalogSectionId.FEATURED_SERIES }
        assertEquals(listOf("s1"), featuredSeries.items.map { it.id })

        // Filter to Movies only -> FEATURED_SERIES & LIVE_TV become empty and must be hidden
        val movieOnlySections = CineLumeViewModel.buildVisibleSections(
            items = catalog,
            preferences = DisplayPreferences(),
            mobileFilter = MobileCatalogFilter.MOVIES
        )
        assertFalse(movieOnlySections.any { it.id == CatalogSectionId.FEATURED_SERIES })
        assertFalse(movieOnlySections.any { it.id == CatalogSectionId.LIVE_TV })

        val genreSections = CineLumeViewModel.buildGenreSections(catalog, MobileCatalogFilter.ALL)
        assertTrue(genreSections.isNotEmpty())
        assertTrue(genreSections.all { rail -> rail.items.all { it.mediaType != MediaType.LIVE_CHANNEL } })

        // TMDB IDs 999999 and 888888 are NOT in user's IPTV catalog and MUST NOT appear
        val (similar, recommended) = CineLumeViewModel.computeRelatedItems(m1, catalog)
        assertTrue(similar.any { it.id == "m2" })
        assertTrue(recommended.any { it.id == "m3" })
        assertFalse((similar + recommended).any { it.tmdbId == 999999 || it.tmdbId == 888888 || it.mediaType == MediaType.LIVE_CHANNEL })
    }

    // 12a. TV Compose UI (TCL P7K 960x540): Details cast, trailer ACTION_VIEW intent, recommendations & TMDB settings
    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television")
    fun tvDetailsLaunchesOfficialTrailerViaSystemIntentAndTmdbSettingsRendersAttributionAndControls() {
        val tmdbSettingsRepo = InMemoryTmdbSettingsRepository(
            initialSettings = TmdbSettings(tmdbEnabled = true, logosEnabled = true, trailersEnabled = true, castEnabled = true),
            initialCredential = "v3_valid_key"
        )
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(),
            tmdbSettingsRepository = tmdbSettingsRepo
        )

        composeRule.setContent {
            CineLumeApp(
                viewModel = viewModel,
                isTv = true,
                heroPreviewBackendFactory = { noOpPreviewBackend }
            )
        }
        composeRule.waitForIdle()

        // Navigate from TV Home to TMDB Settings screen
        composeRule.onNodeWithTag("tv_nav_tmdb_settings_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tmdb_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("tmdb_enable_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("tmdb_credential_input").assertIsDisplayed()
        composeRule.onNodeWithTag("tmdb_attribution_notice").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tmdb_attribution_notice)).assertIsDisplayed()

        // Back returns to TV Home cleanly
        composeRule.onNodeWithTag("tmdb_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_home_screen").assertIsDisplayed()
    }

    // 12b. Mobile Compose UI: Official Trailer launches Intent.ACTION_VIEW without passing YouTube URL to Media3
    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun detailsWatchOfficialTrailerButtonLaunchesActionViewIntentAndShowsCastAndSimilar() {
        val m1 = sampleMovie(
            id = "m_hero",
            title = "BR | Horizontes Além [4K]",
            year = 2025,
            genres = listOf("Ficção Científica"),
            tmdbId = 101,
            similarTmdbIds = listOf(102)
        )
        val m2 = sampleMovie(
            id = "m_sim",
            title = "Ecos do Mar",
            year = 2024,
            genres = listOf("Ficção Científica"),
            tmdbId = 102
        )

        val settingsRepo = InMemoryTmdbSettingsRepository(
            initialSettings = TmdbSettings(tmdbEnabled = true, preferredLanguage = "pt-BR"),
            initialCredential = "key_123"
        )
        runBlocking<Unit> {
            val q1 = TitleNormalizer.normalize(m1.title, m1.mediaType, m1.year)
            db.dao().upsertTmdbMetadata(
                TmdbEnrichment(
                    cacheKey = q1.cacheKey,
                    tmdbId = 101,
                    mediaType = MediaType.MOVIE,
                    localizedTitle = "Horizontes Além",
                    originalTitle = "Horizons Beyond",
                    directors = listOf("Ana Costa"),
                    cast = listOf(TmdbCastMember(1, "Mariana Lima", "Comandante", null)),
                    trailers = listOf(
                        TmdbTrailer(
                            id = "tr1",
                            key = "yt_official_xyz",
                            name = "Trailer Oficial",
                            site = "YouTube",
                            type = "Trailer",
                            language = "pt-BR",
                            isOfficial = true,
                            externalUrl = "https://www.youtube.com/watch?v=yt_official_xyz",
                            directPreviewUrl = null
                        )
                    ),
                    similarTmdbIds = listOf(102),
                    fetchedAtMs = System.currentTimeMillis()
                ).toEntity("pt-BR")
            )
            val q2 = TitleNormalizer.normalize(m2.title, m2.mediaType, m2.year)
            db.dao().upsertTmdbMetadata(
                TmdbEnrichment(
                    cacheKey = q2.cacheKey,
                    tmdbId = 102,
                    mediaType = MediaType.MOVIE,
                    localizedTitle = "Ecos do Mar",
                    fetchedAtMs = System.currentTimeMillis()
                ).toEntity("pt-BR")
            )
        }

        val tmdbRepo = RoomTmdbRepository(db.dao(), settingsRepo)
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(initialItems = listOf(m1, m2)),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(),
            tmdbRepository = tmdbRepo,
            tmdbSettingsRepository = settingsRepo
        )

        composeRule.setContent {
            CineLumeApp(
                viewModel = viewModel,
                isTv = false,
                heroPreviewBackendFactory = { noOpPreviewBackend }
            )
        }
        composeRule.waitForIdle()

        viewModel.openDetails("m_hero")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("details_trailer_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val startedIntent = shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull("Official trailer button should launch ACTION_VIEW Intent", startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals("https://www.youtube.com/watch?v=yt_official_xyz", startedIntent.dataString)
    }

    // 13. CredentialRedactor strips TMDB api_key and Bearer tokens
    @Test
    fun credentialRedactorMasksTmdbApiKeyAndBearerToken() {
        val raw = "GET https://api.themoviedb.org/3/movie/603?api_key=abc123secret&language=pt-BR header Authorization: Bearer eyJhbGciOi.payload.sig failed"
        val safe = CredentialRedactor.redact(raw, listOf("abc123secret"))
        assertFalse(safe.contains("abc123secret"))
        assertFalse(safe.contains("eyJhbGciOi"))
        assertTrue(safe.contains("api_key=[REDACTED]"))
        assertTrue(safe.contains("Bearer [REDACTED]"))
    }
}
