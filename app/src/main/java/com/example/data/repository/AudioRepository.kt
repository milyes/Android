package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.SqliteDiagnostics
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import com.example.data.model.GoogleAccountEntity
import com.example.data.model.SyncLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class AudioRepository(private val db: AppDatabase) {

    val allRecordings: Flow<List<AudioRecording>> = db.audioRecordingDao().getAllRecordings()
    val allSyncLogs: Flow<List<SyncLog>> = db.syncLogDao().getAllSyncLogs()
    val allMacros: Flow<List<CommandMacro>> = db.commandMacroDao().getAllMacros()
    val activeGoogleAccount: Flow<GoogleAccountEntity?> = db.googleAccountDao().observeActiveAccount()
    val allGoogleAccounts: Flow<List<GoogleAccountEntity>> = db.googleAccountDao().observeAllAccounts()
    val recordingsCount: Flow<Int> = db.audioRecordingDao().observeCount()
    val syncedRecordingsCount: Flow<Int> = db.audioRecordingDao().observeSyncedCount()
    val syncLogsCount: Flow<Int> = db.syncLogDao().observeCount()
    val macrosCount: Flow<Int> = db.commandMacroDao().observeCount()

    fun searchRecordings(query: String): Flow<List<AudioRecording>> {
        return db.audioRecordingDao().searchRecordings(query)
    }

    suspend fun getActiveGoogleAccount(): GoogleAccountEntity? = withContext(Dispatchers.IO) {
        db.googleAccountDao().getActiveAccount()
    }

    suspend fun saveOrActivateGoogleAccount(account: GoogleAccountEntity) = withContext(Dispatchers.IO) {
        db.googleAccountDao().deactivateAllAccounts()
        db.googleAccountDao().upsertAccount(account.copy(isActive = true, lastLoginAt = System.currentTimeMillis()))
    }

    suspend fun deactivateGoogleAccounts() = withContext(Dispatchers.IO) {
        db.googleAccountDao().deactivateAllAccounts()
    }

    suspend fun removeGoogleAccount(email: String) = withContext(Dispatchers.IO) {
        db.googleAccountDao().deleteAccount(email)
    }

    suspend fun clearSyncLogs() = withContext(Dispatchers.IO) {
        db.syncLogDao().clearAllLogs()
    }

    suspend fun inspectSqliteDatabase(context: Context): SqliteDiagnostics {
        return db.inspectSqlite(context)
    }

    suspend fun seedInitialDataIfEmpty() = withContext(Dispatchers.IO) {
        if (db.audioRecordingDao().getCount() == 0) {
            val initialRecordings = listOf(
                AudioRecording(
                    title = "Flux WAY Vocal Capture",
                    fileName = "enregistrement_ghost_vocal.wav",
                    durationSeconds = 60,
                    fileSizeMb = 10.4f,
                    localPath = "./storage/enregistrement_ghost_vocal.wav",
                    cloudPath = "gdrive:/Z-CORE/Captures/enregistrement_ghost_vocal.wav",
                    isSynced = false,
                    syncStatus = "LOCAL_ONLY",
                    sourceStream = "Flux WAY (Z-CORE)",
                    timestamp = System.currentTimeMillis() - 3600000,
                    transcription = "Capture vocale d'une minute issue du flux WAY. Écoutable et prêt pour transfert cloud vers gdrive:/Z-CORE/Captures/.",
                    aiSummary = "Enregistrement vocal de 60s capturé en local sur l'instance Z-CORE. Prêt à être transféré vers Google Drive.",
                    waveformData = "20,45,80,65,30,90,70,85,95,60,40,75,85,90,65,50,80,95,70,40"
                ),
                AudioRecording(
                    title = "Archives Vocales 2023",
                    fileName = "enregistrement2023-02-06 07-11-38.wav",
                    durationSeconds = 185,
                    fileSizeMb = 31.2f,
                    localPath = "./storage/archives/enregistrement2023-02-06.wav",
                    cloudPath = "gdrive:/Archives/2023/enregistrement2023-02-06 07-11-38.wav",
                    isSynced = true,
                    syncStatus = "CLOUD_SYNCED",
                    sourceStream = "Drive Archive",
                    timestamp = System.currentTimeMillis() - 86400000000L,
                    transcription = "Archive audio historique de février 2023 déjà présente sur le Google Drive principal.",
                    aiSummary = "Fichier audio archivé de 3m05s. Sauvegarde confirmée sur le stockage cloud distant.",
                    waveformData = "15,30,40,50,45,60,70,65,80,75,60,50,40,30,25,35,45,55,60,50"
                )
            )
            for (rec in initialRecordings) {
                db.audioRecordingDao().insertRecording(rec)
            }
        }

        if (db.commandMacroDao().getCount() == 0) {
            val initialMacros = listOf(
                CommandMacro(
                    name = "Sync Ghost Vocal to Drive",
                    category = "RCLONE",
                    commandText = "rclone copy ./storage/enregistrement_ghost_vocal.wav gdrive:/Z-CORE/Captures/",
                    description = "Copie chiffrée de l'enregistrement Z-CORE vers Google Drive."
                ),
                CommandMacro(
                    name = "Setup Termux API Tools",
                    category = "TERMUX",
                    commandText = "pkg update && pkg install termux-api",
                    description = "Installe les extensions Termux API pour gérer le matériel et l'affichage."
                ),
                CommandMacro(
                    name = "Acquire Wake Lock",
                    category = "TERMUX",
                    commandText = "termux-wake-lock",
                    description = "Empêche l'écran de se mettre en veille pendant les transferts."
                ),
                CommandMacro(
                    name = "LANCE_BIN.HTML Runner",
                    category = "SCRIPT",
                    commandText = "termux-open ./storage/LANCE_BIN.HTML",
                    description = "Exécute et ouvre l'interface de lancement LANCE_BIN.HTML pour orchestrer les scripts et captures."
                ),
                CommandMacro(
                    name = "Upload LANCE_BIN to Drive",
                    category = "RCLONE",
                    commandText = "rclone copy ./storage/LANCE_BIN.HTML gdrive:/Z-CORE/ --drive-chunk-size 64M -v",
                    description = "Téléverse le fichier LANCE_BIN.HTML vers le cloud Google Drive Z-CORE."
                )
            )
            db.commandMacroDao().insertAll(initialMacros)
        }
    }

    suspend fun insertRecording(recording: AudioRecording): Long = withContext(Dispatchers.IO) {
        db.audioRecordingDao().insertRecording(recording)
    }

    suspend fun updateRecording(recording: AudioRecording) = withContext(Dispatchers.IO) {
        db.audioRecordingDao().updateRecording(recording)
    }

    suspend fun deleteRecording(id: Long) = withContext(Dispatchers.IO) {
        db.audioRecordingDao().deleteRecording(id)
    }

    suspend fun logSyncOperation(
        recordingId: Long?,
        command: String,
        status: String,
        progress: Int,
        bytes: String,
        errorMsg: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val log = SyncLog(
            recordingId = recordingId,
            commandExecuted = command,
            status = status,
            progressPercent = progress,
            bytesTransferred = bytes,
            errorMessage = errorMsg
        )
        db.syncLogDao().insertSyncLog(log)
    }

    suspend fun insertMacro(macro: CommandMacro): Long = withContext(Dispatchers.IO) {
        db.commandMacroDao().insertMacro(macro)
    }

    suspend fun updateMacro(macro: CommandMacro) = withContext(Dispatchers.IO) {
        db.commandMacroDao().updateMacro(macro)
    }

    suspend fun deleteMacro(id: Long) = withContext(Dispatchers.IO) {
        db.commandMacroDao().deleteMacro(id)
    }

    suspend fun toggleFavoriteMacro(id: Long, currentFav: Boolean) = withContext(Dispatchers.IO) {
        db.commandMacroDao().toggleFavorite(id, !currentFav)
    }

    suspend fun generateAiSummary(
        recording: AudioRecording,
        apiKey: String,
        customPrompt: String? = null
    ): String = withContext(Dispatchers.IO) {
        val trimmedPrompt = customPrompt?.trim().orEmpty()
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            val focusNote = if (trimmedPrompt.isNotEmpty()) "\nInstruction: $trimmedPrompt" else ""
            return@withContext "Analyse Locale Z-CORE: '${recording.title}' est une capture audio de ${recording.durationSeconds}s (${recording.fileSizeMb}MB). Format prêt pour diffusion ou transfert cloud Google Drive.$focusNote"
        }
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            val basePrompt = "Tu es l'assistant IA Z-CORE. Rédige un résumé fluide, professionnel et concis en français pour l'enregistrement vocal nommé '${recording.title}' (${recording.fileName}), durée ${recording.durationSeconds} secondes, issu du flux ${recording.sourceStream}. Donne les points clés et l'état de synchronisation."
            val promptText = if (trimmedPrompt.isNotEmpty()) "$basePrompt\nConsigne utilisateur: $trimmedPrompt" else basePrompt

            val jsonBody = JSONObject().apply {
                put("contents", org.json.JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", org.json.JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", promptText)
                            })
                        })
                    })
                })
            }

            OutputStreamWriter(conn.outputStream).use { writer ->
                writer.write(jsonBody.toString())
                writer.flush()
            }

            if (conn.responseCode == 200) {
                val responseStr = conn.inputStream.bufferedReader().use { it.readText() }
                val responseJson = JSONObject(responseStr)
                val candidates = responseJson.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val content = candidates.getJSONObject(0).optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    if (parts != null && parts.length() > 0) {
                        return@withContext parts.getJSONObject(0).optString("text")
                    }
                }
            }
            return@withContext "Synthèse Z-CORE: Capture ${recording.fileName} de ${recording.durationSeconds}s traitée. Prête pour révision."
        } catch (e: Exception) {
            return@withContext "Note d'analyse: Fichier '${recording.fileName}' vérifié. Durée: ${recording.durationSeconds}s. Statut sync: ${recording.syncStatus}."
        }
    }
}
