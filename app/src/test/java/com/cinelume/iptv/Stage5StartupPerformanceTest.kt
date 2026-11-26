package com.cinelume.iptv

import android.content.Context
import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.cinelume.iptv.data.DataStoreDisplayPreferencesRepository
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.ImagePrefetcher
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.data.NetworkConnectivityChecker
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.StartupMetrics
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.local.EpgProgramEntity
import com.cinelume.iptv.data.local.FavoriteEntity
import com.cinelume.iptv.data.local.ProfileEntity
import com.cinelume.iptv.data.local.SourceEntity
import com.cinelume.iptv.data.local.WatchHistoryEntity
import com.cinelume.iptv.data.local.WatchProgressEntity
import com.cinelume.iptv.data.local.toCachedEntity
import com.cinelume.iptv.data.remote.IptvNetworkGateway
import com.cinelume.iptv.data.remote.RemoteCatalogFetcher
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.state.CineLumeViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage5StartupPerformanceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleItem(
        id: String,
        title: String,
        mediaType: MediaType = MediaType.MOVIE,
        posterUrl: String? = "https://img.example.org/$id.jpg",
        backdropUrl: String? = "https://img.example.org/${id}_bg.jpg",
        playbackPositionMs: Long = 0L,
        totalDurationMs: Long = 5_400_000L
    ): MediaItem = MediaItem(
        id = id,
        title = title,
        tagline = "Ação",
        synopsis = "Sinopse de $title",
        year = 2025,
        durationMinutes = 90,
        maturityRating = "14+",
        genres = listOf("Ação"),
        mediaType = mediaType,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        artPalette = ArtPalette(Color(0xFF0E223D), Color(0xFF09111F), Color(0xFFF5A623), 1),
        variants = listOf(
            MediaVariant("${id}_4k", VideoQuality.UHD_4K, "Dublado", true, "https://cdn.example.org/$id.mp4")
        ),
        playbackPositionMs = playbackPositionMs,
        totalDurationMs = totalDurationMs
    )

    @Test
    fun coilImageLoaderConfiguresMemoryDiskCacheAndPrefetcherDeduplicates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imageLoader = Coil.imageLoader(context)

        assertNotNull("Memory cache should be configured", imageLoader.memoryCache)
        assertTrue((imageLoader.memoryCache?.maxSize ?: 0) > 0)
        assertNotNull("Disk cache should be configured", imageLoader.diskCache)
        assertEquals(120L * 1024L * 1024L, imageLoader.diskCache?.maxSize)

        ImagePrefetcher.clearHistoryForTesting()
        val hero = sampleItem("hero_1", "Hero 1")
        val continueItems = (1..12).map { sampleItem("cw_$it", "CW $it") }
        val movieItems = (1..12).map { sampleItem("mv_$it", "Movie $it") }
        val sections = listOf(
            CatalogSection(CatalogSectionId.CONTINUE_WATCHING, R.string.section_continue_watching, continueItems, true),
            CatalogSection(CatalogSectionId.MOVIES, R.string.section_movies, movieItems, false)
        )

        val firstCount = ImagePrefetcher.prefetchHomeArtwork(
            context = context,
            heroItem = hero,
            sections = sections,
            maxCardsPerRail = 6,
            maxTotalRequests = 16
        )
        // 1 hero + 6 Continue Watching + 6 Movies = 13 unique artwork targets
        assertEquals(13, firstCount)

        // Identical second call must be fully deduplicated
        val duplicateCount = ImagePrefetcher.prefetchHomeArtwork(
            context = context,
            heroItem = hero,
            sections = sections,
            maxCardsPerRail = 6,
            maxTotalRequests = 16
        )
        assertEquals(0, duplicateCount)
    }

    @Test
    fun roomMigration3To4PreservesDataAndPaginatedQueriesWork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v3_to_v4.db"
        context.deleteDatabase(dbName)

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `avatarColorArgb` INTEGER NOT NULL, `isKids` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, `username` TEXT NOT NULL, `password` TEXT NOT NULL, `inlineM3u` TEXT NOT NULL, `epgUrl` TEXT NOT NULL, `lastSyncMs` INTEGER NOT NULL, `lastSyncItemCount` INTEGER NOT NULL, `lastSyncStatus` TEXT NOT NULL, `autoSyncEnabled` INTEGER NOT NULL DEFAULT 1, `syncIntervalHours` INTEGER NOT NULL DEFAULT 6, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `cached_media` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `title` TEXT NOT NULL, `tagline` TEXT NOT NULL, `synopsis` TEXT NOT NULL, `year` INTEGER NOT NULL, `durationMinutes` INTEGER NOT NULL, `maturityRating` TEXT NOT NULL, `genresJson` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `posterRes` INTEGER, `backdropRes` INTEGER, `posterUrl` TEXT, `backdropUrl` TEXT, `previewUrl` TEXT, `palettePrimary` INTEGER NOT NULL, `paletteSecondary` INTEGER NOT NULL, `paletteAccent` INTEGER NOT NULL, `motifSeed` INTEGER NOT NULL, `channelNumber` INTEGER, `epgChannelId` TEXT, `currentProgram` TEXT, `nextProgram` TEXT, `isRecentlyAdded` INTEGER NOT NULL, `variantsJson` TEXT NOT NULL, `seasonsJson` TEXT NOT NULL, `xtreamSeriesId` TEXT, `rating` TEXT, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_sourceId` ON `cached_media` (`sourceId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_profileId` ON `favorites` (`profileId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `watch_progress` (`profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeKey` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `mediaId`, `episodeKey`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_progress_profileId` ON `watch_progress` (`profileId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `watch_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `episodeId` TEXT, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `watchedAtMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_profileId_watchedAtMs` ON `watch_history` (`profileId`, `watchedAtMs`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `epg_programs` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `channelId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_programs_sourceId_channelId_startTimeMs` ON `epg_programs` (`sourceId`, `channelId`, `startTimeMs`)")

                    db.execSQL("INSERT INTO profiles VALUES ('p1', 'Principal', 4294288931, 0, 1000)")
                    db.execSQL("INSERT INTO sources VALUES ('src1', 'Lista Casa', 'XTREAM', 'https://tv.example.org', 'u', 'p', '', '', 5000, 1, 'OK', 1, 6)")
                    db.execSQL("INSERT INTO favorites VALUES ('p1', 'm_1', 1000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v3Helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        v3Helper.writableDatabase.close()
        v3Helper.close()

        val db = Room.databaseBuilder(context, CineLumeDatabase::class.java, dbName)
            .addMigrations(CineLumeDatabase.MIGRATION_2_3, CineLumeDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = db.dao()
            assertEquals(listOf("m_1"), dao.observeFavoriteIds("p1").first())

            val entities = (0 until 75).map { idx ->
                sampleItem(
                    id = "m_$idx",
                    title = "Título $idx",
                    mediaType = if (idx % 3 == 0) MediaType.LIVE_CHANNEL else MediaType.MOVIE
                ).toCachedEntity("src1", idx)
            }
            dao.replaceCatalogIfValid("src1", entities)

            val page0 = dao.getCachedMediaPage("src1", limit = 25, offset = 0)
            val page1 = dao.getCachedMediaPage("src1", limit = 25, offset = 25)
            assertEquals(25, page0.size)
            assertEquals(25, page1.size)
            assertEquals("m_0", page0.first().id)
            assertEquals("m_25", page1.first().id)

            val nowMs = System.currentTimeMillis()
            dao.replaceEpgIfValid(
                "src1",
                listOf(
                    EpgProgramEntity("src1_old", "src1", "ch1", "Antigo", "", nowMs - 7_200_000L, nowMs - 3_600_000L, "News"),
                    EpgProgramEntity("src1_now", "src1", "ch1", "Agora", "", nowMs - 600_000L, nowMs + 1_800_000L, "News")
                )
            )
            val activeEpg = dao.observeActiveEpgForSource("src1", nowMs - 1_000L).first()
            assertEquals(1, activeEpg.size)
            assertEquals("Agora", activeEpg.first().title)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun offlineCacheServesCatalogFavoritesAndHistoryWithoutClearingOnFailure() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CineLumeDatabase.createInMemory(context)
        val viewModelStore = ViewModelStore()
        try {
            val dao = db.dao()
            val srcId = "src_offline"
            val nowMs = System.currentTimeMillis()
            dao.upsertProfile(ProfileEntity(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L, false))
            dao.upsertSource(
                SourceEntity(
                    id = srcId,
                    name = "Xtream Offline",
                    type = SourceType.XTREAM.name,
                    serverUrl = "https://portal.example.org",
                    username = "user",
                    password = "secret",
                    inlineM3u = "",
                    epgUrl = "",
                    lastSyncMs = 0L, // stale to verify background refresh runs and preserves cache
                    lastSyncItemCount = 60,
                    lastSyncStatus = "Cache local",
                    autoSyncEnabled = true,
                    syncIntervalHours = 6
                )
            )
            val items = (1..60).map { i ->
                sampleItem(
                    id = "off_$i",
                    title = "Offline Filme $i",
                    playbackPositionMs = if (i == 1) 900_000L else 0L
                ).toCachedEntity(srcId, i)
            }
            dao.replaceCatalogIfValid(srcId, items)
            dao.insertFavorite(FavoriteEntity(DefaultIds.DEFAULT_PROFILE_ID, "off_2", nowMs))
            dao.upsertProgress(WatchProgressEntity(DefaultIds.DEFAULT_PROFILE_ID, "off_1", "", 900_000L, 5_400_000L, nowMs))
            dao.recordHistoryEntry(
                WatchHistoryEntity(
                    profileId = DefaultIds.DEFAULT_PROFILE_ID,
                    mediaId = "off_1",
                    episodeId = null,
                    title = "Offline Filme 1",
                    subtitle = "4K UHD",
                    mediaType = MediaType.MOVIE.name,
                    watchedAtMs = nowMs
                )
            )

            val offlineChecker = NetworkConnectivityChecker { false }
            val repo = RoomCatalogRepository(
                dao = dao,
                remoteFetcher = RemoteCatalogFetcher(object : IptvNetworkGateway {
                    override suspend fun fetchText(url: String, maxBytes: Long): String {
                        error("Network should not be dialed when offline")
                    }
                }),
                connectivityChecker = offlineChecker,
                computeDispatcher = UnconfinedTestDispatcher(testScheduler)
            )
            val prefs = InMemoryDisplayPreferencesRepository(
                DisplayPreferences(hasCompletedOnboarding = true, activeSourceId = srcId)
            )
            val vm = CineLumeViewModel(
                catalogRepository = repo,
                displayPreferencesRepository = prefs,
                connectivityChecker = offlineChecker,
                computationDispatcher = UnconfinedTestDispatcher(testScheduler)
            )
            viewModelStore.put("test_offline_vm", vm)

            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (vm.uiState.value.isCacheInitializing || vm.uiState.value.allItems.size < 60) {
                        testScheduler.advanceUntilIdle()
                        kotlinx.coroutines.delay(10)
                    }
                    vm.uiState.value
                }
            }

            assertFalse(state.isCacheInitializing)
            assertEquals(60, state.allItems.size)
            assertTrue(state.allItems.first { it.id == "off_2" }.isInMyList)
            assertTrue(state.allItems.first { it.id == "off_1" }.hasContinueWatchingProgress)
            assertEquals(1, state.history.size)

            val offlineBannerState = withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (vm.uiState.value.syncBanner !is SyncBannerState.PreservedCache) {
                        testScheduler.advanceUntilIdle()
                        kotlinx.coroutines.delay(10)
                    }
                    vm.uiState.value
                }
            }
            assertTrue(offlineBannerState.syncBanner is SyncBannerState.PreservedCache)
            assertTrue(offlineBannerState.isOfflineMode)
            assertEquals(60, offlineBannerState.allItems.size)
            collector.cancel()
        } finally {
            viewModelStore.clear()
            db.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun railPaginationStartsWithWindowAndExpandsCleanly() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val viewModelStore = ViewModelStore()
        try {
            val largeCatalog = (1..150).map { i ->
                sampleItem("mv_$i", "Filme Paginado $i")
            }
            val vm = CineLumeViewModel(
                catalogRepository = InMemoryCatalogRepository(largeCatalog),
                displayPreferencesRepository = InMemoryDisplayPreferencesRepository(),
                computationDispatcher = UnconfinedTestDispatcher(testScheduler)
            )
            viewModelStore.put("test_paging_vm", vm)

            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            advanceUntilIdle()

            val initial = vm.uiState.value
            val moviesSection = initial.sections.first { it.id == CatalogSectionId.MOVIES }
            assertEquals(CineLumeViewModel.DEFAULT_RAIL_PAGE_SIZE, moviesSection.items.size)
            assertEquals(150, moviesSection.totalCount)
            assertTrue(moviesSection.hasMore)

            vm.loadMoreInSection(CatalogSectionId.MOVIES)
            advanceUntilIdle()

            val expanded = vm.uiState.value
            assertEquals(
                CineLumeViewModel.DEFAULT_RAIL_PAGE_SIZE + CineLumeViewModel.RAIL_PAGE_STEP,
                expanded.sections.first { it.id == CatalogSectionId.MOVIES }.items.size
            )
            assertEquals(150, expanded.allItems.size)
            collector.cancel()
        } finally {
            viewModelStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun measureRealColdStartRoomCacheAndTvComposeRenderLatency() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "stage5_startup_benchmark.db"
        context.deleteDatabase(dbName)

        val db = Room.databaseBuilder(context, CineLumeDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val viewModelStore = ViewModelStore()

        try {
            val srcId = "src_bench"
            val nowMs = System.currentTimeMillis()
            val items = (1..500).map { idx ->
                sampleItem(
                    id = "bench_$idx",
                    title = "Catálogo Real $idx",
                    mediaType = when {
                        idx % 10 == 0 -> MediaType.LIVE_CHANNEL
                        idx % 4 == 0 -> MediaType.SERIES
                        else -> MediaType.MOVIE
                    },
                    playbackPositionMs = if (idx <= 5) 600_000L else 0L
                ).toCachedEntity(srcId, idx)
            }

            runBlocking {
                val dao = db.dao()
                dao.upsertProfile(ProfileEntity(DefaultIds.DEFAULT_PROFILE_ID, "Principal", 0xFFF5A623L, false))
                dao.upsertSource(
                    SourceEntity(
                        id = srcId,
                        name = "Fonte Real",
                        type = SourceType.XTREAM.name,
                        serverUrl = "https://portal.example.org",
                        username = "u",
                        password = "p",
                        inlineM3u = "",
                        epgUrl = "",
                        lastSyncMs = 0L, // stale so background refresh triggers concurrently without blocking Home
                        lastSyncItemCount = 500,
                        lastSyncStatus = "Cache",
                        autoSyncEnabled = true,
                        syncIntervalHours = 6
                    )
                )
                dao.replaceCatalogIfValid(srcId, items)
                dao.insertFavorite(FavoriteEntity(DefaultIds.DEFAULT_PROFILE_ID, "bench_2", nowMs))
                dao.upsertProgress(WatchProgressEntity(DefaultIds.DEFAULT_PROFILE_ID, "bench_1", "", 600_000L, 5_400_000L, nowMs))
                dao.recordHistoryEntry(
                    WatchHistoryEntity(
                        profileId = DefaultIds.DEFAULT_PROFILE_ID,
                        mediaId = "bench_1",
                        episodeId = null,
                        title = "Catálogo Real 1",
                        subtitle = "4K UHD",
                        mediaType = MediaType.MOVIE.name,
                        watchedAtMs = nowMs
                    )
                )
            }

            // Simulate slow remote server so we prove Home renders BEFORE remote sync completes
            val remoteGate = CompletableDeferred<String>()
            val slowGateway = object : IptvNetworkGateway {
                override suspend fun fetchText(url: String, maxBytes: Long): String = remoteGate.await()
            }

            val prefsRepo = DataStoreDisplayPreferencesRepository(context)
            runBlocking {
                prefsRepo.setOnboardingCompleted(true)
                prefsRepo.setActiveSourceId(srcId)
                prefsRepo.setActiveProfileId(DefaultIds.DEFAULT_PROFILE_ID)
            }

            StartupMetrics.resetForMeasurement()
            val repo = RoomCatalogRepository(
                dao = db.dao(),
                remoteFetcher = RemoteCatalogFetcher(slowGateway)
            )
            val vm = ViewModelProvider(
                viewModelStore,
                CineLumeViewModel.factory(repo, prefsRepo)
            )[CineLumeViewModel::class.java]

            composeRule.setContent {
                CineLumeApp(viewModel = vm, isTv = true)
            }

            val deadlineMs = System.currentTimeMillis() + 5_000L
            while ((!StartupMetrics.snapshot.value.isComplete || vm.uiState.value.isCacheInitializing) &&
                System.currentTimeMillis() < deadlineMs
            ) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.waitForIdle()
                Thread.sleep(5)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("tv_home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("rail_continue_watching").assertIsDisplayed()

            val report = StartupMetrics.snapshot.value
            assertTrue("StartupMetrics should complete", report.isComplete)
            assertEquals(500, report.catalogItemCount)
            assertTrue(report.appToCacheReadyMs >= 0L)
            assertTrue(report.appToFirstFrameMs >= 0L)
            println(
                "STAGE5_STARTUP_BENCHMARK: items=${report.catalogItemCount}, " +
                    "appToCacheReadyMs=${report.appToCacheReadyMs}, " +
                    "appToFirstFrameMs=${report.appToFirstFrameMs}"
            )

            remoteGate.cancel()
        } finally {
            viewModelStore.clear()
            db.close()
            context.deleteDatabase(dbName)
        }
    }
}
