package de.ki.videogenerator.pipeline

import android.content.Context
import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.GenerationProject
import de.ki.videogenerator.data.JobHandle
import de.ki.videogenerator.data.JobState
import de.ki.videogenerator.data.JobUpdate
import de.ki.videogenerator.data.PipelineStage
import de.ki.videogenerator.data.ProjectStatus
import de.ki.videogenerator.data.ProjectStore
import de.ki.videogenerator.data.ProviderProfile
import de.ki.videogenerator.data.SceneSpec
import de.ki.videogenerator.data.SceneState
import de.ki.videogenerator.data.StageState
import de.ki.videogenerator.data.StageStatus
import de.ki.videogenerator.data.StoryboardScript
import de.ki.videogenerator.data.DialogueLine
import de.ki.videogenerator.media.VideoAssembler
import de.ki.videogenerator.provider.AIProvider
import de.ki.videogenerator.provider.AudioJobRequest
import de.ki.videogenerator.provider.ImageJobRequest
import de.ki.videogenerator.provider.LipSyncJobRequest
import de.ki.videogenerator.provider.LlmJobRequest
import de.ki.videogenerator.provider.ProviderRegistry
import de.ki.videogenerator.provider.TtsJobRequest
import de.ki.videogenerator.provider.VideoJobRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.min

/**
 * Runs the generation pipeline for one project. Every stage is resumable:
 * completed artifacts on disk are reused, finished stages are skipped.
 */
class PipelineOrchestrator(
    private val context: Context,
    private val json: Json,
    private val projects: ProjectStore,
    private val providers: ProviderRegistry,
) {

    private fun stageDir(project: GenerationProject, stage: PipelineStage) =
        File(projects.projectDir(project.id), stage.name.lowercase()).apply { mkdirs() }

    // ---------------- entry point ----------------

    suspend fun run(projectId: String): GenerationProject {
        var project = projects.load(projectId)
            ?: throw IllegalArgumentException("Projekt $projectId nicht gefunden")
        project = project.copy(status = ProjectStatus.RUNNING, error = null)
        projects.save(project)

        return try {
            for (stage in PipelineStage.entries.sortedBy { it.order }) {
                project = projects.load(projectId) ?: project
                if (project.stages[stage]?.status == StageStatus.DONE) continue
                if (project.status == ProjectStatus.CANCELLED) break
                runStage(project, stage)
                project = projects.load(projectId) ?: project
            }
            project = projects.load(projectId) ?: project
            if (project.status == ProjectStatus.RUNNING) {
                project = project.copy(status = ProjectStatus.DONE)
                projects.save(project)
            }
            project
        } catch (e: Exception) {
            val current = projects.load(projectId) ?: project
            projects.save(
                current.copy(
                    status = if (e is PipelineCancelled) ProjectStatus.CANCELLED else ProjectStatus.FAILED,
                    error = e.message ?: e.javaClass.simpleName,
                )
            )
            projects.load(projectId) ?: current
        }
    }

    class PipelineCancelled : Exception("Abgebrochen")

    private suspend fun ensureRunning(projectId: String) {
        val p = projects.load(projectId)
        if (p?.status == ProjectStatus.CANCELLED) throw PipelineCancelled()
    }

    private fun setStage(projectId: String, stage: PipelineStage, status: StageStatus, progress: Float = 0f, detail: String = "", error: String? = null) {
        val p = projects.load(projectId) ?: return
        val stages = p.stages.toMutableMap()
        stages[stage] = StageState(stage, status, progress, detail, error)
        projects.save(p.copy(stages = stages))
    }

    // ---------------- stages ----------------

    private suspend fun runStage(project: GenerationProject, stage: PipelineStage) {
        when (stage) {
            PipelineStage.SCRIPT -> stageScript(project)
            PipelineStage.SCENE_GEN -> stageSceneGen(project)
            PipelineStage.TTS -> stageTts(project)
            PipelineStage.LIP_SYNC -> stageLipSync(project)
            PipelineStage.AUDIO -> stageAudio(project)
            PipelineStage.ASSEMBLY -> stageAssembly(project)
        }
    }

    // ----- SCRIPT -----

    private suspend fun stageScript(project: GenerationProject) {
        val id = project.id
        setStage(id, PipelineStage.SCRIPT, StageStatus.RUNNING, detail = "Erstelle Szenenplan lokal…")
        val finalScript = heuristicScript(project)
        val p = projects.load(id) ?: return
        projects.save(p.copy(script = finalScript))
        // materialize scenes
        val sceneStates = finalScript.scenes.map { SceneState(spec = it) }
        projects.save(projects.load(id)!!.copy(scenes = sceneStates))
        setStage(
            id, PipelineStage.SCRIPT, StageStatus.DONE,
            detail = "Szenenplan lokal aus deinem Prompt erstellt",
        )
    }

    private suspend fun generateScriptWithLlm(project: GenerationProject, llm: AIProvider): StoryboardScript? {
        val spec = project.spec
        val charDesc = spec.characters.joinToString("; ") { "${it.name}: ${it.description}" }
        val system = """Du bist ein Drehbuchautor für KI-generierte Videos.
Antworte AUSSCHLIESSLICH mit einem JSON-Objekt (kein Markdown, kein Text davor/danach):
{"logline":"...","scenes":[{"visualPrompt":"...","durationSec":5,"dialogue":[{"speaker":"...","text":"...","emotion":"neutral"}],"cameraNote":"..."}],"musicPrompt":"...","sfxPrompts":["..."]}
Regeln: durationSec zwischen 3 und 15. Summiere durationSec aller Szenen so nah wie möglich an ${spec.targetDurationSec}. Zerlege die Handlung in ${maxOf(1, spec.targetDurationSec / 6)} bis ${maxOf(2, spec.targetDurationSec / 4)} Szenen. Sprache der Dialoge: ${spec.language}. Figuren: $charDesc"""
        val user = spec.prompt
        return try {
            val handle = llm.submitLlm(LlmJobRequest(system, user, maxTokens = 8192))
            val update = awaitJob(llm, handle, timeoutMs = 10 * 60_000)
            if (update.state != JobState.SUCCEEDED) return null
            val url = update.outputUrls.firstOrNull() ?: return null
            val tmp = File(context.cacheDir, "llm_out_${System.currentTimeMillis()}.txt")
            llm.download(url, tmp)
            val text = tmp.readText()
            extractJson(text)?.let { json.parseToJsonElement(it).jsonObject }?.let { root ->
                parseStoryboard(root)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    private fun parseStoryboard(root: kotlinx.serialization.json.JsonObject): StoryboardScript? {
        return try {
            val scenes = root["scenes"]?.jsonArray?.mapIndexedNotNull { i, el ->
                val o = el.jsonObject
                val visual = o["visualPrompt"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                val dur = o["durationSec"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 5.0
                val dialogue = o["dialogue"]?.jsonArray?.mapNotNull { d ->
                    val dd = d.jsonObject
                    val sp = dd["speaker"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val tx = dd["text"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    DialogueLine(sp, tx, dd["emotion"]?.jsonPrimitive?.content ?: "neutral")
                } ?: emptyList()
                SceneSpec(i, o["title"]?.jsonPrimitive?.content ?: "", visual, dur, dialogue, o["cameraNote"]?.jsonPrimitive?.content ?: "")
            } ?: return null
            StoryboardScript(
                logline = root["logline"]?.jsonPrimitive?.content ?: "",
                scenes = scenes,
                musicPrompt = root["musicPrompt"]?.jsonPrimitive?.content ?: "",
                sfxPrompts = root["sfxPrompts"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
            )
        } catch (e: Exception) { null }
    }

    /** Fallback: split the raw prompt into sentences and distribute duration evenly. */
    private fun heuristicScript(project: GenerationProject): StoryboardScript {
        val spec = project.spec
        val sentences = spec.prompt
            .replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?…])\\s+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(spec.prompt) }

        // target ~6s per scene, at least 1 scene, cap scene count to keep runtime sane
        val maxScenes = maxOf(1, min(24, spec.targetDurationSec / 5))
        val chunks = sentences.chunked(maxOf(1, (sentences.size + maxScenes - 1) / maxScenes))
        val n = chunks.size
        val baseDur = spec.targetDurationSec.toDouble() / n

        val scenes = mutableListOf(
            SceneSpec(
                index = 0,
                visualPrompt = chunks.first().joinToString(" ") + ", " + spec.style.promptHint,
                durationSec = baseDur.coerceIn(3.0, 15.0),
                dialogue = if (spec.narratorEnabled) {
                    listOf(DialogueLine("Erzähler", spec.prompt.take(220), "erzählend"))
                } else emptyList(),
            )
        )
        scenes += chunks.drop(1).mapIndexed { i, chunk ->
            SceneSpec(
                index = i + 1,
                visualPrompt = chunk.joinToString(" ") + ", " + spec.style.promptHint,
                durationSec = baseDur.coerceIn(3.0, 15.0),
            )
        }
        // rescale so durations sum close to target
        val sum = scenes.sumOf { it.durationSec }
        val scale = if (sum > 0) spec.targetDurationSec / sum else 1.0
        val scaled = scenes.map { it.copy(durationSec = (it.durationSec * scale).coerceIn(3.0, 60.0)) }

        return StoryboardScript(
            logline = spec.prompt.take(140),
            scenes = scaled,
            musicPrompt = "cinematic background music, ${spec.style.label.lowercase()}, instrumental",
            sfxPrompts = emptyList(),
        )
    }

    // ----- SCENE_GEN -----

    private suspend fun stageSceneGen(project: GenerationProject) {
        if (!project.spec.offlineMode) {
            stageSceneGenProvider(project)
            return
        }
        val id = project.id
        setStage(id, PipelineStage.SCENE_GEN, StageStatus.RUNNING, detail = "Rendere Szenen lokal auf dem Gerät…")
        val spec = project.spec
        val dir = stageDir(project, PipelineStage.SCENE_GEN)
        val renderer: de.ki.videogenerator.media.LocalSceneRenderer =
            de.ki.videogenerator.media.OfflineSceneRenderer(context)
        val scenes = project.scenes
        scenes.forEachIndexed { si, scene ->
            ensureRunning(id)
            val outFile = File(dir, "scene_${scene.spec.index}.mp4")
            if (outFile.exists() && outFile.length() > 10_000) {
                updateScene(id, si) { it.copy(videoPath = outFile.absolutePath, status = StageStatus.DONE) }
                return@forEachIndexed
            }

            setStage(id, PipelineStage.SCENE_GEN, StageStatus.RUNNING,
                progress = si.toFloat() / scenes.size,
                detail = "Rendere Szene ${si + 1}/${scenes.size}: ${scene.spec.title.ifBlank { "Szene ${si + 1}" }}")

            try {
                renderer.render(
                    scene = scene.spec,
                    sceneNumber = scene.spec.index + 1,
                    style = spec.style,
                    width = spec.aspectRatio.w,
                    height = spec.aspectRatio.h,
                    output = outFile,
                    workDir = dir,
                )
                updateScene(id, si) { it.copy(videoPath = outFile.absolutePath, status = StageStatus.DONE) }
            } catch (e: Exception) {
                updateScene(id, si) { it.copy(status = StageStatus.FAILED, error = e.message) }
                throw e
            }
        }
        setStage(id, PipelineStage.SCENE_GEN, StageStatus.DONE, progress = 1f,
            detail = "${scenes.size} animierte Offline-Storyboard-Szenen erstellt")
    }

    /** Preserved provider-based implementation for future explicit server mode. */
    private suspend fun stageSceneGenProvider(project: GenerationProject) {
        val id = project.id
        setStage(id, PipelineStage.SCENE_GEN, StageStatus.RUNNING, detail = "Suche Video-Provider…")
        val provider = providers.providerFor(Capability.VIDEO_T2V)
            ?: providers.providerFor(Capability.VIDEO_I2V)
        if (provider == null) {
            setStage(id, PipelineStage.SCENE_GEN, StageStatus.FAILED, error = "Kein Provider mit Video-Fähigkeit konfiguriert")
            throw IllegalStateException("Kein Video-Provider")
        }
        val spec = project.spec
        val dir = stageDir(project, PipelineStage.SCENE_GEN)
        val useI2v = project.referenceImagePaths.isNotEmpty() &&
            provider.profile.enabledCapabilities.contains(Capability.VIDEO_I2V)
        var uploadedRef: String? = null
        if (useI2v) {
            val refFile = File(project.referenceImagePaths.first())
            if (refFile.exists()) {
                uploadedRef = provider.uploadFile(refFile, "image/jpeg")
            }
        }
        project.scenes.forEachIndexed { si, scene ->
            ensureRunning(id)
            val outFile = File(dir, "scene_${scene.spec.index}.mp4")
            if (outFile.exists() && outFile.length() > 10_000) {
                updateScene(id, si) { it.copy(videoPath = outFile.absolutePath, status = StageStatus.DONE) }
                return@forEachIndexed
            }
            val handle = provider.submitVideo(
                VideoJobRequest(
                    prompt = scene.spec.visualPrompt + ", " + spec.style.promptHint,
                    width = spec.aspectRatio.w,
                    height = spec.aspectRatio.h,
                    durationSec = scene.spec.durationSec.coerceAtMost(10.0),
                    fps = 24,
                    referenceImageName = if (useI2v) uploadedRef else null,
                )
            )
            val update = awaitJob(provider, handle, timeoutMs = 60 * 60_000)
            if (update.state != JobState.SUCCEEDED) throw RuntimeException(update.error ?: "Video-Job fehlgeschlagen")
            val url = update.outputUrls.firstOrNull() ?: throw RuntimeException("Keine Video-Datei zurückgegeben")
            provider.download(url, outFile)
            updateScene(id, si) { it.copy(videoPath = outFile.absolutePath, status = StageStatus.DONE) }
        }
        setStage(id, PipelineStage.SCENE_GEN, StageStatus.DONE, progress = 1f,
            detail = "${project.scenes.size} Szenen via ${provider.profile.name}")
    }

    // ----- TTS -----

    private suspend fun stageTts(project: GenerationProject) {
        if (project.spec.offlineMode) {
            setStage(project.id, PipelineStage.TTS, StageStatus.SKIPPED,
                detail = "Offline-Modus: keine Sprachsynthese; keine externen Dienste werden aufgerufen")
            return
        }
        val id = project.id
        val provider = providers.providerFor(Capability.TTS)
        val lines = project.scenes.flatMapIndexed { si, s ->
            s.spec.dialogue.mapIndexed { li, d -> Triple(si, li, d) }
        }
        if (provider == null || lines.isEmpty()) {
            setStage(id, PipelineStage.TTS, StageStatus.SKIPPED,
                detail = if (provider == null) "Kein TTS-Provider konfiguriert" else "Keine Dialoge im Skript")
            return
        }
        val dir = stageDir(project, PipelineStage.TTS)
        var done = 0
        for ((si, li, line) in lines) {
            ensureRunning(id)
            val out = File(dir, "scene_${si}_line_${li}.wav")
            if (!out.exists() || out.length() < 100) {
                val handle = provider.submitTts(TtsJobRequest(
                    text = line.text,
                    voiceId = project.spec.characters.firstOrNull { it.name.equals(line.speaker, true) }?.voiceId ?: "",
                    emotion = line.emotion,
                    language = project.spec.language,
                    characterName = line.speaker,
                ))
                val update = awaitJob(provider, handle, timeoutMs = 10 * 60_000)
                if (update.state != JobState.SUCCEEDED) throw RuntimeException("TTS fehlgeschlagen: ${update.error}")
                val url = update.outputUrls.firstOrNull() ?: throw RuntimeException("TTS ohne Audio-Ausgabe")
                provider.download(url, out)
            }
            done++
            setStage(id, PipelineStage.TTS, StageStatus.RUNNING,
                progress = done.toFloat() / lines.size, detail = "Dialogzeile $done/${lines.size}")
        }
        project.scenes.forEachIndexed { si, _ ->
            val files = lines.filter { it.first == si }.map { File(dir, "scene_${it.first}_line_${it.second}.wav") }
            if (files.isNotEmpty() && files.all { it.exists() }) {
                val mixed = File(dir, "scene_${si}_dialogue.wav")
                if (!mixed.exists() || mixed.length() < 100) WavConcatenator.concat(files, mixed)
                updateScene(id, si) { it.copy(audioPath = mixed.absolutePath) }
            }
        }
        setStage(id, PipelineStage.TTS, StageStatus.DONE, progress = 1f,
            detail = "${lines.size} Dialogzeilen via ${provider.profile.name}")
    }

    // ----- LIP_SYNC -----

    private suspend fun stageLipSync(project: GenerationProject) {
        if (project.spec.offlineMode) {
            setStage(project.id, PipelineStage.LIP_SYNC, StageStatus.SKIPPED,
                detail = "Offline-Storyboard ohne Sprachspur: Lippensynchronisation nicht verfügbar")
            return
        }
        val id = project.id
        val provider = providers.providerFor(Capability.LIP_SYNC)
        val candidates = project.scenes.filter { it.audioPath != null && it.videoPath != null }
        if (provider == null || !project.spec.lipsyncEnabled || candidates.isEmpty()) {
            setStage(id, PipelineStage.LIP_SYNC, StageStatus.SKIPPED,
                detail = when {
                    !project.spec.lipsyncEnabled -> "Lippensync in den Einstellungen deaktiviert"
                    provider == null -> "Kein LipSync-Provider konfiguriert"
                    else -> "Keine Szenen mit Dialog"
                })
            return
        }
        setStage(id, PipelineStage.LIP_SYNC, StageStatus.RUNNING, detail = "Lippensynchronisiere…")
        val dir = stageDir(project, PipelineStage.LIP_SYNC)
        project.scenes.forEachIndexed { si, scene ->
            val audio = scene.audioPath ?: return@forEachIndexed
            val video = scene.videoPath ?: return@forEachIndexed
            ensureRunning(id)
            val out = File(dir, "scene_${scene.spec.index}_sync.mp4")
            if (!out.exists() || out.length() < 10_000) {
                val handle = provider.submitLipSync(LipSyncJobRequest(File(video), File(audio)))
                val update = awaitJob(provider, handle, timeoutMs = 30 * 60_000)
                if (update.state != JobState.SUCCEEDED) throw RuntimeException("LipSync fehlgeschlagen: ${update.error}")
                val url = update.outputUrls.firstOrNull() ?: throw RuntimeException("LipSync ohne Ausgabe")
                provider.download(url, out)
            }
            updateScene(id, si) { it.copy(lipsyncedPath = out.absolutePath) }
        }
        setStage(id, PipelineStage.LIP_SYNC, StageStatus.DONE, progress = 1f,
            detail = "${candidates.size} Szenen synchronisiert (${provider.profile.name})")
    }

    // ----- AUDIO -----

    private suspend fun stageAudio(project: GenerationProject) {
        if (project.spec.offlineMode) {
            setStage(project.id, PipelineStage.AUDIO, StageStatus.SKIPPED,
                detail = "Offline-Modus: keine Musik oder Effekte; keine externen Dienste werden aufgerufen")
            return
        }
        val id = project.id
        if (!project.spec.generateMusic && !project.spec.generateSfx) {
            setStage(id, PipelineStage.AUDIO, StageStatus.SKIPPED, detail = "Musik/SFX deaktiviert")
            return
        }
        val provider = providers.providerFor(Capability.MUSIC) ?: providers.providerFor(Capability.SFX)
        if (provider == null) {
            setStage(id, PipelineStage.AUDIO, StageStatus.SKIPPED, detail = "Kein Audio-Provider konfiguriert")
            return
        }
        val dir = stageDir(project, PipelineStage.AUDIO)
        val musicPrompt = project.script?.musicPrompt?.ifBlank { null }
            ?: "cinematic instrumental, ${project.spec.style.label.lowercase()}"
        val musicFile = File(dir, "music.wav")
        if (project.spec.generateMusic && (!musicFile.exists() || musicFile.length() < 100)) {
            val cap = if (provider.profile.enabledCapabilities.contains(Capability.MUSIC)) Capability.MUSIC else Capability.SFX
            val handle = provider.submitAudio(AudioJobRequest(musicPrompt, cap,
                durationSec = project.spec.targetDurationSec.toDouble().coerceAtMost(120.0)))
            val update = awaitJob(provider, handle, timeoutMs = 20 * 60_000)
            if (update.state == JobState.SUCCEEDED) {
                update.outputUrls.firstOrNull()?.let { provider.download(it, musicFile) }
            }
        }
        if (musicFile.exists() && musicFile.length() > 100) {
            projects.save(projects.load(id)!!.copy(musicPath = musicFile.absolutePath))
        }
        val sfxPrompts = project.script?.sfxPrompts?.filter { it.isNotBlank() } ?: emptyList()
        val sfxFiles = mutableListOf<String>()
        if (project.spec.generateSfx && sfxPrompts.isNotEmpty()) {
            sfxPrompts.forEachIndexed { i, prompt ->
                ensureRunning(id)
                val sfxFile = File(dir, "sfx_$i.wav")
                if (!sfxFile.exists() || sfxFile.length() < 100) {
                    val cap = if (provider.profile.enabledCapabilities.contains(Capability.SFX)) Capability.SFX else Capability.MUSIC
                    val handle = provider.submitAudio(AudioJobRequest(prompt, cap, durationSec = 10.0))
                    val update = awaitJob(provider, handle, timeoutMs = 10 * 60_000)
                    if (update.state == JobState.SUCCEEDED) {
                        update.outputUrls.firstOrNull()?.let { provider.download(it, sfxFile) }
                    }
                }
                if (sfxFile.exists() && sfxFile.length() > 100) sfxFiles.add(sfxFile.absolutePath)
            }
            projects.save(projects.load(id)!!.copy(sfxPaths = sfxFiles))
        }
        setStage(id, PipelineStage.AUDIO, StageStatus.DONE, progress = 1f,
            detail = "Audio via ${provider.profile.name} (${sfxFiles.size} SFX)")
    }

    // ----- ASSEMBLY -----

    private suspend fun stageAssembly(project: GenerationProject) {
        val id = project.id
        setStage(id, PipelineStage.ASSEMBLY, StageStatus.RUNNING, detail = "Schneide Video…")

        val outDir = projects.videosDir()
        val outFile = File(outDir, "video_${project.id}.mp4")
        val assembler = VideoAssembler(context)

        val clips = project.scenes.mapNotNull { scene ->
            val path = scene.lipsyncedPath ?: scene.videoPath
            path?.let { File(it) }?.takeIf { it.exists() }
        }
        if (clips.isEmpty()) throw IllegalStateException("Keine Szenenclips zum Zusammenschneiden")

        // Audio plan per clip: dialogue track wins, else music for first clip only is wrong —
        // attach the same music file to every clip position via the muxer.
        val audioTracks = project.scenes.map { scene ->
            scene.audioPath?.let { File(it).takeIf { f -> f.exists() } }
        }
        val music = project.musicPath?.let { File(it).takeIf { f -> f.exists() } }
        val sfx = project.sfxPaths.mapNotNull { File(it).takeIf { f -> f.exists() } }

        assembler.assemble(
            clips = clips,
            audioTracks = audioTracks,
            musicTrack = music,
            sfxTracks = sfx,
            output = outFile,
            onProgress = { p ->
                setStage(id, PipelineStage.ASSEMBLY, StageStatus.RUNNING, progress = p, detail = "Render ${"%.0f".format(p * 100)}%")
            },
        )

        projects.save(projects.load(id)!!.copy(outputPath = outFile.absolutePath))
        setStage(id, PipelineStage.ASSEMBLY, StageStatus.DONE, progress = 1f,
            detail = "Fertig: ${outFile.name}")
    }

    // ---------------- helpers ----------------

    private suspend fun awaitJob(provider: AIProvider, handle: JobHandle, timeoutMs: Long): JobUpdate {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val update = provider.poll(handle)
            when (update.state) {
                JobState.SUCCEEDED, JobState.FAILED, JobState.CANCELLED -> return update
                else -> delay(4000)
            }
        }
        return JobUpdate(JobState.FAILED, error = "Timeout nach ${timeoutMs / 60000} Minuten")
    }

    private fun updateScene(projectId: String, index: Int, transform: (SceneState) -> SceneState) {
        val p = projects.load(projectId) ?: return
        val scenes = p.scenes.toMutableList()
        if (index in scenes.indices) {
            scenes[index] = transform(scenes[index])
            projects.save(p.copy(scenes = scenes))
        }
    }
}
