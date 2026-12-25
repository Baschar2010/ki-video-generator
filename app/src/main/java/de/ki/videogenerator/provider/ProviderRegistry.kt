package de.ki.videogenerator.provider

import android.content.Context
import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.ProviderKind
import de.ki.videogenerator.data.ProviderProfile
import de.ki.videogenerator.data.SettingsRepository
import de.ki.videogenerator.provider.comfyui.ComfyUiProvider
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Creates and caches AIProvider instances from stored profiles.
 */
class ProviderRegistry(
    private val context: Context,
    private val json: Json,
    private val http: OkHttpClient,
    private val settings: SettingsRepository,
) {
    private val cache = mutableMapOf<String, AIProvider>()

    suspend fun allProfiles(): List<ProviderProfile> = settings.providerProfiles()

    suspend fun providerFor(profileId: String): AIProvider? {
        val profile = settings.providerProfiles().firstOrNull { it.id == profileId } ?: return null
        return providerFor(profile)
    }

    suspend fun providerFor(capability: Capability): AIProvider? {
        val profile = settings.defaultProviderFor(capability) ?: return null
        return providerFor(profile)
    }

    private fun providerFor(profile: ProviderProfile): AIProvider {
        cache[profile.id]?.let { return it }
        val p = when (profile.kind) {
            ProviderKind.COMFYUI -> ComfyUiProvider(context, json, http, profile)
            ProviderKind.GENERIC_HTTP -> GenericHttpProvider(json, http, profile)
        }
        cache[profile.id] = p
        return p
    }

    fun invalidate(profileId: String) {
        cache.remove(profileId)
    }
}
