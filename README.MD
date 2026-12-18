# Audio Sync Hub (`Z-CORE`)

Application Android native développée en **Kotlin**, **Jetpack Compose** et **Material Design 3** pour la capture audio haute qualité, le stockage local **SQLite (Room)**, la synchronisation **Google Drive**, l'exécution de **macros Termux / scripts shell**, le streaming **TV & Radio FR** et l'analyse **AI Studio / AI23N**.

---

## Fonctionnalités principales

### 1. Enregistreur Audio Material 3 & Visualiseur Temps Réel
- **Écran dédié (`AudioRecorderScreen`)** avec bouton bascule Démarrer / Arrêter (`FilledIconToggleButton` + `Button`), contrôle Pause / Reprise et Annulation.
- **Visualiseur de forme d'onde en direct (`AudioWaveformVisualizer`)** affichant les amplitudes microphone en temps réel et le niveau d'entrée (`LEVEL %`).
- **Service d'enregistrement en arrière-plan (`LocalAudioRecordingService`)** avec notification persistante et profils de qualité audio (**WAV PCM 48 kHz**, **AAC Studio HQ**, **Voix**).
- Gestion dynamique de la permission `RECORD_AUDIO` (et `POST_NOTIFICATIONS` sur Android 13+).

### 2. Connexion Compte Google (Mode Réel) & Google Drive Sync
- **Écran d'accueil & connexion (`AuthWelcomeScreen`)** avec bascule entre **Mode Réel (Compte Google)** et **Mode Local (SQLite hors-ligne)**.
- **Authentification multi-niveaux (`GoogleDriveAuthManager`)** :
  - Reconnexion silencieuse au démarrage via `GetGoogleIdOption`.
  - Connexion interactive via **Jetpack Credential Manager** (`GetSignInWithGoogleOption`).
  - Bascule automatique vers **Google Identity Services OAuth2** (`Identity.getAuthorizationClient`) et **Google Sign-In** Play Services.
  - Vérification en direct via `https://www.googleapis.com/oauth2/v3/userinfo`.
- **Google Drive Sync Manager (`GoogleDriveSyncManager` & `GoogleDriveSyncWorker`)** :
  - Téléversement **resumable** avec progression (pourcentage, débit, ETA).
  - Création automatique de la hiérarchie de dossiers (ex. `gdrive:/Z-CORE/Captures/`), suivi du quota Drive, synchronisation par lot, synchronisation automatique après capture et tâches périodiques WorkManager.

### 3. Persistance locale SQLite (Room v3)
- Base locale **`audio_sync_hub.db`** configurée en mode **WAL (`WRITE_AHEAD_LOGGING`)** avec migrations `MIGRATION_1_2` et `MIGRATION_2_3`.
- Tables SQLite :
  - `audio_recordings` : métadonnées locales, transcriptions, résumés IA, chemins locaux et liens Drive.
  - `google_accounts` : comptes Google authentifiés, statut OAuth2 Drive, dossier cible et quota.
  - `sync_logs` : journal des synchronisations Drive et exécutions de scripts shell.
  - `command_macros` : macros Termux, Rclone et scripts post-traitement utilisateur.
- **Diagnostics SQLite en direct** dans `CloudSyncScreen` : version SQLite, mode de journalisation, taille sur disque et compteurs par table.

### 4. Gestionnaire de Macros Termux & Scripts Shell (`TermuxMacroScreen`)
- Création, édition, mise en favori et suppression de scripts shell sauvegardés dans SQLite.
- Liaison directe à n'importe quel enregistrement audio avec substitution de variables :
  - `{INPUT_FILE}`, `{OUTPUT_DIR}`, `{FILE_NAME}`, `{EXT}`, `{REMOTE_PATH}`.
- Modèles de post-traitement audio prêts à l'emploi (Audit WAV/SHA-256, copie locale, normalisation FFmpeg EBU R128, débruitage/trim, synchronisation Rclone).
- **Double moteur d'exécution (`TermuxMacroExecutor`)** :
  - Exécution locale via `/system/bin/sh` avec sauvegarde `.sh` dans `filesDir/scripts/` et console temps réel (`EXIT code`, durée, `stdout`, `stderr`).
  - Envoi vers Termux via `com.termux.RUN_COMMAND` avec copie automatique dans le presse-papiers.

### 5. Flux Direct FR & AI Studio (`AI23N` / `IA22 Vision`)
- **Live FR (`StreamFrScreen`)** : catalogue et ajout de flux HLS `.m3u8` personnalisés.
- **AI Studio (`AiStudioScreen`)** : résumés d'enregistrements via Gemini (`BuildConfig.GEMINI_API_KEY` avec repli local), modules hors-ligne embarqués (`AI23N_PURE_NATIVE`, `ai23n-ia22-vision`) et moteurs natifs (`Ai23nNativeEngine`).

---

## Architecture du projet

```text
app/src/main/java/com/example/
├── MainActivity.kt                        # Navigation adaptative (Bar/Rail), AuthGate & dialogue compte
├── data/
│   ├── ai/                                # Moteurs et ViewModel AI23N
│   ├── audio/                             # Profils qualité et enregistreur audio WAV/AAC
│   ├── cloud/                             # GoogleDriveAuthManager, SyncManager, Worker & modèles
│   ├── local/                             # AppDatabase (Room v3 WAL) & DAOs
│   ├── model/                             # Entités SQLite, modèles UI & langues FR/EN
│   ├── repository/                        # AudioRepository (abstraction Room + Gemini)
│   ├── shell/                             # TermuxMacroExecutor (sh local + Termux RUN_COMMAND)
│   └── viewmodel/                         # AudioSyncViewModel
├── service/
│   └── LocalAudioRecordingService.kt      # ForegroundService microphone
└── ui/
    ├── components/                        # AudioWaveformVisualizer, GoogleAccountDialog, etc.
    ├── screens/                           # Écrans Compose Material 3
    └── theme/                             # Thème M3 & indication sans RippleDrawable matériel
```

---

## Prérequis & Configuration

- **Package Android (`applicationId`)** : `com.aistudio.audiosynchub.zcore`
- **SDK** : `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`, Java 11
- **Clé API Gemini (optionnelle pour résumés cloud)** :
  - Déclarée dans `.env.example` (`GEMINI_API_KEY=MY_GEMINI_API_KEY`).
  - Dans Google AI Studio, configurez `GEMINI_API_KEY` via le panneau **Secrets** (injecté automatiquement dans `BuildConfig.GEMINI_API_KEY`).

---

## Compilation & Tests

### Compiler l'APK Debug
```bash
./gradlew :app:assembleDebug
```

### Exécuter les tests unitaires et Robolectric
```bash
./gradlew :app:testDebugUnitTest
```

Suites de tests incluses dans `app/src/test/java/com/example/` :
- `AudioRecorderTest` : capture WAV/AAC et en-têtes RIFF.
- `GoogleDriveSyncManagerTest` : appels Drive API v3 via `MockWebServer`.
- `SqliteDatabaseTest` : DAO `google_accounts`, diagnostics SQLite et `MIGRATION_2_3`.
- `TermuxMacroExecutorTest` : substitution de variables, exécution shell `/system/bin/sh` et gestion d'erreurs.
- `Ai23nNativeEngineTest` : validation des moteurs d'analyse embarqués.
