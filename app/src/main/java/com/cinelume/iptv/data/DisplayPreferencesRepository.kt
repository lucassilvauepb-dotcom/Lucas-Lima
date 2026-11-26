package com.cinelume.iptv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.SectionPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

object DefaultIds {
    const val DEFAULT_PROFILE_ID = "profile_principal"
    const val DEMO_SOURCE_ID = "source_demo"
}

data class DisplayPreferences(
    val postersOnlyMode: Boolean = false,
    val heroVideoPreviewEnabled: Boolean = false,
    val sections: List<SectionPreference> = CatalogSectionId.defaultOrder.map {
        SectionPreference(id = it, isVisible = true)
    },
    val hasCompletedOnboarding: Boolean = false,
    val activeProfileId: String = DefaultIds.DEFAULT_PROFILE_ID,
    val activeSourceId: String = DefaultIds.DEMO_SOURCE_ID
)

interface DisplayPreferencesRepository {
    val preferences: Flow<DisplayPreferences>
    suspend fun setPostersOnlyMode(enabled: Boolean)
    suspend fun setHeroVideoPreviewEnabled(enabled: Boolean)
    suspend fun toggleSectionVisibility(sectionId: CatalogSectionId)
    suspend fun moveSection(sectionId: CatalogSectionId, direction: Int)
    suspend fun resetToDefaults()
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setActiveProfileId(profileId: String)
    suspend fun setActiveSourceId(sourceId: String)
}

private val Context.cineLumePreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cinelume_display_preferences"
)

class DataStoreDisplayPreferencesRepository(
    context: Context
) : DisplayPreferencesRepository {

    private val dataStore = context.applicationContext.cineLumePreferencesDataStore

    override val preferences: Flow<DisplayPreferences> = dataStore.data.map { prefs ->
        val postersOnly = prefs[KEY_POSTERS_ONLY] ?: false
        val heroVideoPreview = prefs[KEY_HERO_VIDEO_PREVIEW] ?: false
        val encodedSections = prefs[KEY_SECTION_CONFIG]
        val sections = decodeSections(encodedSections)
        DisplayPreferences(
            postersOnlyMode = postersOnly,
            heroVideoPreviewEnabled = heroVideoPreview,
            sections = sections,
            hasCompletedOnboarding = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            activeProfileId = prefs[KEY_ACTIVE_PROFILE_ID] ?: DefaultIds.DEFAULT_PROFILE_ID,
            activeSourceId = prefs[KEY_ACTIVE_SOURCE_ID] ?: DefaultIds.DEMO_SOURCE_ID
        )
    }.flowOn(Dispatchers.IO)

    override suspend fun setPostersOnlyMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_POSTERS_ONLY] = enabled
        }
    }

    override suspend fun setHeroVideoPreviewEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HERO_VIDEO_PREVIEW] = enabled
        }
    }

    override suspend fun toggleSectionVisibility(sectionId: CatalogSectionId) {
        dataStore.edit { prefs ->
            val current = decodeSections(prefs[KEY_SECTION_CONFIG])
            val updated = current.map { section ->
                if (section.id == sectionId) section.copy(isVisible = !section.isVisible)
                else section
            }
            prefs[KEY_SECTION_CONFIG] = encodeSections(updated)
        }
    }

    override suspend fun moveSection(sectionId: CatalogSectionId, direction: Int) {
        dataStore.edit { prefs ->
            val current = decodeSections(prefs[KEY_SECTION_CONFIG]).toMutableList()
            val index = current.indexOfFirst { it.id == sectionId }
            val targetIndex = (index + direction).coerceIn(0, current.lastIndex)
            if (index >= 0 && targetIndex != index) {
                val item = current.removeAt(index)
                current.add(targetIndex, item)
                prefs[KEY_SECTION_CONFIG] = encodeSections(current)
            }
        }
    }

    override suspend fun resetToDefaults() {
        dataStore.edit { prefs ->
            prefs[KEY_POSTERS_ONLY] = false
            prefs[KEY_HERO_VIDEO_PREVIEW] = false
            prefs.remove(KEY_SECTION_CONFIG)
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setActiveProfileId(profileId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_PROFILE_ID] = profileId
        }
    }

    override suspend fun setActiveSourceId(sourceId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_SOURCE_ID] = sourceId
        }
    }

    companion object {
        private val KEY_POSTERS_ONLY = booleanPreferencesKey("posters_only_mode")
        private val KEY_HERO_VIDEO_PREVIEW = booleanPreferencesKey("hero_video_preview_enabled_v1")
        private val KEY_SECTION_CONFIG = stringPreferencesKey("section_config_v1")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed_v1")
        private val KEY_ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id_v1")
        private val KEY_ACTIVE_SOURCE_ID = stringPreferencesKey("active_source_id_v1")

        internal fun encodeSections(sections: List<SectionPreference>): String =
            sections.joinToString(",") { "${it.id.name}:${if (it.isVisible) 1 else 0}" }

        internal fun decodeSections(encoded: String?): List<SectionPreference> {
            if (encoded.isNullOrBlank()) {
                return CatalogSectionId.defaultOrder.map { SectionPreference(it, true) }
            }
            val parsed = encoded.split(",").mapNotNull { token ->
                val parts = token.split(":")
                val sectionId = parts.getOrNull(0)?.let { name ->
                    CatalogSectionId.entries.find { it.name == name }
                } ?: return@mapNotNull null
                val visible = parts.getOrNull(1) != "0"
                SectionPreference(sectionId, visible)
            }
            val presentIds = parsed.map { it.id }.toSet()
            val missing = CatalogSectionId.defaultOrder
                .filterNot { it in presentIds }
                .map { SectionPreference(it, true) }
            return parsed + missing
        }
    }
}

class InMemoryDisplayPreferencesRepository(
    initial: DisplayPreferences = DisplayPreferences(hasCompletedOnboarding = true)
) : DisplayPreferencesRepository {

    private val _state = MutableStateFlow(initial)
    override val preferences: Flow<DisplayPreferences> = _state.asStateFlow()

    override suspend fun setPostersOnlyMode(enabled: Boolean) {
        _state.value = _state.value.copy(postersOnlyMode = enabled)
    }

    override suspend fun setHeroVideoPreviewEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(heroVideoPreviewEnabled = enabled)
    }

    override suspend fun toggleSectionVisibility(sectionId: CatalogSectionId) {
        _state.value = _state.value.copy(
            sections = _state.value.sections.map { section ->
                if (section.id == sectionId) section.copy(isVisible = !section.isVisible)
                else section
            }
        )
    }

    override suspend fun moveSection(sectionId: CatalogSectionId, direction: Int) {
        val list = _state.value.sections.toMutableList()
        val index = list.indexOfFirst { it.id == sectionId }
        val targetIndex = (index + direction).coerceIn(0, list.lastIndex)
        if (index >= 0 && targetIndex != index) {
            val moved = list.removeAt(index)
            list.add(targetIndex, moved)
            _state.value = _state.value.copy(sections = list)
        }
    }

    override suspend fun resetToDefaults() {
        _state.value = _state.value.copy(
            postersOnlyMode = false,
            heroVideoPreviewEnabled = false,
            sections = CatalogSectionId.defaultOrder.map { SectionPreference(it, true) }
        )
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        _state.value = _state.value.copy(hasCompletedOnboarding = completed)
    }

    override suspend fun setActiveProfileId(profileId: String) {
        _state.value = _state.value.copy(activeProfileId = profileId)
    }

    override suspend fun setActiveSourceId(sourceId: String) {
        _state.value = _state.value.copy(activeSourceId = sourceId)
    }
}
