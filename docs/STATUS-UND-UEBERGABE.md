# Technische Übergabe: KI Video Generator

**Stand:** 28.12.2026
**Ziel:** Änderungen ohne Verlust in einer anderen Entwicklungsumgebung fortsetzen.

## 1. Git-Stand und Änderungsübersicht

- Repository: `Baschar2010/ki-video-generator`
- Branch: `expert-potato`
- HEAD: `d36680f936d49ae7e5a32222f0f065a6b6907a55`
- HEAD-Nachricht: `Allow cleartext HTTP for LAN AI servers, release signing, emulator-tested`
- Alle unten aufgeführten Änderungen sind **uncommitted**. Es wurde kein Commit erstellt.
- Es wurden keine vorhandenen Projektdateien gelöscht.
- `gradlew` hat im aktuellen Worktree zusätzlich das Executable-Bit (`100755` statt `100644`). Bei einer Übergabe muss diese Modusänderung mit dem übrigen Diff erhalten bleiben.

### Geänderte Dateien

| Datei | Änderung |
|---|---|
| `README.md` | Offline-Storyboard als Standard und Grenzen der KI-Funktionen ergänzt; ältere Provider-/Server-Abschnitte sind noch vorhanden und teilweise widersprüchlich. |
| `app/src/main/java/de/ki/videogenerator/data/Models.kt` | `ProjectSpec.offlineMode: Boolean = true` ergänzt. Alte Projektdaten ohne dieses Feld erhalten durch den Default den Offline-Modus. |
| `app/src/main/java/de/ki/videogenerator/pipeline/PipelineOrchestrator.kt` | Skriptstandard auf lokale Heuristik gesetzt; lokale Szenenrendering-Route und Offline-Skipps für TTS, LipSync und Musik eingeführt. Provider-Pfade sind teilweise erhalten. |
| `app/src/main/java/de/ki/videogenerator/ui/CreateScreen.kt` | Offline-Ergebnis und nicht angewendete Optionen gekennzeichnet. Vorhandene Formulareingaben wurden nicht entfernt. |
| `docs/MODELLE.md` | Hinweis ergänzt, dass die Modelltabellen von der aktuellen Offline-Pipeline nicht verwendet werden. |
| `gradlew` | Dateimodus geändert, Inhalt unverändert. |

### Neue Dateien

| Datei | Zweck |
|---|---|
| `app/src/main/java/de/ki/videogenerator/media/LocalSceneRenderer.kt` | Gemeinsames Interface für lokale Renderer, die eine MP4-Szenendatei liefern sollen. |
| `app/src/main/java/de/ki/videogenerator/media/OfflineSceneRenderer.kt` | Zeichnet Szenenkarten mit Android `Bitmap`/`Canvas` und übergibt ein Zoompan-Encoding an das vorhandene FFmpegKit. |
| `docs/STATUS-UND-UEBERGABE.md` | Diese Übergabe mit aktuellem Git-, Build-, Implementierungs- und Teststatus. |

Der aktuelle Diff wurde auf Whitespace-Fehler geprüft (`git diff --check`). Diese Prüfung ist kein Kotlin-Compile- oder Laufzeittest.

## 2. Abhängigkeiten und Build-Umgebung

### Erforderlich

- **JDK 17**; Java/Kotlin Compile- und JVM-Ziel sind 17.
- Gradle Wrapper aus `gradle/wrapper/gradle-wrapper.properties`: **Gradle 8.13**.
- Android Gradle Plugin: **8.11.1**.
- Kotlin: **2.0.21** (Android, Compose- und Serialization-Plugins).
- Android SDK mit **compileSdk 35**, Build-Tools für API 35 und mindestens einer Plattform ab **API 26** zum Installieren/Smoke-Testen.
- Android Studio/Emulator oder ein Android-Gerät für UI-, Abspiel- und Speicherprüfungen. Kein spezielles Gerät ist im Projekt festgelegt.
- Beim erstmaligen Build Internetzugang, damit Gradle Wrapper, Plugins und Maven-Artefakte von den konfigurierten Repositories bezogen werden können. Das ist nur für die Entwicklungsumgebung; der geplante Video-Renderpfad soll keine Netzwerkverbindung herstellen.

Setze `ANDROID_HOME` auf das Android-SDK und nutze Java 17, zum Beispiel:

```bash
export JAVA_HOME=/pfad/zu/jdk-17
export ANDROID_HOME=/pfad/zum/Android/Sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
java -version
./gradlew --version
./gradlew assembleDebug
```

Zuletzt verwendete Build-Umgebung in diesem Worktree: Temurin **27.0.1.1**; passende JDK-17-Installation wurde nicht gefunden. `assembleDebug` ist deshalb nicht erfolgreich durchgelaufen. Eine JDK-Installation wurde nicht vorgenommen. Ein Versuch, JDK 17 über SDKMAN zu installieren, wurde durch die Umgebung abgelehnt.

### Gradle-/App-Abhängigkeiten

Versionen entsprechen `build.gradle.kts` und `app/build.gradle.kts`:

| Abhängigkeit | Version |
|---|---:|
| Android Gradle Plugin | 8.11.1 |
| Kotlin-Plugins | 2.0.21 |
| Compose BOM | 2025.04.01 |
| `androidx.core:core-ktx` | 1.15.0 |
| `androidx.activity:activity-compose` | 1.10.1 |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | 2.8.7 |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.8.7 |
| `androidx.navigation:navigation-compose` | 2.9.0 |
| `androidx.datastore:datastore-preferences` | 1.1.7 |
| `androidx.work:work-runtime-ktx` | 2.10.2 |
| Compose UI/Material3/Icons | Compose BOM |
| `com.squareup.okhttp3:okhttp` | 4.12.0 |
| `kotlinx-serialization-json` | 1.8.0 |
| `kotlinx-coroutines-android` | 1.10.1 |
| AndroidX Media3 ExoPlayer/Transformer/Effect/UI | 1.8.0 |
| `io.coil-kt:coil-compose` | 2.7.0 |
| `dev.ffmpegkit-maintained:ffmpeg-kit-https` | 8.1.9 |

FFmpegKit ist als Android-AAR-Abhängigkeit vorgesehen. Ein separates Host-Programm `ffmpeg` oder `ffprobe` wurde in dieser Arbeitsumgebung nicht gefunden. Für reine Offline-Erzeugung soll der Code die integrierte FFmpegKit-Bibliothek verwenden, nicht einen gemieteten GPU-Server oder eine kostenpflichtige API.

## 3. Aktueller Offline-Renderer

1. Neue Projekte erhalten `ProjectSpec.offlineMode = true`.
2. `stageScript` ruft für die neue Standardpipeline die lokale `heuristicScript`-Szenenaufteilung auf; das LLM wird nicht gefragt.
3. `stageSceneGen` übergibt Szenen an `LocalSceneRenderer`; die konkrete Implementierung ist `OfflineSceneRenderer`.
4. `OfflineSceneRenderer` erstellt ein PNG mit Verlauf, Szenenlabel und Prompttext. Danach führt es FFmpegKit mit `zoompan`, `mpeg4`, `yuv420p` und 24 fps aus, um pro Szene eine MP4-Datei zu schreiben.
5. Die Renderdauer einer Szene wird aktuell auf 1 bis 60 Sekunden begrenzt. Ausgabegröße und Seitenverhältnis kommen aus der Projekteinstellung.
6. Die bestehende `VideoAssembler`-/`FfmpegManager`-Stufe soll die Szenen anschließend zusammenfügen. Für Offline-Projekte werden TTS, LipSync, Musik und Effekte als übersprungen markiert; das resultierende Offline-Video hat damit derzeit **keine Tonspur**.
7. `LocalSceneRenderer` ist die vorgesehene Erweiterungsstelle für weitere lokale Renderer/Modelle. Noch gibt es keine lokalen KI-Modelle und keine Auswahl mehrerer Implementierungen.
8. Die Offline-Route enthält keine beabsichtigten Provider-Aufrufe. Die bisherige Provider-Architektur bleibt im Projekt erhalten. `offlineMode=false` kann durch die Datenstruktur bzw. ältere/manuell erstellte Projektdateien auftreten; es gibt derzeit keine UI, um diesen Modus zu wählen. Provider-Ausführung könnte dann Netzwerkzugriffe und gegebenenfalls externe Kosten auslösen. Sie darf nicht als Teil des kostenlosen Offline-Pfads aktiviert werden.

**Wichtige Einschränkung:** Das ist kein fotorealistischer Text-zu-Video-Generator. Das implementierte Ziel ist ein animiertes Storyboard mit Textkarten, nicht KI-generierte Filmaufnahmen. Stimme, Musik, Effekte und LipSync sind in diesem Modus nicht implementiert.

## 4. Implementierungs- und Teststatus

### Implementiert im Quellcode, aber im aktuellen Stand noch nicht erfolgreich gebaut/getestet

- Modulare `LocalSceneRenderer`-Schnittstelle und `OfflineSceneRenderer`-Implementierung.
- Rastergrafik/Storyboard-Karte aus Szenentext und Stilfarben.
- FFmpegKit-Kommando für Zoompan-MP4 pro Szene.
- Standardmäßig lokaler Szenenplan ohne LLM-Provider-Aufruf.
- Offline-Projektkennzeichnung mit Default `true`.
- Offline-Skipps für TTS, LipSync und Audio-Provider-Stufen.
- UI-Hinweis, dass die Offlineausgabe ein Storyboard ist und Zusatzoptionen derzeit nicht angewendet werden.
- Vorhandene Eingabefelder für Prompt, Dauer, Format, Stil, Qualität, Sprache, Referenzbilder, Figuren/Stimmen sowie Erzähler, Musik, SFX und LipSync bleiben im Formular.
- Bestehende Provider-Implementierungen, Einstellungsoberfläche und Teile der providerbasierten Pipeline sind weiterhin im Quellcode vorhanden. Sie sind nicht Teil des aktuell ausgelieferten kostenlosen Standardpfads.

### Teilweise implementiert / technische Nacharbeit nötig

- Renderer-Interface existiert, aber keine Factory-/Registry-Auswahl mehrerer lokaler Implementierungen.
- Szenenplan und Kartenvisualisierung sind heuristisch; das ist keine generative KI und wertet Figuren, Sprache, Referenzbilder oder Qualität nicht aus.
- UI-Eingaben für Qualität, Sprache, Referenzbilder, Figuren, Erzähler, Musik, SFX und LipSync bleiben erhalten, werden jedoch in der Standard-Offlineausgabe nicht angewendet. Das wird in der UI markiert.
- Projekte können bis zu 600 Sekunden anfordern, die lokalen Szeneclips werden aber auf höchstens 60 Sekunden pro Szene begrenzt. Die genaue Gesamtdauer muss nach dem ersten End-to-End-Test überprüft werden.
- Fehlerbehandlung prüft Render-Exitcode und Mindestgröße, aber noch nicht Container, Videostream, erwartete Dauer oder Decodierbarkeit per Probe.
- Projekt-/Pipeline-Resumierbarkeit ist vorhanden; Wiederaufnahme und Umgang mit beschädigten/inkompletten MP4-Dateien sind für den neuen Renderer noch nicht getestet.
- Der alte Provider-Code bleibt größtenteils als Bestandsarchitektur erhalten, jedoch wurde die Pipeline gegenüber dem Commit verändert. Vor Freigabe müssen alle Provider-Zweige kompiliert und Regressionstests durchlaufen.
- Dokumentation ist nicht vollständig harmonisiert: README enthält noch ältere Server-Setup-, Kosten-, Funktions- und Limitierungsaussagen, die nicht ganz zum kostenlosen Offline-Standard passen. Diese Abschnitte sollen aktualisiert, nicht gelöscht werden.

### In dieser Umgebung erfolgreich geprüft

- Git-Status/Änderungsumfang und Dateiliste erfasst.
- `git diff --check` erfolgreich.
- Keine gelöschten Dateien im aktuellen Diff festgestellt.
- Vorhandene UI-Felder anhand der CreateScreen-Änderungen kontrolliert; Felder wurden nicht entfernt.

### Nicht erfolgreich geprüft bzw. noch offen

- **APK-Build:** nicht erfolgreich. Erstversuch mit JDK 27 endete mit einem verschwundenen Gradle-Daemon; mit JDK 27 und `--no-daemon` meldete Gradle `27.0.1.1` als Fehler. JDK 17 fehlt. Daher gibt es aus dieser Änderung keinen nachgewiesenen APK-Build.
- **Kotlin-Compile/Tests:** nicht erfolgt, weil der Build nicht durchlief. Im Repository sind keine gezielten Tests für den neuen Renderer bekannt.
- **MP4-Erzeugung:** nicht ausgeführt. Es lag kein Host-`ffmpeg`/`ffprobe` vor und der Android-Build lieferte keine installierbare APK.
- **FFprobe/Container:** nicht geprüft.
- **Bildinhalt/Seitenverhältnis/Farben/Text:** nicht visuell geprüft.
- **Ton:** nicht geprüft; nach Design sollte das Offlinevideo keinen Ton enthalten.
- **Abspielbarkeit:** nicht auf Android/Media3/Player geprüft.
- **Vollständiger Pipeline-Durchlauf:** nicht auf Gerät/Emulator getestet.
- **Keine-Netzwerk-Garantie:** per Codepfad vorgesehen, aber noch nicht mit Netzwerk-Trace/Offline-Gerät nachgewiesen.
- **Kostenfreiheit:** keine Abos/Käufe/APIs/GPU-Dienste wurden durch diese Arbeit gebucht oder verwendet. Die Laufzeitnutzung lokaler CPU, Akku und Gerätespeicher ist unvermeidlich; Build-Abhängigkeiten müssen im Entwicklungssetup geladen werden.

Historische Baseline: `PROGRESS.md` dokumentiert vorherige Emulator-Smoke-Tests der Oberfläche und einen ComfyUI-Verbindungstest. Diese Tests bestätigen nicht den neuen Offline-Renderer und wurden nicht mit dem aktuellen uncommitted Stand wiederholt.

## 5. Konkrete nächste Schritte

1. **Änderungen sichern:** gesamten aktuellen Git-Diff einschließlich beider neuer Rendererdateien und `gradlew`-Dateimodus übertragen. Nichts verwerfen. Vor dem Commit `git status --short --branch` und `git diff --check` prüfen.
2. **Build-Umgebung bereitstellen:** JDK 17, Android SDK Platform 35 und passende Build-Tools installieren; `JAVA_HOME`, `ANDROID_HOME`/`ANDROID_SDK_ROOT` korrekt setzen und `java -version` (17.x) prüfen. Anschließend:

   ```bash
   ./gradlew --version
   ./gradlew assembleDebug
   ```

3. **Compilefehler zuerst beheben:** insbesondere Kotlin/Android-API-Kompatibilität von `OfflineSceneRenderer`, Interface-Override, FFmpegKit-Kommandoparametern und verbliebenen Pipeline-Providerpfaden.
4. **APK auf Emulator oder Gerät installieren:** ein minimales Testprojekt mit z. B. 5 Sekunden, 16:9 und einem kurzen Prompt erstellen. Provider unkonfiguriert lassen, Netzwerk deaktivieren und Pipeline vollständig laufen lassen.
5. **Artefakte prüfen:** MP4-Datei muss existieren und eine plausible Dateigröße haben. Datei per `ffprobe` (auf Host) oder Android-Media3-Metadaten auf MP4-Container, `mpeg4`-Videostream, erwartete Pixelmaße/FPS/Dauer und **keinen Audiostream** untersuchen. Beispielsweise:

   ```bash
   ffprobe -v error -show_entries format=format_name,duration,size \
     -show_entries stream=codec_type,codec_name,width,height,r_frame_rate \
     -of json video.mp4
   ```

6. **Decodier-/Abspieltest:** gesamtes Video mit FFmpeg decodieren (`ffmpeg -v error -i video.mp4 -f null -`) und in der App abspielen. Anfang, Szenenwechsel und Ende visuell prüfen; Format 16:9, 9:16 und 1:1 mindestens stichprobenartig testen.
7. **Dauer und Resumption testen:** kurze und mehrszenige Prompts verwenden; angeforderte Gesamtdauer mit resultierender Dauer vergleichen. Worker während Rendern abbrechen/wiederaufnehmen und unvollständige MP4-Dateien prüfen.
8. **Offline-/Kostenkontrolle:** Netzwerkrequest-Trace bei deaktivierter Verbindung bzw. Firewall-/Emulator-Trace prüfen; sicherstellen, dass der Default `offlineMode=true` nicht geändert wurde und keine Provider angefragt werden. Die existierende manuelle Provider-Testfunktion in Settings ist separat und darf für diesen Test nicht betätigt werden.
9. **Regressionstests:** bestehende UI-Eingaben, Projektspeicherung, Library, Teilen/Löschen, WorkManager, Cancel/Resume und Provider-Einstellungsverwaltung testen. Provider-Zweige nicht versehentlich als kostenlos oder offline beschreiben.
10. **Dokumentation angleichen:** README-Serveranleitung und Feature-/Limitierungslisten aktualisieren, dabei die vorhandenen Erklärungen erhalten und klar als optionale Bestandsarchitektur kennzeichnen.

## 6. Kosten- und Netzwerkschutz

- Kein kostenpflichtiges Abo, keine Mitgliedschaft, kein Kauf und keine Zahlung wurde vorgenommen oder eingerichtet.
- Für den Offline-Standardpfad keine kostenpflichtige API und kein GPU-Server erforderlich.
- Der Renderer soll keine Netzwerkverbindungen aufbauen. Provider- und Verbindungstestfunktionen bleiben getrennte Bestandsfunktionen; der Servermodus ist nicht über die Create-UI auswählbar.
- Vor späterer Aktivierung eines Provider-Modus braucht es eine ausdrückliche, sichtbare Auswahl und einen deutlichen Hinweis, dass externe Anbieter Kosten verursachen können. Ein stiller Fallback auf Remote-Provider ist nicht akzeptabel.
