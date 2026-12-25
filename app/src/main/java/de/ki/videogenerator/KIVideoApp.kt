package de.ki.videogenerator

import android.app.Application
import de.ki.videogenerator.data.ProjectStore
import de.ki.videogenerator.data.SettingsRepository
import de.ki.videogenerator.pipeline.PipelineOrchestrator
import de.ki.videogenerator.provider.ProviderRegistry
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class KIVideoApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(val app: Application) {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    val settings = SettingsRepository(app, json)
    val projects = ProjectStore(app, json)
    val providers = ProviderRegistry(app, json, http, settings)
    val orchestrator = PipelineOrchestrator(app, json, projects, providers)
}
