package com.cinelume.iptv

import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.InMemoryCatalogRepository
import com.cinelume.iptv.data.InMemoryDisplayPreferencesRepository
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.VideoQuality
import com.cinelume.iptv.ui.state.CineLumeDestination
import com.cinelume.iptv.ui.state.CineLumeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun demoCatalogGroupsMovieVariantsAndOrganizesSeriesSeasons() = runTest {
        val repo = InMemoryCatalogRepository()
        val items = repo.observeCatalog(DefaultIds.DEMO_SOURCE_ID, DefaultIds.DEFAULT_PROFILE_ID).first()

        val movie = items.find { it.id == "movie_horizontes_de_luz" }
        assertNotNull(movie)
        assertEquals(MediaType.MOVIE, movie!!.mediaType)
        assertTrue(movie.variants.any { it.quality == VideoQuality.UHD_4K && it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.FULL_HD && !it.isDubbed })
        assertTrue(movie.variants.any { it.quality == VideoQuality.HD })

        val series = items.find { it.id == "series_cronicas_do_sul" }
        assertNotNull(series)
        assertEquals(2, series!!.seasons.size)
        assertEquals("cs_s1e2", series.activeEpisode?.id)
        val nextEp = repo.getNextEpisode(items, series.id, "cs_s1e2")
        assertEquals("cs_s1e3", nextEp?.id)
    }

    @Test
    fun emptySectionIsHiddenAutomaticallyWhenMyListBecomesEmpty() = runTest {
        val repo = InMemoryCatalogRepository()
        val prefs = InMemoryDisplayPreferencesRepository()
        val vm = CineLumeViewModel(repo, prefs)

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        assertTrue(vm.uiState.value.sections.any { it.id == CatalogSectionId.MY_LIST })

        // Remove all items from My List
        vm.uiState.value.allItems.filter { it.isInMyList }.forEach { vm.toggleMyList(it.id) }
        advanceUntilIdle()

        assertFalse(vm.uiState.value.sections.any { it.id == CatalogSectionId.MY_LIST })
        collectJob.cancel()
    }

    @Test
    fun sectionOrderingVisibilityAndPostersOnlyModeUpdateUiState() = runTest {
        val repo = InMemoryCatalogRepository()
        val prefs = InMemoryDisplayPreferencesRepository()
        val vm = CineLumeViewModel(repo, prefs)

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setPostersOnlyMode(true)
        vm.toggleSectionVisibility(CatalogSectionId.RECENTLY_ADDED)
        vm.moveSection(CatalogSectionId.MOVIES, -1)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.postersOnlyMode)
        assertFalse(state.sections.any { it.id == CatalogSectionId.RECENTLY_ADDED })
        val moviesIdx = state.sections.indexOfFirst { it.id == CatalogSectionId.MOVIES }
        val myListIdx = state.sections.indexOfFirst { it.id == CatalogSectionId.MY_LIST }
        assertTrue("Expected MOVIES before MY_LIST after moving up", moviesIdx < myListIdx)
        collectJob.cancel()
    }

    @Test
    fun homeDetailsPlayerBackRestoresAnchorAndIncrementsRestoreToken() = runTest {
        val repo = InMemoryCatalogRepository()
        val prefs = InMemoryDisplayPreferencesRepository()
        val vm = CineLumeViewModel(repo, prefs)

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val movie = vm.getMediaById("movie_noite_de_ouro")!!
        vm.onCardFocused(CatalogSectionId.MOVIES, movie, 1)
        vm.openDetails(movie.id, CatalogSectionId.MOVIES, 1)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.currentDestination is CineLumeDestination.Details)

        vm.playMedia(movie, selectedVariant = movie.variants.first())
        advanceUntilIdle()
        assertTrue(vm.uiState.value.currentDestination is CineLumeDestination.Player)
        // Playing a title automatically records it in per-profile Watch History
        assertTrue(vm.uiState.value.history.any { it.mediaId == "movie_noite_de_ouro" })

        val tokenBefore = vm.uiState.value.focusRestoreToken
        assertTrue(vm.navigateBack()) // Player -> Details
        advanceUntilIdle()
        assertTrue(vm.uiState.value.currentDestination is CineLumeDestination.Details)

        assertTrue(vm.navigateBack()) // Details -> Home
        advanceUntilIdle()
        assertTrue(vm.uiState.value.currentDestination is CineLumeDestination.Home)
        assertEquals(tokenBefore + 1, vm.uiState.value.focusRestoreToken)
        assertEquals(CatalogSectionId.MOVIES, vm.uiState.value.lastFocusAnchor?.sectionId)
        assertEquals("movie_noite_de_ouro", vm.uiState.value.lastFocusAnchor?.itemId)
        assertEquals(1, vm.uiState.value.lastFocusAnchor?.itemIndex)
        collectJob.cancel()
    }

    @Test
    fun searchMatchesCatalogTitlesAndEpgPrograms() = runTest {
        val repo = InMemoryCatalogRepository()
        val prefs = InMemoryDisplayPreferencesRepository()
        val vm = CineLumeViewModel(repo, prefs)

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        // Search by EPG program title ("Planeta Azul" belongs to Documenta Nature channel)
        vm.onSearchQueryChanged("Planeta Azul")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.searchResults.any { it.id == "live_documenta_nature" })
        collectJob.cancel()
    }
}
