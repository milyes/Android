package com.example.data.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

enum class AudioQualityProfile(
    val label: String,
    val extension: String,
    val sampleRate: Int,
    val bitRate: Int,
    val mimeType: String
) {
    STUDIO_AAC_HQ(
        label = "Studio AAC 256k (48kHz)",
        extension = "m4a",
        sampleRate = 48000,
        bitRate = 256000,
        mimeType = "audio/mp4"
    ),
    MASTER_WAV_48K(
        label = "Master WAV PCM (48kHz 16-bit)",
        extension = "wav",
        sampleRate = 48000,
        bitRate = 1536000,
        mimeType = "audio/wav"
    ),
    VOICE_COMPACT(
        label = "Voice AAC 96k (32kHz)",
        extension = "m4a",
        sampleRate = 32000,
        bitRate = 96000,
        mimeType = "audio/mp4"
    )
}

object AudioRecorderHelper {

    fun createTargetFile(
        context: Context,
        customName: String?,
        profile: AudioQualityProfile
    ): File {
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val cleanBase = (customName?.trim().orEmpty().ifBlank { "capture_${System.currentTimeMillis()}" })
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .substringBeforeLast(".")
            .ifBlank { "capture_${System.currentTimeMillis()}" }
        return File(dir, "$cleanBase.${profile.extension}")
    }

    @Suppress("DEPRECATION")
    fun createMediaRecorder(context: Context): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
    }

    fun computeNormalizedLevelFromPcm(buffer: ShortArray, readCount: Int): Int {
        if (readCount <= 0) return 0
        var sumSq = 0.0
        for (i in 0 until readCount) {
            val s = buffer[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / readCount)
        return ((rms / 32767.0) * 100.0 * 3.2).toInt().coerceIn(2, 100)
    }

    fun normalizeMaxAmplitude(rawAmplitude: Int): Int {
        if (rawAmplitude <= 0) return 4
        return ((rawAmplitude / 32767.0) * 100.0).toInt().coerceIn(4, 100)
    }

    fun writeWavHeader(
        file: File,
        sampleRate: Int,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ) {
        if (!file.exists()) return
        val totalAudioLen = (file.length() - 44L).coerceAtLeast(0L)
        val totalDataLen = totalAudioLen + 36L
        val byteRate = (sampleRate * channels * bitsPerSample / 8).toLong()

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            val header = ByteArray(44)
            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
            header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0
            header[20] = 1; header[21] = 0
            header[22] = channels.toByte(); header[23] = 0
            header[24] = (sampleRate and 0xff).toByte()
            header[25] = ((sampleRate shr 8) and 0xff).toByte()
            header[26] = ((sampleRate shr 16) and 0xff).toByte()
            header[27] = ((sampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = (channels * bitsPerSample / 8).toByte(); header[33] = 0
            header[34] = bitsPerSample.toByte(); header[35] = 0
            header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
            header[40] = (totalAudioLen and 0xff).toByte()
            header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
            header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
            header[43] = ((totalAudioLen shr 24) and 0xff).toByte()
            raf.write(header, 0, 44)
        }
    }
}
