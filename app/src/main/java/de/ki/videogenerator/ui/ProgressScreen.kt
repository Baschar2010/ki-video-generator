package de.ki.videogenerator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ki.videogenerator.data.GenerationProject
import de.ki.videogenerator.data.PipelineStage
import de.ki.videogenerator.data.ProjectStatus
import de.ki.videogenerator.data.StageStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    project: GenerationProject?,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onOpenResult: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Generierung") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Zurück") }
                }
            )
        }
    ) { padding ->
        if (project == null) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
                Text("Projekt nicht gefunden")
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(project.spec.prompt.take(100), style = MaterialTheme.typography.titleMedium)
            Text(
                when (project.status) {
                    ProjectStatus.RUNNING -> "Läuft…"
                    ProjectStatus.DONE -> "Abgeschlossen"
                    ProjectStatus.FAILED -> "Fehlgeschlagen"
                    ProjectStatus.CANCELLED -> "Abgebrochen"
                    else -> statusLabel(project.status)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = when (project.status) {
                    ProjectStatus.DONE -> MaterialTheme.colorScheme.primary
                    ProjectStatus.FAILED, ProjectStatus.CANCELLED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            project.error?.let {
                Card(Modifier.fillMaxWidth()) {
                    Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                }
            }

            PipelineStage.entries.sortedBy { it.order }.forEach { stage ->
                val state = project.stages[stage]
                StageRow(stage, state?.status ?: StageStatus.PENDING, state?.progress ?: 0f, state?.detail ?: "", state?.error)
            }

            // current scene preview info
            val activeScene = project.scenes.firstOrNull { it.status == StageStatus.RUNNING }
                ?: project.scenes.firstOrNull { it.status == StageStatus.FAILED }
            activeScene?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Aktuelle Szene: ${s.spec.title.ifBlank { "Szene ${s.spec.index + 1}" }}", fontWeight = FontWeight.SemiBold)
                        Text(s.spec.visualPrompt.take(120), style = MaterialTheme.typography.bodySmall)
                        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when (project.status) {
                    ProjectStatus.RUNNING -> OutlinedButton(onClick = onCancel) { Text("Abbrechen") }
                    ProjectStatus.FAILED, ProjectStatus.CANCELLED, ProjectStatus.DRAFT ->
                        Button(onClick = onResume) { Text("Fortsetzen") }
                    ProjectStatus.DONE -> Button(onClick = onOpenResult) { Text("Video ansehen") }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun StageRow(stage: PipelineStage, status: StageStatus, progress: Float, detail: String, error: String?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stage.label, fontWeight = FontWeight.SemiBold)
                Text(
                    when (status) {
                        StageStatus.PENDING -> "Ausstehend"
                        StageStatus.RUNNING -> "Läuft"
                        StageStatus.DONE -> "Fertig"
                        StageStatus.SKIPPED -> "Übersprungen"
                        StageStatus.FAILED -> "Fehler"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (status) {
                        StageStatus.DONE -> MaterialTheme.colorScheme.primary
                        StageStatus.FAILED -> MaterialTheme.colorScheme.error
                        StageStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            if (status == StageStatus.RUNNING) {
                LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}
