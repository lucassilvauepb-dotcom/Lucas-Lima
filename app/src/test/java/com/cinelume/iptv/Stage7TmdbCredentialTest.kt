package com.cinelume.iptv

import com.cinelume.iptv.data.tmdb.TmdbCredentialPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class Stage7TmdbCredentialTest {
    @Test fun placeholderIsNotACredential() {
        assertEquals("", TmdbCredentialPolicy.normalize(" TMDB_API_KEY_DEFAULT_VALUE "))
    }
    @Test fun acceptsReadAccessTokenWithCaseInsensitivePrefix() {
        assertEquals("a.b.c", TmdbCredentialPolicy.normalize(" BEARER a.b.c "))
    }
    @Test fun rejectsWhitespaceInsideCredential() {
        assertEquals("", TmdbCredentialPolicy.normalize("abc def"))
    }
    @Test fun preservesApiKey() {
        assertEquals("abc123", TmdbCredentialPolicy.normalize(" abc123 "))
    }
}
