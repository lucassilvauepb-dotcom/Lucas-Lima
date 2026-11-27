package com.cinelume.iptv.domain.model

/** Reject loss of a whole previously available content type on automatic or manual refresh.
 * An intentional provider-side removal needs explicit handling, not a silent cache replacement.
 */
internal fun missingCachedCatalogTypes(previous: Set<String>, incoming: Set<String>): Set<String> =
    previous - incoming

internal fun catalogWaitingForContent(initializing: Boolean, banner: SyncBannerState): Boolean =
    initializing || banner is SyncBannerState.Syncing

/** Explicit catalog browsing must not depend on Home shelf visibility. */
internal fun requiredBrowseSections(filter: MobileCatalogFilter, category: String?): List<CatalogSectionId> = when (filter) {
    MobileCatalogFilter.MOVIES -> listOf(CatalogSectionId.MOVIES)
    MobileCatalogFilter.SERIES -> listOf(CatalogSectionId.SERIES)
    MobileCatalogFilter.LIVE_TV -> listOf(CatalogSectionId.LIVE_TV)
    MobileCatalogFilter.ALL -> if (category != null) listOf(CatalogSectionId.MOVIES, CatalogSectionId.SERIES, CatalogSectionId.LIVE_TV) else emptyList()
}
