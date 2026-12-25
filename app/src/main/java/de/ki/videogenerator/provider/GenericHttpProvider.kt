package de.ki.videogenerator.provider

import de.ki.videogenerator.data.JobHandle
import de.ki.videogenerator.data.JobUpdate
import de.ki.videogenerator.data.JobState
import de.ki.videogenerator.data.ProviderProfile
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File

/**
 * Minimal generic HTTP provider. Health check hits {baseUrl}/health or /.
 * Generative capabilities are only available if a concrete implementation is
 * added; this class exists so custom backends can be registered without
 * changing the app architecture.
 */
class GenericHttpProvider(
    private val json: Json,
    private val http: OkHttpClient,
    override val profile: ProviderProfile,
) : AIProvider {

    override suspend fun healthCheck(): ProviderHealth {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val req = okhttp3.Request.Builder().url("${profile.baseUrl.trimEnd('/')}/health").build()
                http.newCall(req).execute().use { resp ->
                    ProviderHealth(resp.isSuccessful, "HTTP ${resp.code}")
                }
            } catch (e: Exception) {
                try {
                    val req = okhttp3.Request.Builder().url(profile.baseUrl.trimEnd('/') + "/").build()
                    http.newCall(req).execute().use { resp ->
                        ProviderHealth(resp.isSuccessful, "HTTP ${resp.code}")
                    }
                } catch (e2: Exception) {
                    ProviderHealth(false, e2.message ?: "nicht erreichbar")
                }
            }
        }
    }

    private fun unsupported(cap: String): Nothing =
        throw UnsupportedOperationException("$cap wird von ${profile.name} nicht unterstützt")

    override suspend fun submitVideo(req: VideoJobRequest): JobHandle = unsupported("VIDEO_T2V")
    override suspend fun submitImage(req: ImageJobRequest): JobHandle = unsupported("IMAGE_T2I")
    override suspend fun submitTts(req: TtsJobRequest): JobHandle = unsupported("TTS")
    override suspend fun submitLipSync(req: LipSyncJobRequest): JobHandle = unsupported("LIP_SYNC")
    override suspend fun submitAudio(req: AudioJobRequest): JobHandle = unsupported("AUDIO")
    override suspend fun submitLlm(req: LlmJobRequest): JobHandle = unsupported("LLM")
    override suspend fun poll(handle: JobHandle): JobUpdate = JobUpdate(JobState.FAILED, error = "nicht unterstützt")
    override suspend fun download(url: String, dest: File): Nothing = unsupported("download")
    override suspend fun uploadFile(file: File, mime: String): String = unsupported("upload")
    override suspend fun cancel(handle: JobHandle) {}
}
