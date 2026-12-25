# ComfyUI-Workflow-Templates für die App

Die App sendet pro Fähigkeit ein **ComfyUI-API-Workflow** (JSON) an `/prompt`.
Platzhalter werden vor dem Senden ersetzt:

| Platzhalter | Inhalt |
|---|---|
| `{{PROMPT}}` | Szenen-Prompt (+ Stil-Hinweis) |
| `{{NEGATIVE}}` | Negativ-Prompt |
| `{{WIDTH}}` / `{{HEIGHT}}` | Ausgabeauflösung |
| `{{DURATION}}` | Ziel-Dauer in Sekunden |
| `{{FPS}}` | Bildrate |
| `{{SEED}}` | Zufalls-Seed |
| `{{INPUT_IMAGE}}` | Dateiname eines zuvor hochgeladenen Bildes (input/) |
| `{{INPUT_VIDEO}}` / `{{INPUT_AUDIO}}` | Hochgeladene Mediendateien |
| `{{TEXT}}` | TTS-Text |
| `{{VOICE}}` / `{{EMOTION}}` / `{{LANGUAGE}}` / `{{CHARACTER}}` | TTS-Parameter |
| `{{SYSTEM_PROMPT}}` / `{{USER_PROMPT}}` / `{{MAX_TOKENS}}` | LLM-Parameter |

## So erstellst du ein Template

1. In ComfyUI den gewünschten Workflow bauen (z. B. Wan2.2 Text-to-Video)
2. **Export → Export API** (nicht UI-Format!) → JSON kopieren
3. In der App: Provider → Bearbeiten → Workflow-Templates → JSON einfügen

## Beispiel: VIDEO_T2V (Platzhalter-Struktur)

```json
{
  "3": {
    "class_type": "KSampler",
    "inputs": {
      "seed": {{SEED}},
      "steps": 20,
      "cfg": 5.0,
      "sampler_name": "uni_pc",
      "scheduler": "simple",
      "denoise": 1.0,
      "model": ["4", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "5": {
    "class_type": "EmptyHunyuanLatentVideo",
    "inputs": { "width": {{WIDTH}}, "height": {{HEIGHT}}, "length": 81 }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "inputs": { "text": "{{PROMPT}}", "clip": ["8", 1] }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "inputs": { "text": "{{NEGATIVE}}", "clip": ["8", 1] }
  },
  "8": { "class_type": "...", "inputs": {} },
  "9": { "class_type": "VAEDecode", "inputs": { "samples": ["3", 0], "vae": ["10", 0] } },
  "10": { "class_type": "VAELoader", "inputs": { "vae_name": "wan_2.1_vae.safetensors" } },
  "11": {
    "class_type": "SaveVideo",
    "inputs": { "video": ["9", 0], "filename_prefix": "ki_video", "format": "mp4", "codec": "h264" }
  }
}
```

> **Hinweis:** Die Knotennamen (`class_type`) hängen von deiner ComfyUI-Version
> und den installierten Custom Nodes ab. Obiges ist eine *Strukturvorlage* —
> ersetze die Knoten durch deinen echten Export. Wichtig: Der Workflow muss
> eine Video-/Audio-Datei in `output/` erzeugen; die App liest die Dateien
> aus der `/history`-Antwort aus.

## Server-Voraussetzungen

- ComfyUI läuft mit `--listen 0.0.0.0` (Netzwerkzugriff)
- Modelle in `models/` (siehe docs/MODELLE.md)
- Custom Nodes für TTS/LipSync/Audio nach Bedarf

## Fehlersuche

- **„Kein Workflow-Template konfiguriert"** → Template für die Fähigkeit fehlt
- **HTTP 400 bei /prompt** → Workflow-JSON ungültig oder Knoten fehlen auf dem Server
- **Timeout** → Modell lädt noch oder Queue ist voll; Timeout in der App ist 60 min/Job
