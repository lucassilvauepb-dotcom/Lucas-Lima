package com.cinelume.iptv

import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.data.remote.CatalogGrouper
import com.cinelume.iptv.data.remote.RawCatalogEntry
import com.cinelume.iptv.data.remote.RawSeriesHeader
import com.cinelume.iptv.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class CatalogOrganizationTest {
    private val palette = ArtPalette(Color.Black, Color.Black, Color.White, 1)
    private fun item(id: String, type: MediaType, categories: List<String>) =
        MediaItem(id, id, "", "", 0, 0, "", categories, type, artPalette = palette)

    @Test fun allCategoriesAreAvailableAndSearchIsAccentInsensitive() {
        val items = (1..100_000).map { item("$it", MediaType.MOVIE, listOf("Categoria ${it % 500}")) }
        assertEquals(500, catalogCategoryLabels(items, MobileCatalogFilter.ALL).size)
        assertTrue(catalogSearchContains("Ação", catalogKey("ACAO")))
        assertEquals("Filmes de Ação HBO HD", categoryDisplayName("FILMES DE AÇÃO HBO HD"))
    }

    @Test fun sameCategoryNameDoesNotMixMediaTypes() {
        val movie = item("m", MediaType.MOVIE, listOf("ACAO", "Ação"))
        val series = item("s", MediaType.SERIES, listOf("AÇÃO"))
        val live = item("l", MediaType.LIVE_CHANNEL, listOf("Ação"))
        assertEquals(listOf("Filmes • Ação", "Séries • Ação", "TV ao Vivo • Ação"),
            catalogCategoryLabels(listOf(movie, series, live), MobileCatalogFilter.ALL))
        assertTrue(movie.matchesCatalogCategory("Filmes • Ação"))
        assertFalse(series.matchesCatalogCategory("Filmes • Ação"))
        assertFalse(live.matchesCatalogCategory("Filmes • Ação"))
    }

    @Test fun enrichmentDoesNotReplaceProviderCategories() {
        val item = item("s", MediaType.SERIES, listOf("Netflix"))
        val enriched = item.copy(genres = listOf("Drama"))
        assertTrue(enriched.matchesCatalogCategory("Netflix"))
        assertFalse(enriched.matchesCatalogCategory("Drama"))
        val xtream = CatalogGrouper.groupEntries("source", emptyList(), listOf(
            RawSeriesHeader("1", "Série", "Netflix", genres = listOf("Drama")))).single()
        assertEquals(listOf("Netflix"), xtream.providerCategories)
    }

    @Test fun unknownOrAdultRatingIsNotAllowedInKidsCatalog() {
        val movie = item("m", MediaType.MOVIE, listOf("Ação"))
        assertFalse(movie.isAllowedForKids())
        assertFalse(movie.copy(maturityRating = "16+").isAllowedForKids())
        assertTrue(movie.copy(maturityRating = "12+").isAllowedForKids())
    }

    @Test fun movieVersionsKeepOriginalStreamsAndUnknownAdditionDate() {
        val entries = listOf("4K", "FHD", "HD", "[L]").mapIndexed { index, tag ->
            RawCatalogEntry("Filme Exemplo (2020) $tag", "Ação", "https://example.invalid/$index.mp4", explicitType = MediaType.MOVIE)
        }
        val movie = CatalogGrouper.groupEntries("source", entries).single()
        assertEquals(entries.map { it.streamUrl }.toSet(), movie.variants.map { it.streamUrl }.toSet())
        assertFalse(movie.isRecentlyAdded)
    }
}
