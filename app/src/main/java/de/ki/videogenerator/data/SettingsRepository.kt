package de.ki.videogenerator.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.ProviderProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists provider profiles and per-capability defaults in DataStore as JSON.
 */
class SettingsRepository(
    private val context: Context,
    private val json: Json,
) {
    private val store = context.dataStore

    private val keyProfiles = stringPreferencesKey("provider_profiles")
    private fun keyDefault(cap: Capability) = stringPreferencesKey("default_provider_${cap.name}")

    suspend fun providerProfiles(): List<ProviderProfile> {
        val raw = store.data.map { it[keyProfiles] }.first() ?: return emptyList()
        return runCatching { json.decodeFromString<List<ProviderProfile>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveProviderProfiles(profiles: List<ProviderProfile>) {
        store.edit { it[keyProfiles] = json.encodeToString(profiles) }
    }

    suspend fun upsertProfile(profile: ProviderProfile) {
        val list = providerProfiles().toMutableList()
        val idx = list.indexOfFirst { it.id == profile.id }
        if (idx >= 0) list[idx] = profile else list.add(profile)
        saveProviderProfiles(list)
    }

    suspend fun deleteProfile(id: String) {
        saveProviderProfiles(providerProfiles().filterNot { it.id == id })
    }

    suspend fun defaultProviderFor(cap: Capability): ProviderProfile? {
        val profiles = providerProfiles()
        val override = store.data.map { it[keyDefault(cap)] }.first()
        if (override != null) {
            profiles.firstOrNull { it.id == override && cap in it.enabledCapabilities }?.let { return it }
        }
        return profiles.firstOrNull { it.enabledCapabilities.contains(cap) }
    }

    suspend fun setDefaultProvider(cap: Capability, profileId: String?) {
        store.edit {
            if (profileId == null) it.remove(keyDefault(cap)) else it[keyDefault(cap)] = profileId
        }
    }

    suspend fun hasAnyProvider(): Boolean = providerProfiles().isNotEmpty()
}
