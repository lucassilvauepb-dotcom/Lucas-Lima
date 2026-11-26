package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.MediaItem

data class M3uParseResult(
    val items: List<MediaItem>,
    val discoveredEpgUrl: String?
)

/**
 * Streaming-safe #EXTM3U / #EXTINF playlist parser with automatic EPG URL discovery
 * and movie/series grouping via CatalogGrouper.
 */
object M3uParser {

    private val attributeRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    fun parse(sourceId: String, content: String): M3uParseResult {
        if (content.isBlank()) {
            return M3uParseResult(emptyList(), null)
        }

        val lines = content.lineSequence()
        var discoveredEpgUrl: String? = null
        var pendingTitle: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        val rawEntries = mutableListOf<RawCatalogEntry>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val headerAttrs = extractAttributes(line)
                    val candidateEpg = headerAttrs["url-tvg"]
                        ?: headerAttrs["x-tvg-url"]
                        ?: headerAttrs["tvg-url"]
                    if (!candidateEpg.isNullOrBlank() && CredentialRedactor.isValidHttpUrl(candidateEpg)) {
                        discoveredEpgUrl = candidateEpg
                    }
                }

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingAttrs = extractAttributes(line)
                    val commaIndex = line.indexOf(',')
                    val titleAfterComma = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
                        line.substring(commaIndex + 1).trim()
                    } else ""
                    pendingTitle = titleAfterComma.ifBlank {
                        pendingAttrs["tvg-name"].orEmpty()
                    }
                }

                line.startsWith("#") -> {
                    // Skip other directives (#EXTGRP, #EXTVLCOPT, etc.)
                }

                else -> {
                    if (CredentialRedactor.isValidHttpUrl(line) && !pendingTitle.isNullOrBlank()) {
                        rawEntries += RawCatalogEntry(
                            rawTitle = pendingTitle,
                            groupTitle = pendingAttrs["group-title"].orEmpty(),
                            streamUrl = line,
                            logoUrl = pendingAttrs["tvg-logo"]?.takeIf {
                                CredentialRedactor.isValidHttpUrl(it)
                            },
                            epgChannelId = pendingAttrs["tvg-id"]?.takeIf { it.isNotBlank() },
                            channelNumber = pendingAttrs["tvg-chno"]?.toIntOrNull()
                        )
                    }
                    pendingTitle = null
                    pendingAttrs = emptyMap()
                }
            }
        }

        val grouped = CatalogGrouper.groupEntries(sourceId, rawEntries)
        return M3uParseResult(
            items = grouped,
            discoveredEpgUrl = discoveredEpgUrl
        )
    }

    private fun extractAttributes(line: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        attributeRegex.findAll(line).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].trim()
            if (value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }
}
