package com.example.data.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GeminiAiUiState
import com.example.data.ai.GeminiAudioAiService
import com.example.data.ai.GeminiChatMessage
import com.example.data.audio.AudioQualityProfile
import com.example.data.cloud.DriveAccountState
import com.example.data.cloud.DriveApiException
import com.example.data.cloud.DrivePathUtils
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
import com.example.ui.components.WaveformScrubberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0,
    val currentPositionSeconds: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val isLooping: Boolean = false,
    val isRealMediaPlayback: Boolean = false,
    val playbackError: String? = null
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
    private val geminiAiService = GeminiAudioAiService()
    private val appPrefs = application.getSharedPreferences("zcore_settings", Context.MODE_PRIVATE)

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

    val appLanguage = MutableStateFlow(
        if (appPrefs.getString("app_lang", "FR") == "EN") AppLanguage.EN else AppLanguage.FR
    )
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

    val selectedPlaybackRecordingId = MutableStateFlow<Long?>(null)
    val selectedPlaybackRecording: StateFlow<AudioRecording?> = combine(
        recordings,
        selectedPlaybackRecordingId
    ) { list, selectedId ->
        selectedId?.let { id -> list.firstOrNull { it.id == id } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val detailWaveformSamples = MutableStateFlow<List<Int>>(emptyList())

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
    val geminiUiState = MutableStateFlow<GeminiAiUiState>(GeminiAiUiState.Idle)
    val geminiChatState = MutableStateFlow<GeminiAiUiState>(GeminiAiUiState.Idle)
    val geminiChatMessages = MutableStateFlow<List<GeminiChatMessage>>(emptyList())

    private var playbackJob: Job? = null
    private var syncJob: Job? = null
    private var aiJob: Job? = null
    private var aiChatJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var loadedMediaRecordingId: Long? = null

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
        setLanguage(next)
    }

    fun setLanguage(lang: AppLanguage) {
        appLanguage.value = lang
        appPrefs.edit().putString("app_lang", lang.name).apply()
        val msg = if (lang == AppLanguage.FR) "Version Française activée" else "English Version active"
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

    fun openPlaybackDetail(recording: AudioRecording) {
        selectedPlaybackRecordingId.value = recording.id
        viewModelScope.launch {
            val csvSamples = WaveformScrubberUtils.parseWaveformCsv(recording.waveformData)
            detailWaveformSamples.value = csvSamples
            val localFile = File(recording.localPath)
            val hasRealFile = localFile.exists() && localFile.isFile && localFile.length() > 44L
            if (hasRealFile) {
                val wavPeaks = withContext(Dispatchers.IO) {
                    WaveformScrubberUtils.extractWavPeaks(localFile, barCount = 56)
                }
                if (wavPeaks != null && selectedPlaybackRecordingId.value == recording.id) {
                    detailWaveformSamples.value = wavPeaks
                }
            }
            if (playerState.value.playingRecordingId != recording.id) {
                releaseMediaPlayer()
                val fallbackDurationMs = (recording.durationSeconds.coerceAtLeast(1)) * 1000
                playerState.value = playerState.value.copy(
                    playingRecordingId = recording.id,
                    isPlaying = false,
                    currentPositionMs = 0,
                    durationMs = fallbackDurationMs,
                    currentPositionSeconds = 0,
                    isRealMediaPlayback = hasRealFile,
                    playbackError = null
                )
            }
        }
    }

    fun closePlaybackDetail() {
        selectedPlaybackRecordingId.value = null
    }

    fun togglePlayPause(recording: AudioRecording) {
        val current = playerState.value
        val isSame = current.playingRecordingId == recording.id
        if (isSame && current.isPlaying) {
            pausePlayback()
            return
        }

        val localFile = File(recording.localPath)
        val hasRealFile = localFile.exists() && localFile.isFile && localFile.length() > 44L
        val fallbackDurationMs = (recording.durationSeconds.coerceAtLeast(1)) * 1000

        if (hasRealFile) {
            startRealMediaPlayback(recording, localFile, fallbackDurationMs, resumeIfSame = isSame)
        } else {
            startTimelinePlayback(recording, fallbackDurationMs, resumeIfSame = isSame)
        }
    }

    private fun pausePlayback() {
        playbackJob?.cancel()
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }
        val posMs = runCatching { mediaPlayer?.currentPosition }.getOrNull()
            ?: playerState.value.currentPositionMs
        playerState.value = playerState.value.copy(
            isPlaying = false,
            currentPositionMs = posMs,
            currentPositionSeconds = posMs / 1000
        )
    }

    private fun startRealMediaPlayback(
        recording: AudioRecording,
        file: File,
        fallbackDurationMs: Int,
        resumeIfSame: Boolean
    ) {
        try {
            playbackJob?.cancel()
            val player = if (resumeIfSame && mediaPlayer != null && loadedMediaRecordingId == recording.id) {
                mediaPlayer!!
            } else {
                releaseMediaPlayer()
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    isLooping = playerState.value.isLooping
                    setOnCompletionListener {
                        if (!playerState.value.isLooping) {
                            playbackJob?.cancel()
                            val totalMs = runCatching { duration }.getOrDefault(fallbackDurationMs)
                            playerState.value = playerState.value.copy(
                                isPlaying = false,
                                currentPositionMs = 0,
                                durationMs = totalMs.coerceAtLeast(1000),
                                currentPositionSeconds = 0
                            )
                        }
                    }
                }.also {
                    mediaPlayer = it
                    loadedMediaRecordingId = recording.id
                }
            }

            val totalMs = runCatching { player.duration }.getOrDefault(fallbackDurationMs).coerceAtLeast(1000)
            val resumeTargetMs = if (resumeIfSame) {
                playerState.value.currentPositionMs.coerceIn(0, totalMs)
            } else {
                0
            }
            if (abs(player.currentPosition - resumeTargetMs) > 120) {
                player.seekTo(resumeTargetMs)
            }
            applyMediaPlayerSpeed(player, playerState.value.playbackSpeed)
            player.isLooping = playerState.value.isLooping
            player.start()

            playerState.value = playerState.value.copy(
                playingRecordingId = recording.id,
                isPlaying = true,
                currentPositionMs = resumeTargetMs,
                durationMs = totalMs,
                currentPositionSeconds = resumeTargetMs / 1000,
                isRealMediaPlayback = true,
                playbackError = null
            )

            playbackJob = viewModelScope.launch {
                while (playerState.value.isPlaying && playerState.value.playingRecordingId == recording.id) {
                    delay(50L)
                    val mp = mediaPlayer ?: break
                    val pos = runCatching { mp.currentPosition }.getOrDefault(playerState.value.currentPositionMs)
                    val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                    if (!playing && !playerState.value.isLooping) {
                        playerState.value = playerState.value.copy(
                            isPlaying = false,
                            currentPositionMs = 0,
                            currentPositionSeconds = 0
                        )
                        break
                    }
                    playerState.value = playerState.value.copy(
                        currentPositionMs = pos.coerceIn(0, totalMs),
                        durationMs = totalMs,
                        currentPositionSeconds = pos / 1000
                    )
                }
            }
        } catch (e: Exception) {
            releaseMediaPlayer()
            startTimelinePlayback(
                recording = recording,
                fallbackDurationMs = fallbackDurationMs,
                resumeIfSame = resumeIfSame,
                errorNotice = "Lecture aperçu (codec indisponible: ${e.localizedMessage ?: "erreur"})"
            )
        }
    }

    private fun startTimelinePlayback(
        recording: AudioRecording,
        fallbackDurationMs: Int,
        resumeIfSame: Boolean,
        errorNotice: String? = null
    ) {
        releaseMediaPlayer()
        playbackJob?.cancel()
        val totalMs = fallbackDurationMs.coerceAtLeast(1000)
        val startMs = if (resumeIfSame && playerState.value.currentPositionMs < totalMs) {
            playerState.value.currentPositionMs.coerceIn(0, totalMs)
        } else {
            0
        }
        playerState.value = playerState.value.copy(
            playingRecordingId = recording.id,
            isPlaying = true,
            currentPositionMs = startMs,
            durationMs = totalMs,
            currentPositionSeconds = startMs / 1000,
            isRealMediaPlayback = false,
            playbackError = errorNotice
        )

        playbackJob = viewModelScope.launch {
            val tickMs = 80L
            while (playerState.value.isPlaying && playerState.value.playingRecordingId == recording.id) {
                delay(tickMs)
                val stepMs = (tickMs * playerState.value.playbackSpeed).roundToInt().coerceAtLeast(40)
                val nextMs = playerState.value.currentPositionMs + stepMs
                if (nextMs >= totalMs) {
                    if (playerState.value.isLooping) {
                        playerState.value = playerState.value.copy(
                            currentPositionMs = 0,
                            currentPositionSeconds = 0
                        )
                    } else {
                        playerState.value = playerState.value.copy(
                            isPlaying = false,
                            currentPositionMs = totalMs,
                            currentPositionSeconds = totalMs / 1000
                        )
                        break
                    }
                } else {
                    playerState.value = playerState.value.copy(
                        currentPositionMs = nextMs,
                        currentPositionSeconds = nextMs / 1000
                    )
                }
            }
        }
    }

    fun seekToFraction(recording: AudioRecording, fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val current = playerState.value
        val totalMs = if (current.playingRecordingId == recording.id && current.durationMs > 0) {
            current.durationMs
        } else {
            recording.durationSeconds.coerceAtLeast(1) * 1000
        }
        val targetMs = (clamped * totalMs).roundToInt().coerceIn(0, totalMs)

        if (loadedMediaRecordingId == recording.id) {
            runCatching { mediaPlayer?.seekTo(targetMs) }
        }
        playerState.value = current.copy(
            playingRecordingId = recording.id,
            currentPositionMs = targetMs,
            durationMs = totalMs,
            currentPositionSeconds = targetMs / 1000
        )
    }

    fun seekBySeconds(recording: AudioRecording, deltaSeconds: Int) {
        val current = playerState.value
        val totalMs = if (current.playingRecordingId == recording.id && current.durationMs > 0) {
            current.durationMs
        } else {
            recording.durationSeconds.coerceAtLeast(1) * 1000
        }
        val baseMs = if (current.playingRecordingId == recording.id) current.currentPositionMs else 0
        val targetMs = (baseMs + deltaSeconds * 1000).coerceIn(0, totalMs)
        seekToFraction(recording, targetMs.toFloat() / totalMs.toFloat())
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - playerState.value.playbackSpeed) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        playerState.value = playerState.value.copy(playbackSpeed = next)
        mediaPlayer?.let { mp ->
            applyMediaPlayerSpeed(mp, next)
        }
    }

    fun togglePlaybackLoop() {
        val next = !playerState.value.isLooping
        playerState.value = playerState.value.copy(isLooping = next)
        runCatching { mediaPlayer?.isLooping = next }
    }

    private fun applyMediaPlayerSpeed(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = player.isPlaying
                player.playbackParams = player.playbackParams.setSpeed(speed)
                if (!wasPlaying && player.isPlaying) {
                    player.pause()
                }
            }
        }
    }

    private fun releaseMediaPlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        loadedMediaRecordingId = null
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

    fun updateDriveRemoteFolder(rawPath: String) {
        val trimmed = rawPath.trim().ifBlank { "gdrive:/Z-CORE/Captures/" }
        val normalized = when {
            trimmed.startsWith("gdrive:/") -> trimmed
            trimmed.startsWith("/") -> "gdrive:$trimmed"
            else -> "gdrive:/$trimmed"
        }.let { if (it.endsWith("/")) it else "$it/" }
        rcloneParams.value = rcloneParams.value.copy(remotePath = normalized)
        if (driveAccountState.value.hasValidToken) {
            viewModelScope.launch { refreshDriveStatusAndFiles(silent = false) }
        }
        Toast.makeText(getApplication(), "Dossier Drive: $normalized", Toast.LENGTH_SHORT).show()
    }

    fun toggleWifiOnlySync(wifiOnly: Boolean) {
        rcloneParams.value = rcloneParams.value.copy(wifiOnlyConstraint = wifiOnly)
        GoogleDriveSyncWorker.schedulePeriodicSync(getApplication(), wifiOnly)
        Toast.makeText(
            getApplication(),
            if (wifiOnly) "Sync Google Drive limitée au Wi-Fi" else "Sync Google Drive autorisée sur tout réseau",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun downloadRemoteDriveFileToLocal(remoteFile: DriveRemoteFile) {
        if (isSyncingActive.value) return
        viewModelScope.launch {
            val token = resolveAccessToken()
            if (token.isNullOrBlank()) {
                Toast.makeText(getApplication(), "Connectez Google Drive pour télécharger ${remoteFile.name}", Toast.LENGTH_LONG).show()
                return@launch
            }
            isSyncingActive.value = true
            syncProgressPercent.value = 0
            activeSyncCommand.value = "gdrive download ${remoteFile.name}"
            val cmd = "gdrive download ${remoteFile.name}"
            try {
                val recordingsDir = File(getApplication<Application>().filesDir, "recordings").apply { mkdirs() }
                val safeName = remoteFile.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "drive_${remoteFile.id}" }
                val destFile = File(recordingsDir, safeName)

                executeWithAuthRetry(token) { activeToken ->
                    driveSyncManager.downloadFile(
                        accessToken = activeToken,
                        fileId = remoteFile.id,
                        destinationFile = destFile,
                        expectedSizeBytes = remoteFile.sizeBytes
                    ) { prog ->
                        syncProgressPercent.value = prog.percent
                        uploadProgress.value = prog
                    }
                }

                val wavPeaks = withContext(Dispatchers.IO) {
                    WaveformScrubberUtils.extractWavPeaks(destFile, barCount = 32)
                }
                val peaksCsv = wavPeaks?.joinToString(",")
                val sizeMb = (destFile.length().toFloat() / (1024f * 1024f)).coerceAtLeast(0.01f)
                val existing = recordings.value.firstOrNull {
                    it.driveFileId == remoteFile.id ||
                        it.fileName.equals(remoteFile.name, ignoreCase = true) ||
                        it.fileName.equals(safeName, ignoreCase = true)
                }
                val cloudPath = DrivePathUtils.normalizeCloudFilePath(rcloneParams.value.remotePath, remoteFile.name)

                if (existing != null) {
                    repository.updateRecording(
                        existing.copy(
                            fileSizeMb = sizeMb,
                            localPath = destFile.absolutePath,
                            cloudPath = cloudPath,
                            isSynced = true,
                            syncStatus = "CLOUD_SYNCED",
                            driveFileId = remoteFile.id,
                            driveWebLink = remoteFile.webViewLink ?: existing.driveWebLink,
                            waveformData = peaksCsv ?: existing.waveformData
                        )
                    )
                } else {
                    repository.insertRecording(
                        AudioRecording(
                            title = remoteFile.name.substringBeforeLast('.').ifBlank { remoteFile.name },
                            fileName = safeName,
                            durationSeconds = 60,
                            fileSizeMb = sizeMb,
                            localPath = destFile.absolutePath,
                            cloudPath = cloudPath,
                            isSynced = true,
                            syncStatus = "CLOUD_SYNCED",
                            sourceStream = "Google Drive",
                            waveformData = peaksCsv ?: "25,55,80,45,70,90,60,35,65,85,50,30",
                            driveFileId = remoteFile.id,
                            driveWebLink = remoteFile.webViewLink
                        )
                    )
                }

                repository.logSyncOperation(existing?.id, cmd, "SUCCESS", 100, formatBytes(destFile.length()))
                refreshSqliteDiagnostics()
                Toast.makeText(getApplication(), "Téléchargé depuis Google Drive: ${remoteFile.name}", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                repository.logSyncOperation(null, cmd, "FAILED", 0, "0 B", e.message)
                Toast.makeText(getApplication(), "Échec téléchargement Drive: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isSyncingActive.value = false
                uploadProgress.value = null
                activeSyncCommand.value = ""
            }
        }
    }

    fun backupSqliteVaultToGoogleDrive() {
        if (isSyncingActive.value) return
        viewModelScope.launch {
            val token = resolveAccessToken()
            if (token.isNullOrBlank()) {
                Toast.makeText(getApplication(), "Connectez Google Drive pour sauvegarder SQLite.", Toast.LENGTH_LONG).show()
                return@launch
            }
            isSyncingActive.value = true
            syncProgressPercent.value = 30
            val cmd = "gdrive backup sqlite -> gdrive:/Z-CORE/Backup/zcore_sqlite_backup.json"
            activeSyncCommand.value = cmd
            try {
                val payload = JSONObject().apply {
                    put("schemaVersion", 1)
                    put("exportedAt", System.currentTimeMillis())
                    put("accountEmail", driveAccountState.value.email ?: "")
                    put("remotePath", rcloneParams.value.remotePath)
                    put("wifiOnlyConstraint", rcloneParams.value.wifiOnlyConstraint)
                    put("recordings", JSONArray().apply {
                        recordings.value.forEach { rec ->
                            put(JSONObject().apply {
                                put("title", rec.title)
                                put("fileName", rec.fileName)
                                put("durationSeconds", rec.durationSeconds)
                                put("fileSizeMb", rec.fileSizeMb.toDouble())
                                put("localPath", rec.localPath)
                                put("cloudPath", rec.cloudPath)
                                put("isSynced", rec.isSynced)
                                put("syncStatus", rec.syncStatus)
                                put("sourceStream", rec.sourceStream)
                                put("timestamp", rec.timestamp)
                                put("transcription", rec.transcription)
                                put("aiSummary", rec.aiSummary)
                                put("waveformData", rec.waveformData)
                                put("driveFileId", rec.driveFileId ?: "")
                                put("driveWebLink", rec.driveWebLink ?: "")
                            })
                        }
                    })
                    put("macros", JSONArray().apply {
                        macros.value.forEach { m ->
                            put(JSONObject().apply {
                                put("name", m.name)
                                put("category", m.category)
                                put("commandText", m.commandText)
                                put("description", m.description)
                                put("isFavorite", m.isFavorite)
                            })
                        }
                    })
                }.toString(2)

                syncProgressPercent.value = 65
                val res = executeWithAuthRetry(token) { activeToken ->
                    driveSyncManager.upsertJsonFile(
                        accessToken = activeToken,
                        fileName = SQLITE_BACKUP_FILENAME,
                        jsonContent = payload,
                        targetFolderPath = SQLITE_BACKUP_FOLDER,
                        rootFolderId = rcloneParams.value.rootFolderId
                    )
                }
                syncProgressPercent.value = 100
                repository.logSyncOperation(null, cmd, "SUCCESS", 100, formatBytes(res.sizeBytes))
                refreshDriveStatusAndFiles(silent = true)
                Toast.makeText(
                    getApplication(),
                    "Vault SQLite sauvegardé sur Google Drive (${recordings.value.size} audio, ${macros.value.size} macros)",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                repository.logSyncOperation(null, cmd, "FAILED", 0, "0 B", e.message)
                Toast.makeText(getApplication(), "Échec sauvegarde SQLite Drive: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isSyncingActive.value = false
                uploadProgress.value = null
                activeSyncCommand.value = ""
            }
        }
    }

    fun restoreSqliteVaultFromGoogleDrive() {
        if (isSyncingActive.value) return
        viewModelScope.launch {
            val token = resolveAccessToken()
            if (token.isNullOrBlank()) {
                Toast.makeText(getApplication(), "Connectez Google Drive pour restaurer SQLite.", Toast.LENGTH_LONG).show()
                return@launch
            }
            isSyncingActive.value = true
            syncProgressPercent.value = 35
            val cmd = "gdrive restore sqlite <- gdrive:/Z-CORE/Backup/zcore_sqlite_backup.json"
            activeSyncCommand.value = cmd
            try {
                val jsonText = executeWithAuthRetry(token) { activeToken ->
                    driveSyncManager.downloadJsonFileByName(
                        accessToken = activeToken,
                        fileName = SQLITE_BACKUP_FILENAME,
                        targetFolderPath = SQLITE_BACKUP_FOLDER,
                        rootFolderId = rcloneParams.value.rootFolderId
                    )
                }

                if (jsonText.isNullOrBlank()) {
                    repository.logSyncOperation(null, cmd, "FAILED", 0, "0 B", "Aucune sauvegarde sur Drive")
                    Toast.makeText(getApplication(), "Aucune sauvegarde SQLite trouvée dans $SQLITE_BACKUP_FOLDER", Toast.LENGTH_LONG).show()
                    return@launch
                }

                syncProgressPercent.value = 70
                val root = JSONObject(jsonText)
                val restoredRemotePath = root.optString("remotePath").takeIf { it.isNotBlank() }
                val restoredWifiOnly = root.optBoolean("wifiOnlyConstraint", rcloneParams.value.wifiOnlyConstraint)
                if (restoredRemotePath != null) {
                    rcloneParams.value = rcloneParams.value.copy(
                        remotePath = restoredRemotePath,
                        wifiOnlyConstraint = restoredWifiOnly
                    )
                }

                val existingRecordings = recordings.value
                var restoredRecs = 0
                val recArray = root.optJSONArray("recordings") ?: JSONArray()
                for (i in 0 until recArray.length()) {
                    val o = recArray.getJSONObject(i)
                    val fileName = o.optString("fileName")
                    val cloudPath = o.optString("cloudPath")
                    if (fileName.isBlank()) continue
                    val alreadyExists = existingRecordings.any {
                        it.fileName == fileName && it.cloudPath == cloudPath
                    }
                    if (!alreadyExists) {
                        repository.insertRecording(
                            AudioRecording(
                                title = o.optString("title", fileName),
                                fileName = fileName,
                                durationSeconds = o.optInt("durationSeconds", 0),
                                fileSizeMb = o.optDouble("fileSizeMb", 0.0).toFloat(),
                                localPath = o.optString("localPath", ""),
                                cloudPath = cloudPath,
                                isSynced = o.optBoolean("isSynced", false),
                                syncStatus = o.optString("syncStatus", "CLOUD_SYNCED"),
                                sourceStream = o.optString("sourceStream", "Google Drive Backup"),
                                timestamp = o.optLong("timestamp", System.currentTimeMillis()),
                                transcription = o.optString("transcription", ""),
                                aiSummary = o.optString("aiSummary", ""),
                                waveformData = o.optString("waveformData", "20,40,60,80,50,70,90,65,45,30"),
                                driveFileId = o.optString("driveFileId").takeIf { it.isNotBlank() },
                                driveWebLink = o.optString("driveWebLink").takeIf { it.isNotBlank() }
                            )
                        )
                        restoredRecs++
                    }
                }

                val existingMacros = macros.value
                var restoredMacros = 0
                val macroArray = root.optJSONArray("macros") ?: JSONArray()
                for (i in 0 until macroArray.length()) {
                    val o = macroArray.getJSONObject(i)
                    val name = o.optString("name")
                    val commandText = o.optString("commandText")
                    if (name.isBlank() || commandText.isBlank()) continue
                    val alreadyExists = existingMacros.any {
                        it.name == name && it.commandText == commandText
                    }
                    if (!alreadyExists) {
                        repository.insertMacro(
                            CommandMacro(
                                name = name,
                                category = o.optString("category", "TERMUX"),
                                commandText = commandText,
                                description = o.optString("description", "Macro restaurée depuis Google Drive"),
                                isFavorite = o.optBoolean("isFavorite", false)
                            )
                        )
                        restoredMacros++
                    }
                }

                syncProgressPercent.value = 100
                repository.logSyncOperation(
                    null,
                    cmd,
                    "SUCCESS",
                    100,
                    formatBytes(jsonText.toByteArray().size.toLong())
                )
                refreshSqliteDiagnostics()
                Toast.makeText(
                    getApplication(),
                    "Restauré depuis Google Drive: $restoredRecs audio(s), $restoredMacros macro(s)",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                repository.logSyncOperation(null, cmd, "FAILED", 0, "0 B", e.message)
                Toast.makeText(getApplication(), "Échec restauration SQLite Drive: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isSyncingActive.value = false
                uploadProgress.value = null
                activeSyncCommand.value = ""
            }
        }
    }

    private suspend fun <T> executeWithAuthRetry(
        initialToken: String,
        block: suspend (String) -> T
    ): T {
        return try {
            block(initialToken)
        } catch (e: DriveApiException) {
            if (e.isAuthError && !driveAuthManager.accountState.value.isManualToken) {
                val renewed = driveAuthManager.requestDriveAuthorizationSilent(rcloneParams.value.driveScope)
                if (!renewed.isNullOrBlank()) {
                    return block(renewed)
                }
            }
            if (e.isAuthError) driveAuthManager.markTokenInvalid(e.message)
            throw e
        }
    }

    companion object {
        private const val SQLITE_BACKUP_FOLDER = "gdrive:/Z-CORE/Backup/"
        private const val SQLITE_BACKUP_FILENAME = "zcore_sqlite_backup.json"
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
            if (playerState.value.playingRecordingId == recording.id) {
                playbackJob?.cancel()
                releaseMediaPlayer()
                playerState.value = PlayerState()
            }
            if (selectedPlaybackRecordingId.value == recording.id) {
                selectedPlaybackRecordingId.value = null
            }
            repository.deleteRecording(recording.id)
            runCatching { File(recording.localPath).delete() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        playbackJob?.cancel()
        releaseMediaPlayer()
    }

    fun analyzeRecordingWithAi(recording: AudioRecording, customPrompt: String? = null) {
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            geminiAiService.analyzeRecordingStream(
                recording = recording,
                customPrompt = customPrompt,
                language = appLanguage.value
            ).collect { state ->
                geminiUiState.value = state
                when (state) {
                    is GeminiAiUiState.Loading -> {
                        isAiAnalyzing.value = true
                    }
                    is GeminiAiUiState.Streaming -> {
                        isAiAnalyzing.value = true
                        aiAnalysisResult.value = state.text
                    }
                    is GeminiAiUiState.Success -> {
                        isAiAnalyzing.value = false
                        aiAnalysisResult.value = state.text
                        repository.updateRecording(recording.copy(aiSummary = state.text))
                    }
                    is GeminiAiUiState.Error -> {
                        isAiAnalyzing.value = false
                    }
                    GeminiAiUiState.Idle -> {
                        isAiAnalyzing.value = false
                    }
                }
            }
        }
    }

    fun sendGeminiChatMessage(message: String, contextRecording: AudioRecording?) {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return
        val historySnapshot = geminiChatMessages.value
        val userEntry = GeminiChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = trimmed
        )
        geminiChatMessages.value = historySnapshot + userEntry

        aiChatJob?.cancel()
        aiChatJob = viewModelScope.launch {
            geminiAiService.sendChatMessageStream(
                historyMessages = historySnapshot,
                userMessage = trimmed,
                contextRecording = contextRecording
            ).collect { state ->
                geminiChatState.value = state
                if (state is GeminiAiUiState.Success) {
                    geminiChatMessages.value = geminiChatMessages.value + GeminiChatMessage(
                        id = "m_${System.currentTimeMillis()}",
                        isUser = false,
                        text = state.text
                    )
                }
            }
        }
    }

    fun clearGeminiChat() {
        aiChatJob?.cancel()
        geminiChatMessages.value = emptyList()
        geminiChatState.value = GeminiAiUiState.Idle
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
