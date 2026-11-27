package com.cinelume.iptv.domain.model

import java.text.Collator
import java.util.Locale

/** Display labels only. Source identifiers, stream URLs and original titles stay intact. */
object CatalogLabels {
    private val locale = Locale.forLanguageTag("pt-BR")
    private val whitespace = Regex("\\s+")
    private val words = Regex("[\\p{L}\\p{N}]+")
    private val acronyms = setOf("TV", "IPTV", "HD", "FHD", "UHD", "SD", "HDR", "4K", "8K", "BR", "USA", "HBO", "BBC", "CNN", "NBA", "NFL", "UFC", "PT", "ESPN", "SBT")
    private val connectors = setOf("a", "as", "o", "os", "de", "da", "das", "do", "dos", "e", "em", "ao", "com", "para")

    fun category(raw: String): String {
        val trimmed = raw.trim().replace(whitespace, " ")
        return words.replace(trimmed) { match ->
            val upper = match.value.uppercase(locale)
            val lower = match.value.lowercase(locale)
            when {
                upper in acronyms -> upper
                match.range.first > 0 && lower in connectors -> lower
                else -> lower.replaceFirstChar { it.titlecase(locale) }
            }
        }
    }

    fun key(raw: String): String = raw.trim().replace(whitespace, " ").lowercase(locale)

    fun categories(raw: Iterable<String>): List<String> = raw.map(::category)
        .filter { it.isNotBlank() }.distinctBy(::key)

    fun sortedCategories(raw: Iterable<String>): List<String> = categories(raw)
        .sortedWith(Collator.getInstance(locale))

    fun displayTitle(raw: String): String {
        // Preserve proper names and editorial capitalization; only normalize shouting titles.
        val letters = raw.filter { it.isLetter() }
        return if (letters.length > 3 && letters.all { it.isUpperCase() }) category(raw) else raw
    }
}
