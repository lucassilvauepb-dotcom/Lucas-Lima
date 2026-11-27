package com.cinelume.iptv.data.tmdb

/** Accept an application API key or read access token, never the build placeholder. */
object TmdbCredentialPolicy {
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        val value = if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
            trimmed.substring(7).trim()
        } else trimmed
        return value.takeUnless { it == "TMDB_API_KEY_DEFAULT_VALUE" || it.any(Char::isWhitespace) }.orEmpty()
    }
}
