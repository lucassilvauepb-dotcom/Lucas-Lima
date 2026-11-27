package com.cinelume.iptv

import com.cinelume.iptv.domain.model.CatalogLabels
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MobileCatalogFilter
import com.cinelume.iptv.domain.model.TmdbEnrichment
import com.cinelume.iptv.domain.model.TmdbSettings
import com.cinelume.iptv.data.DemoCatalogData
import com.cinelume.iptv.data.DisplayPreferences
import com.cinelume.iptv.data.remote.CatalogGrouper
import com.cinelume.iptv.data.remote.RawCatalogEntry
import com.cinelume.iptv.data.tmdb.RoomTmdbRepository
import com.cinelume.iptv.ui.state.CineLumeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage7CatalogPolishTest {
    @Test fun categoriesHaveConsistentCaseAndKeepAcronyms() {
        assertEquals(listOf("Ação", "Filmes de TV", "HBO 4K"),
            CatalogLabels.sortedCategories(listOf("HBO 4k", "AÇÃO", "ação", "filmes DE tv", "  Filmes de TV  ")))
    }

    @Test fun categoryListHasNoTwentyFourCategoryLimit() {
        val labels = (1..75).map { "categoria $it" }
        assertEquals(75, CatalogLabels.sortedCategories(labels).size)
        assertTrue(CatalogLabels.sortedCategories(labels).contains("Categoria 75"))
    }

    @Test fun presentationPreservesProperNamesAndNormalizesAllCaps() {
        assertEquals("Senhor dos Anéis", CatalogLabels.displayTitle("SENHOR DOS ANÉIS"))
        assertEquals("iCarly", CatalogLabels.displayTitle("iCarly"))
        assertEquals("HBO", CatalogLabels.displayTitle("HBO"))
    }
    @Test fun actualCategoryFilterRetainsAllCategoriesAndPagesContent() {
        val sample = DemoCatalogData.initialItems().first { it.mediaType == MediaType.MOVIE }
        val items = (1..75).map { sample.copy(id = "m$it", genres = listOf("CATEGORIA $it"), providerCategories = listOf("CATEGORIA $it")) }
        assertEquals(75, CineLumeViewModel.computeAvailableCategories(items, MobileCatalogFilter.MOVIES).size)
        val sections = CineLumeViewModel.buildVisibleSections(items, DisplayPreferences(sections = emptyList()),
            MobileCatalogFilter.MOVIES, selectedCategory = "Categoria 75")
        assertEquals(listOf("m75"), sections.flatMap { it.items }.map { it.id })
    }

    @Test fun tmdbDoesNotReplaceProviderCategoriesOrStreamUrls() {
        val sample = DemoCatalogData.initialItems().first { it.mediaType == MediaType.MOVIE }
            .copy(genres = listOf("COLEÇÃO ESPECIAL"))
        val enrichment = TmdbEnrichment(cacheKey = "test", tmdbId = 42, mediaType = MediaType.MOVIE,
            genres = listOf("Drama", "Coleção Especial"))
        val merged = RoomTmdbRepository.mergeEnrichment(sample, enrichment, TmdbSettings(tmdbEnabled = true))
        assertEquals(listOf("Coleção Especial", "Drama"), merged.genres)
        assertEquals(sample.variants, merged.variants)
        assertEquals(sample.title, merged.title)
    }

    @Test fun explicitStreamRoutesTakePrecedenceOverMisleadingCategoryNames() {
        assertEquals(MediaType.MOVIE, CatalogGrouper.inferMediaType(
            RawCatalogEntry("Filme", "Esportes", "https://example.org/movie/u/p/1.mp4")))
        assertEquals(MediaType.LIVE_CHANNEL, CatalogGrouper.inferMediaType(
            RawCatalogEntry("Canal", "Séries", "https://example.org/live/u/p/2.ts")))
    }
}
