# Projektstatus & Handoff

> Stand: 2026-12-25 — für den nächsten Bearbeiter.

## Erledigt

- Volles Android-Projekt (Kotlin + Compose), Paket `de.ki.videogenerator`
- Provider-Architektur: `AIProvider`-Interface, `ProviderRegistry`,
  `ComfyUiProvider` (REST `/prompt` + `/history` + `/queue` + `/view` +
  `/upload/image` + WebSocket-Fortschritt), `GenericHttpProvider` (Stub)
- Pipeline-Orchestrator mit 6 resumbaren Stufen: SCRIPT → SCENE_GEN → TTS →
  LIP_SYNC → AUDIO → ASSEMBLY; Fortschritt pro Projekt als JSON persistiert
- LLM-Storyboard mit heuristischem Fallback (Satz-Split + Dauerverteilung)
- TTS pro Dialogzeile, WAV-Konkatenation (`WavConcatenator`)
- LipSync-Stage (überspringt sauber ohne Provider)
- Musik-Stage (ein Track, Loop-Slices pro Szene in der Audiomischung)
- Assembly: ffmpeg (ffmpeg-kit-maintained, LGPL) — concat demuxer,
  pro-Szene-Audio (Dialog > Musik > Stille), AAC-Mux
- UI: Home, Create (Prompt/Dauer/Format/Stil/Qualität/Sprache/Referenzbilder/
  Figuren/Stimmen/Optionen), Progress (Stufen + aktives Szene-Detail +
  Fehler/Fortsetzen/Abbrechen), Library (Abspielen via ExoPlayer, Teilen,
  Löschen), Settings (Provider-CRUD + Verbindungstest)
- WorkManager-Background-Execution, Abbruch via Projekt-Status
- README.md, docs/MODELLE.md (Modelle+Lizenzen+Hardware), docs/COMFYUI-WORKFLOWS.md
- GitHub: https://github.com/Baschar2010/ki-video-generator (public, master)
- Debug-APK gebaut: `app/build/outputs/apk/debug/app-debug.apk` (~45 MB)

## Getestet (Emulator, Android 35)

- ✅ App installiert & gestartet (Debug-APK, signierte Release-APK ebenfalls gebaut)
- ✅ Home/Create/Progress/Library/Settings rendern korrekt
- ✅ Projekt anlegen → Pipeline läuft: SCRIPT (heuristischer Fallback) DONE,
  SCENE_GEN FAILED mit ehrlicher Meldung „Kein Provider" — korrekt
- ✅ Provider anlegen/bearbeiten/löschen, Fähigkeiten-Persistenz
- ✅ **Echter ComfyUI-Connect**: ComfyUI (CPU, Port 8188) auf dem Host,
  Emulator via 10.0.2.2 → „Verbunden (ComfyUI Python/3.12 aiohttp/3.14.5)"
- 🐛 Bug gefunden+gefixt: cleartext HTTP war durch targetSdk 35 blockiert →
  `usesCleartextTraffic="true"` im Manifest (begründet: lokale KI-Server sind HTTP)

## Offene Punkte / bekannte Grenzen

1. **UI ist funktional, aber nicht final** — wartet auf Referenzbilder des
   Users; danach Theme/Layouts/Strings anpassen.
2. **Generierung gegen echten Server noch nicht getestet** — ComfyUiProvider
   ist gegen die Server-API implementiert und die Verbindung getestet, aber
   ein kompletter Job-Lauf braucht Workflow-Templates + Modelle auf dem Server
   (auf diesem PC nicht vorhanden).
3. **SFX werden generiert-angefordert, aber nicht gemischt** — `stageAudio`
   speichert nur `musicPath`; `sfxPrompts` aus dem Skript werden nicht einzeln
   verarbeitet. Erweitern: SFX-Dateien laden + in `buildAudio` als
   Szenen-Layer untermischen.
4. **Narrator** (`narratorEnabled`) ist gespeichert, aber ohne explizite
   Dialogzeilen keine eigene Spur — LLM-Prompt fordert Narration nicht separat an.
5. **Emulator-Test** ausstehend (SDK-Images wurden installiert).
6. **Release-Signierung** nicht eingerichtet — nur Debug-APK. Für Release:
   keystore erzeugen + signingConfig in build.gradle.kts.
7. **ffmpeg-kit-maintained** ist ein Community-Fork — bei Problemen:
   Alternative = eigene ffmpeg-Binary oder Media3-only-Fallback.

## Nächste Schritte

1. Emulator/Device: App installieren, Smoke-Test (Start, Create-Formular,
   Settings-Provider anlegen, Verbindungstest gegen ComfyUI).
2. ComfyUI-Server mit Wan2.2 + TTS + LatentSync einrichten, Workflow-Templates
   exportieren und in der App hinterlegen → erster echter Durchlauf.
3. Referenzbilder abwarten → finales UI-Design.
4. Release-Build mit Signatur.

## Build

```bash
ANDROID_HOME="C:\\Users\\BAHAA\\AppData\\Local\\Android\\Sdk" ./gradlew assembleDebug
```
