package de.ki.videogenerator.provider

import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.JobHandle
import de.ki.videogenerator.data.JobUpdate
import de.ki.videogenerator.data.ProviderProfile
import de.ki.videogenerator.data.VisualStyle
import java.io.File

// ---------- Requests ----------

data class VideoJobRequest(
    val prompt: String,
    val negativePrompt: String = "",
    val width: Int = 1280,
    val height: Int = 720,
    val durationSec: Double = 5.0,
    val fps: Int = 24,
    val seed: Long? = null,
    val referenceImageName: String? = null,
    val styleHint: String = "",
)

data class ImageJobRequest(
    val prompt: String,
    val width: Int = 1024,
    val height: Int = 1024,
    val seed: Long? = null,
    val referenceImageName: String? = null,
)

data class TtsJobRequest(
    val text: String,
    val voiceId: String = "",
    val emotion: String = "neutral",
    val language: String = "de",
    val characterName: String = "",
)

data class LipSyncJobRequest(
    val videoFile: File,
    val audioFile: File,
    val videoFileName: String? = null,
    val audioFileName: String? = null,
)

data class AudioJobRequest(
    val prompt: String,
    val kind: Capability, // MUSIC or SFX
    val durationSec: Double = 30.0,
)

data class LlmJobRequest(
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int = 4096,
)

data class ProviderHealth(
    val reachable: Boolean,
    val detail: String = "",
)

// ---------- Provider interface ----------

/**
 * A remote AI backend. Implementations must only be invoked for capabilities
 * declared in [ProviderProfile.enabledCapabilities]; unsupported operations
 * throw [UnsupportedOperationException].
 */
interface AIProvider {
    val profile: ProviderProfile

    suspend fun healthCheck(): ProviderHealth

    suspend fun submitVideo(req: VideoJobRequest): JobHandle
    suspend fun submitImage(req: ImageJobRequest): JobHandle
    suspend fun submitTts(req: TtsJobRequest): JobHandle
    suspend fun submitLipSync(req: LipSyncJobRequest): JobHandle
    suspend fun submitAudio(req: AudioJobRequest): JobHandle
    suspend fun submitLlm(req: LlmJobRequest): JobHandle

    suspend fun poll(handle: JobHandle): JobUpdate
    suspend fun download(url: String, dest: File)
    suspend fun uploadFile(file: File, mime: String): String
    suspend fun cancel(handle: JobHandle)
}
