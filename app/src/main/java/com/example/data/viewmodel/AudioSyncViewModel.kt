package com.example.data.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.audio.AudioQualityProfile
import com.example.data.cloud.DriveAccountState
import com.example.data.cloud.DriveApiException
import com.example.data.cloud.DriveRemoteFile
import com.example.data.cloud.DriveUploadProgress
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.cloud.GoogleDriveSyncManager
import com.example.data.cloud.GoogleDriveSyncWorker
import com.example.data.cloud.formatBytes
import com.example.data.local.AppDatabase
import com.example.data.local.SqliteDiagnostics
import com.example.data.model.AppLanguage
import com.example.data.model.AudioRecording
import com.example.data.model.BackgroundTaskState
import com.example.data.model.CommandMacro
import com.example.data.model.FrenchChannelsCatalog
import com.example.data.model.GoogleAccountEntity
import com.example.data.model.LanceBinFileState
import com.example.data.model.RcloneParams
import com.example.data.model.StreamChannel
import com.example.data.model.SyncLog
import com.example.data.repository.AudioRepository
import com.example.data.shell.MacroExecutionMode
import com.example.data.shell.MacroExecutionResult
import com.example.data.shell.TermuxMacroExecutor
import com.example.service.LocalAudioRecordingService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class NavigationTab {
    RECORDER_VAULT,
    RECORDINGS_LIST,
    STREAM_TV_FR,
    CLOUD_SYNC,
    RCLONE_CONFIG,
    TERMUX_MACROS,
    AI_STUDIO
}

data class GoogleAccountUiState(
    val isSignedIn: Boolean = false,
    val isDriveAuthorized: Boolean = false,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val uid: String = "",
    val provider: String = "Google Identity + OAuth2",
    val isAuthLoading: Boolean = false,
    val isAutoLoginInProgress: Boolean = false,
    val autoLoginStatus: String? = null,
    val lastVerifiedAt: Long? = null,
    val authErrorMessage: String? = null
)

data class PlayerState(
    val playingRecordingId: Long? = null,
    val isPlaying: Boolean = false,
    val currentPositionSeconds: Int = 0,
    val playbackSpeed: Float = 1.0f
)

data class RecorderState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val durationSeconds: Int = 0,
    val liveAmplitudes: List<Int> = emptyList(),
    val recordingName: String = "enregistrement_ghost_vocal",
    val qualityProfile: AudioQualityProfile = AudioQualityProfile.STUDIO_AAC_HQ,
    val isForegroundServiceActive: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val currentFileName: String = "",
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class AudioSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val repository = AudioRepository(db)
    private val driveAuthManager = GoogleDriveAuthManager(application, repository)
    private val driveSyncManager = GoogleDriveSyncManager()
    private val macroExecutor = TermuxMacroExecutor(application)

    val driveAccountState: StateFlow<DriveAccountState> = driveAuthManager.accountState
    val pendingAuthResolution: StateFlow<PendingIntent?> = driveAuthManager.pendingResolution
    val pendingGoogleSignInIntent: StateFlow<Intent?> = driveAuthManager.pendingGoogleSignInIntent
    val remoteDriveFiles = MutableStateFlow<List<DriveRemoteFile>>(emptyList())
    val isLoadingRemoteFiles = MutableStateFlow(false)
    val isVerifyingLive = MutableStateFlow(false)
    val isLocalOfflineMode = MutableStateFlow(false)
    val uploadProgress = MutableStateFlow<DriveUploadProgress?>(null)
    val sqliteDiagnostics = MutableStateFlow<SqliteDiagnostics?>(null)
    val selectedMacroRecordingId = MutableStateFlow<Long?>(null)
    val macroExecutionResult = MutableStateFlow<MacroExecutionResult?>(null)
    val isMacroExecuting = MutableStateFlow(false)

    val savedGoogleAccounts: StateFlow<List<GoogleAccountEntity>> = repository.allGoogleAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val authState: StateFlow<GoogleAccountUiState> = driveAuthManager.accountState
        .map { drive ->
            GoogleAccountUiState(
                isSignedIn = drive.isSignedIn,
                isDriveAuthorized = drive.isDriveAuthorized,
                email = drive.email,
                displayName = drive.displayName,
                photoUrl = drive.photoUrl,
                uid = drive.targetFolderId ?: (drive.email ?: ""),
                provider = if (drive.isManualToken) "Google OAuth2 Bearer" else "Google Credential + OAuth2",
                isAuthLoading = drive.isAuthLoading,
                isAutoLoginInProgress = drive.isAutoLoginInProgress,
                autoLoginStatus = drive.autoLoginStatus,
                lastVerifiedAt = drive.lastVerifiedAt,
                authErrorMessage = drive.authErrorMessage
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GoogleAccountUiState())

    val isAutoSyncEnabled: StateFlow<Boolean> = driveAuthManager.autoSyncPreference
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val isAutoLoginEnabled: StateFlow<Boolean> = driveAuthManager.autoLoginPreference
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val appLanguage = MutableStateFlow(AppLanguage.FR)
    val activeStreamChannel = MutableStateFlow(FrenchChannelsCatalog.defaultChannels.first())
    val streamChannelsList = MutableStateFlow(FrenchChannelsCatalog.defaultChannels)
    val isStreamPlaying = MutableStateFlow(true)

    val currentTab = MutableStateFlow(NavigationTab.RECORDER_VAULT)
    val searchQuery = MutableStateFlow("")

    val recordings: StateFlow<List<AudioRecording>> = searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) repository.allRecordings
            else repository.searchRecordings(query)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncLogs: StateFlow<List<SyncLog>> = repository.allSyncLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val macros: StateFlow<List<CommandMacro>> = repository.allMacros
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playerState = MutableStateFlow(PlayerState())
    val recorderState = MutableStateFlow(RecorderState())
    val selectedQualityProfile = MutableStateFlow(AudioQualityProfile.STUDIO_AAC_HQ)
    val lastSavedRecordingFile = MutableStateFlow<File?>(null)

    val isSyncingActive = MutableStateFlow(false)
    val syncProgressPercent = MutableStateFlow(0)
    val activeSyncCommand = MutableStateFlow("")

    val rcloneParams = MutableStateFlow(RcloneParams())
    val backgroundTaskState = MutableStateFlow(BackgroundTaskState())
    val lanceBinState = MutableStateFlow(LanceBinFileState())

    val aiAnalysisResult = MutableStateFlow<String?>(null)
    val isAiAnalyzing = MutableStateFlow(false)

    private var playbackJob: Job? = null
    private var syncJob: Job? = null

    init {
        viewModelScope.launch {
            repository.seedInitialDataIfEmpty()
            checkAndInitLanceBinFile()
            refreshSqliteDiagnostics()
        }

        viewModelScope.launch {
            combine(
                repository.recordingsCount,
                repository.syncLogsCount,
                repository.macrosCount,
                savedGoogleAccounts
            ) { _, _, _, _ -> Unit }
                .collect {
                    refreshSqliteDiagnostics()
                }
        }

        viewModelScope.launch {
            LocalAudioRecordingService.serviceState.collect { svc ->
                recorderState.value = recorderState.value.copy(
                    isRecording = svc.isRecording,
                    isPaused = svc.isPaused,
                    durationSeconds = svc.durationSeconds,
                    liveAmplitudes = svc.liveAmplitudes,
                    recordingName = svc.currentFileName.ifBlank { recorderState.value.recordingName },
                    qualityProfile = if (svc.isRecording) svc.qualityProfile else selectedQualityProfile.value,
                    isForegroundServiceActive = svc.isServiceRunning,
                    fileSizeBytes = svc.fileSizeBytes,
                    currentFileName = svc.currentFileName,
                    errorMessage = svc.errorMessage
                )
            }
        }

        viewModelScope.launch {
            LocalAudioRecordingService.completedEvents.collect { event ->
                lastSavedRecordingFile.value = event.file
                val shouldAutoSync = (isAutoSyncEnabled.value || rcloneParams.value.autoSyncOnRecord) &&
                    driveAccountState.value.isDriveAuthorized
                if (shouldAutoSync) {
                    runRcloneSync(event.recording, rcloneParams.value.remotePath)
                }
            }
        }

        viewModelScope.launch {
            driveAccountState
                .map { it.hasValidToken }
                .distinctUntilChanged()
                .filter { it }
                .collect {
                    refreshDriveStatusAndFiles(silent = true)
                }
        }
    }

    fun setTab(tab: NavigationTab) {
        currentTab.value = tab
    }

    fun toggleLanguage() {
        val next = if (appLanguage.value == AppLanguage.FR) AppLanguage.EN else AppLanguage.FR
        appLanguage.value = next
        val msg = if (next == AppLanguage.FR) "Version Française activée" else "English Version active"
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setQualityProfile(profile: AudioQualityProfile) {
        if (recorderState.value.isRecording) return
        selectedQualityProfile.value = profile
        recorderState.value = recorderState.value.copy(qualityProfile = profile)
    }

    fun startRecording(
        customName: String? = null,
        qualityProfile: AudioQualityProfile = selectedQualityProfile.value
    ) {
        if (recorderState.value.isRecording) return
        selectedQualityProfile.value = qualityProfile
        LocalAudioRecordingService.startRecording(getApplication(), customName, qualityProfile)
    }

    fun togglePauseRecording() {
        val current = recorderState.value
        if (!current.isRecording) return
        if (current.isPaused) LocalAudioRecordingService.resumeRecording(getApplication())
        else LocalAudioRecordingService.pauseRecording(getApplication())
    }

    fun stopAndSaveRecording() {
        if (!recorderState.value.isRecording) return
        LocalAudioRecordingService.stopRecording(getApplication())
    }

    fun cancelRecording() {
        if (!recorderState.value.isRecording) return
        LocalAudioRecordingService.cancelRecording(getApplication())
    }

    fun togglePlayPause(recording: AudioRecording) {
        val current = playerState.value
        if (current.playingRecordingId == recording.id && current.isPlaying) {
            playbackJob?.cancel()
            playerState.value = current.copy(isPlaying = false)
        } else {
            playbackJob?.cancel()
            val startPos = if (current.playingRecordingId == recording.id) current.currentPositionSeconds else 0
            playerState.value = PlayerState(recording.id, true, startPos, current.playbackSpeed)
            playbackJob = viewModelScope.launch {
                val intervalMs = (1000 / playerState.value.playbackSpeed).toLong().coerceAtLeast(250L)
                while (playerState.value.isPlaying && playerState.value.playingRecordingId == recording.id) {
                    delay(intervalMs)
                    val next = playerState.value.currentPositionSeconds + 1
                    if (next >= recording.durationSeconds) {
                        playerState.value = playerState.value.copy(isPlaying = false, currentPositionSeconds = recording.durationSeconds)
                        break
                    } else {
                        playerState.value = playerState.value.copy(currentPositionSeconds = next)
                    }
                }
            }
        }
    }

    fun selectStreamChannel(channel: StreamChannel) {
        activeStreamChannel.value = channel
        isStreamPlaying.value = true
    }

    fun addCustomChannel(name: String, url: String, category: String) {
        if (url.isBlank()) return
        val newChannel = StreamChannel(
            id = "custom_" + System.currentTimeMillis(),
            name = name.ifBlank { "Flux Direct FR Personnalisé" },
            description = "Flux personnalisé ajouté par l'utilisateur",
            url = url.trim(),
            category = category.ifBlank { "Direct FR" },
            resolution = "HLS 1080p",
            badge = "PERSO",
            epgProgram = "Flux live"
        )
        streamChannelsList.value = streamChannelsList.value + newChannel
        activeStreamChannel.value = newChannel
        isStreamPlaying.value = true
    }

    fun toggleAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            driveAuthManager.saveAutoSyncPreference(enabled)
            rcloneParams.value = rcloneParams.value.copy(autoSyncOnRecord = enabled)
            GoogleDriveSyncWorker.schedulePeriodicSync(getApplication(), rcloneParams.value.wifiOnlyConstraint)
        }
    }

    fun toggleAutoLogin(enabled: Boolean) {
        viewModelScope.launch {
            driveAuthManager.saveAutoLoginPreference(enabled)
        }
    }

    fun enterLocalOfflineMode() {
        isLocalOfflineMode.value = true
    }

    fun promptRealAccountConnection() {
        isLocalOfflineMode.value = false
    }

    fun attemptAutoGoogleSignIn(activityContext: Context) {
        viewModelScope.launch {
            driveAuthManager.attemptAutoSignIn(activityContext, rcloneParams.value.driveScope)
                .onSuccess {
                    isLocalOfflineMode.value = false
                    if (it.hasValidToken) refreshDriveStatusAndFiles(silent = true)
                }
        }
    }

    fun signInWithGoogle(activityContext: Context, alsoAuthorizeDrive: Boolean = true) {
        viewModelScope.launch {
            driveAuthManager.signInAndAuthorize(
                activityContext = activityContext,
                driveScope = rcloneParams.value.driveScope,
                alsoAuthorizeDrive = alsoAuthorizeDrive
            )
                .onSuccess { state ->
                    if (state.isSignedIn) {
                        isLocalOfflineMode.value = false
                    }
                    if (state.hasValidToken) {
                        refreshDriveStatusAndFiles(silent = false)
                        Toast.makeText(getApplication(), "Mode Réel actif: ${state.email ?: "Compte Google"}", Toast.LENGTH_SHORT).show()
                    } else if (state.isSignedIn) {
                        Toast.makeText(getApplication(), "Connecté: ${state.email ?: "Compte Google"}", Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure { err ->
                    Toast.makeText(getApplication(), err.message ?: "Connexion Google requise", Toast.LENGTH_LONG).show()
                }
        }
    }

    fun connectWithGoogleOAuthDirect(activityContext: Context) {
        viewModelScope.launch {
            driveAuthManager.connectViaOAuthConsent(activityContext, rcloneParams.value.driveScope)
                .onSuccess { state ->
                    if (state.isSignedIn) isLocalOfflineMode.value = false
                    if (state.hasValidToken) {
                        refreshDriveStatusAndFiles(silent = false)
                        Toast.makeText(getApplication(), "OAuth2 Google connecté!", Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure { err ->
                    Toast.makeText(getApplication(), err.message ?: "Autorisation OAuth2 requise", Toast.LENGTH_LONG).show()
                }
        }
    }

    fun handleGoogleSignInIntentResult(data: Intent?) {
        viewModelScope.launch {
            driveAuthManager.handleGoogleSignInIntentResult(data, rcloneParams.value.driveScope)
                .onSuccess { state ->
                    if (state.isSignedIn) isLocalOfflineMode.value = false
                    if (state.hasValidToken) {
                        refreshDriveStatusAndFiles(silent = false)
                    }
                    Toast.makeText(getApplication(), "Connecté: ${state.email ?: "Google"}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(getApplication(), err.message ?: "Connexion Google annulée", Toast.LENGTH_LONG).show()
                }
        }
    }

    fun consumePendingGoogleSignInIntent() {
        driveAuthManager.consumePendingGoogleSignInIntent()
    }

    fun verifyLiveGoogleConnection() {
        viewModelScope.launch {
            isVerifyingLive.value = true
            driveAuthManager.verifyLiveGoogleConnection(rcloneParams.value.driveScope)
                .onSuccess { state ->
                    refreshDriveStatusAndFiles(silent = false)
                    Toast.makeText(
                        getApplication(),
                        "Session vérifiée en direct: ${state.email ?: "Google"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .onFailure { err ->
                    Toast.makeText(
                        getApplication(),
                        err.message ?: "Échec de vérification en direct",
                        Toast.LENGTH_LONG
                    ).show()
                }
            isVerifyingLive.value = false
        }
    }

    fun switchGoogleAccount(account: GoogleAccountEntity, activityContext: Context) {
        viewModelScope.launch {
            driveAuthManager.switchSavedAccount(account)
            isLocalOfflineMode.value = false
            driveAuthManager.authorizeGoogleDrive(activityContext, rcloneParams.value.driveScope)
                .onSuccess { refreshDriveStatusAndFiles(silent = false) }
        }
    }

    fun removeSavedGoogleAccount(email: String) {
        viewModelScope.launch {
            if (driveAccountState.value.email == email) {
                driveAuthManager.signOut()
                remoteDriveFiles.value = emptyList()
            }
            repository.removeGoogleAccount(email)
            refreshSqliteDiagnostics()
        }
    }

    fun authorizeGoogleDrive(activityContext: Context) {
        viewModelScope.launch {
            driveAuthManager.authorizeGoogleDrive(activityContext, rcloneParams.value.driveScope)
                .onSuccess { refreshDriveStatusAndFiles(silent = false) }
                .onFailure { err ->
                    Toast.makeText(getApplication(), err.message ?: "Autorisation requise", Toast.LENGTH_LONG).show()
                }
        }
    }

    fun handleDriveAuthorizationIntentResult(data: Intent?) {
        viewModelScope.launch {
            driveAuthManager.handleAuthorizationIntentResult(data)
                .onSuccess { state ->
                    if (state.isSignedIn) isLocalOfflineMode.value = false
                    refreshDriveStatusAndFiles(silent = false)
                }
        }
    }

    fun consumePendingAuthResolution() {
        driveAuthManager.consumePendingResolution()
    }

    fun applyManualOAuthToken(rawToken: String) {
        if (rawToken.isBlank()) return
        viewModelScope.launch {
            driveAuthManager.setManualAccessToken(rawToken)
            refreshDriveStatusAndFiles(silent = false)
        }
    }

    fun signOutGoogleDrive() {
        viewModelScope.launch {
            driveAuthManager.signOut()
            remoteDriveFiles.value = emptyList()
            refreshSqliteDiagnostics()
        }
    }

    fun refreshSqliteDiagnostics() {
        viewModelScope.launch {
            sqliteDiagnostics.value = runCatching {
                repository.inspectSqliteDatabase(getApplication())
            }.getOrNull()
        }
    }

    fun clearSyncLogs() {
        viewModelScope.launch {
            repository.clearSyncLogs()
            refreshSqliteDiagnostics()
            Toast.makeText(getApplication(), "Journaux SQLite purgés", Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun refreshDriveStatusAndFiles(silent: Boolean = true): Boolean {
        val token = resolveAccessToken() ?: return false
        isLoadingRemoteFiles.value = true
        return try {
            executeDriveStatusAndFilesRefresh(token)
            true
        } catch (e: DriveApiException) {
            if (e.isAuthError && !driveAuthManager.accountState.value.isManualToken) {
                val renewed = driveAuthManager.requestDriveAuthorizationSilent(rcloneParams.value.driveScope)
                if (!renewed.isNullOrBlank()) {
                    return try {
                        executeDriveStatusAndFilesRefresh(renewed)
                        true
                    } catch (retryErr: DriveApiException) {
                        if (retryErr.isAuthError) driveAuthManager.markTokenInvalid(retryErr.message)
                        false
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            if (e.isAuthError) driveAuthManager.markTokenInvalid(e.message)
            false
        } catch (_: Exception) {
            false
        } finally {
            isLoadingRemoteFiles.value = false
        }
    }

    private suspend fun executeDriveStatusAndFilesRefresh(token: String) {
        val params = rcloneParams.value
        val check = driveSyncManager.verifyConnectionAndQuota(token, params.remotePath, params.rootFolderId)
        driveAuthManager.updateFromDriveAbout(
            email = check.userEmail,
            displayName = check.userDisplayName,
            usedBytes = check.storageUsedBytes,
            limitBytes = check.storageLimitBytes,
            folderId = check.targetFolderId,
            folderPath = params.remotePath
        )
        remoteDriveFiles.value = driveSyncManager.listRemoteFilesInFolder(token, check.targetFolderId)
    }

    fun refreshRemoteFiles() {
        viewModelScope.launch { refreshDriveStatusAndFiles(silent = false) }
    }

    fun deleteRemoteDriveFile(remoteFile: DriveRemoteFile) {
        viewModelScope.launch {
            val token = resolveAccessToken() ?: return@launch
            runCatching {
                driveSyncManager.deleteRemoteFile(token, remoteFile.id)
                remoteDriveFiles.value = remoteDriveFiles.value.filterNot { it.id == remoteFile.id }
            }
        }
    }

    private suspend fun resolveAccessToken(): String? {
        val current = driveAuthManager.accountState.value
        if (current.hasValidToken) return current.accessToken
        return driveAuthManager.requestDriveAuthorizationSilent(rcloneParams.value.driveScope)
    }

    fun runRcloneSync(
        recording: AudioRecording,
        destinationFolder: String = rcloneParams.value.remotePath
    ) {
        if (isSyncingActive.value) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            isSyncingActive.value = true
            syncProgressPercent.value = 0
            activeSyncCommand.value = "gdrive upload ${recording.fileName} -> $destinationFolder"
            performSingleRecordingUpload(recording, destinationFolder)
            isSyncingActive.value = false
            uploadProgress.value = null
            activeSyncCommand.value = ""
        }
    }

    private suspend fun performSingleRecordingUpload(
        recording: AudioRecording,
        destinationFolder: String
    ): Boolean {
        val localFile = File(recording.localPath)
        val cmd = "gdrive upload ${recording.fileName} -> $destinationFolder"
        if (!localFile.exists() || localFile.length() == 0L) {
            repository.logSyncOperation(recording.id, cmd, "FAILED", 0, "0 B", "Fichier local introuvable")
            return false
        }
        val token = resolveAccessToken() ?: run {
            repository.logSyncOperation(recording.id, cmd, "FAILED", 0, "0 B", "Autorisation Drive requise")
            return false
        }
        if (rcloneParams.value.wifiOnlyConstraint && !isUnmeteredWifiConnected()) {
            repository.logSyncOperation(recording.id, cmd, "PENDING", 0, "0 B", "Wi-Fi requis")
            return false
        }
        return try {
            val res = driveSyncManager.uploadFile(token, localFile, destinationFolder, rcloneParams.value.rootFolderId) { prog ->
                syncProgressPercent.value = prog.percent
                uploadProgress.value = prog
            }
            repository.updateRecording(
                recording.copy(
                    isSynced = true,
                    syncStatus = "CLOUD_SYNCED",
                    cloudPath = res.cloudPath,
                    driveFileId = res.fileId,
                    driveWebLink = res.webViewLink
                )
            )
            repository.logSyncOperation(recording.id, cmd, "SUCCESS", 100, formatBytes(res.sizeBytes))
            refreshDriveStatusAndFiles(silent = true)
            true
        } catch (e: Exception) {
            repository.updateRecording(recording.copy(syncStatus = "ERROR"))
            repository.logSyncOperation(recording.id, cmd, "FAILED", 0, "0 B", e.message)
            false
        }
    }

    fun batchSyncAllPending() {
        val pending = recordings.value.filter { !it.isSynced }
        if (pending.isEmpty() || isSyncingActive.value) return
        viewModelScope.launch {
            isSyncingActive.value = true
            for (rec in pending) {
                performSingleRecordingUpload(rec, rcloneParams.value.remotePath)
            }
            isSyncingActive.value = false
            uploadProgress.value = null
        }
    }

    fun updateRcloneParams(params: RcloneParams) {
        rcloneParams.value = params
    }

    fun selectMacroTargetRecording(recordingId: Long?) {
        selectedMacroRecordingId.value = recordingId
    }

    fun triggerMacro(
        macro: CommandMacro,
        mode: MacroExecutionMode = MacroExecutionMode.LOCAL_SHELL
    ) {
        if (isMacroExecuting.value) return
        val targetRec = recordings.value.firstOrNull { it.id == selectedMacroRecordingId.value }
            ?: recordings.value.firstOrNull()

        viewModelScope.launch {
            isMacroExecuting.value = true
            val result = when (mode) {
                MacroExecutionMode.LOCAL_SHELL -> macroExecutor.executeLocalShell(
                    macro = macro,
                    recording = targetRec,
                    remotePath = rcloneParams.value.remotePath
                )
                MacroExecutionMode.TERMUX_INTENT -> macroExecutor.dispatchToTermuxOrClipboard(
                    macro = macro,
                    recording = targetRec,
                    remotePath = rcloneParams.value.remotePath
                )
            }
            macroExecutionResult.value = result
            isMacroExecuting.value = false

            val statusLabel = if (result.isSuccess) "SUCCESS" else "FAILED"
            val summary = if (result.isSuccess) {
                "Exit ${result.exitCode} (${result.durationMs}ms)"
            } else {
                "Exit ${result.exitCode}"
            }
            repository.logSyncOperation(
                recordingId = targetRec?.id,
                command = result.resolvedScript.take(180),
                status = statusLabel,
                progress = if (result.isSuccess) 100 else 0,
                bytes = summary,
                errorMsg = result.stderr.takeIf { !result.isSuccess && it.isNotBlank() }
            )
            Toast.makeText(
                getApplication(),
                if (result.isSuccess) "Script exécuté: ${macro.name}" else "Échec script (${result.exitCode})",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun runAdHocMacroScript(
        name: String,
        scriptText: String,
        mode: MacroExecutionMode = MacroExecutionMode.LOCAL_SHELL
    ) {
        if (scriptText.isBlank()) return
        val transientMacro = CommandMacro(
            name = name.ifBlank { "Script Audio Temporaire" },
            category = "SHELL",
            commandText = scriptText.trim(),
            description = "Exécution directe depuis l'éditeur"
        )
        triggerMacro(transientMacro, mode)
    }

    fun addMacro(name: String, category: String, commandText: String, description: String) {
        if (name.isBlank() || commandText.isBlank()) return
        viewModelScope.launch {
            repository.insertMacro(
                CommandMacro(
                    name = name.trim(),
                    category = category.ifBlank { "TERMUX" }.uppercase(Locale.ROOT),
                    commandText = commandText.trim(),
                    description = description.ifBlank { "Script post-traitement audio" }
                )
            )
            Toast.makeText(getApplication(), "Macro sauvegardée dans SQLite", Toast.LENGTH_SHORT).show()
        }
    }

    fun updateMacro(macro: CommandMacro) {
        if (macro.name.isBlank() || macro.commandText.isBlank()) return
        viewModelScope.launch {
            repository.updateMacro(
                macro.copy(
                    name = macro.name.trim(),
                    category = macro.category.ifBlank { "TERMUX" }.uppercase(Locale.ROOT),
                    commandText = macro.commandText.trim(),
                    description = macro.description.ifBlank { "Script post-traitement audio" }
                )
            )
            Toast.makeText(getApplication(), "Macro mise à jour", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyMacroScriptToClipboard(macro: CommandMacro) {
        val targetRec = recordings.value.firstOrNull { it.id == selectedMacroRecordingId.value }
            ?: recordings.value.firstOrNull()
        val resolved = macroExecutor.resolveScript(macro.commandText, targetRec, rcloneParams.value.remotePath)
        macroExecutor.copyToClipboard(macro.name, resolved)
        Toast.makeText(getApplication(), "Script copié dans le presse-papiers", Toast.LENGTH_SHORT).show()
    }

    fun clearMacroConsole() {
        macroExecutionResult.value = null
    }

    fun isTermuxAvailable(): Boolean = macroExecutor.isTermuxInstalled()

    fun toggleFavoriteMacro(macro: CommandMacro) {
        viewModelScope.launch { repository.toggleFavoriteMacro(macro.id, macro.isFavorite) }
    }

    fun deleteMacro(macro: CommandMacro) {
        viewModelScope.launch { repository.deleteMacro(macro.id) }
    }

    fun deleteRecording(recording: AudioRecording) {
        viewModelScope.launch {
            repository.deleteRecording(recording.id)
            runCatching { File(recording.localPath).delete() }
        }
    }

    fun analyzeRecordingWithAi(recording: AudioRecording, customPrompt: String? = null) {
        isAiAnalyzing.value = true
        viewModelScope.launch {
            val result = repository.generateAiSummary(recording, BuildConfig.GEMINI_API_KEY, customPrompt)
            aiAnalysisResult.value = result
            isAiAnalyzing.value = false
            repository.updateRecording(recording.copy(aiSummary = result))
        }
    }

    fun uploadAuxiliaryFileToDrive(file: File) {
        if (!file.exists() || !file.isFile) {
            Toast.makeText(getApplication(), "Fichier introuvable: ${file.name}", Toast.LENGTH_SHORT).show()
            return
        }
        viewModelScope.launch {
            val token = resolveAccessToken()
            if (token.isNullOrBlank()) {
                Toast.makeText(getApplication(), "Connectez Google Drive dans Sync pour téléverser ${file.name}.", Toast.LENGTH_LONG).show()
                return@launch
            }
            isSyncingActive.value = true
            activeSyncCommand.value = "gdrive upload ${file.name} -> gdrive:/Z-CORE/AI23N/"
            try {
                val res = driveSyncManager.uploadFile(
                    accessToken = token,
                    localFile = file,
                    targetFolderPath = "gdrive:/Z-CORE/AI23N/",
                    rootFolderId = rcloneParams.value.rootFolderId
                ) { prog ->
                    syncProgressPercent.value = prog.percent
                    uploadProgress.value = prog
                }
                repository.logSyncOperation(null, "gdrive upload ${file.name}", "SUCCESS", 100, formatBytes(res.sizeBytes))
                refreshDriveStatusAndFiles(silent = true)
                Toast.makeText(getApplication(), "${file.name} envoyé sur Google Drive!", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "Échec upload ${file.name}: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isSyncingActive.value = false
                uploadProgress.value = null
                activeSyncCommand.value = ""
            }
        }
    }

    private fun checkAndInitLanceBinFile() {
        val dir = File(getApplication<Application>().filesDir, "storage").apply { mkdirs() }
        val file = File(dir, "LANCE_BIN.HTML")
        if (!file.exists()) {
            file.writeText("<!DOCTYPE html><html><body><h1>LANCE_BIN // Z-CORE</h1></body></html>")
        }
        lanceBinState.value = LanceBinFileState(
            fileName = "LANCE_BIN.HTML",
            localPath = file.absolutePath,
            existsLocally = true,
            fileSizeKb = file.length() / 1024f,
            lastUpdated = file.lastModified(),
            content = runCatching { file.readText() }.getOrDefault("")
        )
    }

    fun uploadLanceBinFile() {
        val file = File(getApplication<Application>().filesDir, "storage/LANCE_BIN.HTML")
        if (file.exists()) uploadAuxiliaryFileToDrive(file)
    }

    private fun isUnmeteredWifiConnected(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
