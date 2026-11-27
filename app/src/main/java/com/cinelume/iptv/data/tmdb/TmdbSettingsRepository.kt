package com.cinelume.iptv.data.tmdb

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinelume.iptv.BuildConfig
import com.cinelume.iptv.data.local.CredentialVault
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

interface TmdbSettingsRepository {
    val settings: Flow<TmdbSettings>
    suspend fun getActiveCredential(): String
    suspend fun setTmdbEnabled(enabled: Boolean)
    suspend fun setCredential(rawCredential: String)
    suspend fun clearCredential()
    suspend fun setPreferredLanguage(language: String)
    suspend fun setImageQuality(quality: TmdbImageQuality)
    suspend fun setLogosEnabled(enabled: Boolean)
    suspend fun setTrailersEnabled(enabled: Boolean)
    suspend fun setCastEnabled(enabled: Boolean)
}

private val Context.tmdbSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cinelume_tmdb_settings"
)

class DataStoreTmdbSettingsRepository(
    context: Context
) : TmdbSettingsRepository {

    private val dataStore = context.applicationContext.tmdbSettingsDataStore

    override val settings: Flow<TmdbSettings> = dataStore.data.map { prefs ->
        val personal = storedCredential(prefs)
        val builtIn = builtInCredential()
        val rawCred = personal.ifBlank { builtIn }
        TmdbSettings(
            tmdbEnabled = prefs[KEY_TMDB_ENABLED] ?: true,
            hasCredential = rawCred.isNotBlank(),
            credentialMaskedPreview = maskCredential(rawCred),
            preferredLanguage = prefs[KEY_PREFERRED_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "pt-BR",
            imageQuality = TmdbImageQuality.entries.find { it.name == prefs[KEY_IMAGE_QUALITY] }
                ?: TmdbImageQuality.BALANCED,
            logosEnabled = prefs[KEY_LOGOS_ENABLED] ?: true,
            trailersEnabled = prefs[KEY_TRAILERS_ENABLED] ?: true,
            castEnabled = prefs[KEY_CAST_ENABLED] ?: true,
            hasBuiltInCredential = builtIn.isNotBlank(),
            hasPersonalCredential = personal.isNotBlank()
        )
    }.flowOn(Dispatchers.IO)

    override suspend fun getActiveCredential(): String {
        val prefs = dataStore.data.first()
        return storedCredential(prefs).ifBlank { builtInCredential() }
    }

    override suspend fun setTmdbEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_TMDB_ENABLED] = enabled }
    }

    override suspend fun setCredential(rawCredential: String) {
        val cleaned = TmdbCredentialPolicy.normalize(rawCredential)
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_ENCRYPTED_CREDENTIAL)
            } else {
                prefs[KEY_ENCRYPTED_CREDENTIAL] = CredentialVault.encrypt(cleaned)
            }
        }
    }

    override suspend fun clearCredential() {
        dataStore.edit { it.remove(KEY_ENCRYPTED_CREDENTIAL) }
    }

    override suspend fun setPreferredLanguage(language: String) {
        val normalized = language.trim().ifBlank { "pt-BR" }
        dataStore.edit { it[KEY_PREFERRED_LANGUAGE] = normalized }
    }

    override suspend fun setImageQuality(quality: TmdbImageQuality) {
        dataStore.edit { it[KEY_IMAGE_QUALITY] = quality.name }
    }

    override suspend fun setLogosEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_LOGOS_ENABLED] = enabled }
    }

    override suspend fun setTrailersEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_TRAILERS_ENABLED] = enabled }
    }

    override suspend fun setCastEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CAST_ENABLED] = enabled }
    }

    private fun storedCredential(prefs: Preferences): String {
        val storedEncrypted = prefs[KEY_ENCRYPTED_CREDENTIAL]
        val stored = if (!storedEncrypted.isNullOrBlank()) {
            CredentialVault.decrypt(storedEncrypted).trim()
        } else {
            ""
        }
        return TmdbCredentialPolicy.normalize(stored)
    }

    private fun builtInCredential(): String = TmdbCredentialPolicy.normalize(BuildConfig.TMDB_API_KEY)

    companion object {
        private val KEY_TMDB_ENABLED = booleanPreferencesKey("tmdb_enabled_v1")
        private val KEY_ENCRYPTED_CREDENTIAL = stringPreferencesKey("tmdb_cred_enc_v1")
        private val KEY_PREFERRED_LANGUAGE = stringPreferencesKey("tmdb_pref_lang_v1")
        private val KEY_IMAGE_QUALITY = stringPreferencesKey("tmdb_img_quality_v1")
        private val KEY_LOGOS_ENABLED = booleanPreferencesKey("tmdb_logos_enabled_v1")
        private val KEY_TRAILERS_ENABLED = booleanPreferencesKey("tmdb_trailers_enabled_v1")
        private val KEY_CAST_ENABLED = booleanPreferencesKey("tmdb_cast_enabled_v1")

        fun maskCredential(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.length <= 6) return "••••"
            return "••••${trimmed.takeLast(4)}"
        }
    }
}

class InMemoryTmdbSettingsRepository(
    initialSettings: TmdbSettings = TmdbSettings(tmdbEnabled = false),
    initialCredential: String = ""
) : TmdbSettingsRepository {

    private var credential: String = TmdbCredentialPolicy.normalize(initialCredential)
    private val _state = MutableStateFlow(
        initialSettings.copy(
            hasCredential = credential.isNotBlank(),
            credentialMaskedPreview = DataStoreTmdbSettingsRepository.maskCredential(credential),
            hasPersonalCredential = credential.isNotBlank(),
            hasBuiltInCredential = false
        )
    )
    override val settings: Flow<TmdbSettings> = _state.asStateFlow()

    override suspend fun getActiveCredential(): String = credential

    override suspend fun setTmdbEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(tmdbEnabled = enabled)
    }

    override suspend fun setCredential(rawCredential: String) {
        credential = TmdbCredentialPolicy.normalize(rawCredential)
        _state.value = _state.value.copy(
            hasCredential = credential.isNotBlank(),
            credentialMaskedPreview = DataStoreTmdbSettingsRepository.maskCredential(credential),
            hasPersonalCredential = credential.isNotBlank(),
            hasBuiltInCredential = false
        )
    }

    override suspend fun clearCredential() {
        credential = ""
        _state.value = _state.value.copy(hasCredential = false, credentialMaskedPreview = "", hasPersonalCredential = false)
    }

    override suspend fun setPreferredLanguage(language: String) {
        _state.value = _state.value.copy(preferredLanguage = language.ifBlank { "pt-BR" })
    }

    override suspend fun setImageQuality(quality: TmdbImageQuality) {
        _state.value = _state.value.copy(imageQuality = quality)
    }

    override suspend fun setLogosEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(logosEnabled = enabled)
    }

    override suspend fun setTrailersEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(trailersEnabled = enabled)
    }

    override suspend fun setCastEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(castEnabled = enabled)
    }
}
