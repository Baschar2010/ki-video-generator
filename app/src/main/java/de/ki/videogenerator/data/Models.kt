package de.ki.videogenerator.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// ---------- User-facing enums ----------

@Serializable
enum class AspectRatio(val label: String, val w: Int, val h: Int) {
    LANDSCAPE_16_9("16:9 Querformat", 1280, 720),
    PORTRAIT_9_16("9:16 Hochformat", 720, 1280),
    SQUARE_1_1("1:1 Quadrat", 1024, 1024),
}

@Serializable
enum class VisualStyle(val label: String, val promptHint: String) {
    REALISTIC("Realistisch", "photorealistic, cinematic realism, natural lighting"),
    CINEMATIC("Cinematic", "cinematic film still, dramatic lighting, shallow depth of field, movie color grading"),
    THREE_D("High-End 3D", "high quality 3D animation render, octane render, detailed textures"),
    ANIME("Anime", "anime style, japanese animation, cel shaded, vibrant colors"),
    CARTOON("Cartoon", "cartoon style, flat colors, playful, illustrated"),
    CUSTOM("Eigener Stil (Referenzbilder)", "match the visual style of the provided reference images"),
}

@Serializable
enum class VideoQuality(val label: String) {
    SD("720p"),
    HD("1080p"),
    AUTO("Automatisch"),
}

// ---------- Provider layer ----------

@Serializable
enum class ProviderKind(val label: String) {
    COMFYUI("ComfyUI Server"),
    GENERIC_HTTP("Generischer HTTP-Provider"),
}

@Serializable
data class ProviderProfile(
    val id: String,
    val name: String,
    val kind: ProviderKind,
    val baseUrl: String,
    val apiKey: String = "",
    val enabledCapabilities: Set<Capability> = emptySet(),
    /** Optional per-capability ComfyUI workflow templates (JSON objects with {{PLACEHOLDER}} slots). */
    val workflowTemplates: Map<String, JsonObject> = emptyMap(),
    val notes: String = "",
)

@Serializable
enum class Capability(val label: String) {
    HEALTH("Verbindungstest"),
    VIDEO_T2V("Text zu Video"),
    VIDEO_I2V("Bild zu Video"),
    IMAGE_T2I("Text zu Bild"),
    TTS("Text zu Sprache"),
    LIP_SYNC("Lippensynchronisation"),
    MUSIC("Musik"),
    SFX("Soundeffekte"),
    LLM("Text/Story-Generierung"),
    UPLOAD("Bild-Upload"),
}

// ---------- Generation domain ----------

@Serializable
data class CharacterVoice(
    val name: String,
    val description: String = "",
    val voiceId: String = "",
)

@Serializable
data class ProjectSpec(
    val prompt: String,
    val targetDurationSec: Int = 30,
    /** Default: generate only with the device-local renderer and never call a provider. */
    val offlineMode: Boolean = true,
    val aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16_9,
    val style: VisualStyle = VisualStyle.CINEMATIC,
    val quality: VideoQuality = VideoQuality.AUTO,
    val language: String = "de",
    val characters: List<CharacterVoice> = emptyList(),
    val narratorEnabled: Boolean = false,
    val generateMusic: Boolean = true,
    val generateSfx: Boolean = true,
    val lipsyncEnabled: Boolean = true,
)

@Serializable
data class SceneSpec(
    val index: Int,
    val title: String = "",
    val visualPrompt: String,
    val durationSec: Double,
    val dialogue: List<DialogueLine> = emptyList(),
    val cameraNote: String = "",
)

@Serializable
data class DialogueLine(
    val speaker: String,
    val text: String,
    val emotion: String = "neutral",
)

@Serializable
data class StoryboardScript(
    val logline: String = "",
    val scenes: List<SceneSpec> = emptyList(),
    val musicPrompt: String = "",
    val sfxPrompts: List<String> = emptyList(),
)

// ---------- Job / status ----------

@Serializable
enum class JobState { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED }

@Serializable
data class JobHandle(val providerId: String, val remoteId: String)

@Serializable
data class JobUpdate(
    val state: JobState,
    val progress: Float = 0f,
    val message: String = "",
    val outputUrls: List<String> = emptyList(),
    val error: String? = null,
)

// ---------- Project persistence ----------

@Serializable
enum class PipelineStage(
    val label: String,
    val order: Int,
) {
    SCRIPT("Drehbuch & Szenenplan", 0),
    SCENE_GEN("Szenenvideos", 1),
    TTS("Synchronisation & Stimmen", 2),
    LIP_SYNC("Lippensynchronisation", 3),
    AUDIO("Musik & Soundeffekte", 4),
    ASSEMBLY("Videoschnitt", 5),
}

@Serializable
enum class StageStatus { PENDING, RUNNING, DONE, SKIPPED, FAILED }

@Serializable
data class StageState(
    val stage: PipelineStage,
    val status: StageStatus = StageStatus.PENDING,
    val progress: Float = 0f,
    val detail: String = "",
    val error: String? = null,
)

@Serializable
enum class ProjectStatus { DRAFT, RUNNING, PAUSED, DONE, FAILED, CANCELLED }

@Serializable
data class SceneState(
    val spec: SceneSpec,
    val videoPath: String? = null,
    val thumbnailPath: String? = null,
    val audioPath: String? = null,
    val lipsyncedPath: String? = null,
    val status: StageStatus = StageStatus.PENDING,
    val error: String? = null,
)

@Serializable
data class GenerationProject(
    val id: String,
    val spec: ProjectSpec,
    val status: ProjectStatus = ProjectStatus.DRAFT,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val script: StoryboardScript? = null,
    val scenes: List<SceneState> = emptyList(),
    val stages: Map<PipelineStage, StageState> = PipelineStage.entries.associateWith { StageState(it) },
    val musicPath: String? = null,
    val sfxPaths: List<String> = emptyList(),
    val outputPath: String? = null,
    val error: String? = null,
    /** Absolute paths of reference images copied into app storage. */
    val referenceImagePaths: List<String> = emptyList(),
)
