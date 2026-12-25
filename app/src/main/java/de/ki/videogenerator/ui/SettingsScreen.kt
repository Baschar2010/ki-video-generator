package de.ki.videogenerator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.ki.videogenerator.data.Capability
import de.ki.videogenerator.data.ProviderKind
import de.ki.videogenerator.data.ProviderProfile
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    providers: List<ProviderProfile>,
    onBack: () -> Unit,
    onSave: (ProviderProfile) -> Unit,
    onDelete: (String) -> Unit,
    onTest: suspend (ProviderProfile) -> de.ki.videogenerator.provider.ProviderHealth,
) {
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Server & Provider") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Zurück") } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = null
                showEditor = true
            }) { Icon(Icons.Default.Add, "Provider hinzufügen") }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxWidth().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Verbinde KI-Backends (z. B. ComfyUI). Generierung läuft auf dem Server, " +
                        "die App zeigt pro Stufe, ob sie lokal oder remote arbeitet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(providers, key = { it.id }) { profile ->
                ProviderCard(
                    profile = profile,
                    onEdit = { editing = profile; showEditor = true },
                    onDelete = { onDelete(profile.id) },
                    onTest = onTest,
                )
            }
            if (providers.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            "Keine Provider konfiguriert. Füge einen ComfyUI-Server hinzu, " +
                                "z. B. http://192.168.1.10:8188",
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        ProviderEditorDialog(
            initial = editing,
            onDismiss = { showEditor = false },
            onSave = { p -> onSave(p); showEditor = false },
        )
    }
}

@Composable
private fun ProviderCard(
    profile: ProviderProfile,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTest: suspend (ProviderProfile) -> de.ki.videogenerator.provider.ProviderHealth,
) {
    val scope = rememberCoroutineScope()
    var testResult by remember { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${profile.kind.label} · ${profile.baseUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Löschen") }
            }
            Text(
                "Fähigkeiten: " + profile.enabledCapabilities.joinToString(", ") { it.label },
                style = MaterialTheme.typography.bodySmall,
            )
            testResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEdit) { Text("Bearbeiten") }
                TextButton(onClick = {
                    scope.launch {
                        testResult = "Teste…"
                        val h = onTest(profile)
                        testResult = if (h.reachable) "Verbunden (${h.detail})" else "Nicht erreichbar: ${h.detail}"
                    }
                }) { Text("Verbindung testen") }
            }
        }
    }
}

@Composable
private fun ProviderEditorDialog(
    initial: ProviderProfile?,
    onDismiss: () -> Unit,
    onSave: (ProviderProfile) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var kind by remember { mutableStateOf(initial?.kind ?: ProviderKind.COMFYUI) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "http://") }
    var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
    var caps by remember { mutableStateOf(initial?.enabledCapabilities ?: emptySet()) }
    var templates by remember { mutableStateOf(initial?.workflowTemplates ?: emptyMap()) }
    var showTemplates by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Provider hinzufügen" else "Provider bearbeiten") },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text("Server-URL") }, singleLine = true)
                OutlinedTextField(apiKey, { apiKey = it }, label = { Text("API-Key (optional)") }, singleLine = true)

                Text("Typ", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderKind.entries.forEach { k ->
                        androidx.compose.material3.FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.label) },
                        )
                    }
                }

                Text("Fähigkeiten (Server muss diese Modelle/Workflows bereitstellen)", style = MaterialTheme.typography.titleSmall)
                Capability.entries.filter { it != Capability.HEALTH }.forEach { cap ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = cap in caps, onCheckedChange = { on ->
                            caps = if (on) caps + cap else caps - cap
                        })
                        Text(cap.label)
                    }
                }

                if (kind == ProviderKind.COMFYUI) {
                    TextButton(onClick = { showTemplates = !showTemplates }) {
                        Text(if (showTemplates) "Workflow-Templates ausblenden" else "Workflow-Templates (${templates.size})")
                    }
                    if (showTemplates) {
                        Text(
                            "Pro Fähigkeit ein ComfyUI-API-Workflow (JSON) mit Platzhaltern " +
                                "{{PROMPT}}, {{WIDTH}}, {{HEIGHT}}, {{DURATION}}, {{INPUT_IMAGE}} etc. " +
                                "Siehe docs/COMFYUI-WORKFLOWS.md",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ProviderProfile(
                            id = initial?.id ?: UUID.randomUUID().toString().take(8),
                            name = name.ifBlank { "Provider" },
                            kind = kind,
                            baseUrl = baseUrl.trim(),
                            apiKey = apiKey.trim(),
                            enabledCapabilities = caps,
                            workflowTemplates = templates,
                        )
                    )
                },
                enabled = name.isNotBlank() && baseUrl.startsWith("http"),
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
