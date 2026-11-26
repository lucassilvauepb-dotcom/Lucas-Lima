package com.cinelume.iptv

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.test.core.app.ApplicationProvider
import com.cinelume.iptv.data.AuthorizedDemoStreams
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.DemoCatalogData
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.data.local.FavoriteEntity
import com.cinelume.iptv.data.local.SourceEntity
import com.cinelume.iptv.data.local.WatchProgressEntity
import com.cinelume.iptv.data.local.toCachedEntity
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.player.CineLumeMediaSourceConfig
import com.cinelume.iptv.player.PlaybackAttemptPlanner
import com.cinelume.iptv.player.StreamUrlProber
import com.cinelume.iptv.ui.state.CineLumeViewModel
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackResilienceTest {

    @Test
    fun attemptPlannerRetriesHttp403WithBrowserUaThenAdvancesThroughFallbacks() {
        val planner = PlaybackAttemptPlanner(
            primaryUrl = "https://cdn.example.org/primary.mp4",
            fallbackUrls = listOf(
                "https://cdn.example.org/primary.mp4", // duplicate ignored
                "https://mirror1.example.org/backup.m3u8",
                "https://mirror2.example.org/backup.mp4"
            )
        )

        assertEquals("https://cdn.example.org/primary.mp4", planner.currentUrl)
        assertFalse(planner.useBrowserUserAgent)

        // First 403 -> retry primary URL once with browser-compatible User-Agent
        val step1 = planner.onFailure(isHttpAccessDenied = true)
        assertEquals(
            PlaybackAttemptPlanner.NextAction.Retry(
                url = "https://cdn.example.org/primary.mp4",
                useBrowserUserAgent = true
            ),
            step1
        )

        // Still fails with 403 -> advance to first fallback URL using default UA
        val step2 = planner.onFailure(isHttpAccessDenied = true)
        assertEquals(
            PlaybackAttemptPlanner.NextAction.Retry(
                url = "https://mirror1.example.org/backup.m3u8",
                useBrowserUserAgent = false
            ),
            step2
        )

        // Fallback fails with non-403 network error -> skip UA retry and move straight to mirror2
        val step3 = planner.onFailure(isHttpAccessDenied = false)
        assertEquals(
            PlaybackAttemptPlanner.NextAction.Retry(
                url = "https://mirror2.example.org/backup.mp4",
                useBrowserUserAgent = false
            ),
            step3
        )

        // Exhausted once all candidates fail
        val step4 = planner.onFailure(isHttpAccessDenied = false)
        assertEquals(PlaybackAttemptPlanner.NextAction.Exhausted, step4)
    }

    @Test
    fun errorFormatterMapsHttp403And404ToClearPortugueseDetail() {
        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse("https://cdn.example.org/video.mp4"))
            .build()
        val forbiddenCause = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            dataSpec,
            ByteArray(0)
        )
        val forbiddenEx = PlaybackException(
            "Source error",
            forbiddenCause,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )

        assertTrue(CineLumeMediaSourceConfig.isHttpForbiddenOrUnauthorized(forbiddenEx))
        assertEquals(
            "Acesso recusado pelo servidor (HTTP 403)",
            CineLumeMediaSourceConfig.formatPlaybackErrorDetail(forbiddenEx)
        )

        val notFoundCause = HttpDataSource.InvalidResponseCodeException(
            404,
            "Not Found",
            null,
            emptyMap(),
            dataSpec,
            ByteArray(0)
        )
        val notFoundEx = PlaybackException(
            "Source error",
            notFoundCause,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )
        assertFalse(CineLumeMediaSourceConfig.isHttpForbiddenOrUnauthorized(notFoundEx))
        assertEquals(
            "Stream não encontrado (HTTP 404)",
            CineLumeMediaSourceConfig.formatPlaybackErrorDetail(notFoundEx)
        )
    }

    @Test
    fun demoCatalogAvoidsLegacy403BucketAndBuildsFallbackUrlsOnlyForDemoOrVariants() {
        val items = DemoCatalogData.initialItems()
        val allUrls = buildList {
            items.forEach { item ->
                item.previewUrl?.let { add(it) }
                item.variants.forEach { add(it.streamUrl) }
                item.seasons.flatMap { it.episodes }.forEach { add(it.streamUrl) }
            }
        }
        assertTrue(allUrls.isNotEmpty())
        assertTrue(allUrls.none { it.contains("commondatastorage.googleapis.com/gtv-videos-bucket") })
        assertTrue(allUrls.none { it.contains("media.w3.org") })
        assertTrue(allUrls.all { it.startsWith("https://") })

        val demoHero = items.first()
        val demoReq = CineLumeViewModel.buildPlaybackRequest(demoHero)!!
        assertTrue(demoReq.fallbackStreamUrls.isNotEmpty())
        assertFalse(demoReq.streamUrl in demoReq.fallbackStreamUrls)

        // Real IPTV item keeps only its own alternate variants and never injects demo URLs
        val realIptvMovie = MediaItem(
            id = "iptv_real_1",
            title = "Filme IPTV Real",
            tagline = "",
            synopsis = "",
            year = 2025,
            durationMinutes = 90,
            maturityRating = "12+",
            genres = listOf("Ação"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(Color.Black, Color.DarkGray, Color.White, 1),
            variants = listOf(
                MediaVariant("v1", VideoQuality.UHD_4K, "Dublado", true, "https://iptv.example.com/101.mp4"),
                MediaVariant("v2", VideoQuality.HD, "Legendado", false, "https://iptv.example.com/102.mp4")
            )
        )
        val iptvReq = CineLumeViewModel.buildPlaybackRequest(realIptvMovie)!!
        assertEquals(listOf("https://iptv.example.com/102.mp4"), iptvReq.fallbackStreamUrls)
    }

    @Test
    fun ensureSeededRefreshesLegacyDemoCacheUrlsWhilePreservingUserFavoritesAndProgress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CineLumeDatabase.createInMemory(context)
        try {
            val dao = db.dao()
            // Simulate an older install that still had the legacy bucket URLs cached
            dao.upsertSource(
                SourceEntity(
                    id = DefaultIds.DEMO_SOURCE_ID,
                    name = "Demonstração CineLume",
                    type = SourceType.DEMO.name,
                    serverUrl = "",
                    username = "",
                    password = "",
                    inlineM3u = "",
                    epgUrl = "",
                    lastSyncMs = 1_000L,
                    lastSyncItemCount = 1,
                    lastSyncStatus = "Catálogo demonstrativo pronto"
                )
            )
            val legacyMovie = DemoCatalogData.initialItems().first().copy(
                previewUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                variants = listOf(
                    MediaVariant(
                        id = "hl_4k_dub",
                        quality = VideoQuality.UHD_4K,
                        audioLabel = "Dublado PT-BR",
                        isDubbed = true,
                        streamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"
                    )
                )
            )
            dao.replaceCatalogIfValid(
                DefaultIds.DEMO_SOURCE_ID,
                listOf(legacyMovie.toCachedEntity(DefaultIds.DEMO_SOURCE_ID, 0))
            )
            dao.insertFavorite(FavoriteEntity(DefaultIds.DEFAULT_PROFILE_ID, legacyMovie.id))
            dao.upsertProgress(
                WatchProgressEntity(
                    profileId = DefaultIds.DEFAULT_PROFILE_ID,
                    mediaId = legacyMovie.id,
                    episodeKey = "",
                    positionMs = 123_456L,
                    durationMs = 734_000L
                )
            )

            val repo = RoomCatalogRepository(dao)
            repo.ensureSeeded()

            val refreshed = repo.observeCatalog(DefaultIds.DEMO_SOURCE_ID, DefaultIds.DEFAULT_PROFILE_ID).first()
            val refreshedHero = refreshed.first { it.id == legacyMovie.id }
            assertEquals(AuthorizedDemoStreams.TEARS_OF_STEEL, refreshedHero.variants.first().streamUrl)
            assertFalse(refreshedHero.variants.first().streamUrl.contains("commondatastorage.googleapis.com"))
            assertTrue("User favorite must be preserved", refreshedHero.isInMyList)
            assertEquals("User progress must be preserved", 123_456L, refreshedHero.playbackPositionMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun streamUrlProberSwitchesToBrowserUaOrFallbackBeforeExoPlayerPrepares() = runBlocking {
        // Case 1: Primary URL returns 403 for Media3 UA, succeeds with browser UA
        val planner1 = PlaybackAttemptPlanner(
            primaryUrl = "https://strict-cdn.example.org/stream.mp4",
            fallbackUrls = listOf("https://backup.example.org/stream.m3u8")
        )
        val res1 = StreamUrlProber.resolvePlayableAttempt(
            planner = planner1,
            defaultUserAgent = "CineLumeIPTV/1.0"
        ) { _, ua ->
            if (ua == CineLumeMediaSourceConfig.BROWSER_COMPAT_USER_AGENT) {
                StreamUrlProber.ProbeResult(StreamUrlProber.ProbeOutcome.PLAYABLE, 206)
            } else {
                StreamUrlProber.ProbeResult(StreamUrlProber.ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED, 403)
            }
        }
        assertEquals(
            StreamUrlProber.ProbeResolution.Ready(
                url = "https://strict-cdn.example.org/stream.mp4",
                useBrowserUserAgent = true
            ),
            res1
        )

        // Case 2: Primary URL returns 403 for both UAs -> selects working fallback URL
        val planner2 = PlaybackAttemptPlanner(
            primaryUrl = "https://blocked.example.org/old.mp4",
            fallbackUrls = listOf("https://mirror.example.org/live.m3u8")
        )
        val res2 = StreamUrlProber.resolvePlayableAttempt(
            planner = planner2,
            defaultUserAgent = "CineLumeIPTV/1.0"
        ) { url, _ ->
            if (url.contains("mirror")) {
                StreamUrlProber.ProbeResult(StreamUrlProber.ProbeOutcome.PLAYABLE, 200)
            } else {
                StreamUrlProber.ProbeResult(StreamUrlProber.ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED, 403)
            }
        }
        assertEquals(
            StreamUrlProber.ProbeResolution.Ready(
                url = "https://mirror.example.org/live.m3u8",
                useBrowserUserAgent = false
            ),
            res2
        )

        // Case 3: All candidates return 403 -> returns Failed(403) cleanly without crashing
        val planner3 = PlaybackAttemptPlanner(
            primaryUrl = "https://blocked.example.org/a.mp4",
            fallbackUrls = emptyList()
        )
        val res3 = StreamUrlProber.resolvePlayableAttempt(
            planner = planner3,
            defaultUserAgent = "CineLumeIPTV/1.0"
        ) { _, _ ->
            StreamUrlProber.ProbeResult(StreamUrlProber.ProbeOutcome.FORBIDDEN_OR_UNAUTHORIZED, 403)
        }
        assertEquals(StreamUrlProber.ProbeResolution.Failed(403), res3)
    }
}
