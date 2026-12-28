# Verwendete KI-Modelle & Lizenzen

Dieses Dokument listet die empfohlenen Open-Source-Modelle pro Pipeline-Stufe,
deren Lizenzbedingungen und Hardware-Anforderungen. Alle Modelle laufen auf dem
**eigenen Server**, nicht auf dem Android-Gerät.

**Aktueller Offline-Modus:** Die Standardpipeline verwendet keine dieser
KI-Modelle und keine Serververbindung. Sie rendert lokale Text-/Storyboard-Szenen
mit FFmpeg. Die Tabelle beschreibt nur die erhaltene, optionale
Provider-Architektur für eine zukünftige kostenlose eigene Servereinrichtung;
die Offline-Ausgabe führt diese Modelle nicht aus.

## 1. Text-zu-Video / Bild-zu-Video

| Modell | Typ | VRAM | Lizenz | Qualität |
|---|---|---|---|---|
| **Wan2.2 TI2V-5B** | T2V + I2V, 720p24 | ~16–24 GB | **Apache 2.0** ✅ | Sehr gut, ComfyUI-unterstützt |
| Wan2.2 A14B (MoE) | T2V/I2V, höhere Quali | ~80 GB | Apache 2.0 | Referenzqualität, Multi-GPU |
| LTX-Video 2B/13B | I2V/T2V, schnell | ~12–24 GB | Open Weights (LTX-Lizenz) | Schnell, gut für Iteration |
| HunyuanVideo | T2V/I2V | ~60 GB | Tencent Community License ⚠️ | Top-Qualität, kommerziell mit Bedingungen |

**Empfehlung:** Wan2.2 TI2V-5B — beste Balance aus Qualität, Lizenz (Apache 2.0,
kommerzielle Nutzung frei) und Hardware (eine RTX 4090/3090 reicht).

## 2. Text-zu-Sprache (TTS)

| Modell | Stimmen-Klon | Emotion | Sprachen | Lizenz |
|---|---|---|---|---|
| **Chatterbox** (Resemble) | ✅ | exaggeration_cfg | EN + mehr | **MIT** ✅ |
| F5-TTS | ✅ | indirekt | EN/zh + mehr | MIT ✅ |
| Kokoro-82M | ❌ (Stimmbibliothek) | — | 8+ Sprachen | Apache 2.0 ✅ |
| XTTS-v2 (Coqui) | ✅ | ✅ | 17 | ⚠️ **Coqui Public Model License = NICHT kommerziell** |
| Dia-1.6B | ✅ Multi-Speaker | ✅ | EN | Apache 2.0 |

**Empfehlung:** Chatterbox (Emotion + Voice Cloning, kommerziell frei) oder
Dia für Multi-Personen-Dialoge. XTTS-v2 nur für private/nicht-kommerzielle Nutzung.

## 3. Lippensynchronisation

| Modell | Input | Qualität | Lizenz |
|---|---|---|---|
| **LatentSync 1.6** (ByteDance) | Video + Audio | Sehr gut, hochauflösend | Apache 2.0 ✅ |
| Wav2Lip | Video + Audio | Sync-genau, niedrigere Optik | GPL-3.0 ⚠️ |
| MuseTalk | Video + Audio | Gut, schnell | MIT ✅ |
| SadTalker | Foto + Audio | Nur Bild→Video | Apache 2.0 |

## 4. Musik & Soundeffekte

| Modell | Output | Lizenz |
|---|---|---|
| **AudioCraft** (MusicGen + AudioGen, Meta) | Musik + SFX, textgesteuert | Code MIT / **Gewichte CC-BY-NC** ⚠️ nicht-kommerziell |
| Stable Audio Open | Audio bis 47s | Stability Community License (kommerz. bis 1M$ Umsatz) |
| Stable Audio Open Small | Audio, Edge-tauglich | Wie oben |

⚠️ **Wichtig:** MusicGen- und AudioGen-Gewichte sind **CC-BY-NC** — für
nicht-kommerzielle Nutzung okay, kommerzielle Nutzung nicht lizenziert.
Für kommerzielle Musikempfehlung: lizenzfreie Bibliotheken oder
Stable Audio Open (License prüfen).

## 5. Skript/Story-Generierung (LLM)

Beliebiges LLM über ComfyUI-Workflow (z. B. Qwen, Llama via Custom Nodes)
oder dedizierter Provider. Fallback in der App: heuristische Szenenaufteilung.

## 6. Videoschnitt (lokal)

**ffmpeg** via ffmpeg-kit (LGPL-3.0) — läuft auf dem Gerät, keine Serverkosten.

## Hardware-Empfehlung (Server)

| Ausbaustufe | GPU | Was läuft |
|---|---|---|
| Minimum | RTX 3090/4090 (24 GB) | Wan2.2-5B + Chatterbox + LatentSync (sequentiell) |
| Komfortabel | 2×4090 oder A6000 (48 GB) | Parallelbetrieb, A14B-Modelle, schnellere Pipeline |
| Referenz | A100 80 GB | Alle Modelle parallel, HunyuanVideo |

**Realistische Zeiten** (RTX 4090, 720p, 5s-Clip):
- Video-Clip: ~2–10 Minuten
- TTS-Zeile: <5 Sekunden
- LipSync 5s: ~1–3 Minuten
- 10-Minuten-Video (≈100 Clips): **viele Stunden** — als Batch-Job gedacht.

## Kosten

| Option | Kosten |
|---|---|
| Eigener GPU-Server | Strom + Hardware (einmalig) |
| Gemietet (RunPod etc.) | ~0,3–0,8 €/Std (RTX 4090) — *optional, nicht nötig* |
| Dieser Entwicklungs-PC | ❌ keine GPU, nur Client |
