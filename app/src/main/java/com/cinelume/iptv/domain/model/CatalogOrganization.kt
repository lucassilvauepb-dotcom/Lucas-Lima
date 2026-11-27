package com.cinelume.iptv.domain.model

import java.text.Normalizer
import java.util.Locale

private val marks = Regex("\\p{M}+")
private val spaces = Regex("\\s+")
private val pt = Locale.forLanguageTag("pt-BR")
private val smallWords = setOf("a", "o", "as", "os", "de", "da", "do", "das", "dos", "e", "em", "para", "com")
private val brands = mapOf("hbo" to "HBO", "espn" to "ESPN", "tv" to "TV", "4k" to "4K", "uhd" to "UHD", "hd" to "HD", "fhd" to "FHD", "sd" to "SD", "hdr" to "HDR", "netflix" to "Netflix", "disney+" to "Disney+", "prime" to "Prime", "video" to "Video", "bbc" to "BBC", "cnn" to "CNN", "amc" to "AMC", "sbt" to "SBT")

internal fun catalogKey(value: String): String = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
    .replace(marks, "").replace(spaces, " ").lowercase(Locale.ROOT)

internal fun categoryDisplayName(value: String): String = value.trim().replace(spaces, " ")
    .split(' ').mapIndexed { index, word ->
        val lower = word.lowercase(pt)
        brands[lower] ?: if (index > 0 && lower in smallWords) lower else lower.replaceFirstChar { it.titlecase(pt) }
    }.joinToString(" ")

internal fun MediaItem.matchesCatalogType(filter: MobileCatalogFilter): Boolean = when (filter) {
    MobileCatalogFilter.ALL -> true
    MobileCatalogFilter.MOVIES -> mediaType == MediaType.MOVIE
    MobileCatalogFilter.SERIES -> mediaType == MediaType.SERIES
    MobileCatalogFilter.LIVE_TV -> mediaType == MediaType.LIVE_CHANNEL
}

private fun MediaType.categoryPrefix(): String = when (this) {
    MediaType.MOVIE -> "Filmes"
    MediaType.SERIES -> "Séries"
    MediaType.LIVE_CHANNEL -> "TV ao Vivo"
}

internal fun catalogCategoryLabels(items: List<MediaItem>, filter: MobileCatalogFilter): List<String> {
    // Normalize each distinct raw label once, rather than once per title.
    val rawByType = linkedMapOf<MediaType, MutableSet<String>>()
    items.forEach { item ->
        if (item.matchesCatalogType(filter)) {
            val raw = rawByType.getOrPut(item.mediaType) { linkedSetOf() }
            item.providerCategories.filterTo(raw) { it.isNotBlank() }
        }
    }
    val typed = filter == MobileCatalogFilter.ALL && rawByType.size > 1
    val labels = linkedMapOf<String, String>()
    rawByType.forEach { (type, categories) ->
        categories.forEach { raw ->
            val label = categoryDisplayName(raw)
            val display = if (typed) "${type.categoryPrefix()} • $label" else label
            val key = catalogKey(display)
            val previous = labels[key]
            if (previous == null || accentCount(display) > accentCount(previous)) labels[key] = display
        }
    }
    return labels.values.sortedWith(compareBy(::catalogKey))
}

private fun accentCount(value: String): Int = marks.findAll(Normalizer.normalize(value, Normalizer.Form.NFD)).count()

internal fun MediaItem.matchesCatalogCategory(category: String?): Boolean {
    if (category == null) return true
    val wanted = catalogKey(category)
    val typedPrefix = MediaType.entries.firstOrNull { wanted.startsWith(catalogKey(it.categoryPrefix()) + " • ") }
    if (typedPrefix != null) {
        if (mediaType != typedPrefix) return false
        return providerCategories.any { catalogKey("${mediaType.categoryPrefix()} • $it") == wanted }
    }
    return providerCategories.any { catalogKey(it) == wanted }
}

internal fun MediaItem.isAllowedForKids(): Boolean = maturityRating.trim().uppercase(Locale.ROOT) in setOf("L", "10+", "12+")

internal fun catalogSearchContains(value: String?, normalizedQuery: String): Boolean =
    value != null && catalogKey(value).contains(normalizedQuery)
