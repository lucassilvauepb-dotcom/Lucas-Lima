package com.cinelume.iptv

import com.cinelume.iptv.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class CatalogRefreshSafetyTest {
    @Test fun rejectsDisappearanceOfMoviesFromPreviouslyCompleteCatalog() {
        val previous = setOf("MOVIE", "SERIES", "LIVE_CHANNEL")
        assertEquals(setOf("MOVIE"), missingCachedCatalogTypes(previous, setOf("SERIES", "LIVE_CHANNEL")))
        assertTrue(missingCachedCatalogTypes(previous, previous).isEmpty())
    }

    @Test fun initialAndLiveOnlyCatalogsAreAccepted() {
        assertTrue(missingCachedCatalogTypes(emptySet(), setOf("LIVE_CHANNEL")).isEmpty())
        assertTrue(missingCachedCatalogTypes(setOf("LIVE_CHANNEL"), setOf("LIVE_CHANNEL")).isEmpty())
    }

    @Test fun pendingRefreshIsNotAnEmptyCatalog() {
        assertTrue(catalogWaitingForContent(false, SyncBannerState.Syncing))
        assertTrue(catalogWaitingForContent(true, SyncBannerState.Idle))
        assertFalse(catalogWaitingForContent(false, SyncBannerState.Updated(3)))
        assertFalse(catalogWaitingForContent(false, SyncBannerState.PreservedCache("Falha")))
    }

    @Test fun explicitBrowseDoesNotDependOnHomePreferences() {
        assertEquals(listOf(CatalogSectionId.MOVIES), requiredBrowseSections(MobileCatalogFilter.MOVIES, null))
        assertEquals(listOf(CatalogSectionId.SERIES), requiredBrowseSections(MobileCatalogFilter.SERIES, null))
        assertEquals(listOf(CatalogSectionId.LIVE_TV), requiredBrowseSections(MobileCatalogFilter.LIVE_TV, null))
        assertTrue(requiredBrowseSections(MobileCatalogFilter.ALL, null).isEmpty())
        assertEquals(3, requiredBrowseSections(MobileCatalogFilter.ALL, "Ação").size)
    }
}
