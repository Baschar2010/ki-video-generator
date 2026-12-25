package de.ki.videogenerator.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.ki.videogenerator.data.GenerationProject
import de.ki.videogenerator.data.ProjectStatus
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    projects: List<GenerationProject>,
    onBack: () -> Unit,
    onDelete: (String) -> Unit,
    onResume: (String) -> Unit,
) {
    var playing by remember { mutableStateOf<GenerationProject?>(null) }
    var deleting by remember { mutableStateOf<GenerationProject?>(null) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Meine Videos") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("← Start") }
                }
            )
        }
    ) { padding ->
        val finished = projects.filter { it.status == ProjectStatus.DONE && it.outputPath != null }
        if (finished.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
                Text("Noch keine fertigen Videos", style = MaterialTheme.typography.titleMedium)
                Text("Generierte Videos erscheinen hier.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(finished, key = { it.id }) { project ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(12.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(project.spec.prompt.take(70), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${project.spec.aspectRatio.label} · ${project.spec.targetDurationSec}s",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { playing = project }) {
                                Icon(Icons.Default.PlayArrow, "Abspielen")
                            }
                            IconButton(onClick = {
                                project.outputPath?.let { path ->
                                    val f = File(path)
                                    if (f.exists()) {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "video/mp4"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Video teilen"))
                                    }
                                }
                            }) { Icon(Icons.Default.Share, "Teilen") }
                            IconButton(onClick = { deleting = project }) { Icon(Icons.Default.Delete, "Löschen") }
                        }
                    }
                }
            }
        }
    }

    playing?.let { project ->
        VideoPlayerDialog(project, onDismiss = { playing = null })
    }
    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Video löschen?") },
            text = { Text("„${project.spec.prompt.take(50)}…“ wird unwiderruflich gelöscht.") },
            confirmButton = {
                TextButton(onClick = { onDelete(project.id); deleting = null }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Abbrechen") } },
        )
    }
}
