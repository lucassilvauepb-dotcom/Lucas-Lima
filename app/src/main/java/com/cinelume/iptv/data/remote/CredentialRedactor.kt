package com.cinelume.iptv.data.remote

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

data class StreamEndpoint(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Ensures IPTV credentials (Xtream username/password, tokenized M3U URLs, userinfo, cookies, headers)
 * never appear in logs, error summaries, or diagnostic reports, and handles safe URL/header parsing.
 */
object CredentialRedactor {

    private val querySecretRegex = Regex(
        pattern = "(?i)([?&](?:username|user|password|pass|pwd|token|access_token|key|api_key|apikey|auth|auth_token|secret|session|sig|signature)=)([^&\\s]+)"
    )
    private val authHeaderRegex = Regex(
        pattern = "(?i)((?:Authorization\\s*:\\s*|Authorization=)?(?:Bearer|Basic|Digest)\\s+)([A-Za-z0-9._~+/=-]+)"
    )
    private val cookieHeaderRegex = Regex(
        pattern = "(?i)(Cookie\\s*[:=]\\s*)([^\\r\\n]+)"
    )
    private val pipeHeadersRegex = Regex(
        pattern = "\\|([^\\r\\n]+)"
    )
    private val userInfoRegex = Regex(
        pattern = "(https?://)([^/@\\s]+)@"
    )
    private val xtreamStreamPathRegex = Regex(
        pattern = "(https?://[^/\\s]+(?:/[^/\\s]+)*?/(?:live|movie|series)/)([^/\\s]+)/([^/\\s]+)(/)"
    )

    private val knownXtreamEndpoints = setOf(
        "player_api.php",
        "get.php",
        "xmltv.php",
        "panel_api.php",
        "enigma2.php",
        "live.php",
        "movie.php",
        "series.php"
    )

    fun redact(raw: String?, sensitiveValues: Collection<String> = emptyList()): String {
        if (raw.isNullOrBlank()) return ""
        var sanitized = raw
            .replace(userInfoRegex, "$1[REDACTED]@")
            .replace(querySecretRegex, "$1[REDACTED]")
            .replace(authHeaderRegex, "$1[REDACTED]")
            .replace(cookieHeaderRegex, "$1[REDACTED]")
            .replace(xtreamStreamPathRegex, "$1[REDACTED]/[REDACTED]$4")
            .replace(pipeHeadersRegex, "|[REDACTED_HEADERS]")
        for (secret in sensitiveValues) {
            if (secret.length >= 3) {
                sanitized = sanitized.replace(secret, "[REDACTED]")
                val urlEncoded = runCatching { java.net.URLEncoder.encode(secret, "UTF-8") }.getOrNull()
                if (!urlEncoded.isNullOrBlank() && urlEncoded != secret && urlEncoded.length >= 3) {
                    sanitized = sanitized.replace(urlEncoded, "[REDACTED]")
                }
            }
        }
        return sanitized
    }

    fun safeHostDisplay(rawUrl: String): String {
        val cleanUrl = rawUrl.trim().substringBefore('|').trim()
        if (cleanUrl.isBlank()) return ""
        val parsed = cleanUrl.toHttpUrlOrNull()
        if (parsed != null) {
            val defaultPort = HttpUrl.defaultPort(parsed.scheme)
            val portPart = if (parsed.port != defaultPort) ":${parsed.port}" else ""
            return "${parsed.scheme}://${parsed.host}$portPart"
        }
        return runCatching {
            val uri = URI(cleanUrl)
            val host = uri.host ?: return@runCatching "[fonte configurada]"
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            "${uri.scheme.orEmpty()}://$host$portPart"
        }.getOrDefault("[fonte configurada]")
    }

    fun isValidHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.contains('|')) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    /**
     * Normalizes an Xtream server input into a clean base URL (scheme + host + explicit port + base path),
     * stripping accidentally pasted endpoints (/player_api.php, /get.php, /xmltv.php), query params,
     * fragments, and embedded userinfo.
     */
    fun normalizeServerBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().substringBefore('|').trim()
        if (trimmed.isBlank()) return ""
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed == null) {
            val withoutUserInfo = trimmed.replace(userInfoRegex, "$1")
            return withoutUserInfo.substringBefore('?').substringBefore('#').trimEnd('/')
        }
        val segments = parsed.pathSegments
            .dropLastWhile { it.isBlank() }
            .toMutableList()
        if (segments.isNotEmpty() && segments.last().lowercase(Locale.ROOT) in knownXtreamEndpoints) {
            segments.removeAt(segments.lastIndex)
        } else if (segments.size >= 3 &&
            segments[segments.size - 3].lowercase(Locale.ROOT) in setOf("live", "movie", "series")
        ) {
            // If a stream link was pasted accidentally, drop /<type>/<user>/<pass>(/id)
            repeat(3) { segments.removeAt(segments.lastIndex) }
        }
        // Also handle pasted stream url with item id: /live/user/pass/123.m3u8
        if (segments.size >= 4 &&
            segments[segments.size - 4].lowercase(Locale.ROOT) in setOf("live", "movie", "series")
        ) {
            repeat(4) { segments.removeAt(segments.lastIndex) }
        }

        val builder = HttpUrl.Builder()
            .scheme(parsed.scheme)
            .host(parsed.host)
        val defaultPort = HttpUrl.defaultPort(parsed.scheme)
        if (parsed.port != defaultPort) {
            builder.port(parsed.port)
        }
        segments.filter { it.isNotBlank() }.forEach { builder.addPathSegment(it) }
        return builder.build().toString().trimEnd('/')
    }

    /**
     * Extracts userinfo credentials if an Xtream URL or stream link was provided with http://user:pass@host.
     */
    fun extractUserInfo(rawUrl: String): Pair<String, String>? {
        val clean = rawUrl.trim().substringBefore('|').trim()
        val parsed = clean.toHttpUrlOrNull() ?: return null
        val user = parsed.username
        val pass = parsed.password
        return if (user.isNotBlank() && pass.isNotBlank()) {
            user to pass
        } else {
            null
        }
    }

    /**
     * Parses VLC/Kodi pipe-delimited stream URLs such as:
     * `https://cdn.example.com/stream.m3u8|User-Agent=VLC/3.0&Referer=https://site.com/&Cookie=sid=1`
     * returning the clean HTTP URL and normalized header map without altering query parameters/tokens.
     */
    fun parseStreamEndpoint(rawStreamSpec: String): StreamEndpoint {
        val trimmed = rawStreamSpec.trim()
        if (trimmed.isEmpty()) return StreamEndpoint("")
        val pipeIdx = trimmed.indexOf('|')
        val urlPart = (if (pipeIdx >= 0) trimmed.substring(0, pipeIdx) else trimmed).trim()
        val headerPart = if (pipeIdx >= 0 && pipeIdx + 1 < trimmed.length) {
            trimmed.substring(pipeIdx + 1).trim()
        } else {
            ""
        }
        val headers = parseKeyValueHeaders(headerPart)
        return StreamEndpoint(url = urlPart, headers = headers)
    }

    fun parseKeyValueHeaders(rawHeaderQuery: String): Map<String, String> {
        if (rawHeaderQuery.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        val delimiter = when {
            rawHeaderQuery.contains('&') -> '&'
            rawHeaderQuery.contains(';') -> ';'
            else -> '&'
        }
        rawHeaderQuery.split(delimiter).forEach { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0 || eqIdx >= pair.lastIndex) return@forEach
            val rawName = percentDecodePreservingPlus(pair.substring(0, eqIdx))
            val rawValue = percentDecodePreservingPlus(pair.substring(eqIdx + 1))
                .trim()
                .trim('"', '\'')
            val canonicalName = canonicalizeHeaderName(rawName)
            val safeValue = sanitizeHeaderValue(rawValue)
            if (canonicalName != null && safeValue != null) {
                result[canonicalName] = safeValue
            }
        }
        return result
    }

    fun canonicalizeHeaderName(rawName: String): String? {
        val cleaned = rawName.trim()
            .replace("\r", "")
            .replace("\n", "")
        if (cleaned.isEmpty() || cleaned.any { it == ':' || it <= ' ' }) return null
        return when (cleaned.lowercase(Locale.ROOT)) {
            "user-agent", "http-user-agent" -> "User-Agent"
            "referer", "referrer", "http-referrer", "http-referer" -> "Referer"
            "origin", "http-origin" -> "Origin"
            "cookie", "http-cookie" -> "Cookie"
            "authorization", "http-authorization" -> "Authorization"
            "accept" -> "Accept"
            "x-forwarded-for" -> "X-Forwarded-For"
            "x-requested-with" -> "X-Requested-With"
            else -> cleaned
        }
    }

    fun sanitizeHeaderValue(rawValue: String?): String? {
        val cleaned = rawValue
            ?.replace("\r", "")
            ?.replace("\n", "")
            ?.trim()
            ?: return null
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun mergeHeaders(
        base: Map<String, String>,
        override: Map<String, String>
    ): Map<String, String> {
        if (base.isEmpty() && override.isEmpty()) return emptyMap()
        val merged = linkedMapOf<String, String>()
        base.forEach { (k, v) ->
            val name = canonicalizeHeaderName(k) ?: return@forEach
            val value = sanitizeHeaderValue(v) ?: return@forEach
            merged[name] = value
        }
        override.forEach { (k, v) ->
            val name = canonicalizeHeaderName(k) ?: return@forEach
            val value = sanitizeHeaderValue(v) ?: return@forEach
            merged[name] = value
        }
        return merged
    }

    private fun percentDecodePreservingPlus(input: String): String {
        if (!input.contains('%')) return input
        return runCatching {
            val out = ByteArrayOutputStream(input.length)
            var i = 0
            while (i < input.length) {
                val ch = input[i]
                if (ch == '%' && i + 2 < input.length) {
                    val hex = input.substring(i + 1, i + 3)
                    val byteVal = hex.toIntOrNull(16)
                    if (byteVal != null) {
                        out.write(byteVal)
                        i += 3
                        continue
                    }
                }
                val charBytes = ch.toString().toByteArray(Charsets.UTF_8)
                out.write(charBytes)
                i++
            }
            out.toString(Charsets.UTF_8.name())
        }.getOrElse {
            runCatching { URLDecoder.decode(input.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(input)
        }
    }
}
