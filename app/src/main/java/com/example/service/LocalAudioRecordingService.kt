package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.audio.AudioQualityProfile
import com.example.data.audio.AudioRecorderHelper
import com.example.data.local.AppDatabase
import com.example.data.model.AudioRecording
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

data class LocalRecorderServiceState(
    val isServiceRunning: Boolean = false,
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val durationSeconds: Int = 0,
    val liveAmplitudes: List<Int> = emptyList(),
    val currentFileName: String = "",
    val qualityProfile: AudioQualityProfile = AudioQualityProfile.STUDIO_AAC_HQ,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null
)

data class RecordingCompletedEvent(
    val recording: AudioRecording,
    val file: File
)

class LocalAudioRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaRecorder: MediaRecorder? = null
    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null
    private var timerJob: Job? = null
    private var activeFile: File? = null
    private var activeProfile: AudioQualityProfile = AudioQualityProfile.STUDIO_AAC_HQ

    @Volatile
    private var isPausedFlag = false

    @Volatile
    private var isRunningFlag = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val customName = intent.getStringExtra(EXTRA_FILE_NAME)
                val profileName = intent.getStringExtra(EXTRA_PROFILE)
                val profile = runCatching {
                    AudioQualityProfile.valueOf(profileName ?: "")
                }.getOrDefault(AudioQualityProfile.STUDIO_AAC_HQ)
                beginRecording(customName, profile)
            }
            ACTION_PAUSE -> pauseRecordingInternal()
            ACTION_RESUME -> resumeRecordingInternal()
            ACTION_STOP -> stopAndSaveInternal()
            ACTION_CANCEL -> cancelRecordingInternal()
        }
        return START_NOT_STICKY
    }

    private fun beginRecording(customName: String?, profile: AudioQualityProfile) {
        if (isRunningFlag) return
        ensureNotificationChannel()
        val notification = buildNotification("Enregistrement audio en cours...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val targetFile = AudioRecorderHelper.createTargetFile(this, customName, profile)
        activeFile = targetFile
        activeProfile = profile
        isPausedFlag = false
        isRunningFlag = true

        _serviceState.value = LocalRecorderServiceState(
            isServiceRunning = true,
            isRecording = true,
            isPaused = false,
            durationSeconds = 0,
            liveAmplitudes = emptyList(),
            currentFileName = targetFile.name,
            qualityProfile = profile,
            fileSizeBytes = 0L,
            errorMessage = null
        )

        if (profile == AudioQualityProfile.MASTER_WAV_48K) {
            startPcmWavCapture(targetFile, profile)
        } else {
            startMediaRecorderCapture(targetFile, profile)
        }
        startElapsedTimer()
    }

    private fun startMediaRecorderCapture(file: File, profile: AudioQualityProfile) {
        try {
            val mr = AudioRecorderHelper.createMediaRecorder(this).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(profile.sampleRate)
                setAudioEncodingBitRate(profile.bitRate)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = mr

            captureJob = serviceScope.launch {
                while (isActive && isRunningFlag) {
                    delay(120)
                    if (!isPausedFlag) {
                        val amp = runCatching {
                            AudioRecorderHelper.normalizeMaxAmplitude(mr.maxAmplitude)
                        }.getOrDefault(8)
                        appendAmplitude(amp, file.length())
                    }
                }
            }
        } catch (e: Exception) {
            isRunningFlag = false
            _serviceState.value = _serviceState.value.copy(
                isRecording = false,
                isServiceRunning = false,
                errorMessage = "Micro indisponible: ${e.message}"
            )
            stopSelf()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startPcmWavCapture(file: File, profile: AudioQualityProfile) {
        captureJob = serviceScope.launch {
            val minBuf = AudioRecord.getMinBufferSize(
                profile.sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                profile.sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                _serviceState.value = _serviceState.value.copy(
                    isRecording = false,
                    isServiceRunning = false,
                    errorMessage = "Échec initialisation micro PCM"
                )
                isRunningFlag = false
                stopSelf()
                return@launch
            }

            audioRecord = recorder
            recorder.startRecording()

            FileOutputStream(file).use { fos ->
                fos.write(ByteArray(44))
                val shortBuf = ShortArray(minBuf / 2)
                val byteBuf = ByteBuffer.allocate(shortBuf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                while (isActive && isRunningFlag) {
                    if (isPausedFlag) {
                        delay(80)
                        continue
                    }
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        byteBuf.clear()
                        for (i in 0 until read) {
                            byteBuf.putShort(shortBuf[i])
                        }
                        fos.write(byteBuf.array(), 0, read * 2)
                        val amp = AudioRecorderHelper.computeNormalizedLevelFromPcm(shortBuf, read)
                        appendAmplitude(amp, file.length())
                    }
                }
            }
        }
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive && isRunningFlag) {
                delay(1000)
                if (!isPausedFlag) {
                    val nextSec = _serviceState.value.durationSeconds + 1
                    _serviceState.value = _serviceState.value.copy(
                        durationSeconds = nextSec,
                        fileSizeBytes = activeFile?.length() ?: _serviceState.value.fileSizeBytes
                    )
                }
            }
        }
    }

    private fun appendAmplitude(amp: Int, fileBytes: Long) {
        val current = _serviceState.value.liveAmplitudes
        val updated = (current + amp).takeLast(40)
        _serviceState.value = _serviceState.value.copy(
            liveAmplitudes = updated,
            fileSizeBytes = fileBytes
        )
    }

    private fun pauseRecordingInternal() {
        if (!isRunningFlag || isPausedFlag) return
        isPausedFlag = true
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mediaRecorder?.pause()
            }
        }
        _serviceState.value = _serviceState.value.copy(isPaused = true)
    }

    private fun resumeRecordingInternal() {
        if (!isRunningFlag || !isPausedFlag) return
        isPausedFlag = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mediaRecorder?.resume()
            }
        }
        _serviceState.value = _serviceState.value.copy(isPaused = false)
    }

    private fun stopAndSaveInternal() {
        val finalDuration = _serviceState.value.durationSeconds.coerceAtLeast(1)
        val finalAmps = _serviceState.value.liveAmplitudes
        val targetFile = activeFile
        val profile = activeProfile

        releaseHardware()

        serviceScope.launch {
            if (targetFile != null && targetFile.exists()) {
                if (profile == AudioQualityProfile.MASTER_WAV_48K) {
                    AudioRecorderHelper.writeWavHeader(targetFile, profile.sampleRate)
                }
                val sizeMb = String.format(Locale.US, "%.2f", targetFile.length() / (1024f * 1024f))
                    .toFloatOrNull() ?: 0.05f
                val waveform = if (finalAmps.isNotEmpty()) {
                    finalAmps.takeLast(20).joinToString(",")
                } else {
                    "30,45,60,75,80,65,50,70,85,60"
                }

                val entity = AudioRecording(
                    title = targetFile.nameWithoutExtension.replace("_", " ")
                        .replaceFirstChar { it.uppercase() },
                    fileName = targetFile.name,
                    durationSeconds = finalDuration,
                    fileSizeMb = sizeMb.coerceAtLeast(0.01f),
                    localPath = targetFile.absolutePath,
                    cloudPath = "gdrive:/Z-CORE/Captures/${targetFile.name}",
                    isSynced = false,
                    syncStatus = "LOCAL_ONLY",
                    sourceStream = "Micro HQ (${profile.label})",
                    waveformData = waveform
                )
                val insertedId = AppDatabase.getInstance(applicationContext)
                    .audioRecordingDao()
                    .insertRecording(entity)
                _completedEvents.emit(RecordingCompletedEvent(entity.copy(id = insertedId), targetFile))
            }
            _serviceState.value = LocalRecorderServiceState()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun cancelRecordingInternal() {
        val targetFile = activeFile
        releaseHardware()
        runCatching { targetFile?.delete() }
        _serviceState.value = LocalRecorderServiceState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseHardware() {
        isRunningFlag = false
        isPausedFlag = false
        timerJob?.cancel()
        captureJob?.cancel()
        runCatching {
            mediaRecorder?.stop()
        }
        runCatching {
            mediaRecorder?.release()
        }
        mediaRecorder = null
        runCatching {
            audioRecord?.stop()
        }
        runCatching {
            audioRecord?.release()
        }
        audioRecord = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Enregistrement Audio Local",
                NotificationManager.IMPORTANCE_LOW
            )
            nm?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_mic_notification)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        releaseHardware()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "local_audio_recording_channel"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_START = "com.example.service.START"
        private const val ACTION_PAUSE = "com.example.service.PAUSE"
        private const val ACTION_RESUME = "com.example.service.RESUME"
        private const val ACTION_STOP = "com.example.service.STOP"
        private const val ACTION_CANCEL = "com.example.service.CANCEL"
        private const val EXTRA_FILE_NAME = "extra_file_name"
        private const val EXTRA_PROFILE = "extra_profile"

        private val _serviceState = MutableStateFlow(LocalRecorderServiceState())
        val serviceState: StateFlow<LocalRecorderServiceState> = _serviceState.asStateFlow()

        private val _completedEvents = MutableSharedFlow<RecordingCompletedEvent>(extraBufferCapacity = 4)
        val completedEvents: SharedFlow<RecordingCompletedEvent> = _completedEvents.asSharedFlow()

        fun startRecording(
            context: Context,
            fileName: String?,
            qualityProfile: AudioQualityProfile
        ) {
            val intent = Intent(context, LocalAudioRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_FILE_NAME, fileName)
                putExtra(EXTRA_PROFILE, qualityProfile.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pauseRecording(context: Context) {
            context.startService(Intent(context, LocalAudioRecordingService::class.java).apply {
                action = ACTION_PAUSE
            })
        }

        fun resumeRecording(context: Context) {
            context.startService(Intent(context, LocalAudioRecordingService::class.java).apply {
                action = ACTION_RESUME
            })
        }

        fun stopRecording(context: Context) {
            context.startService(Intent(context, LocalAudioRecordingService::class.java).apply {
                action = ACTION_STOP
            })
        }

        fun cancelRecording(context: Context) {
            context.startService(Intent(context, LocalAudioRecordingService::class.java).apply {
                action = ACTION_CANCEL
            })
        }
    }
}
