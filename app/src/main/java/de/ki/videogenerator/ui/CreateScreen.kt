package de.ki.videogenerator.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.ki.videogenerator.data.AspectRatio
import de.ki.videogenerator.data.CharacterVoice
import de.ki.videogenerator.data.VisualStyle
import de.ki.videogenerator.data.VideoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(
    onBack: () -> Unit,
    onCreateProject: (
        prompt: String, durationSec: Int, aspect: AspectRatio, style: VisualStyle,
        quality: VideoQuality, language: String, characters: List<CharacterVoice>,
        narrator: Boolean, music: Boolean, sfx: Boolean, lipsync: Boolean,
        refPaths: List<String>,
    ) -> Unit,
) {
    var prompt by remember { mutableStateOf("") }
    var durationSec by remember { mutableStateOf(30f) }
    var aspect by remember { mutableStateOf(AspectRatio.LANDSCAPE_16_9) }
    var style by remember { mutableStateOf(VisualStyle.CINEMATIC) }
    var quality by remember { mutableStateOf(VideoQuality.AUTO) }
    var language by remember { mutableStateOf("de") }
    var narrator by remember { mutableStateOf(false) }
    var music by remember { mutableStateOf(true) }
    var sfx by remember { mutableStateOf(true) }
    var lipsync by remember { mutableStateOf(true) }
    var characters by remember { mutableStateOf<List<CharacterVoice>>(emptyList()) }
    var refPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var showCharDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        val name = "ref_${System.currentTimeMillis()}_${uri.lastPathSegment ?: "img"}.jpg"
                        val dest = File(context.cacheDir, name)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            dest.outputStream().use { input.copyTo(it) }
                        }
                        dest.absolutePath
                    } catch (e: Exception) { null }
                }
            }
            refPaths = refPaths + copied
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video erstellen") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) { Text("←") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Prompt") },
                placeholder = { Text("Beschreibe dein Video: Figuren, Handlung, Stimmung…") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Kostenlos & offline: Erstellt ein animiertes Storyboard-Video (MP4) direkt auf diesem Gerät. Es enthält bewegte Szenenkarten mit deinem Text, aber keine KI-generierten Filmaufnahmen oder Stimmen. Es werden keine KI-Dienste oder Abos verwendet. Verwendet werden Prompt, Videolänge, Format und Stil; Referenzbilder, Figuren, Sprache, Qualität, Musik, Effekte und Lippensynchronisation werden im Offline-Modus nicht angewendet.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            // Duration
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Videolänge: ${durationSec.toInt()} Sekunden (max. 600)")
                    Slider(
                        value = durationSec,
                        onValueChange = { durationSec = it },
                        valueRange = 5f..600f,
                    )
                }
            }

            // Aspect ratio
            Text("Format", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatio.entries.forEach { ar ->
                    FilterChip(
                        selected = aspect == ar,
                        onClick = { aspect = ar },
                        label = { Text(ar.label) },
                    )
                }
            }

            // Style
            Text("Visueller Stil", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VisualStyle.entries.forEach { s ->
                    FilterChip(
                        selected = style == s,
                        onClick = { style = s },
                        label = { Text(s.label) },
                    )
                }
            }

            // Quality
            Text("Qualität", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQuality.entries.forEach { q ->
                    FilterChip(
                        selected = quality == q,
                        onClick = { quality = q },
                        label = { Text(q.label) },
                    )
                }
            }

            // Language
            OutlinedTextField(
                value = language,
                onValueChange = { language = it },
                label = { Text("Sprache (z. B. de, en)") },
                modifier = Modifier.fillMaxWidth(),
            )

            // Reference images
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Referenzbilder (Stil) — in der Offline-Ausgabe noch nicht verwendet", style = MaterialTheme.typography.titleSmall)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { picker.launch("image/*") }) {
                            Icon(Icons.Default.AddPhotoAlternate, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Bilder wählen")
                        }
                        Text("${refPaths.size} ausgewählt", style = MaterialTheme.typography.bodySmall)
                    }
                    refPaths.forEachIndexed { i, p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(File(p).name.take(30), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = { refPaths = refPaths - p }) {
                                Icon(Icons.Default.Close, "Entfernen")
                            }
                        }
                    }
                }
            }

            // Characters
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Figuren & Stimmen — in der Offline-Ausgabe noch nicht verwendet", style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(onClick = { showCharDialog = true }) { Text("+ Figur") }
                    }
                    characters.forEach { c ->
                        Text("• ${c.name}${if (c.voiceId.isNotBlank()) " (${c.voiceId})" else ""}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (showCharDialog) {
                        CharacterDialog(
                            onAdd = { name, voice, desc ->
                                characters = characters + CharacterVoice(name, desc, voice)
                                showCharDialog = false
                            },
                            onDismiss = { showCharDialog = false },
                        )
                    }
                }
            }

            // Options
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OptionRow("Erzähler", narrator) { narrator = it }
                    OptionRow("Musik", music) { music = it }
                    OptionRow("Soundeffekte", sfx) { sfx = it }
                    OptionRow("Lippensynchronisation", lipsync) { lipsync = it }
                    Text(
                        "Die Offline-Ausgabe verwendet diese Optionen derzeit nicht.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = {
                    onCreateProject(
                        prompt.trim(), durationSec.toInt(), aspect, style, quality,
                        language.trim().ifBlank { "de" }, characters, narrator, music, sfx,
                        lipsync, refPaths,
                    )
                },
                enabled = prompt.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Video erstellen") }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OptionRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CharacterDialog(onAdd: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var voice by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Figur hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(voice, { voice = it }, label = { Text("Stimmen-ID (optional)") }, singleLine = true)
                OutlinedTextField(desc, { desc = it }, label = { Text("Beschreibung/Stimme") }, minLines = 2)
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(name.trim(), voice.trim(), desc.trim()) }, enabled = name.isNotBlank()) { Text("Hinzufügen") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
