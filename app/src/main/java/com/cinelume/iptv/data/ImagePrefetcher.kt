package com.cinelume.iptv.data

import android.content.Context
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.cinelume.iptv.domain.model.CatalogSection
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.MediaItem

/**
 * Bounded, deduplicated artwork prefetcher for Hero + top visible rail cards.
 * Sizes every request to the exact card/hero pixel budget so Coil never decodes
 * uncompressed full-resolution posters into memory ahead of display.
 */
object ImagePrefetcher {

    private const val MAX_RECENT_KEYS = 240
    private const val HERO_WIDTH_PX = 960
    private const val HERO_HEIGHT_PX = 540
    private const val WIDE_CARD_WIDTH_PX = 480
    private const val WIDE_CARD_HEIGHT_PX = 270
    private const val POSTER_CARD_WIDTH_PX = 288
    private const val POSTER_CARD_HEIGHT_PX = 432

    private val lock = Any()
    private val enqueuedKeys = object : LinkedHashMap<String, Unit>(MAX_RECENT_KEYS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?): Boolean =
            size > MAX_RECENT_KEYS
    }

    fun prefetchHomeArtwork(
        context: Context,
        heroItem: MediaItem?,
        sections: List<CatalogSection>,
        maxRails: Int = 4,
        maxCardsPerRail: Int = 8,
        maxTotalRequests: Int = 28
    ): Int {
        val appContext = context.applicationContext
        val imageLoader = Coil.imageLoader(appContext)
        var dispatched = 0

        fun enqueueIfNeeded(url: String?, widthPx: Int, heightPx: Int) {
            if (dispatched >= maxTotalRequests || url.isNullOrBlank()) return
            val key = "$url@${widthPx}x$heightPx"
            val shouldEnqueue = synchronized(lock) {
                if (enqueuedKeys.containsKey(key)) {
                    false
                } else {
                    enqueuedKeys[key] = Unit
                    true
                }
            }
            if (!shouldEnqueue) return

            val request = ImageRequest.Builder(appContext)
                .data(url)
                .size(widthPx, heightPx)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            imageLoader.enqueue(request)
            dispatched++
        }

        heroItem?.let { hero ->
            enqueueIfNeeded(hero.backdropUrl ?: hero.posterUrl, HERO_WIDTH_PX, HERO_HEIGHT_PX)
            hero.logoUrl?.let { logo ->
                enqueueIfNeeded(logo, 500, 180)
            }
        }

        // Prioritize Continue Watching and My List before general rails, skipping empty sections
        val prioritizedSections = sections
            .filter { it.items.isNotEmpty() }
            .sortedBy { section ->
                when (section.id) {
                    CatalogSectionId.CONTINUE_WATCHING -> 0
                    CatalogSectionId.MY_LIST -> 1
                    CatalogSectionId.TRENDING_MOVIES -> 2
                    CatalogSectionId.FEATURED_SERIES -> 3
                    else -> 4
                }
            }
            .take(maxRails)

        for (section in prioritizedSections) {
            if (dispatched >= maxTotalRequests) break
            val targetW = if (section.isWideLayout) WIDE_CARD_WIDTH_PX else POSTER_CARD_WIDTH_PX
            val targetH = if (section.isWideLayout) WIDE_CARD_HEIGHT_PX else POSTER_CARD_HEIGHT_PX

            for (item in section.items.take(maxCardsPerRail)) {
                if (dispatched >= maxTotalRequests) break
                val url = if (section.isWideLayout) {
                    item.backdropUrl ?: item.posterUrl
                } else {
                    item.posterUrl ?: item.backdropUrl
                }
                enqueueIfNeeded(url, targetW, targetH)
            }
        }

        return dispatched
    }

    fun clearHistoryForTesting() {
        synchronized(lock) {
            enqueuedKeys.clear()
        }
    }
}
