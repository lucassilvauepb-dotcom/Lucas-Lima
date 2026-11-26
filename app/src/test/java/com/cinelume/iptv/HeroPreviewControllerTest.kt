package com.cinelume.iptv

import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.player.HeroPreviewCoordinator
import com.cinelume.iptv.player.HeroPreviewStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HeroPreviewControllerTest {

    private class FakeHeroPreviewBackend : HeroPreviewBackend {
        data class PrepareCall(
            val streamUrl: String,
            val generation: Long,
            val onFirstFrameRendered: (Long) -> Unit,
            val onPlaybackFailed: (Long) -> Unit
        )

        override val exoPlayer = null
        val prepareCalls = mutableListOf<PrepareCall>()
        var stopCount = 0
        var releaseCount = 0

        override fun prepareAndPlay(
            streamUrl: String,
            generation: Long,
            onFirstFrameRendered: (Long) -> Unit,
            onPlaybackFailed: (Long) -> Unit
        ) {
            prepareCalls += PrepareCall(streamUrl, generation, onFirstFrameRendered, onPlaybackFailed)
        }

        override fun stopAndClear() {
            stopCount++
        }

        override fun release() {
            releaseCount++
        }
    }

    private fun testMedia(id: String, previewUrl: String?): MediaItem = MediaItem(
        id = id,
        title = "Título $id",
        tagline = "Tagline",
        synopsis = "Sinopse",
        year = 2026,
        durationMinutes = 10,
        maturityRating = "12+",
        genres = listOf("Drama"),
        mediaType = MediaType.MOVIE,
        previewUrl = previewUrl,
        artPalette = ArtPalette(Color.Black, Color.DarkGray, Color.Amber, 1)
    )

    @Test
    fun titleWithoutPreviewKeepsStaticArtworkAndNeverPrepares() = runTest {
        val backend = FakeHeroPreviewBackend()
        val coordinator = HeroPreviewCoordinator(backend, backgroundScope, dwellDelayMs = 500L)
        val staticItem = testMedia("static_movie", previewUrl = null)

        coordinator.updateTarget(isHomeActive = true, isPreviewEnabled = true, heroItem = staticItem)
        advanceTimeBy(2_000L)
        runCurrent()

        assertTrue(backend.prepareCalls.isEmpty())
        assertEquals(HeroPreviewStatus.Idle, coordinator.snapshot.value.status)
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("static_movie"))
    }

    @Test
    fun rapidFocusSwitchDiscardsStaleFirstFrameAndErrorFromPreviousTitle() = runTest {
        val backend = FakeHeroPreviewBackend()
        val coordinator = HeroPreviewCoordinator(backend, backgroundScope, dwellDelayMs = 500L)
        val itemA = testMedia("movie_a", previewUrl = "https://example.org/a.mp4")
        val itemB = testMedia("movie_b", previewUrl = "https://example.org/b.mp4")

        // Dwell finishes on A -> Preparing
        coordinator.updateTarget(isHomeActive = true, isPreviewEnabled = true, heroItem = itemA)
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(1, backend.prepareCalls.size)
        val callA = backend.prepareCalls[0]
        assertEquals(HeroPreviewStatus.Preparing, coordinator.snapshot.value.status)
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_a"))

        // Rapidly switch focus to B before A renders its first frame
        coordinator.updateTarget(isHomeActive = true, isPreviewEnabled = true, heroItem = itemB)
        runCurrent()
        assertEquals(HeroPreviewStatus.WaitingDwell, coordinator.snapshot.value.status)
        assertEquals("movie_b", coordinator.snapshot.value.activeMediaId)

        // Late/stale first frame and error callbacks from A MUST be ignored
        callA.onFirstFrameRendered(callA.generation)
        callA.onPlaybackFailed(callA.generation)
        runCurrent()
        assertEquals(HeroPreviewStatus.WaitingDwell, coordinator.snapshot.value.status)
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_a"))
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_b"))

        // Dwell finishes on B -> Preparing -> FirstFrameRendered for B
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(2, backend.prepareCalls.size)
        val callB = backend.prepareCalls[1]
        assertEquals("https://example.org/b.mp4", callB.streamUrl)
        callB.onFirstFrameRendered(callB.generation)
        runCurrent()

        assertEquals(HeroPreviewStatus.FirstFrameRendered, coordinator.snapshot.value.status)
        assertTrue(coordinator.snapshot.value.shouldShowVideoFor("movie_b"))
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_a"))
    }

    @Test
    fun leavingHomeBeforeFirstFrameCancelsAndReleasesAndDiscardsLateCallback() = runTest {
        val backend = FakeHeroPreviewBackend()
        val coordinator = HeroPreviewCoordinator(backend, backgroundScope, dwellDelayMs = 500L)
        val itemA = testMedia("movie_a", previewUrl = "https://example.org/a.mp4")

        coordinator.updateTarget(isHomeActive = true, isPreviewEnabled = true, heroItem = itemA)
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(1, backend.prepareCalls.size)
        val callA = backend.prepareCalls[0]

        // Leave Home before first frame renders
        coordinator.updateTarget(isHomeActive = false, isPreviewEnabled = true, heroItem = itemA)
        runCurrent()
        assertEquals(1, backend.releaseCount)
        assertEquals(HeroPreviewStatus.Idle, coordinator.snapshot.value.status)

        // Late callback after leaving Home is ignored
        callA.onFirstFrameRendered(callA.generation)
        runCurrent()
        assertEquals(HeroPreviewStatus.Idle, coordinator.snapshot.value.status)
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_a"))
    }

    @Test
    fun playbackFailureRevertsToStaticArtworkAndStopsBackend() = runTest {
        val backend = FakeHeroPreviewBackend()
        val coordinator = HeroPreviewCoordinator(backend, backgroundScope, dwellDelayMs = 300L)
        val item = testMedia("movie_err", previewUrl = "https://example.org/bad.mp4")

        coordinator.updateTarget(isHomeActive = true, isPreviewEnabled = true, heroItem = item)
        advanceTimeBy(300L)
        runCurrent()
        val call = backend.prepareCalls.single()
        val stopsBeforeError = backend.stopCount

        call.onPlaybackFailed(call.generation)
        runCurrent()

        assertEquals(HeroPreviewStatus.Failed, coordinator.snapshot.value.status)
        assertFalse(coordinator.snapshot.value.shouldShowVideoFor("movie_err"))
        assertFalse(coordinator.snapshot.value.shouldAttachSurfaceFor("movie_err"))
        assertEquals(stopsBeforeError + 1, backend.stopCount)
    }
}

private val Color.Companion.Amber: Color
    get() = Color(0xFFF5A623)
