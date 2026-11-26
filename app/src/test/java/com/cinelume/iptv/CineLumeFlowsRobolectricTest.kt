package com.cinelume.iptv

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.player.HeroPreviewBackend
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.state.CineLumeViewModel
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CineLumeFlowsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appPackageAndLauncherNameMatchSpecification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.cinelume.iptv", context.packageName)
        assertEquals("CineLume IPTV", context.getString(R.string.app_name))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun firstLaunchOnboardingOffersAddSourceAndExploreDemo() {
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository(
                initial = DisplayPreferences(hasCompletedOnboarding = false)
            )
        )

        composeRule.setContent {
            CineLumeApp(viewModel = viewModel, isTv = false)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_add_source_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_explore_demo_button").assertIsDisplayed()

        // Choosing "Conhecer a demonstração" enters Home directly
        composeRule.onNodeWithTag("onboarding_explore_demo_button").performClick()
        composeRule.waitForIdle()

        assertTrue(viewModel.uiState.value.hasCompletedOnboarding)
        composeRule.onNodeWithTag("mobile_home_screen").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun mobileTouchFlowHomeToDetailsToPlayerAndBackRestoresCardAnchor() {
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository()
        )

        composeRule.setContent {
            CineLumeApp(viewModel = viewModel, isTv = false)
        }
        composeRule.waitForIdle()

        // Search bar is visible on mobile Home
        composeRule.onNodeWithTag("mobile_search_input").assertIsDisplayed()

        // Scroll to MOVIES rail and tap "Noite de Ouro"
        composeRule.onNodeWithTag("mobile_catalog_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("rail_movies"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("card_movies_movie_noite_de_ouro")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Details screen shows grouped quality/language variant chips
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_chip_no_4k_dub").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_chip_no_fhd_leg").performClick()
        composeRule.waitForIdle()

        // Start playback -> Player opens
        composeRule.onNodeWithTag("details_play_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()

        // Back from Player -> Details
        composeRule.onNodeWithTag("player_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()

        // Back from Details -> Mobile Home with exact anchor preserved
        composeRule.onNodeWithTag("details_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mobile_home_screen").assertIsDisplayed()
        assertEquals(CatalogSectionId.MOVIES, viewModel.uiState.value.lastFocusAnchor?.sectionId)
        assertEquals("movie_noite_de_ouro", viewModel.uiState.value.lastFocusAnchor?.itemId)
        composeRule.onNodeWithTag("card_movies_movie_noite_de_ouro").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun mobileSearchFiltersCatalogWhileKeepingSearchFieldVisible() {
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository()
        )

        composeRule.setContent {
            CineLumeApp(viewModel = viewModel, isTv = false)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mobile_search_input").performTextInput("Crônicas")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mobile_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("search_result_series_cronicas_do_sul").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun mobileStage2ScreensSourcesProfilesEpgAndHistoryAreNavigable() {
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository()
        )

        composeRule.setContent {
            CineLumeApp(viewModel = viewModel, isTv = false)
        }
        composeRule.waitForIdle()

        // Sources screen -> open M3U form -> Back
        composeRule.onNodeWithTag("mobile_nav_sources_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sources_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("sources_add_m3u_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sources_form_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sources_back_button").performClick()
        composeRule.waitForIdle()

        // Profiles screen -> Back
        composeRule.onNodeWithTag("mobile_nav_profiles_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profiles_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("profiles_back_button").performClick()
        composeRule.waitForIdle()

        // EPG Guide screen -> Back
        composeRule.onNodeWithTag("mobile_nav_epg_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("epg_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("epg_channel_live_cinelume_4k").assertIsDisplayed()
        composeRule.onNodeWithTag("epg_back_button").performClick()
        composeRule.waitForIdle()

        // History screen -> Back
        composeRule.onNodeWithTag("mobile_nav_history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("history_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mobile_home_screen").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun tvDpadFlowHomeToDetailsToPlayerAndBackRestoresFocusOnSameCard() {
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = InMemoryDisplayPreferencesRepository()
        )

        composeRule.setContent {
            CineLumeApp(viewModel = viewModel, isTv = true)
        }
        composeRule.waitForIdle()

        // Hero spotlight and first rail are visible immediately
        composeRule.onNodeWithTag("tv_hero_spotlight").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_continue_watching").assertIsDisplayed()

        // Focus the second card in Continue Watching (Horizontes de Luz) and press D-Pad OK
        val targetCardTag = "card_continue_watching_movie_horizontes_de_luz"
        composeRule.onNodeWithTag(targetCardTag)
            .assertIsDisplayed()
            .requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(targetCardTag).assertIsFocused()

        // Open Details via real D-Pad OK (DirectionCenter) key press
        composeRule.onNodeWithTag(targetCardTag).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_chip_hl_4k_dub").assertIsDisplayed()

        // Play button auto-focuses on Details -> press D-Pad OK to launch Media3 Player
        composeRule.onNodeWithTag("details_play_button")
            .assertIsFocused()
            .performKeyInput {
                pressKey(Key.DirectionCenter)
            }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_screen").assertIsDisplayed()

        // Exit Player -> Details -> Home
        composeRule.onNodeWithTag("player_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("details_back_button")
            .requestFocus()
            .performKeyInput {
                pressKey(Key.DirectionCenter)
            }
        composeRule.waitForIdle()

        // Verify Home restored exact focus on the exact same card
        composeRule.onNodeWithTag("tv_home_screen").assertIsDisplayed()
        assertEquals(CatalogSectionId.CONTINUE_WATCHING, viewModel.uiState.value.lastFocusAnchor?.sectionId)
        assertEquals("movie_horizontes_de_luz", viewModel.uiState.value.lastFocusAnchor?.itemId)
        composeRule.onNodeWithTag(targetCardTag).assertIsDisplayed().assertIsFocused()
    }

    private data class ScriptedPreviewCall(
        val streamUrl: String,
        val generation: Long,
        val onFirstFrameRendered: (Long) -> Unit,
        val onPlaybackFailed: (Long) -> Unit
    )

    private class ScriptedPreviewBackend : HeroPreviewBackend {
        override val exoPlayer = null
        val calls = mutableListOf<ScriptedPreviewCall>()
        var releaseCount = 0

        override fun prepareAndPlay(
            streamUrl: String,
            generation: Long,
            onFirstFrameRendered: (Long) -> Unit,
            onPlaybackFailed: (Long) -> Unit
        ) {
            calls += ScriptedPreviewCall(streamUrl, generation, onFirstFrameRendered, onPlaybackFailed)
        }

        override fun stopAndClear() = Unit

        override fun release() {
            releaseCount++
        }
    }

    private class FakeLifecycleOwner(initialState: Lifecycle.State) : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply {
            currentState = initialState
        }
        override val lifecycle: Lifecycle
            get() = registry

        fun dispatch(event: Lifecycle.Event) {
            registry.handleLifecycleEvent(event)
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun heroPreviewDisabledByDefaultCanBeToggledAndHandlesRapidSwitchErrorAndExitCleanly() {
        val backend = ScriptedPreviewBackend()
        val prefsRepo = InMemoryDisplayPreferencesRepository()
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = prefsRepo
        )
        val lifecycleOwner = FakeLifecycleOwner(initialState = Lifecycle.State.RESUMED)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                CineLumeApp(
                    viewModel = viewModel,
                    isTv = true,
                    heroPreviewBackendFactory = { backend },
                    heroPreviewDwellMs = 400L
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()

        // 1. Off by default -> never prepares or shows preview
        assertFalse(viewModel.uiState.value.heroVideoPreviewEnabled)
        assertTrue(backend.calls.isEmpty())
        composeRule.onNodeWithTag("hero_video_preview_active").assertDoesNotExist()

        // 2. Enable via Customize Home Dialog -> persists and starts after dwell
        composeRule.onNodeWithTag("tv_customize_home_button")
            .requestFocus()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customize_home_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("customize_hero_preview_switch").performClick()
        composeRule.onNodeWithTag("customize_done_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()

        assertFalse(viewModel.uiState.value.isCustomizeDialogOpen)
        assertTrue(viewModel.uiState.value.heroVideoPreviewEnabled)
        // Before dwell completes, static artwork stays visible without active preview
        composeRule.onNodeWithTag("hero_video_preview_active").assertDoesNotExist()

        // Advance past dwell on first card (series_cronicas_do_sul)
        composeRule.mainClock.advanceTimeBy(550L)
        composeRule.waitForIdle()
        assertEquals(1, backend.calls.size)
        val callFirst = backend.calls[0]

        // 3. Rapid focus switch to second card before first frame -> stale callback discarded
        val secondCardTag = "card_continue_watching_movie_horizontes_de_luz"
        composeRule.onNodeWithTag(secondCardTag).requestFocus()
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()

        // Fire stale first-frame from previous card -> must NOT activate preview
        composeRule.runOnUiThread {
            callFirst.onFirstFrameRendered(callFirst.generation)
        }
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_video_preview_active").assertDoesNotExist()

        // Advance dwell on second card and render first frame -> preview becomes active
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        assertEquals(2, backend.calls.size)
        val callSecond = backend.calls[1]
        composeRule.runOnUiThread {
            callSecond.onFirstFrameRendered(callSecond.generation)
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_video_preview_active").assertIsDisplayed()

        // 4. Playback error reverts to static artwork WITHOUT losing card focus
        composeRule.runOnUiThread {
            callSecond.onPlaybackFailed(callSecond.generation)
        }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_video_preview_active").assertDoesNotExist()
        composeRule.onNodeWithTag(secondCardTag).assertIsFocused()

        // 5. Open Details (leaving Home) before next frame -> cancels & releases; back restores focus
        composeRule.onNodeWithTag(secondCardTag).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        assertTrue(backend.releaseCount >= 1)
        composeRule.onNodeWithTag("details_screen").assertIsDisplayed()

        val releasesBeforeBackground = backend.releaseCount
        composeRule.onNodeWithTag("details_back_button")
            .requestFocus()
            .performKeyInput {
                pressKey(Key.DirectionCenter)
            }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(secondCardTag).assertIsDisplayed().assertIsFocused()

        // 6. Moving app to background (ON_STOP) releases preview resources immediately
        composeRule.runOnUiThread {
            lifecycleOwner.dispatch(Lifecycle.Event.ON_STOP)
        }
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()
        assertTrue(backend.releaseCount > releasesBeforeBackground)
        composeRule.onNodeWithTag("hero_video_preview_active").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun mobileHeroPreviewReleasesOnOpeningPlayerAndPreservesAnchorOnReturn() {
        val backend = ScriptedPreviewBackend()
        val prefsRepo = InMemoryDisplayPreferencesRepository(
            initial = DisplayPreferences(
                hasCompletedOnboarding = true,
                heroVideoPreviewEnabled = true
            )
        )
        val viewModel = CineLumeViewModel(
            catalogRepository = InMemoryCatalogRepository(),
            displayPreferencesRepository = prefsRepo
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CineLumeApp(
                viewModel = viewModel,
                isTv = false,
                heroPreviewBackendFactory = { backend },
                heroPreviewDwellMs = 300L
            )
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()

        assertEquals(1, backend.calls.size)
        val call = backend.calls[0]
        composeRule.runOnUiThread {
            call.onFirstFrameRendered(call.generation)
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_video_preview_active").assertIsDisplayed()

        // Tap Play on Mobile hero card -> opens Player and immediately releases hero preview
        composeRule.onNodeWithTag("mobile_hero_play_button").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        assertTrue(backend.releaseCount >= 1)
        composeRule.onNodeWithTag("player_screen").assertIsDisplayed()

        // Back to Home preserves anchor on same card
        composeRule.onNodeWithTag("player_back_button").performClick()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mobile_home_screen").assertIsDisplayed()
        assertEquals(CatalogSectionId.CONTINUE_WATCHING, viewModel.uiState.value.lastFocusAnchor?.sectionId)
        assertEquals("series_cronicas_do_sul", viewModel.uiState.value.lastFocusAnchor?.itemId)
    }
}
