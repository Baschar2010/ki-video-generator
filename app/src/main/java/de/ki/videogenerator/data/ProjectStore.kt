package de.ki.videogenerator.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * File-based project store. Each project is one JSON file under filesDir/projects,
 * which keeps the implementation dependency-free and fully inspectable.
 */
class ProjectStore(
    private val context: Context,
    private val json: Json,
) {
    private val dir: File get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun videosDir(): File = File(context.filesDir, "videos").apply { mkdirs() }

    fun projectDir(id: String): File = File(dir, id).apply { mkdirs() }

    private fun fileFor(id: String) = File(dir, "$id.json")

    fun create(spec: ProjectSpec, referenceImagePaths: List<String> = emptyList()): GenerationProject {
        val id = UUID.randomUUID().toString().take(8)
        val project = GenerationProject(
            id = id,
            spec = spec,
            status = ProjectStatus.DRAFT,
            referenceImagePaths = referenceImagePaths,
        )
        save(project)
        return project
    }

    fun save(project: GenerationProject) {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        fileFor(updated.id).writeText(json.encodeToString(GenerationProject.serializer(), updated))
    }

    fun load(id: String): GenerationProject? {
        val f = fileFor(id)
        if (!f.exists()) return null
        return runCatching {
            json.decodeFromString(GenerationProject.serializer(), f.readText())
        }.getOrNull()
    }

    suspend fun all(): List<GenerationProject> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        dir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { runCatching { json.decodeFromString(GenerationProject.serializer(), it.readText()) }.getOrNull() }
            ?.sortedByDescending { it.updatedAt }
            ?: emptyList()
    }

    fun delete(id: String) {
        fileFor(id).delete()
        projectDir(id).deleteRecursively()
    }

    fun copyReferenceImage(sourceUriPath: String, projectId: String): String? {
        return try {
            val src = File(sourceUriPath)
            if (!src.exists()) return null
            val dest = File(projectDir(projectId), "ref_${System.currentTimeMillis()}_${src.name}")
            src.copyTo(dest, overwrite = true)
            dest.absolutePath
        } catch (e: Exception) {
            null
        }
    }
}
