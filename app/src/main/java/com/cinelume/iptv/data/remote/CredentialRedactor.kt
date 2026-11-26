package com.cinelume.iptv.data.remote

import java.net.URI
import java.util.Locale

/**
 * Ensures IPTV credentials (Xtream username/password, tokenized M3U URLs, userinfo)
 * never appear in logs, error summaries, or diagnostic reports.
 */
object CredentialRedactor {

    private val querySecretRegex = Regex(
        pattern = "(?i)([?&](?:username|user|password|pass|token|key|api_key|auth|secret)=)([^&\\s]+)"
    )
    private val bearerHeaderRegex = Regex(
        pattern = "(?i)(Bearer\\s+)([A-Za-z0-9._~+/=-]+)"
    )
    private val userInfoRegex = Regex(
        pattern = "(https?://)([^/@\\s]+)@"
    )
    private val xtreamStreamPathRegex = Regex(
        pattern = "(https?://[^/\\s]+/(?:live|movie|series)/)([^/\\s]+)/([^/\\s]+)(/)"
    )

    fun redact(raw: String?, sensitiveValues: Collection<String> = emptyList()): String {
        if (raw.isNullOrBlank()) return ""
        var sanitized = raw
            .replace(userInfoRegex, "$1[REDACTED]@")
            .replace(querySecretRegex, "$1[REDACTED]")
            .replace(bearerHeaderRegex, "$1[REDACTED]")
            .replace(xtreamStreamPathRegex, "$1[REDACTED]/[REDACTED]$4")
        for (secret in sensitiveValues) {
            if (secret.length >= 2) {
                sanitized = sanitized.replace(secret, "[REDACTED]")
            }
        }
        return sanitized
    }

    fun safeHostDisplay(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host ?: return@runCatching "[fonte configurada]"
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            "${uri.scheme.orEmpty()}://$host$portPart"
        }.getOrDefault("[fonte configurada]")
    }

    fun isValidHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun normalizeServerBaseUrl(rawUrl: String): String =
        rawUrl.trim().trimEnd('/')
}
