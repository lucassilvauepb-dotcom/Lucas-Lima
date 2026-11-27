package com.cinelume.iptv

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.PlaybackRequest
import com.cinelume.iptv.player.CineLumePlayerController
import com.cinelume.iptv.player.CineLumePlayerScreen
import com.cinelume.iptv.player.RobolectricFallbackPlayerController
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class Stage7PlayerLifecycleTest {
    @get:Rule val composeRule = createComposeRule()

    private class TrackingController(
        private val delegate: RobolectricFallbackPlayerController = RobolectricFallbackPlayerController()
    ) : CineLumePlayerController by delegate {
        val loads = mutableListOf<PlaybackRequest>()
        var releases = 0
        override fun load(request: PlaybackRequest) {
            check(releases == 0) { "Released controller reused" }
            loads += request
            delegate.load(request)
        }
        override fun release() { releases++ }
    }

    @Test fun episodeSwitchReleasesOldControllerAndLoadsNewOne() {
        val first = PlaybackRequest("series", "Episode 1", "", "https://example.invalid/1.mp4",
            MediaType.SERIES, episodeId = "e1", startPositionMs = 1000L)
        val second = first.copy(title = "Episode 2", episodeId = "e2",
            streamUrl = "https://example.invalid/2.mp4", startPositionMs = 2000L)
        val request = mutableStateOf(first)
        val visible = mutableStateOf(true)
        val controllers = mutableListOf<TrackingController>()
        composeRule.setContent {
            if (visible.value) CineLumePlayerScreen(
                request = request.value, isTv = true, hasNextEpisode = true,
                onProgressUpdate = { _, _, _, _ -> }, onNextEpisode = {},
                onSwitchChannel = {}, onBack = {},
                controllerFactory = { TrackingController().also { controllers += it } }
            )
        }
        composeRule.runOnIdle {
            assertEquals(1, controllers.size)
            assertEquals(listOf(first), controllers[0].loads)
            request.value = second
        }
        composeRule.runOnIdle {
            assertEquals(2, controllers.size)
            assertEquals(1, controllers[0].releases)
            assertEquals(listOf(second), controllers[1].loads)
            assertEquals(0, controllers[1].releases)
            visible.value = false
        }
        composeRule.runOnIdle { assertEquals(1, controllers[1].releases) }
    }
}
