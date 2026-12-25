package de.ki.videogenerator.provider.comfyui

import android.content.Context
import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.JobHandle
import de.ki.videogenerator.data.JobState
import de.ki.videogenerator.data.JobUpdate
import de.ki.videogenerator.data.ProviderProfile
import de.ki.videogenerator.provider.AIProvider
import de.ki.videogenerator.provider.AudioJobRequest
import de.ki.videogenerator.provider.ImageJobRequest
import de.ki.videogenerator.provider.LipSyncJobRequest
import de.ki.videogenerator.provider.LlmJobRequest
import de.ki.videogenerator.provider.ProviderHealth
import de.ki.videogenerator.provider.TtsJobRequest
import de.ki.videogenerator.provider.VideoJobRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * ComfyUI backend via the Server API (/prompt, /history, /queue, /view,
 * /upload/image, /ws). Generative jobs are executed through per-capability
 * workflow templates stored in the provider profile; templates are regular
 * ComfyUI API-format graphs with {{PLACEHOLDER}} slots.
 */
class ComfyUiProvider(
    private val context: Context,
    private val json: Json,
    private val http: OkHttpClient,
    override val profile: ProviderProfile,
) : AIProvider {

    private val base: String get() = profile.baseUrl.trimEnd('/')
    private val wsBase: String get() = base.replaceFirst(Regex("^http"), "ws")
    private val clientId = UUID.randomUUID().toString()

    private val wsProgress = ConcurrentHashMap<String, Float>()
    private val wsErrors = ConcurrentHashMap<String, String>()
    private val wsDone = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var wsConnected = false

    // ---------------- connection ----------------

    private fun authed(url: String): Request.Builder = Request.Builder().url(url).apply {
        if (profile.apiKey.isNotBlank()) header("Authorization", "Bearer ${profile.apiKey}")
    }

    override suspend fun healthCheck(): ProviderHealth = withContext(Dispatchers.IO) {
        try {
            val req = authed("$base/system_stats").build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    ensureWebSocket()
                    ProviderHealth(true, "ComfyUI ${resp.header("Server") ?: ""}".trim())
                } else ProviderHealth(false, "HTTP ${resp.code}")
            }
        } catch (e: Exception) {
            ProviderHealth(false, e.message ?: "nicht erreichbar")
        }
    }

    private fun ensureWebSocket() {
        if (webSocket != null) return
        val req = Request.Builder().url("$wsBase/ws?clientId=$clientId").build()
        webSocket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { wsConnected = true }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { wsConnected = false }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                wsConnected = false
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                handleWsMessage(text)
            }
        })
    }

    private fun handleWsMessage(text: String) {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val type = root["type"]?.jsonPrimitive?.content ?: return
        val data = root["data"]?.jsonObject ?: return
        val promptId = data["prompt_id"]?.jsonPrimitive?.content
            ?: (data["prompt"]?.jsonObject?.get("prompt_id")?.jsonPrimitive?.content)
        when (type) {
            "progress" -> {
                val value = data["value"]?.jsonPrimitive?.content?.toFloatOrNull() ?: return
                val max = data["max"]?.jsonPrimitive?.content?.toFloatOrNull() ?: 1f
                if (promptId != null && max > 0) wsProgress[promptId] = (value / max).coerceIn(0f, 1f)
            }
            "executing", "executed" -> {
                if (promptId != null && data["node"]?.jsonPrimitive?.content == null) {
                    // node == null signals prompt finished executing
                    wsDone.add(promptId)
                }
            }
            "execution_success" -> {
                if (promptId != null) { wsDone.add(promptId); wsProgress[promptId] = 1f }
            }
            "execution_error", "execution_interrupted" -> {
                if (promptId != null) {
                    wsErrors[promptId] = data["exception_message"]?.jsonPrimitive?.content
                        ?: data["error"]?.jsonPrimitive?.content ?: "Ausführungsfehler"
                    wsDone.add(promptId)
                }
            }
        }
    }

    // ---------------- job submission ----------------

    private fun requireTemplate(cap: Capability): JsonObject {
        val tpl = profile.workflowTemplates[cap.name]
            ?: throw UnsupportedOperationException(
                "Kein Workflow-Template für ${cap.label} konfiguriert. " +
                    "Lege es im Provider-Profil unter 'workflowTemplates' ab."
            )
        return tpl
    }

    private fun render(template: JsonObject, vars: Map<String, String>): JsonObject {
        var text = template.toString()
        vars.forEach { (k, v) -> text = text.replace("{{$k}}", v) }
        // Remaining placeholders get safe defaults instead of breaking JSON.
        text = Regex("\\{\\{[A-Z_]+}}").replace(text) { "" }
        return json.parseToJsonElement(text).jsonObject
    }

    private suspend fun submit(cap: Capability, vars: Map<String, String>): JobHandle {
        val workflow = render(requireTemplate(cap), vars + mapOf(
            "SEED" to (vars["SEED"] ?: java.util.Random().nextInt(1_000_000).toString()),
        ))
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("prompt", workflow)
            put("client_id", kotlinx.serialization.json.JsonPrimitive(clientId))
        }
        val body = payload.toString().toRequestBody("application/json".toMediaType())

        return withContext(Dispatchers.IO) {
            val req = authed("$base/prompt").post(body).build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw RuntimeException("ComfyUI /prompt HTTP ${resp.code}: $text")
                }
                val parsed = json.parseToJsonElement(text).jsonObject
                val promptId = parsed["prompt_id"]?.jsonPrimitive?.content
                    ?: throw RuntimeException("ComfyUI lieferte keine prompt_id: $text")
                ensureWebSocket()
                JobHandle(profile.id, promptId)
            }
        }
    }

    override suspend fun submitVideo(req: VideoJobRequest): JobHandle = submit(
        Capability.VIDEO_T2V,
        mapOf(
            "PROMPT" to listOfNotNull(req.prompt, req.styleHint).filter { it.isNotBlank() }.joinToString(", "),
            "NEGATIVE" to req.negativePrompt,
            "WIDTH" to req.width.toString(),
            "HEIGHT" to req.height.toString(),
            "DURATION" to req.durationSec.toString(),
            "FPS" to req.fps.toString(),
            "SEED" to (req.seed?.toString() ?: ""),
            "INPUT_IMAGE" to (req.referenceImageName ?: ""),
        )
    )

    override suspend fun submitImage(req: ImageJobRequest): JobHandle = submit(
        Capability.IMAGE_T2I,
        mapOf(
            "PROMPT" to req.prompt,
            "WIDTH" to req.width.toString(),
            "HEIGHT" to req.height.toString(),
            "SEED" to (req.seed?.toString() ?: ""),
            "INPUT_IMAGE" to (req.referenceImageName ?: ""),
        )
    )

    override suspend fun submitTts(req: TtsJobRequest): JobHandle = submit(
        Capability.TTS,
        mapOf(
            "TEXT" to req.text,
            "VOICE" to req.voiceId,
            "EMOTION" to req.emotion,
            "LANGUAGE" to req.language,
            "CHARACTER" to req.characterName,
        )
    )

    override suspend fun submitLipSync(req: LipSyncJobRequest): JobHandle {
        val videoName = req.videoFileName ?: uploadFile(req.videoFile, "video/mp4")
        val audioName = req.audioFileName ?: uploadFile(req.audioFile, "audio/wav")
        return submit(
            Capability.LIP_SYNC,
            mapOf(
                "INPUT_VIDEO" to videoName,
                "INPUT_AUDIO" to audioName,
            )
        )
    }

    override suspend fun submitAudio(req: AudioJobRequest): JobHandle = submit(
        req.kind,
        mapOf(
            "PROMPT" to req.prompt,
            "DURATION" to req.durationSec.toString(),
        )
    )

    override suspend fun submitLlm(req: LlmJobRequest): JobHandle = submit(
        Capability.LLM,
        mapOf(
            "SYSTEM_PROMPT" to req.systemPrompt,
            "USER_PROMPT" to req.userPrompt,
            "MAX_TOKENS" to req.maxTokens.toString(),
        )
    )

    // ---------------- polling ----------------

    override suspend fun poll(handle: JobHandle): JobUpdate = withContext(Dispatchers.IO) {
        wsErrors.remove(handle.remoteId)?.let {
            return@withContext JobUpdate(JobState.FAILED, error = it)
        }

        // 1) history: finished jobs
        try {
            val req = authed("$base/history/${handle.remoteId}").build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val history = json.parseToJsonElement(body).jsonObject
                    val entry = history[handle.remoteId]?.jsonObject
                    if (entry != null) {
                        val status = entry["status"]?.jsonObject
                        val statusStr = status?.get("status_str")?.jsonPrimitive?.content
                        val messages = status?.get("messages")?.jsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
                        val errMsg = messages.firstNotNullOfOrNull { m ->
                            val parts = m.jsonArray
                            if (parts.size >= 2 && parts[0].jsonPrimitive.content == "execution_error") {
                                parts[1].jsonObject["exception_message"]?.jsonPrimitive?.content
                            } else null
                        }
                        if (statusStr == "error" || errMsg != null) {
                            return@withContext JobUpdate(JobState.FAILED, error = errMsg ?: "ComfyUI-Fehler")
                        }
                        val outputs = entry["outputs"]?.jsonObject ?: kotlinx.serialization.json.JsonObject(emptyMap())
                        val urls = mutableListOf<String>()
                        for ((_, nodeOut) in outputs) {
                            val nodeObj = nodeOut.jsonObject
                            for (key in listOf("videos", "gifs", "images", "audio")) {
                                nodeObj[key]?.jsonArray?.forEach { item ->
                                    val f = item.jsonObject
                                    val fileName = f["filename"]?.jsonPrimitive?.content ?: return@forEach
                                    val sub = f["subfolder"]?.jsonPrimitive?.content ?: ""
                                    val type = f["type"]?.jsonPrimitive?.content ?: "output"
                                    val url = "$base/view?filename=${java.net.URLEncoder.encode(fileName, "UTF-8")}" +
                                        "&subfolder=${java.net.URLEncoder.encode(sub, "UTF-8")}&type=$type"
                                    urls.add(url)
                                }
                            }
                        }
                        if (urls.isNotEmpty()) {
                            return@withContext JobUpdate(JobState.SUCCEEDED, progress = 1f, outputUrls = urls)
                        }
                        return@withContext JobUpdate(JobState.SUCCEEDED, progress = 1f)
                    }
                }
            }
        } catch (_: Exception) { /* fall through to queue check */ }

        // 2) queue: still pending or running
        val inRunning = isInQueue(handle.remoteId, running = true)
        val inPending = isInQueue(handle.remoteId, running = false)
        return@withContext when {
            inRunning -> JobUpdate(JobState.RUNNING, progress = wsProgress[handle.remoteId] ?: -1f)
            inPending -> JobUpdate(JobState.QUEUED)
            wsDone.contains(handle.remoteId) -> JobUpdate(JobState.SUCCEEDED, progress = 1f)
            else -> JobUpdate(JobState.RUNNING, progress = wsProgress[handle.remoteId] ?: -1f)
        }
    }

    private fun isInQueue(promptId: String, running: Boolean): Boolean {
        return try {
            val req = authed("$base/queue").build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val key = if (running) "queue_running" else "queue_pending"
                root[key]?.jsonArray?.any { item ->
                    item.jsonArray.firstOrNull()?.jsonPrimitive?.content == promptId
                } == true
            }
        } catch (e: Exception) { false }
    }

    // ---------------- transfer ----------------

    override suspend fun download(url: String, dest: File): Unit = withContext(Dispatchers.IO) {
        val absolute = if (url.startsWith("http")) url else "$base${if (url.startsWith("/")) url else "/$url"}"
        val req = authed(absolute).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw RuntimeException("Download HTTP ${resp.code}: $url")
            dest.parentFile?.mkdirs()
            resp.body?.byteStream()?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                ?: throw RuntimeException("Leerer Download: $url")
        }
    }

    override suspend fun uploadFile(file: File, mime: String): String = withContext(Dispatchers.IO) {
        val body = okhttp3.MultipartBody.Builder()
            .setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("image", file.name, file.readBytes().toRequestBody(mime.toMediaType()))
            .addFormDataPart("type", "input")
            .addFormDataPart("overwrite", "true")
            .build()
        val req = authed("$base/upload/image").post(body).build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw RuntimeException("Upload HTTP ${resp.code}: $text")
            json.parseToJsonElement(text).jsonObject["name"]?.jsonPrimitive?.content
                ?: throw RuntimeException("Upload ohne Dateiname: $text")
        }
    }

    override suspend fun cancel(handle: JobHandle) {
        withContext(Dispatchers.IO) {
            try {
                val body = """{"delete":["${handle.remoteId}"]}""".toRequestBody("application/json".toMediaType())
                val req = authed("$base/queue").post(body).build()
                http.newCall(req).execute().close()
            } catch (_: Exception) {}
        }
        wsDone.add(handle.remoteId)
    }
}
