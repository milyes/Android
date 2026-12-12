package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "audio_recordings")
data class AudioRecording(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val fileName: String,
    val durationSeconds: Int,
    val fileSizeMb: Float,
    val localPath: String,
    val cloudPath: String,
    val isSynced: Boolean = false,
    val syncStatus: String = "LOCAL_ONLY",
    val sourceStream: String = "Micro HQ",
    val timestamp: Long = System.currentTimeMillis(),
    val transcription: String = "",
    val aiSummary: String = "",
    val waveformData: String = "20,40,60,80,50,70,90,65,45,30",
    val driveFileId: String? = null,
    val driveWebLink: String? = null
)
