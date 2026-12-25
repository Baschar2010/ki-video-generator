package de.ki.videogenerator.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.ki.videogenerator.KIVideoApp
import de.ki.videogenerator.data.ProjectStatus
import de.ki.videogenerator.data.ProjectStore
import java.util.concurrent.TimeUnit

class GenerationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return Result.failure()
        val app = applicationContext as KIVideoApp
        val store = app.container.projects
        return try {
            app.container.orchestrator.run(projectId)
            val p = store.load(projectId)
            if (p?.status == ProjectStatus.CANCELLED) Result.success() else Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val KEY_PROJECT_ID = "project_id"

        fun enqueue(context: Context, projectId: String) {
            val data = Data.Builder().putString(KEY_PROJECT_ID, projectId).build()
            val request = OneTimeWorkRequestBuilder<GenerationWorker>()
                .setInputData(data)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun cancel(context: Context, projectId: String) {
            // mark project cancelled; orchestrator checks between stages/jobs
            val app = context.applicationContext as? KIVideoApp ?: return
            val p = app.container.projects.load(projectId) ?: return
            app.container.projects.save(p.copy(status = ProjectStatus.CANCELLED))
        }
    }
}
