package de.ki.videogenerator.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ki.videogenerator.KIVideoApp
import de.ki.videogenerator.data.AspectRatio
import de.ki.videogenerator.data.CharacterVoice
import de.ki.videogenerator.data.GenerationProject
import de.ki.videogenerator.data.ProjectSpec
import de.ki.videogenerator.data.ProjectStatus
import de.ki.videogenerator.data.ProviderProfile
import de.ki.videogenerator.data.VisualStyle
import de.ki.videogenerator.data.VideoQuality
import de.ki.videogenerator.worker.GenerationWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as KIVideoApp).container

    val projects: StateFlow<List<GenerationProject>> = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(container.projects.all())
            kotlinx.coroutines.delay(2000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val providers: StateFlow<List<ProviderProfile>> = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(container.providers.allProfiles())
            kotlinx.coroutines.delay(3000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshProjects() {
        viewModelScope.launch { container.projects.all() }
    }

    fun createProject(
        prompt: String,
        durationSec: Int,
        aspect: AspectRatio,
        style: VisualStyle,
        quality: VideoQuality,
        language: String,
        characters: List<CharacterVoice>,
        narrator: Boolean,
        music: Boolean,
        sfx: Boolean,
        lipsync: Boolean,
        referenceImagePaths: List<String>,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val spec = ProjectSpec(
                prompt = prompt,
                targetDurationSec = durationSec,
                aspectRatio = aspect,
                style = style,
                quality = quality,
                language = language,
                characters = characters,
                narratorEnabled = narrator,
                generateMusic = music,
                generateSfx = sfx,
                lipsyncEnabled = lipsync,
            )
            val project = container.projects.create(spec, referenceImagePaths)
            GenerationWorker.enqueue(getApplication(), project.id)
            onCreated(project.id)
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch { container.projects.delete(id) }
    }

    fun cancelProject(id: String) {
        GenerationWorker.cancel(getApplication(), id)
    }

    fun resumeProject(id: String) {
        viewModelScope.launch {
            val p = container.projects.load(id) ?: return@launch
            container.projects.save(p.copy(status = ProjectStatus.DRAFT))
            GenerationWorker.enqueue(getApplication(), id)
        }
    }

    fun loadProject(id: String): GenerationProject? = container.projects.load(id)

    fun projectFile(id: String): File? = container.projects.load(id)?.outputPath?.let { File(it) }

    // ---------------- provider management ----------------

    fun saveProvider(profile: ProviderProfile, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.settings.upsertProfile(profile)
            container.providers.invalidate(profile.id)
            onDone()
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch { container.settings.deleteProfile(id) }
    }

    suspend fun testProvider(profile: ProviderProfile): de.ki.videogenerator.provider.ProviderHealth {
        val p = container.providers.providerFor(profile.id) ?: return de.ki.videogenerator.provider.ProviderHealth(false, "Unbekannt")
        return p.healthCheck()
    }
}
