# KI Video Generator

Android-App, die aus einem Text-Prompt ein vollständiges Video erstellt:
Szenenplanung, generative Videoclips, Dialoge mit Stimmen, Lippensynchronisation,
Musik/Soundeffekte und automatischer Videoschnitt.

Die Standarderzeugung ist jetzt eine kostenlose lokale Offline-Pipeline:
ein Prompt wird in Szenen zerlegt und als animiertes, abspielbares MP4-Storyboard
mit FFmpeg gerendert. Dieses Ergebnis enthält keine KI-generierten Filmaufnahmen,
keine KI-Stimmen und keine externen Dienste.

Die App ist **provider-agnostisch**: Sie spricht mit austauschbaren KI-Backends
(derzeit ComfyUI-Server und ein generischer HTTP-Provider). Generierung läuft
auf dem konfigurierten Server, die App zeigt pro Pipeline-Stufe klar, was lokal
und was remote passiert.

> **Ehrlicher Status:** Die kostenlose Standard-Pipeline erzeugt abspielbare
> animierte MP4-Storyboard-Videos vollständig offline. Diese Variante ist keine
> KI-Videogenerierung mit Fotorealismus oder bewegten generierten Objekten.
> Die bestehende Provider-Architektur bleibt für spätere Erweiterungen erhalten,
> wird von neuen Projekten aber standardmäßig nicht verwendet.

## Features

- Kostenloses Offline-Storyboard: Prompt → lokale Szenenkarten → MP4
- Heuristische Szenenaufteilung ohne externe KI
- Beliebige Videolänge bis **10 Minuten**, Verteilung auf Szenen
- Formate: 16:9, 9:16, 1:1 — Stile: Realistisch, Cinematic, 3D, Anime, Cartoon, eigener Stil
- Referenzbilder für Stil-Transfer (I2V)
- Dialoge mit_figuren-spezifischen Stimmen und Emotionen
- Optionale Lippensynchronisation, Musik und Soundeffekte
- Automatischer Videoschnitt **lokal auf dem Gerät** (ffmpeg)
- Video ansehen, teilen, löschen, Fortsetzen nach Fehler
- Bestehende Provider-Verwaltung und alle Eingabeeinstellungen erhalten

## Architektur

```
┌─────────────────────────────────────────────┐
│ Android-App (Kotlin, Jetpack Compose)       │
│                                             │
│  UI ──► PipelineOrchestrator                 │
│            │                                │
│            ├─ SCRIPT      → LLM-Provider    │
│            ├─ SCENE_GEN   → Video-Provider  │
│            ├─ TTS         → TTS-Provider    │
│            ├─ LIP_SYNC    → LipSync-Provider│
│            ├─ AUDIO       → Audio-Provider  │
│            └─ ASSEMBLY   → lokal (ffmpeg)   │
│                                             │
│  ProviderRegistry → AIProvider-Interface    │
│     ├─ ComfyUiProvider  (REST + WebSocket)  │
│     └─ GenericHttpProvider (erweiterbar)    │
└─────────────────────────────────────────────┘
```

Jede Pipeline-Stufe wird unabhängig ausgeführt und ist **resumable**:
Das Projekt speichert nach jeder Stufe den Fortschritt; ein Neustart oder
Fehler setzt an der fehlgeschlagenen Stufe fort.

## Voraussetzungen

- Android 8.0 (API 26) oder neuer
- Für die lokale Offline-Erzeugung keine Internetverbindung
- Optional bleibt die bisherige Provider-Verwaltung erhalten; sie ist nicht Teil
  der kostenlosen Standardausführung

## Installation

1. APK herunterladen: `app/build/outputs/apk/debug/app-debug.apk` oder Release-Build (siehe unten)
2. Auf dem Gerät installieren ("Unbekannte Apps" erlauben)
3. App öffnen → „Neues Video erstellen“; die lokale Offline-Erzeugung startet
   ohne Anbieter oder API-Schlüssel

## Server einrichten (ComfyUI)

Der Server braucht ComfyUI mit Video-/Audio-Modellen. Workflow-Vorlagen für
die App stehen in [docs/COMFYUI-WORKFLOWS.md](docs/COMFYUI-WORKFLOWS.md).

Kurzfassung:

```bash
# ComfyUI starten (GPU-Server)
python main.py --listen 0.0.0.0 --port 8188
```

In der App: Einstellungen → Provider → ComfyUI → URL `http://<server-ip>:8188`,
Fähigkeiten aktivieren, Workflow-Templates einfügen (JSON pro Fähigkeit).

## Modelle (Empfehlung, Open Source)

| Aufgabe | Modell | Lizenz |
|---|---|---|
| Text→Video | Wan2.2 TI2V-5B | Apache 2.0 |
| TTS | Chatterbox / F5-TTS / Kokoro | MIT / MIT / Apache 2.0 |
| LipSync | LatentSync 1.6 | Apache 2.0 |
| Musik/SFX | MusicGen / AudioGen | ⚠️ CC-BY-NC (nicht-kommerziell) |

Details und Hardware-Anforderungen: [docs/MODELLE.md](docs/MODELLE.md)

## Entwicklung

```bash
# Voraussetzungen: JDK 17+, Android SDK (platform 35, build-tools)
./gradlew assembleDebug    # Debug-APK → app/build/outputs/apk/debug/
./gradlew assembleRelease  # Release-APK (signieren!)
```

## Limitierungen (ehrlich)

- Videogenerierung benötigt zwingend einen externen GPU-Server — auf dem
  Handy selbst ist das technisch nicht realisierbar.
- 10-Minuten-Videos brauchen entsprechende Server-Rechenzeit (Stunden auf
  einer Consumer-GPU).
- LipSync-/TTS-Qualität hängt vom gewählten Modell ab.
- Die Audio-Mischung (Musik + Dialog) läuft lokal via ffmpeg; sehr lange
  Projekte können auf schwachen Geräten lange dauern.

## Lizenz

MIT — siehe [LICENSE](LICENSE)
