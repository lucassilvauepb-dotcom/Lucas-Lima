package com.cinelume.iptv.data.remote

import com.cinelume.iptv.domain.model.MediaItem
import java.io.BufferedReader
import java.io.StringReader
import java.util.Locale

data class M3uParseResult(
    val items: List<MediaItem>,
    val discoveredEpgUrl: String?
)

/**
 * Streaming-safe #EXTM3U / #EXTINF / #EXTGRP / #EXTVLCOPT / #KODIPROP playlist parser
 * with pipe-header extraction, automatic EPG URL discovery, and movie/series grouping.
 */
object M3uParser {

    private const val MAX_M3U_ENTRIES = 50_000
    private val attributeRegex = Regex("""([a-zA-Z0-9_-]+)=(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

    fun parse(sourceId: String, content: String): M3uParseResult {
        if (content.isBlank()) {
            return M3uParseResult(emptyList(), null)
        }
        return parse(sourceId, BufferedReader(StringReader(content)))
    }

    fun parse(sourceId: String, reader: BufferedReader): M3uParseResult {
        var discoveredEpgUrl: String? = null
        var pendingTitle: String? = null
        var pendingDurationMinutes: Int? = null
        var pendingExplicitFormatTag: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingExtGrp: String? = null
        val pendingHeaders = linkedMapOf<String, String>()
        val rawEntries = mutableListOf<RawCatalogEntry>()

        reader.useLines { lines ->
            var isFirstLine = true
            for (rawLine in lines) {
                if (rawEntries.size >= MAX_M3U_ENTRIES) break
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
                        if (!candidateEpg.isNullOrBlank()) {
                            val firstValidEpg = candidateEpg.split(',')
                                .asSequence()
                                .map { CredentialRedactor.parseStreamEndpoint(it.trim()).url }
                                .firstOrNull { CredentialRedactor.isValidHttpUrl(it) }
                            if (firstValidEpg != null) {
                                discoveredEpgUrl = firstValidEpg
                            }
                        }
                    }

                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        pendingAttrs = extractAttributes(line)
                        pendingExtGrp = null
                        pendingExplicitFormatTag = null
                        pendingHeaders.clear()
                        // Preserve inline VLC/Kodi attributes if present on #EXTINF
                        applyVlcAttributesFromExtInf(pendingAttrs, pendingHeaders)
                        pendingDurationMinutes = extractExtInfDurationMinutes(line)
                        val commaIndex = findExtInfTitleComma(line)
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

                    line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                        parseExtVlcOpt(line.substringAfter(':'), pendingHeaders)
                    }

                    line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                        parseKodiProp(line.substringAfter(':'), pendingHeaders)?.let { formatHint ->
                            pendingExplicitFormatTag = formatHint
                        }
                    }

                    line.startsWith("#") -> {
                        // Preserve pending #EXTINF/#EXTVLCOPT/#KODIPROP metadata across #EXT-X-* comments
                    }

                    else -> {
                        val endpoint = CredentialRedactor.parseStreamEndpoint(line)
                        if (CredentialRedactor.isValidHttpUrl(endpoint.url) && !pendingTitle.isNullOrBlank()) {
                            val group = pendingAttrs["group-title"]
                                ?.takeIf { it.isNotBlank() }
                                ?: pendingExtGrp.orEmpty()
                            val combinedHeaders = CredentialRedactor.mergeHeaders(
                                base = pendingHeaders,
                                override = endpoint.headers
                            )
                            rawEntries += RawCatalogEntry(
                                rawTitle = pendingTitle,
                                groupTitle = group,
                                streamUrl = endpoint.url,
                                logoUrl = pendingAttrs["tvg-logo"]?.takeIf {
                                    CredentialRedactor.isValidHttpUrl(it)
                                },
                                epgChannelId = pendingAttrs["tvg-id"]?.takeIf { it.isNotBlank() },
                                channelNumber = pendingAttrs["tvg-chno"]?.toIntOrNull(),
                                languageHint = pendingAttrs["tvg-language"]?.takeIf { it.isNotBlank() },
                                httpHeaders = combinedHeaders,
                                durationMinutes = pendingDurationMinutes,
                                explicitFormatTag = pendingExplicitFormatTag
                            )
                        }
                        pendingTitle = null
                        pendingDurationMinutes = null
                        pendingExplicitFormatTag = null
                        pendingAttrs = emptyMap()
                        pendingExtGrp = null
                        pendingHeaders.clear()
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

    private fun extractExtInfDurationMinutes(line: String): Int? {
        val afterColon = line.substringAfter(':', "").trimStart()
        val rawNumber = afterColon
            .takeWhile { it == '-' || it.isDigit() || it == '.' }
            .toDoubleOrNull()
            ?: return null
        val seconds = rawNumber.toInt()
        return if (seconds >= 60) seconds / 60 else null
    }

    private fun applyVlcAttributesFromExtInf(
        attrs: Map<String, String>,
        target: MutableMap<String, String>
    ) {
        attrs["http-user-agent"]?.let { ua ->
            CredentialRedactor.sanitizeHeaderValue(ua)?.let { target["User-Agent"] = it }
        }
        (attrs["http-referrer"] ?: attrs["http-referer"] ?: attrs["referer"])?.let { ref ->
            CredentialRedactor.sanitizeHeaderValue(ref)?.let { target["Referer"] = it }
        }
        (attrs["http-origin"] ?: attrs["origin"])?.let { origin ->
            CredentialRedactor.sanitizeHeaderValue(origin)?.let { target["Origin"] = it }
        }
        (attrs["http-cookie"] ?: attrs["cookie"])?.let { cookie ->
            CredentialRedactor.sanitizeHeaderValue(cookie)?.let { target["Cookie"] = it }
        }
    }

    private fun parseExtVlcOpt(directive: String, target: MutableMap<String, String>) {
        val eqIdx = directive.indexOf('=')
        if (eqIdx <= 0 || eqIdx >= directive.lastIndex) return
        val key = directive.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
        val rawValue = directive.substring(eqIdx + 1).trim().trim('"', '\'')
        val value = CredentialRedactor.sanitizeHeaderValue(rawValue) ?: return
        when (key) {
            "http-user-agent" -> target["User-Agent"] = value
            "http-referrer", "http-referer" -> target["Referer"] = value
            "http-origin" -> target["Origin"] = value
            "http-cookie" -> target["Cookie"] = value
            "http-authorization" -> target["Authorization"] = value
        }
    }

    private fun parseKodiProp(directive: String, target: MutableMap<String, String>): String? {
        val eqIdx = directive.indexOf('=')
        if (eqIdx <= 0 || eqIdx >= directive.lastIndex) return null
        val key = directive.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
        val rawValue = directive.substring(eqIdx + 1).trim()
        if (key == "inputstream.adaptive.stream_headers" ||
            key == "inputstream.adaptive.manifest_headers"
        ) {
            val parsed = CredentialRedactor.parseKeyValueHeaders(rawValue)
            parsed.forEach { (headerName, headerVal) ->
                target[headerName] = headerVal
            }
        } else if (key == "inputstream.adaptive.manifest_type") {
            return when (rawValue.lowercase(Locale.ROOT)) {
                "mpd", "dash" -> "DASH"
                "hls" -> "HLS"
                else -> null
            }
        }
        return null
    }

    private fun findExtInfTitleComma(line: String): Int {
        var inDoubleQuotes = false
        var inSingleQuotes = false
        for (i in line.indices) {
            when (val ch = line[i]) {
                '"' -> if (!inSingleQuotes) inDoubleQuotes = !inDoubleQuotes
                '\'' -> if (!inDoubleQuotes) inSingleQuotes = !inSingleQuotes
                ',' -> if (!inDoubleQuotes && !inSingleQuotes) return i
            }
        }
        return -1
    }

    private fun extractAttributes(line: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        attributeRegex.findAll(line).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = (match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }).trim()
            if (value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }
}
