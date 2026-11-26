package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.MediaItem
import java.io.BufferedReader
import java.io.StringReader

data class M3uParseResult(
    val items: List<MediaItem>,
    val discoveredEpgUrl: String?
)

/**
 * Streaming-safe #EXTM3U / #EXTINF / #EXTGRP playlist parser with automatic EPG URL discovery
 * and movie/series grouping via CatalogGrouper.
 */
object M3uParser {

    private val attributeRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    fun parse(sourceId: String, content: String): M3uParseResult {
        if (content.isBlank()) {
            return M3uParseResult(emptyList(), null)
        }
        return parse(sourceId, BufferedReader(StringReader(content)))
    }

    fun parse(sourceId: String, reader: BufferedReader): M3uParseResult {
        var discoveredEpgUrl: String? = null
        var pendingTitle: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingExtGrp: String? = null
        val rawEntries = mutableListOf<RawCatalogEntry>()

        reader.useLines { lines ->
            var isFirstLine = true
            for (rawLine in lines) {
                var line = rawLine.trim()
                if (isFirstLine) {
                    line = line.removePrefix("\uFEFF").trim()
                    isFirstLine = false
                }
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
                        pendingExtGrp = null
                        val commaIndex = line.indexOf(',')
                        val titleAfterComma = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
                            line.substring(commaIndex + 1).trim()
                        } else ""
                        pendingTitle = titleAfterComma.ifBlank {
                            pendingAttrs["tvg-name"].orEmpty()
                        }
                    }

                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val grp = line.substringAfter(':').trim()
                        if (grp.isNotEmpty()) {
                            pendingExtGrp = grp
                        }
                    }

                    line.startsWith("#") -> {
                        // Preserve pending #EXTINF metadata across #EXTVLCOPT / #KODIPROP / #EXT-X-* lines
                    }

                    else -> {
                        if (CredentialRedactor.isValidHttpUrl(line) && !pendingTitle.isNullOrBlank()) {
                            val group = pendingAttrs["group-title"]
                                ?.takeIf { it.isNotBlank() }
                                ?: pendingExtGrp.orEmpty()
                            rawEntries += RawCatalogEntry(
                                rawTitle = pendingTitle,
                                groupTitle = group,
                                streamUrl = line,
                                logoUrl = pendingAttrs["tvg-logo"]?.takeIf {
                                    CredentialRedactor.isValidHttpUrl(it)
                                },
                                epgChannelId = pendingAttrs["tvg-id"]?.takeIf { it.isNotBlank() },
                                channelNumber = pendingAttrs["tvg-chno"]?.toIntOrNull(),
                                languageHint = pendingAttrs["tvg-language"]?.takeIf { it.isNotBlank() }
                            )
                        }
                        pendingTitle = null
                        pendingAttrs = emptyMap()
                        pendingExtGrp = null
                    }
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
